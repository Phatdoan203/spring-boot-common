# Spring Boot Common

Thư viện Java 21, Spring Boot 3.5.7 theo [đặc tả V2](SPRING_BOOT_COMMON_V2.md). Một module Maven tạo một JAR thường. Không cần main class hoặc ứng dụng lab riêng.

Xem [hướng dẫn các tính năng của base project](docs/BASE_PROJECT_GUIDE.md) để tra cứu phạm vi, cấu hình và trạng thái kiểm thử.

Xem [cách triển khai CRUD, request/response và luồng chạy](docs/BASE_PROJECT_USAGE.md) để tích hợp thư viện vào một service mẫu.

Để ghim source common trong từng service, xem [tích hợp qua Git submodule và Maven reactor](docs/GIT_SUBMODULE_INTEGRATION.md). Hướng dẫn thực hành đầu-cuối (gắn submodule, viết code kế thừa, build/chạy/test trên H2, sửa common từ trong service, CI): [tích hợp và sử dụng qua submodule](docs/SUBMODULE_QUICKSTART.md).

## Build và tích hợp

Chạy tại thư mục chứa `pom.xml` với Maven và JDK 21.

```sh
mvn clean verify
mvn install
```

Lệnh install đưa thư viện vào Maven repository cục bộ. Trong service Spring Boot, thay các dependency `common-*` cũ bằng một dependency sau. Các package Java hiện có được giữ nguyên.

```xml
<dependency>
    <groupId>com.phat</groupId>
    <artifactId>spring-boot-common</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

Boot autoconfigure và SLF4J là dependency trực tiếp. Các tích hợp khác là tùy chọn. Thêm starter tương ứng vào ứng dụng sử dụng thư viện.

| Tính năng | Dependency consumer cung cấp |
| --- | --- |
| AOP | `spring-boot-starter-aop` nếu chưa có AspectJ |
| JPA | `spring-boot-starter-data-jpa` và JDBC driver |
| JDBC | `spring-boot-starter-jdbc` và PostgreSQL driver |
| Redis cache | `spring-boot-starter-data-redis` và `spring-boot-starter-json` nếu chưa có Jackson Databind và JavaTime |
| Controller | `spring-boot-starter-web`, `spring-boot-starter-validation` và service có Spring TX |

## gRPC client chịu lỗi theo service đích

Thêm `io.grpc:grpc-stub`, transport như `io.grpc:grpc-netty-shaded` và
`io.github.resilience4j:resilience4j-circuitbreaker` vào service gọi. Base dùng gRPC
1.71.0 và Resilience4j 2.2.0. Dùng cùng phiên bản gRPC cho transport, stub và công cụ
sinh mã. Mỗi ứng dụng giữ file `.proto`, cấu hình TLS, xác thực và lifecycle của channel.

Tạo một `ResilientGrpcClient` dùng lại cho mỗi service đích. Ví dụ với blocking stub
sinh từ `bank.proto` trong ứng dụng:

```java
@Bean(destroyMethod = "shutdownNow")
ManagedChannel sourceBankChannel(@Value("${bank.source.target}") String target) {
    return ManagedChannelBuilder.forTarget(target).useTransportSecurity().disableRetry().build();
}

@Bean
ResilientGrpcClient<BankGrpc.BankBlockingStub> sourceBankClient(
        @Qualifier("sourceBankChannel") ManagedChannel channel) {
    return new ResilientGrpcClient<>("source-bank", BankGrpc.newBlockingStub(channel),
            Duration.ofMillis(800), 4);
}
```

Gọi `sourceBankClient.call(stub -> stub.debit(command))`. Khai báo một client khác
cho `destination-bank` để hai bên có circuit breaker và giới hạn đồng thời riêng.
Mỗi lần gọi unary đồng bộ nhận deadline mới. Khi hết chỗ, client báo
`RejectedExecutionException`. Khi circuit mở, client báo `CallNotPermittedException`.

Circuit tính `UNAVAILABLE` và `DEADLINE_EXCEEDED` là lỗi downstream. Sau 10 lần gọi
được tính trong cửa sổ trượt, tỷ lệ lỗi từ 50% sẽ mở circuit trong 10 giây. Lần gọi sau
đó cho phép một request thăm dò. Các lỗi gRPC khác được trả nguyên trạng và bỏ qua
khi tính tỷ lệ lỗi. Wrapper gọi callback một lần. Với lệnh ghi như debit, lỗi timeout
có thể xảy ra sau khi server đã commit. Chỉ retry khi ứng dụng có khóa idempotency
hoặc cơ chế kiểm tra kết quả trước khi gửi lại.

## CRUD dùng chung

`BaseRepository<T, ID>` khai báo findById, findPage, insert, update và remove. Chọn một implementation cho mỗi service. Thư viện không tự mở endpoint, tạo DataSource hoặc thay đổi schema.

### JPA

```java
@Repository
class ItemRepository extends BaseJpaRepository<Item, UUID> {
    ItemRepository(EntityManager em) { super(Item.class, em); }
}

