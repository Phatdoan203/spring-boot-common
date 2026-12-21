# Hướng dẫn sử dụng Spring Boot Common

Thư viện `com.phat:spring-boot-common:0.1.0-SNAPSHOT` dùng Java 21 và Spring Boot 3.5.7. Project có một module Maven, đóng gói thành JAR thường. Service tích hợp tự cung cấp entity, DTO, schema, kết nối hạ tầng và các quy tắc nghiệp vụ.

- [README tích hợp và ví dụ code](../README.md)
- [Hướng dẫn triển khai CRUD, request/response và sơ đồ luồng](BASE_PROJECT_USAGE.md)
- [Đặc tả và backlog V2](../SPRING_BOOT_COMMON_V2.md)
- [POM và phạm vi dependency](../pom.xml)

## Bản đồ tính năng

| Nhóm | Thư viện cung cấp | Phần ứng dụng tích hợp chịu trách nhiệm |
| --- | --- | --- |
| Foundation | JAR, auto-configuration, API response, mã lỗi, validation, request context | Dependency tùy theo tính năng, mã lỗi nghiệp vụ và nguồn danh tính |
| CRUD | Controller, service và hợp đồng repository chung. Có adapter JPA và JDBC. | DTO, mapping, entity, schema, route và phân quyền |
| Tìm kiếm | Filter lồng nhau, chuyển kiểu, whitelist, sort và phân trang offset | Field được phép, JOIN, điều kiện tenant và phân quyền, count phù hợp với query |
| AOP và audit | Đo thời gian, audit event và SpEL đọc ID | Method cần gắn annotation, actor đã xác thực và publisher tùy chọn |
| Transaction | Callback khi commit hoặc rollback, test propagation và transactional event | Transaction manager, transaction boundary và cách xử lý lỗi nghiệp vụ |
| Async | Pool có tên, truyền context, giới hạn hàng đợi, shutdown và metrics | Cấu hình pool, chọn executor, timeout I/O và cách xử lý khi quá tải |
| Redis | Cache-aside cho DTO, TTL, namespace và xóa cache sau commit | Kết nối Redis, khóa theo tenant, kiểm tra quyền và chính sách TTL |
| Scheduling lock | ShedLock JDBC `LockProvider`, `@EnableSchedulerLock`, giờ DB | Bảng `shedlock`, `@EnableScheduling`, `lockAtMostFor` phù hợp từng job |

## Foundation và HTTP

### BASE-01 và BASE-02 · Đóng gói và tự cấu hình

Chạy `mvn clean verify` để build và test. Chạy `mvn install` để cài JAR vào Maven repository cục bộ. Service khai báo dependency trên JAR này và bổ sung starter tích hợp cần dùng.

| Tính năng | Dependency thường dùng trong service |
| --- | --- |
| MVC và validation | `spring-boot-starter-web`, `spring-boot-starter-validation` |
| AOP | `spring-boot-starter-aop` |
| JPA | `spring-boot-starter-data-jpa` và JDBC driver |
| JDBC | `spring-boot-starter-jdbc` và PostgreSQL driver cho adapter hiện có |
| Redis | `spring-boot-starter-data-redis` và Jackson Databind cùng module Java Time |
| Async metrics | `spring-boot-starter-actuator` với Micrometer |
| Scheduling lock | `shedlock-spring`, `shedlock-provider-jdbc-template` 6.x, `spring-boot-starter-jdbc` |

Spring Boot tìm cấu hình của thư viện qua [AutoConfiguration.imports](../src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports). Các cấu hình tích hợp kiểm tra classpath, môi trường servlet hoặc bean cần thiết tùy tính năng. Dùng điểm mở rộng của từng tính năng để cung cấp bean riêng. Ví dụ `AuditEventPublisher`, `CurrentUserProvider`, `CacheService` và `BusinessErrorHttpStatusResolver`.

### BASE-03 và BASE-04 · Response, mã lỗi và validation

