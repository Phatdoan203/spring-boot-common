# Spring Boot Common — Technical Requirements V2

> Một repository, một Maven module, một JAR tái sử dụng. Tài liệu giao đề thực hành, không cung cấp code lời giải. Thay thế định hướng multi-module và lab riêng trước đây.

## 1. Mục tiêu

Xây dựng thư viện common cho các ứng dụng Spring Boot, đồng thời hiểu sâu Java Core, Spring Core/Boot, JDBC, JPA/Hibernate, transaction, AOP và concurrency. Mỗi tính năng phải có giá trị tái sử dụng; các thử nghiệm cơ chế framework nằm trong `src/test`, không tạo project lab riêng.

## 2. Công nghệ và ràng buộc

- Java 21, Spring Boot 3.5.x (chọn patch tương thích khi khởi tạo), Maven, packaging `jar`.
- PostgreSQL, JDBC, Spring JDBC, Spring Data JPA, Hibernate, HikariCP.
- Spring AOP, Bean Validation, SLF4J/MDC; Kafka, Redis và Security ở giai đoạn sau.
- JUnit 5, Mockito khi phù hợp, Testcontainers, Docker Compose cho hạ tầng local.
- Không cần `@SpringBootApplication` trong production source; không đóng gói executable fat JAR.
- Dependency tùy chọn phải được khai báo phù hợp; consumer tự bổ sung dependency tích hợp cần thiết. Auto-configuration phải an toàn khi thiếu class hoặc bean liên quan.
- Không chứa nghiệp vụ, credentials, endpoint môi trường hoặc entity nghiệp vụ của consumer.

## 3. Cấu trúc thư mục mục tiêu

```text
spring-boot-common/
├── pom.xml
├── README.md
├── docker-compose.yml
├── .gitignore
└── src/
    ├── main/
    │   ├── java/com/phat/common/
    │   │   ├── annotation/
    │   │   ├── aspect/
    │   │   ├── config/
    │   │   ├── properties/
    │   │   ├── constant/
    │   │   ├── exception/
    │   │   ├── response/
    │   │   ├── validation/
    │   │   ├── context/
    │   │   ├── filter/
    │   │   ├── interceptor/
    │   │   ├── async/
    │   │   ├── persistence/
    │   │   │   ├── entity/
    │   │   │   ├── auditing/
    │   │   │   ├── specification/
    │   │   │   ├── pagination/
    │   │   │   └── jdbc/
    │   │   ├── transaction/
    │   │   ├── outbox/
    │   │   ├── kafka/
    │   │   ├── security/
    │   │   ├── redis/
    │   │   └── util/
    │   └── resources/
    │       └── META-INF/spring/
    │           └── AutoConfiguration.imports
    └── test/
        ├── java/com/phat/common/
        │   ├── fixture/
        │   ├── config/
        │   ├── aspect/
        │   ├── async/
        │   ├── persistence/
        │   ├── transaction/
        │   └── outbox/
        └── resources/
```

Tên package/class là đề xuất, không cần tạo thư mục rỗng trước khi có tính năng. Test fixture có thể chứa entity, service, controller và cấu hình ứng dụng giả lập; không xuất hiện trong JAR production.

## 4. Backlog triển khai

Mỗi ticket gồm yêu cầu, tiêu chí nghiệm thu (AC) và kiến thức cần giải thích. Tự quyết định implementation.

### Phase 1 — Foundation & Spring Boot

| Ticket | Yêu cầu | AC / kiểm chứng |
|---|---|---|
| BASE-01 | Khởi tạo Maven library | `mvn clean verify` và `mvn install` thành công; JAR thường, không có main bắt buộc |
| BASE-02 | Auto-configuration và configuration properties | Tự đăng ký bean qua imports; bật/tắt bằng YAML; consumer override được; thiếu dependency không làm crash context |
| BASE-03 | Generic API response và error code mở rộng | Consumer định nghĩa error code riêng; không sửa common; HTTP status đúng |
| BASE-04 | Global exception handler và validation | Nhiều lỗi field trong một response; không lộ stack trace; xử lý lỗi không dự kiến |
| BASE-05 | Request context/filter | Trace ID hợp lệ, cleanup trong mọi đường thoát, không tin userId từ header tùy ý |

**Đào sâu:** Generics, interface, IoC/DI, ApplicationContext, BeanDefinition, BeanPostProcessor, lifecycle, conditional beans, MVC request flow. Dùng ApplicationContextRunner và test application để kiểm chứng auto-configuration.