@Service
class ItemService extends BaseService<Item, UUID, NewItem, EditItem, ItemView> {
    ItemService(ItemRepository repository) { super(repository); }

    protected Item createEntity(NewItem request) { return new Item(request.name()); }
    protected Item updateEntity(Item current, EditItem request) {
        current.setName(request.name());
        return current;
    }
    protected ItemView toResponse(Item item) { return new ItemView(item.getId(), item.getName()); }
}

@RestController
@RequestMapping("/items")
class ItemController extends BaseController<UUID, NewItem, EditItem, ItemView> {
    ItemController(ItemService service) { super(service); }
}
```

Các kiểu Item và DTO trong ví dụ do consumer định nghĩa. Repository kế thừa SimpleJpaRepository. Dùng một khóa chính đơn có thể sắp xếp, chẳng hạn Long hoặc UUID. Insert dùng persist. Update yêu cầu sửa chính entity đang được quản lý, giữ nguyên ID. Hai thao tác flush trước khi ánh xạ DTO để đọc giá trị được sinh và phát hiện lỗi sớm. Flush tác động đến cả persistence context và transaction vẫn có thể rollback.

Để dùng `AuditableEntity`, khai báo ID trên entity con, bật `@EnableJpaAuditing` trong ứng dụng và cung cấp bean `AuditorAware<String>` bằng `new CurrentUserAuditor(users)`. Consumer cung cấp `CurrentUserProvider` từ nguồn đã xác thực, kể cả khi tắt AOP. Bốn trường audit là createdAt, createdBy, updatedAt và updatedBy.

### Optimistic locking cho update JPA

Khai báo `@Version` trên entity hoặc mapped superclass. Đưa version ra response DTO để client gửi lại khi sửa. Ví dụ với trường JPA kiểu `Long`

```java
public final class EditItem implements VersionedUpdate {
    private final String name;
    private final Long version;

    @JsonCreator
    public EditItem(@JsonProperty("name") String name, @JsonProperty("version") Long version) {
        this.name = name;
        this.version = version;
    }

    public String getName() { return name; }