`ApiResponse<T>` có bốn trường `data`, `errorCode`, `message` và `traceId`. `PageResponse<T>` thêm hợp đồng phân trang qua `content`, `page`, `size` và `totalElements`. `BaseController` trả 201 kèm DTO khi tạo và 204 không có body khi xóa.

Consumer có thể định nghĩa enum triển khai `ErrorCode` và ném `BusinessException`. Đăng ký `BusinessErrorHttpStatusResolver` nếu mã nghiệp vụ cần HTTP 4xx riêng. Lỗi hệ thống đi qua thông báo công khai chung. Handler cục bộ của controller có ưu tiên.

| Trường hợp phổ biến | Kết quả HTTP |
| --- | --- |
| Body thiếu hoặc sai JSON, validation, filter hoặc page không hợp lệ | 400 |
| Không tìm thấy tài nguyên | 404 |
| Xung đột optimistic lock | 409 với `COMMON_004` |
| Lỗi hệ thống ngoài dự kiến | 500 với thông báo chung |

Lỗi validation có thể trả nhiều mục trong `data`, mỗi mục có `field`, `code` và `message`. Giá trị bị từ chối, stack trace và thông tin nội bộ giữ ngoài response. [Ví dụ JSON và cấu hình handler](../README.md#base-04--lỗi-http-và-validation).

### BASE-05 · Request context

Khi bật filter, thư viện dùng lại `traceId` đã có trong MDC (Micrometer Tracing), nếu không thì dùng `X-Trace-Id` hợp lệ hoặc sinh ID mới. Filter trả ID qua response header và giữ ID qua async hoặc error dispatch. Actor đến từ `CurrentUserProvider` hoặc principal đã xác thực. Filter khôi phục MDC và request context khi request kết thúc hoặc ném lỗi. Base API response đọc trace qua `TraceIds.current()`: khóa MDC `traceId`, nếu không có thì từ request context.

## CRUD, JDBC và JPA

`BaseController` gọi `BaseService`, rồi service gọi `BaseRepository`. Lớp controller cụ thể của consumer khai báo route và chọn DTO đầu vào, DTO cập nhật, DTO trả về. Service dùng transaction read-only cho đọc và transaction ghi cho create, update và delete.

| Thành phần | Hành vi chính |
| --- | --- |
| `BaseJpaRepository` | Dùng Spring Data JPA, yêu cầu ID đơn có thể sắp xếp. Insert dùng `persist`. Update sửa entity đang được quản lý rồi flush. |
| `BaseJdbcRepository` | Dùng `NamedParameterJdbcOperations` và `RowMapper`. Consumer cung cấp SQL cố định. Insert và update dùng PostgreSQL `RETURNING`. |
| `AuditableEntity` | Khai báo `createdAt`, `createdBy`, `updatedAt` và `updatedBy`. Consumer bật JPA auditing và có thể dùng `CurrentUserAuditor`. |
| Optimistic locking | Với entity có `@Version`, DTO gửi lại version qua `VersionedUpdate` hoặc service override `expectedVersion`. Thiếu version trả 400. Version cũ hoặc xung đột khi flush trả 409. |

Trả version trong response để client gửi lại khi sửa. Mapping chỉ sửa trường nghiệp vụ và JPA quản lý version. Đường gọi repository trực tiếp cần gọi `checkUpdateVersion` trước khi sửa entity nếu nhận version từ client. [Ví dụ repository, service và controller](../README.md#crud-dùng-chung).

### Query động

`SearchRequest` chứa `filter`, `sort`, `page` và `size`. `FilterGroup` hỗ trợ AND/OR lồng nhau. Consumer ánh xạ alias từ request sang thuộc tính hoặc cột qua `SearchField`, chỉ định kiểu, toán tử và quyền sort.

- **JPA** dùng `SpecificationBuilder` hoặc `BaseJpaRepository.search`. Ghép `Specification` của consumer cho JOIN, tenant và phân quyền.
- **JDBC** dùng `DynamicSqlBuilder` để lấy predicate, sort và giá trị bind. Consumer ghép vào SQL đọc và SQL count có cùng phạm vi dữ liệu.
- **Giới hạn** gồm page bắt đầu từ 0, size từ 1 đến 100, tối đa 8 cấp nhóm, 100 node và 100 giá trị mỗi danh sách. Sort thêm khóa duy nhất để ổn định thứ tự. LIKE tìm chuỗi con và escape ký tự wildcard đầu vào.

Với JOIN một-nhiều, consumer xử lý root trùng và chọn count phù hợp. Offset pagination vẫn chịu ảnh hưởng khi dữ liệu thay đổi giữa các lượt đọc. [Ví dụ filter và JOIN riêng của consumer](../README.md#filter-động-cho-jpa-và-jdbc).

## Audit và đo thời gian

- `@ExecutionTime` ghi class, method, thời gian nanosecond và trạng thái ở mức DEBUG, và ghi timer Micrometer `common.execution.time` khi có `MeterRegistry`. Lời gọi phải đi qua Spring proxy. Với future, thời gian đo kết thúc lúc method trả future.
- `@AuditLog` ghi action, actor, target, trace ID và outcome `RETURNED` hoặc `THREW`. Có thể thay publisher mặc định bằng bean `AuditEventPublisher`.
- SpEL chỉ dùng đường dẫn ID do developer đặt trên annotation, ví dụ `#p0.id`. Đường dẫn sai hoặc không lấy được giá trị cho target rỗng. Chọn ID công khai thay cho thuộc tính chứa bí mật.

Theo order mặc định, timing bao quanh audit và transaction. Một lời gọi tham gia transaction ngoài có thể ghi `RETURNED` trước khi transaction ngoài rollback. Publisher hiện chạy đồng bộ và sự kiện audit có thể mất khi publisher lỗi. [Chi tiết thứ tự và tùy chọn](../README.md#aop-05--thứ-tự-và-transaction).

## Transaction

Dùng `@Transactional` cho service hoặc `TransactionTemplate` cho luồng cần điều khiển bằng code. `TransactionCallbacks.afterCommit` và `afterRollback` yêu cầu transaction Spring đang hoạt động và bật synchronization. `afterCommitOrNow` chạy ngay ngoài transaction, trả `false` nếu có transaction nhưng thiếu synchronization.

Callback gắn với kết thúc của transaction vật lý. Rollback về savepoint trong `NESTED` không thực thi callback rollback của transaction ngoài. Có thể dùng `@TransactionalEventListener` cho event trong tiến trình. Nếu cần ghi DB sau commit, gọi service có transaction mới phù hợp. Nếu cần giao event bền vững, thiết kế outbox cùng transaction nghiệp vụ.

Test hiện có cho callback, rollback-only, ngoại lệ, propagation, transactional event, isolation, lock timeout, deadlock và JDBC cùng JPA. Các ca PostgreSQL được phân biệt trong [trạng thái kiểm thử](#kiểm-thử-và-phạm-vi-còn-mở).

## Async và metrics

Bật `common.async.enabled=true` để có `commonTaskExecutor`. Mỗi mục trong `common.async.executors` tạo thêm một bean theo tên, ví dụ `billing`. Chọn pool qua `@Async("billing")` hoặc inject theo tên rồi gọi `submitCompletable`. Bật `@EnableAsync` trong ứng dụng nếu dùng annotation.

| Thiết lập mặc định của mỗi pool | Giá trị |
| --- | --- |
| Core và max pool size | 4 và 8 |
| Queue capacity | 100 |
| Keep-alive | 60 giây |
| Rejection policy | `ABORT` |
| Shutdown timeout | 15 giây |

Task decorator chụp request context và MDC lúc submit rồi phục hồi trạng thái thread khi chạy xong. Worker có transaction riêng nếu cần ghi DB. `CALLER_RUNS` có thể chạy ngay trên caller và tham gia transaction hiện tại của caller. Ưu tiên `ABORT` nếu công việc cần chạy tách thread.

Khi hết thời hạn shutdown, executor gửi interrupt đến worker và hủy future được tạo bởi `submit` hoặc `submitCompletable` còn trong hàng đợi. Task vẫn cần timeout I/O và xử lý interrupt. Micrometer cung cấp meter active, queued, completed và rejected với tag `executor`. [Ví dụ YAML và gọi async](../README.md#async-và-request-context).

## Redis cache

`CacheService` hỗ trợ get, put, evict và get-or-load. Cache lưu DTO dạng JSON, tách key theo namespace và nhóm, hỗ trợ TTL riêng từng nhóm. TTL mặc định là 5 phút. Null không được lưu. Khi đọc Redis lỗi, loader có thể lấy dữ liệu từ nguồn và truyền nguyên lỗi nghiệp vụ cho caller.

`CachedBaseService` cache thao tác get theo ID. List vẫn đọc repository. Create, update và delete xóa key sau commit. Rollback bỏ thao tác cache. Kiểm tra quyền trước cache hit và dùng khóa chứa tenant đã xác thực nếu dữ liệu có nhiều tenant. TTL giới hạn thời gian có thể đọc dữ liệu cũ nếu invalidation lỗi hoặc có race giữa đọc và ghi. [Hướng dẫn cấu hình Redis và DTO](../README.md#redis-01--cache-dto-theo-id).

## Tra cứu cấu hình

| Property | Mặc định | Điều kiện hoặc tác dụng |
| --- | --- | --- |
| `common.web.exception-handler.enabled` | Bật | Cần servlet MVC và Jakarta Validation |
| `common.web.request-context.enabled` | Tắt | Bật filter trace ID cho servlet |
| `common.aop.enabled` | Bật | Cần AspectJ và `spring.aop.auto` bật |
| `common.aop.execution-time.enabled` | Bật | Điều khiển đo thời gian |
| `common.aop.audit.enabled` | Bật | Điều khiển audit |
| `common.aop.audit.trace-id-key` | `traceId` | Khóa MDC audit dùng để đọc trace |
| `common.async.enabled` | Tắt | Tạo pool mặc định và các pool cấu hình riêng |
| `common.cache.redis.enabled` | Tắt | Cần Redis, Jackson và một `StringRedisTemplate` duy nhất hoặc primary |
| `common.cache.redis.namespace` | Bắt buộc khi bật cache mặc định | Tách key theo service, môi trường và phiên bản DTO |
| `common.scheduling.lock.enabled` | Tắt | Cần ShedLock, JDBC và đúng một `DataSource`. Tạo `LockProvider` và bật `@EnableSchedulerLock` |
| `common.scheduling.lock.table-name` | `shedlock` | Định danh SQL, có thể kèm schema |
| `common.scheduling.lock.default-lock-at-most-for` | `PT10M` | Dùng khi `@SchedulerLock` không khai báo `lockAtMostFor` |
| `common.scheduling.lock.use-db-time` | Bật | Dùng giờ của DB khi tính thời hạn khóa |

## Kiểm thử và phạm vi còn mở

- Build gần nhất ghi nhận **61 test qua, 7 test bỏ qua** với compiler wrapper của workspace. JAR và test mặc định chạy qua `mvn clean verify` trong môi trường Maven và JDK 21 đã thiết lập.
- Các ca PostgreSQL và Redis thật cần Docker. Dùng `mvn -Ppostgres-it clean verify` để thêm ca Hibernate và JDBC chung transaction. Lần kiểm tra gần nhất, Docker daemon chưa chạy và cache Maven thiếu Hibernate 6.6.33.Final.
- Theo đặc tả V2, các phần còn mở gồm `@MaskSensitive`, generic RowMapper có quy ước rõ ràng, JDBC batch và lab HikariCP, keyset pagination, benchmark query, transactional outbox và Kafka. Pessimistic locking hiện có ca kiểm tra hành vi khóa trên PostgreSQL, còn API khóa dùng chung chưa có. Security, Redis distributed lock và idempotency thuộc phạm vi mở rộng.