### Phase 2 — Annotation & AOP

| Ticket | Yêu cầu | AC / kiểm chứng |
|---|---|---|
| AOP-01 | `@ExecutionTime` | Đo thời gian cả khi lỗi; giữ nguyên return value/exception; thread-safe |
| AOP-02 | `@AuditLog` | Ghi action, actor, trace ID, kết quả; phân biệt method success và transaction commit |
| AOP-03 | SpEL resolver | Đọc tham số method, xử lý expression lỗi rõ ràng; không đánh giá expression tùy ý từ client |
| AOP-04 | `@MaskSensitive` | Che dữ liệu trong log; không thay đổi object nghiệp vụ |
| AOP-05 | Aspect ordering | Test thứ tự aspect với transaction; self-invocation, private/final method, JDK proxy và CGLIB |

**Đào sâu:** Reflection, annotation retention/target, proxy, advisor, interceptor, Around advice. Debug `AbstractAutoProxyCreator` và luồng gọi proxy. Đo method trả Future không đồng nghĩa đo thời gian hoàn tất Future.

### Phase 3 — JDBC & Connection Pool

| Ticket | Yêu cầu | AC / kiểm chứng |
|---|---|---|
| JDBC-01 | Generic RowMapper có giới hạn rõ ràng | Mapping null, enum, timestamp, alias; lỗi kiểu dữ liệu rõ ràng; so sánh mapper có sẵn |
| JDBC-02 | Dynamic SQL/filter có kiểm soát | Bind value bằng parameter; whitelist identifier; test SQL injection và filter rỗng |
| JDBC-03 | Batch insert/update | Batch size cấu hình được; kiểm chứng rollback khi một phần batch lỗi |
| JDBC-04 | HikariCP configuration/metrics | Tái hiện pool exhaustion, timeout và connection leak; không tạo pool thứ hai ngoài ý muốn |
| JDBC-05 | Transaction-aware JDBC | JdbcTemplate hoặc DataSourceUtils tham gia transaction đúng DataSource; không tự commit/close connection đang được Spring quản lý |

**Đào sâu trong test:** JDBC thuần với Connection, PreparedStatement, ResultSet, try-with-resources, autoCommit, commit/rollback; so sánh JdbcTemplate và NamedParameterJdbcTemplate. Debug DataSourceUtils và JdbcTemplate. Không tự viết lại JDBC framework hoặc connection pool.

### Phase 4 — JPA & Hibernate

| Ticket | Yêu cầu | AC / kiểm chứng |
|---|---|---|
| JPA-01 | AuditableEntity và AuditorAware | createdAt/updatedAt, createdBy/updatedBy đúng; không ép mọi entity dùng chung kiểu ID |
| JPA-02 | Optimistic locking | Hai transaction cập nhật cùng record; phát hiện conflict với @Version |
| JPA-03 | Dynamic Specification | EQ, NE, GT, GTE, LT, LTE, LIKE, IN, BETWEEN, IS_NULL; chuyển kiểu an toàn |
| JPA-04 | Filter group và join | AND/OR lồng nhau; whitelist field/relationship; kiểm soát duplicate root và count |
| JPA-05 | Offset pagination và sorting | Giới hạn page size; sort ổn định với tie-breaker duy nhất; từ chối field không hợp lệ |
| JPA-06 | Keyset pagination | Cursor chứa đủ sort keys; xử lý cursor sai, giá trị trùng và null theo quy ước; test không trùng/bỏ sót trên dữ liệu tĩnh |
| JPA-07 | Query optimization | Đo N+1, count query, offset sâu; so sánh Page/Slice; EXPLAIN ANALYZE trên PostgreSQL với dữ liệu lớn |

**Đào sâu trong test:** transient/managed/detached/removed; persist/merge/save; first-level cache; dirty checking; flush khác commit; lazy loading; cascade/orphan removal; JPQL/native/Criteria; batch; pessimistic locking. Debug SimpleJpaRepository, EntityManager/Hibernate Session và ActionQueue. Không tuyên bố keyset tạo snapshot nhất quán khi dữ liệu đang thay đổi.

### Phase 5 — Transaction Management