    @Override
    public Long version() { return version; }
}
```

`BaseService` kiểm tra version trước khi gọi hàm sửa entity. Có thể override `expectedVersion(request)` để dùng DTO sẵn có. Version kiểu số được so theo giá trị, nên DTO gửi `Integer` vẫn khớp entity `Long`. Version dạng chuỗi hoặc số lẻ như `2.5` bị coi là xung đột. Với `BaseController` và `GlobalExceptionHandler` mặc định, thiếu version trả HTTP 400, version cũ hoặc xung đột do JPA phát hiện khi flush trả HTTP 409 với mã `COMMON_004`. Hàm mapping chỉ cập nhật trường nghiệp vụ. JPA quản lý giá trị version và tăng version khi ghi thay đổi. Khi dùng cache, update xung đột không đi đến bước xóa cache.

Luồng yêu cầu version từ client áp dụng cho update qua BaseService với BaseJpaRepository. Nếu gọi repository trực tiếp thì tự gọi `checkUpdateVersion` trước khi sửa entity để kiểm tra version từ client.

### JDBC với PostgreSQL

Xem [ví dụ repository JDBC](src/test/java/com/phat/common/persistence/JdbcRepositoryTest.java). Lớp con của `BaseJdbcRepository` truyền NamedParameterJdbcOperations, RowMapper và sáu câu SQL cố định. Dùng `:id` khi đọc, sửa và xóa. Câu phân trang dùng ORDER BY có khóa duy nhất, LIMIT `:limit` OFFSET `:offset`. Câu count phải có cùng phạm vi dữ liệu. INSERT và UPDATE dùng RETURNING để trả về một dòng đúng định dạng mapper. Hàm parameters tạo MapSqlParameterSource mới cho mỗi lần gọi. Khi sửa, ID trên URL có ưu tiên cao hơn ID trong payload.

Chỉ bind giá trị. Không nối trực tiếp tên cột, bảng hoặc SQL do HTTP client gửi. Với dữ liệu thuộc nhiều tenant, consumer phải giới hạn cả truy vấn đọc, đếm và ghi theo quyền. Count và page có thể thay đổi giữa hai truy vấn khi dữ liệu được cập nhật đồng thời.

### Service và HTTP

Gọi service qua Spring bean để transaction có hiệu lực. Các thao tác đọc dùng readOnly, các thao tác ghi chạy trong transaction. Cần transaction manager phù hợp với DataSource. Dùng DTO riêng để kiểm soát trường được phép sửa và trả về.

| Endpoint ví dụ | Kết quả |
| --- | --- |
| GET /items?page=0&size=20 | 200, danh sách và tổng số phần tử |
| GET /items/{id} | 200 hoặc 404 |
| POST /items | 201 với DTO mới |
| PUT /items/{id} | 200 hoặc 404 |
| DELETE /items/{id} | 204 không body hoặc 404 |

Chỉ kế thừa controller khi ứng dụng cần đủ năm endpoint và đã thiết lập phân quyền. Page bắt đầu từ 0, size từ 1 đến 100. Page âm, size ngoài khoảng hoặc offset vượt Integer.MAX_VALUE trả 400. API trả data, errorCode, message và traceId (lấy từ MDC `traceId`, nếu không có thì từ request context). Controller dùng `@Valid` cho body. `BaseController` không tự xử lý lỗi. Mọi lỗi đi qua `GlobalExceptionHandler`, nên nếu tắt handler này thì ứng dụng phải tự ánh xạ `ResourceNotFoundException`, `InvalidPageException`, `MissingVersionException` và `OptimisticConflictException`. Xem BASE-04 để cấu hình response validation dùng chung.

## Filter động cho JPA và JDBC

Tạo `SearchRequest(filter, sort, page, size)` từ input, rồi ánh xạ tên field phía client bằng `Map<String, SearchField>` do ứng dụng khai báo. Mỗi field chỉ định thuộc tính hoặc cột, kiểu Java, toán tử được phép và quyền sort. Ví dụ cho JPA

```java
var fields = Map.of(
    "status", new SearchField("status", ItemStatus.class, Set.of(EQ, IN), true),
    "price", new SearchField("price", BigDecimal.class, Set.of(GTE, BETWEEN), true));
Specification<Item> scope = (root, query, cb) ->
    cb.equal(root.join("owner").get("id"), authenticatedOwnerId);
var result = itemRepository.search(request, fields, scope);
```

JPA dùng thuộc tính trực tiếp. Consumer thêm JOIN, subquery và phân quyền trong `Specification`. Với quan hệ một-nhiều, consumer chịu trách nhiệm tránh root trùng và bảo đảm count đúng. Có thể dùng `SpecificationBuilder.build(...)` để lấy specification và pageable riêng khi cần một count specification khác. Chữ ký repository chấp nhận null ở điều kiện consumer nếu truy vấn không cần điều kiện bổ sung.

Với JDBC, field mapping có thể dùng cột kèm alias, ví dụ `i.price`. `uniqueColumn` là khóa sắp xếp duy nhất do consumer cấu hình. Consumer viết phần SELECT, FROM, JOIN và điều kiện phân quyền, rồi ghép fragment đã dựng như sau

```java
var parts = DynamicSqlBuilder.build(request, fields, "i.id");
String from = " from item i join owner o on o.id = i.owner_id where o.id = :ownerId and "
    + parts.predicate();
var params = new HashMap<>(parts.pageParameters());
params.put("ownerId", authenticatedOwnerId);
var rows = jdbc.query("select i.*" + from + " order by " + parts.orderBy()
    + " limit :commonLimit offset :commonOffset", params, rowMapper);
```

Khi đếm, dùng cùng điều kiện với `filterParameters()` cùng tham số phân quyền. Với cột enum PostgreSQL native, consumer tự xử lý cast hoặc dùng mapping phù hợp với driver. JDBC bind enum theo tên. Tránh dùng tên tham số bắt đầu bằng `commonFilter`, `commonLimit` hoặc `commonOffset` trong SQL riêng.

Filter hỗ trợ AND/OR lồng nhau và các toán tử EQ, NE, GT, GTE, LT, LTE, LIKE, IN, NOT_IN, BETWEEN, IS_NULL và IS_NOT_NULL. LIKE tìm chuỗi con phân biệt hoa thường theo cấu hình DB, coi ký tự wildcard nhập vào là ký tự thường. Filter null bỏ qua phần điều kiện động. Nhóm rỗng, danh sách IN rỗng, giá trị sai kiểu và field chưa khai báo báo lỗi. Giới hạn 8 cấp nhóm, 100 node và 100 giá trị mỗi danh sách. Phân trang dùng offset và thêm khóa duy nhất vào sort để ổn định thứ tự.

## REDIS-01 · Cache DTO theo ID

Cache mặc định tắt. Boot chỉ tạo `CacheService` khi bật cấu hình, có Redis và Jackson, có một `StringRedisTemplate` duy nhất hoặc primary và consumer chưa cung cấp bean `CacheService`. Consumer quản lý kết nối Redis. Không cần `@EnableCaching`.

```yaml
spring:
  data:
    redis:
      url: ${REDIS_URL}
common:
  cache:
    redis:
      enabled: true
      namespace: ${CACHE_NAMESPACE}
      ttl: 5m
      ttls:
        items: 30s
```

Dùng namespace riêng cho service, môi trường và phiên bản DTO. TTL mặc định 5 phút, tối thiểu 1 ms. Namespace và tên nhóm cache chỉ gồm chữ ASCII, số, dấu chấm, gạch dưới hoặc gạch ngang, tối đa 100 ký tự. Ví dụ key đầy đủ là `catalog-dev-v1:items:tenant42:123`.

```java
ItemView view = cache.getOrLoad("items", key, ItemView.class, () -> loadItem(id));
cache.evict("items", key);
```

`get` trả Optional, `put` ghi JSON kèm TTL, `evict` xóa đúng một key. `getOrLoad` chỉ gọi loader khi cache miss hoặc lỗi đọc. Loader trả null thì không lưu. Lỗi nghiệp vụ được truyền nguyên vẹn. Dùng DTO cụ thể với kiểu Java xác định, tránh entity lazy hoặc collection mất thông tin generic. Khi ứng dụng có một bean `ObjectMapper` (Boot tự tạo), cache dùng chung cấu hình Jackson đó. Nếu không, cache dùng mapper riêng có hỗ trợ Java time. Khi đổi cấu hình Jackson, đổi `namespace` để bỏ qua dữ liệu cache cũ.

Để tích hợp CRUD, đổi lớp cha của ItemService thành `CachedBaseService<Item, UUID, NewItem, EditItem, ItemView>`. Giữ ba hàm mapping và thêm các thành phần sau cho service chỉ có một tenant.

```java
ItemService(ItemRepository repository, CacheService cache) {
    super(repository, cache, "items", ItemView.class);
}