| Ticket | Yêu cầu | AC / kiểm chứng |
|---|---|---|
| TX-01 | Programmatic transaction | Dùng TransactionTemplate; rollback đúng khi lỗi; chỉ tạo wrapper nếu có giá trị bổ sung |
| TX-02 | After-commit/after-rollback callback | Callback đúng thời điểm và đúng một lần cho đăng ký; quy định rõ khi không có transaction |
| TX-03 | Transactional event publishing | Phân biệt BEFORE_COMMIT, AFTER_COMMIT, AFTER_ROLLBACK; không coi callback in-memory là durable messaging |
| TX-04 | Propagation và rollback tests | REQUIRED, REQUIRES_NEW, NESTED khi manager hỗ trợ; checked exception, swallowed exception, rollback-only, UnexpectedRollbackException |
| TX-05 | Isolation và locking tests | Hai connection độc lập; kiểm chứng hành vi PostgreSQL; deadlock/lock timeout có kiểm soát |
| TX-06 | JDBC + JPA cùng transaction | Cùng DataSource và transaction manager phù hợp; rollback cả hai; kiểm chứng flush và persistence context stale sau JDBC update |
| TX-07 | Transaction + async | Chứng minh transaction không tự truyền sang thread khác; worker có transaction riêng khi cần |

**Đào sâu:** ACID, physical/logical transaction, proxy/self-invocation, PlatformTransactionManager, JpaTransactionManager, TransactionInterceptor, TransactionSynchronizationManager, resource binding, connection lifecycle. NESTED phụ thuộc manager/savepoint; không mặc định JPA entity state được rollback theo savepoint. Nếu callback afterCommit cần ghi DB, thiết kế transaction mới phù hợp.

### Phase 6 — Thread Pool & Context Propagation

| Ticket | Yêu cầu | AC / kiểm chứng |
|---|---|---|
| ASYNC-01 | Configurable named executors | Core/max size, queue, keep-alive, thread name, rejection policy; validate cấu hình |
| ASYNC-02 | RequestContextHolder | Context bất biến hoặc snapshot an toàn; clear sau request |
| ASYNC-03 | TaskDecorator | Capture lúc submit, restore context cũ trong finally; không rò context khi worker tái sử dụng hoặc task lỗi |
| ASYNC-04 | CompletableFuture và @Async | Dùng executor rõ ràng; kiểm chứng exception, timeout và self-invocation |
| ASYNC-05 | Saturation và rejection | Test queue đầy bằng latch/barrier; không silent drop; CallerRuns không làm mất context caller |
| ASYNC-06 | Metrics và graceful shutdown | Active threads, queue, completed/rejected tasks; shutdown có thời hạn và chính sách rõ ràng |

**Đào sâu:** Java Memory Model, happens-before, volatile, atomicity, synchronized, locks, BlockingQueue, Executor/ThreadPoolExecutor, ThreadLocal. Truyền MDC và security context khi phù hợp, không truyền EntityManager, JDBC Connection hoặc transaction context sang worker.

### Phase 7 — Transactional Outbox & Kafka

| Ticket | Yêu cầu | AC / kiểm chứng |
|---|---|---|
| OUT-01 | Event envelope và outbox persistence | eventId, type, version, payload, timestamps; business write và outbox cùng local transaction |
| OUT-02 | Polling worker và batch claim | Chỉ đọc event đã commit; nhiều worker không claim đồng thời cùng record; lease/claim có điều kiện |
| OUT-03 | Publisher | Chỉ đánh dấu published sau broker acknowledgement; không giữ DB transaction dài trong lúc chờ mạng nếu dùng claim/lease |
| OUT-04 | Retry/backoff | Kafka unavailable không mất event; retry có giới hạn/chính sách terminal failure và replay |
| OUT-05 | Recovery | Worker chết khi processing; lease hết hạn được phục hồi; worker cũ không ghi đè claim mới |
| OUT-06 | Idempotent consumer | Duplicate event không lặp DB side effect; unique constraint và atomic deduplication với business write |
| OUT-07 | Retention và monitoring | Cleanup có giới hạn; index cho polling; theo dõi backlog, age, retry, failed events |
| OUT-08 | Kafka integration | Key/partition phù hợp; retry/DLT có chủ đích; test publish thành công nhưng chưa update outbox |

**Đào sâu:** at-least-once, dual-write, locking, SKIP LOCKED (PostgreSQL), lease, crash windows, consumer offsets. Không hứa exactly-once end-to-end; side effect ngoài DB như email cần cơ chế idempotency của hệ thống đích nếu có. Schema migration outbox phải được consumer chủ động áp dụng, không tự ý sửa schema khi import library.