protected String cacheKey(UUID id) { return id.toString(); }
protected UUID idOf(ItemView view) { return view.id(); }
```

Chỉ dùng lớp này khi có bean CacheService. BaseService cũ vẫn hoạt động độc lập. Chỉ get theo ID được cache. Danh sách luôn đọc từ repository. Kiểm tra quyền trước khi đọc cache vì cache hit bỏ qua repository. Với nhiều tenant, đưa tenant đã xác thực vào key và đảm bảo các thao tác ghi xóa đúng key. Tránh cache DTO thay đổi theo quyền từng người nếu chưa có chính sách xóa tất cả biến thể.

Trong transaction ghi, getOrLoad đọc thẳng từ nguồn. Ghi hoặc xóa cache được hoãn đến sau commit, rollback sẽ bỏ thao tác. Ngoài transaction, thao tác thực hiện ngay. Create, update và delete của CachedBaseService xóa cache sau khi thành công. Với lỗi truy cập Redis, service ghi cảnh báo và cho phép tiếp tục xử lý. Nếu xóa thất bại hoặc một lượt đọc đồng thời ghi lại DTO cũ, dữ liệu có thể cũ đến khi hết TTL. Không có khóa chống nhiều lượt tải đồng thời.

Để chạy Redis local, cấu hình các biến PostgreSQL bên dưới để Compose đọc được toàn bộ file, sau đó chạy `docker compose --profile cache up -d redis`. Redis chỉ mở trên loopback, cổng `REDIS_PORT` mặc định 6379. Cấu hình này dành cho máy phát triển.

## BASE-02 · Auto-configuration

Spring Boot đọc `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`. Khi thiếu AspectJ, context vẫn khởi động và không tự đăng ký các aspect. Khi có AspectJ, Boot tạo bean mặc định cho những kiểu consumer chưa cung cấp. Không cần component scan package common hoặc import aspect thủ công.

## BASE-03 · API response và mã lỗi

Enum `CommonErrorCode` cung cấp mã và mô tả mặc định. Service có thể định nghĩa enum riêng triển khai `ErrorCode` và truyền vào constructor của `BusinessException` hoặc `SystemException`.

```java
throw new BusinessException(CommonErrorCode.INVALID_INPUT, "Missing name");
```

Hai loại lỗi đều kế thừa `GlobalException`. Trong ví dụ trên, `getErrorCode()` trả về `COMMON_001`, `getErrorDescription()` trả về `Invalid input` và `getMessage()` trả về `Missing name`. Nếu bỏ message, exception dùng mô tả từ enum. Khi bọc lỗi hệ thống, truyền nguyên nhân qua `new SystemException(CommonErrorCode.INTERNAL_SERVER_ERROR, cause)`. Tầng Web chỉ nên trả các trường đã chọn cho client.

Mặc định, business error của consumer trả HTTP 400. Để ánh xạ mã nghiệp vụ sang một status 4xx khác, đăng ký bean `BusinessErrorHttpStatusResolver` trong ứng dụng.

```java
@Bean
BusinessErrorHttpStatusResolver itemErrors() {
    return error -> "ITEM_001".equals(error.getErrorCode()) ? HttpStatus.CONFLICT : null;
}
```

Trả `null` để dùng status mặc định. Resource not found, thiếu version và version conflict giữ status do common định nghĩa.

## BASE-04 · Lỗi HTTP và validation

Trong ứng dụng Spring MVC có Jakarta Validation, Boot tự đăng ký `GlobalExceptionHandler`. Dùng `spring-boot-starter-web` và `spring-boot-starter-validation` để có JSON converter và validator. Đặt `@Valid` trên DTO của request body. Mã lỗi do consumer khai báo vẫn dùng được qua `BusinessException`. Dùng mô tả công khai trong enum vì trường này xuất hiện trong response.

| Trường hợp | HTTP |
| --- | --- |
| JSON sai kiểu hoặc thiếu body, filter sai, validation đầu vào | 400 |
| ResourceNotFoundException | 404 |
| OptimisticConflictException | 409 |
| Lỗi ngoài dự kiến hoặc lỗi validation kết quả trả về | 500 với thông báo chung |

Lỗi validation trả nhiều mục qua `data`. Mỗi mục gồm `field`, `code` và `message`. Trường `$` đại diện cho lỗi cấp object hoặc lỗi liên quan nhiều tham số. Response không chứa giá trị bị từ chối, nội dung lỗi gốc hoặc stack trace.

```json
{
  "data": [
    {"field": "name", "code": "NotBlank", "message": "Value is required"},
    {"field": "email", "code": "Email", "message": "Value has an invalid format"}
  ],
  "errorCode": "COMMON_001",
  "message": "Validation failed",
  "traceId": null
}
```

Handler cục bộ của controller có ưu tiên. Consumer có thể cung cấp bean kiểu `GlobalExceptionHandler` để thay mặc định, hoặc đặt `common.web.exception-handler.enabled=false` để dùng hệ thống xử lý lỗi riêng. `traceId` lấy từ MDC `traceId`, nếu không có thì từ request context.

## BASE-05 · Request context và trace ID

Đặt `common.web.request-context.enabled=true` để bật filter cho ứng dụng servlet. Nếu Micrometer Tracing đã đưa `traceId` vào MDC, filter dùng lại giá trị đó để log khớp distributed trace. Nếu chưa có, filter kiểm tra định dạng `X-Trace-Id` hoặc tạo UUID, dùng lại trace qua async và error dispatch, rồi trả trace trong response header. Actor lấy từ `CurrentUserProvider` hoặc principal đã xác thực. Filter phục hồi MDC và request context trước khi trả thread về pool, kể cả khi controller ném lỗi.

## AOP-01 · Đo thời gian thực thi

Cấu hình mặc định trong service sử dụng AOP

```yaml
common:
  aop:
    enabled: true
    execution-time:
      enabled: true
    audit:
      enabled: true
      trace-id-key: traceId
```

Đặt `common.aop.enabled=false` hoặc `spring.aop.auto=false` để tắt tự cấu hình AOP của common. Từng feature cũng có thể tắt riêng. Bean do consumer cung cấp được ưu tiên theo kiểu.

```java
@ExecutionTime
@AuditLog(action = "READ_REPORT", target = "#p0.id")
public Report read(ReportQuery query) {
    return repository.load(query.id());
}
```

Đặt `@ExecutionTime` trên method public của lớp triển khai và gọi qua bean do Spring quản lý. Ví dụ log ở mức DEBUG là `class=com.example.ReportService method=load durationNs=23450 status=SUCCESS`. Khi ứng dụng có Micrometer (ví dụ qua Actuator), aspect ghi thêm timer `common.execution.time` với tag `class`, `method` và `outcome` (`SUCCESS` hoặc `ERROR`). Khai báo bean `ExecutionTimeAspect.Recorder` để thay cách ghi. Khi method ném lỗi, aspect ghi `ERROR` và giữ nguyên exception. Recorder lỗi chỉ sinh cảnh báo, không làm đổi kết quả. Log không chứa tham số, kết quả hoặc nội dung lỗi.

Lời gọi nội bộ qua `this` bỏ qua proxy. CGLIB không thể override method private hoặc final. JDK proxy chỉ chặn lời gọi qua interface. Với `CompletableFuture`, thời gian kết thúc khi method trả về future. Trạng thái SUCCESS vẫn có thể đi kèm một future thất bại sau đó.

## AOP-02 và AOP-03 · Audit và SpEL

`@AuditLog` chụp actor, trace ID và target trước khi gọi method. Publisher mặc định ghi một dòng INFO khi lời gọi kết thúc. Ví dụ `action=READ_REPORT actor=u7 target=42 traceId=t9 outcome=RETURNED`. Actor mặc định là null. Cung cấp bean `CurrentUserProvider` lấy ID từ nguồn xác thực đáng tin cậy. Trace lấy từ MDC theo khóa `common.aop.audit.trace-id-key` (mặc định `traceId`). Khóa trống làm cấu hình audit thất bại khi khởi động. Cung cấp bean `AuditEventPublisher` để thay cách ghi sự kiện.

Chỉ đặt đường dẫn ID cố định trong annotation. Hỗ trợ `#p0`, `#a0` và `#query.owner.id` nếu biên dịch với `-parameters`. Tên tham số dựa trên method triển khai. Resolver chỉ đọc thuộc tính, tối đa 8 cấp. Giá trị null, biểu thức sai hoặc kiểu ngoài String, Integer, Long và UUID cho target null. Actor, trace và target chỉ nhận 1–128 ký tự theo mẫu `[a-zA-Z0-9_.:@-]+`.

Không truyền biểu thức từ HTTP hoặc chọn trường chứa bí mật. Bộ lọc tên nhạy cảm không thể nhận diện mọi giá trị bí mật trong chuỗi. Audit không tự ghi DTO, kết quả hoặc thông báo lỗi. Publisher chạy đồng bộ. Nếu publisher ném RuntimeException, aspect cảnh báo và giữ kết quả hoặc lỗi gốc. Sự kiện có thể mất khi publisher lỗi hoặc tiến trình dừng.