### Phase 8 — Mở rộng sau (không chặn MVP)

- SEC-01: JWT resource server, current user provider, mapping role, 401/403, method security.
- REDIS-01: Cache service, TTL, serialization, invalidation.
- REDIS-02: Distributed lock có ownership, lease và release an toàn; phân tích fencing khi cần.
- IDEM-01: Idempotency annotation, fingerprint, atomic claim, replay response và crash recovery.

## 5. API tích hợp mục tiêu

Consumer khai báo dependency sau khi publish/install:

```xml
<dependency>
    <groupId>com.phat</groupId>
    <artifactId>spring-boot-common</artifactId>
    <version>1.0.0</version>
</dependency>
```

Tên và version chỉ là quy ước đề xuất. Ví dụ configuration mục tiêu (chưa phải API đã implement):

```yaml
common:
  web:
    enabled: true
  async:
    enabled: true
    core-pool-size: 4
    max-pool-size: 8
    queue-capacity: 100
  outbox:
    enabled: false
```

Tính năng cần hạ tầng ngoài nên opt-in; consumer cung cấp DataSource, Kafka, Redis và credentials. Không override bean của consumer một cách bất ngờ.

## 6. Kiểm thử ngay trong một project

- Unit test cho Java logic, mapper, validator, cursor, expression và context.
- ApplicationContextRunner cho conditional auto-configuration, thiếu dependency, override bean.
- Test fixture với controller/service/entity giả lập trong `src/test/java`.
- PostgreSQL Testcontainers cho transaction, locking, query, JDBC/JPA; Kafka container cho outbox.
- Concurrency test dùng CountDownLatch/CyclicBarrier thay vì phụ thuộc vào sleep.
- Test transaction commit thực sự: không để rollback mặc định của test che mất afterCommit hoặc hành vi cross-thread.
- Benchmark offset/keyset và query count bằng dữ liệu sinh; lưu execution plan, điều kiện chạy và kết quả đo, không đặt mục tiêu latency tùy tiện.

## 7. Definition of Done cho mỗi ticket

- [ ] Tự thiết kế và implement đúng requirement.
- [ ] Test happy path, edge case và failure scenario.
- [ ] Giải thích cơ chế Java/Spring/JDBC/Hibernate bên dưới bằng log, breakpoint hoặc test.
- [ ] Không thêm abstraction nếu thư viện sẵn có đã đáp ứng đầy đủ.
- [ ] Không lộ dữ liệu nhạy cảm, không rò tài nguyên hoặc context.
- [ ] API/configuration được mô tả trong README; dependency và compatibility rõ ràng.
- [ ] `mvn clean verify` thành công; code review và xử lý lỗi nghiêm trọng.

## 8. Quy trình luyện tập và review

Mỗi ticket thực hiện theo trình tự: đọc requirement → tự thiết kế → code → tái hiện lỗi → debug framework → test → review. Không cần tạo project lab hoặc repo consumer riêng để hoàn thành các bài; có thể kiểm chứng tích hợp bằng test fixture. Khi phát hành, kiểm tra thêm việc import JAR từ ứng dụng thực tế nếu có.

Rubric: correctness 25, kiến trúc/reusability 20, hiểu internals 20, testing 20, code quality 15. Tổng 100. Reviewer phân loại Critical/Major/Minor/Suggestion và hỏi trade-off.

## 9. Thứ tự và phạm vi MVP

Foundation → AOP → JDBC → JPA → Transaction → Async → Outbox. Security/Redis là mở rộng. Không cần triển khai toàn bộ ngay. Bắt đầu BASE-01, BASE-02, sau đó AOP-01 hoặc JDBC-01 tùy tiến độ. Ưu tiên hiểu cơ chế và chứng minh bằng test hơn số lượng class.

## 10. Quyết định và giới hạn kiến trúc

Single-module giúp giảm chi phí quản lý Maven nhưng ít cô lập dependency hơn multi-module. Optional dependencies không tự động có mặt trong consumer; cần tài liệu tích hợp và conditional configuration tách biệt. Một số tính năng generic (RowMapper, TransactionExecutor, cache wrapper) có thể không đáng đưa vào production nếu chỉ lặp lại Spring API: vẫn có thể luyện chúng trong test và bỏ abstraction thừa. Tài liệu này là đặc tả đề bài, không phải source code đã triển khai hay cam kết production-ready.