## AOP-05 · Thứ tự và transaction

Với order mặc định của Spring Transaction, chiều gọi là `ExecutionTime → AuditLog → Transaction → method`. Thời gian bao gồm cả xử lý transaction và publisher. Nếu transaction mới commit thất bại, audit thấy `THREW`. Nếu method tham gia transaction bao ngoài, audit có thể ghi `RETURNED` trước khi transaction đó rollback. Future cũng có thể thất bại sau khi trả về. Khi cần bằng chứng commit bền vững, dùng outbox trong cùng transaction.

## Transaction

Dùng `@Transactional` trên service hoặc `TransactionTemplate` khi cần điều khiển transaction bằng code. Truyền transaction manager quản lý đúng DataSource hoặc EntityManager của thao tác. Ví dụ đăng ký xử lý sau khi lưu thành công

```java
transactionTemplate.executeWithoutResult(status -> {
    repository.save(item);
    TransactionCallbacks.afterCommit(() -> invalidateCache(item.getId()));
    TransactionCallbacks.afterRollback(() -> onRollback(item.getId()));
});
```

`afterCommit` và `afterRollback` yêu cầu transaction Spring đang hoạt động và bật synchronization. Mỗi đăng ký chạy một lần khi transaction kết thúc đúng trạng thái. `afterCommitOrNow` chạy ngay ngoài transaction và trả `false` nếu đang có transaction mà không thể đăng ký synchronization. Redis dùng chung hàm này để hoãn ghi hoặc xóa cache. Callback theo transaction vật lý. Với `NESTED`, rollback về savepoint không kích hoạt callback rollback của transaction ngoài. Đăng ký ở transaction có ranh giới phù hợp.

Callback chạy đồng bộ. Lỗi ném từ afterCommit có thể đến caller sau khi dữ liệu đã commit. Nếu cần ghi DB trong callback, gọi service khác qua proxy với `REQUIRES_NEW`. Dùng `@TransactionalEventListener` cho sự kiện nội bộ theo các phase của Spring. Khi cần giao sự kiện bền vững qua tiến trình hoặc retry, dùng transactional outbox.

## Async và request context

Bật executor của common trong service có nhu cầu.

```yaml
common:
  async:
    enabled: true
    core-pool-size: 4
    max-pool-size: 8
    queue-capacity: 100
    keep-alive: 60s
    thread-name-prefix: common-async-
    rejection-policy: ABORT
    shutdown-timeout: 15s
    executors:
      billing:
        core-pool-size: 2
        max-pool-size: 4
        queue-capacity: 32
        thread-name-prefix: billing-
```

Dùng `@EnableAsync` ở cấu hình ứng dụng và chọn `@Async("commonTaskExecutor")` hoặc `@Async("billing")` trên method được gọi qua Spring proxy. Mỗi mục trong `common.async.executors` tạo một bean theo tên khóa. Công cụ bind áp dụng các giá trị mặc định cho mỗi pool. Nếu consumer đã khai báo bean cùng tên, bean đó được giữ. Bean `applicationTaskExecutor` của Boot vẫn có thể dùng độc lập.

```java
try (var scope = RequestContextHolder.open(new RequestContext(traceId, authenticatedActorId))) {
    return commonTaskExecutor.submitCompletable(() -> doWork());
}
```

Scope do caller mở và đóng trên cùng thread. Với Spring MVC, có thể bật `common.web.request-context.enabled=true` để filter tự quản lý scope. Filter dùng `X-Trace-Id` hợp lệ hoặc sinh UUID, trả trace ID qua response header và phục hồi MDC khi kết thúc request. Actor lấy từ `CurrentUserProvider` hoặc principal đã xác thực.

Task decorator chụp request metadata và MDC lúc submit, rồi khôi phục trạng thái trước đó trên thread chạy task. Gọi async qua worker cần transaction riêng nếu ghi DB. `CALLER_RUNS` có thể chạy ngay trên caller, khi đó task có thể nằm trong transaction của caller. Dùng `ABORT` nếu cần tách thread. Timeout của future giới hạn thời gian chờ kết quả và không bảo đảm dừng công việc đang chạy.

Executor cung cấp số thread active, queue size, completed tasks của pool và số lượt rejection, bao gồm lượt chuyển sang caller. Khi shutdown, pool ngừng nhận task và chờ tối đa theo `shutdown-timeout` của từng executor. Hết thời hạn, pool gửi interrupt tới worker và hủy các future còn trong hàng đợi do `submit` hoặc `submitCompletable` tạo. Với `CompletableFuture.supplyAsync` do JDK quản lý, caller nên có timeout riêng. Task bỏ qua interrupt có thể tiếp tục. Thiết lập timeout I/O cho công việc cần giới hạn thời gian.

Khi consumer dùng Actuator với Micrometer, các meter `common.async.active`, `common.async.queued`, `common.async.completed` và `common.async.rejected` có tag `executor` theo tên bean. Có thể bind `commonAsyncMeterBinder` trực tiếp nếu ứng dụng tự quản lý registry.

## Khóa job theo lịch giữa nhiều instance (ShedLock)

Dùng khi nhiều instance cùng chạy một `@Scheduled` job và chỉ một instance được chạy mỗi lượt. Thêm dependency và bật cấu hình:

```xml
<dependency>
    <groupId>net.javacrumbs.shedlock</groupId>
    <artifactId>shedlock-spring</artifactId>
    <version>6.6.0</version>
</dependency>
<dependency>
    <groupId>net.javacrumbs.shedlock</groupId>
    <artifactId>shedlock-provider-jdbc-template</artifactId>
    <version>6.6.0</version>
</dependency>
```

```yaml
common:
  scheduling:
    lock:
      enabled: true
      table-name: shedlock              # mặc định
      default-lock-at-most-for: PT10M   # mặc định, dùng khi @SchedulerLock không khai báo
      use-db-time: true                 # mặc định, dùng giờ DB thay vì đồng hồ instance
```

Khi bật và có đúng một `DataSource`, common bật `@EnableSchedulerLock` và tạo `LockProvider` kiểu `JdbcTemplateLockProvider`. Ứng dụng tự bật `@EnableScheduling` và tạo bảng bằng migration:

```sql
CREATE TABLE shedlock (
    name varchar(64) PRIMARY KEY, lock_until timestamp NOT NULL,
    locked_at timestamp NOT NULL, locked_by varchar(255) NOT NULL);
```

```java
@Scheduled(fixedDelayString = "${app.dispatch.delay:PT5S}")
@SchedulerLock(name = "notification-dispatch", lockAtMostFor = "PT5M")
public void dispatch() { ... }
```

- `lockAtMostFor` phải lớn hơn thời gian chạy tối đa của cả lượt. Nếu job chạy lâu hơn, instance khác có thể vào cùng lúc.
- Khóa chỉ chặn chạy chồng. Nó không đảm bảo exactly-once cho tác dụng bên ngoài (gửi mail, gọi API).
- `table-name` chỉ nhận định danh SQL, có thể kèm schema. Giá trị khác làm ứng dụng lỗi khi khởi động.
- Cung cấp bean `LockProvider` riêng để thay provider mặc định.

## Kiểm thử và hạ tầng local

Chạy `mvn clean verify` để kiểm tra core, AOP, auto-configuration, CRUD, ánh xạ MVC và phân trang. Test JPA dùng mock EntityManager. Test thứ tự transaction dùng transaction manager mô phỏng. `PostgresCrudTest` chạy SQL và rollback JDBC qua Testcontainers khi có Docker, tự bỏ qua khi không có Docker.

Để chuẩn bị PostgreSQL cho các bài JDBC và JPA, đặt `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` và `POSTGRES_PORT` trong môi trường hoặc file `.env` cục bộ. Chạy `docker compose up -d postgres` và `docker compose down` khi dùng xong. Cổng chỉ mở trên loopback. Consumer sở hữu schema và migration.

## Phạm vi tiếp theo

Chạy `mvn -Ppostgres-it clean verify` khi có Docker để kiểm tra Hibernate và JDBC cùng transaction, flush, refresh và rollback trên PostgreSQL. Các ca isolation, lock timeout, deadlock, `REQUIRES_NEW` và savepoint chạy với Docker ngay cả khi không bật profile. Các phần còn lại gồm masking, batch, keyset và outbox. Distributed lock và Security nằm ngoài MVP.
