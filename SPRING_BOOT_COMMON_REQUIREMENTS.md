# Spring Boot Common — Requirements & Engineering Lab

> **Bản V1 lưu để đối chiếu.** [Technical Requirements V2](SPRING_BOOT_COMMON_V2.md) thay thế toàn bộ yêu cầu bên dưới, bao gồm kiến trúc, mã ticket, thứ tự triển khai và tiêu chí review. Dùng V2 khi giao hoặc nghiệm thu ticket mới.

## 1. Mục tiêu
Xây dựng repo thư viện độc lập, đóng gói JAR và publish qua Maven để các Spring Boot service tái sử dụng. Trọng tâm luyện tập: AOP, Thread Pool & Context Propagation, JPA Dynamic Query & Pagination, Transaction & Outbox. Đây là đề bài tự triển khai, không phải source code lời giải.

## 2. Phạm vi và công nghệ
- Java 21, Spring Boot 3.5.x (chọn patch tương thích), Maven multi-module.
- PostgreSQL, Spring Data JPA, Kafka, Flyway, SLF4J/MDC, Micrometer.
- JUnit 5, Mockito, Testcontainers, Docker Compose cho môi trường lab.
- Không chứa nghiệp vụ loan/payment/user trong common. Không hardcode credentials, topic, URL hay cấu hình môi trường.
- Consumer có thể chọn module cần dùng; không bắt buộc cài Kafka/JPA khi chỉ dùng Web/AOP.

## 3. Cấu trúc repo mục tiêu

```text
spring-boot-common/
├── pom.xml
├── README.md
├── .gitignore
├── common-core/
│   ├── error/                 # ErrorCode, CommonErrorCode
│   └── exception/             # BusinessException, SystemException
├── common-web/
│   ├── response/              # ApiResponse, ErrorResponse, PageResponse
│   ├── handler/               # GlobalExceptionHandler
│   ├── filter/                # RequestContextFilter
│   └── validation/
├── common-context/
│   ├── model/                 # RequestContext
│   ├── holder/                # RequestContextHolder
│   ├── propagation/           # ContextSnapshot, ContextPropagator
│   └── provider/              # CurrentUserProvider
├── common-aop/
│   ├── annotation/            # ExecutionTime, AuditLog
│   ├── aspect/
│   ├── expression/            # SpelExpressionResolver
│   └── audit/                 # AuditEvent, AuditEventPublisher
├── common-async/
│   ├── executor/              # ExecutorFactory, ExecutorRegistry
│   ├── properties/            # ThreadPoolProperties
│   ├── decorator/             # ContextTaskDecorator
│   ├── handler/
│   └── metrics/
├── common-data-jpa/
│   ├── entity/                # AuditableEntity
│   ├── auditing/
│   ├── specification/         # SpecificationBuilder, PredicateFactory
│   ├── filter/                # SearchCriteria, SearchOperator, FilterGroup
│   ├── pagination/            # PageQuery, CursorPage, CursorEncoder
│   ├── sorting/
│   └── converter/
├── common-transaction/
│   ├── executor/
│   ├── callback/
│   └── synchronization/
├── common-outbox/
│   ├── entity/
│   ├── repository/
│   ├── service/
│   ├── worker/                # PollingWorker, RecoveryWorker
│   ├── publisher/
│   ├── retry/
│   ├── properties/
│   └── cleanup/
├── common-kafka/
│   ├── event/
│   ├── producer/
│   ├── consumer/
│   ├── idempotency/
│   └── error/
├── common-autoconfigure/
│   ├── configuration/
│   └── src/main/resources/META-INF/spring/
│       └── org.springframework.boot.autoconfigure.AutoConfiguration.imports
├── common-spring-boot-starter/
└── common-test/
    ├── container/
    ├── concurrency/
    └── support/
```
Các package Java trên nằm trong `src/main/java/com/phat/common/<module>/`; mỗi module có pom.xml và test tương ứng. Tên class là gợi ý, không bắt buộc tạo wrapper nếu không có giá trị.

### Dependency rules
- core không phụ thuộc Web/JPA/Kafka/Security.
- context độc lập với async; web, aop, async và auditing có thể sử dụng context.
- outbox sử dụng persistence và transaction; giao tiếp publisher qua interface, Kafka là adapter.
- autoconfigure lắp ráp bean có điều kiện; không tạo circular dependency.
- starter mặc định nhẹ; các starter chuyên biệt JPA/Kafka/Outbox có thể bổ sung khi cần. Tắt property không loại bỏ transitive dependency khỏi classpath.
- common-test chỉ dùng test scope.

## 4. Backlog và acceptance criteria

### Phase 1 — Foundation
| ID | Đề bài | Acceptance criteria |
|---|---|---|
| F-01 | Maven multi-module | `mvn clean install` thành công; JAR thường, không phải executable Boot JAR; consumer ngoài repo import được; dependency tree sạch. |
| F-02 | Generic API response | Hỗ trợ data, error code, message, trace ID; HTTP status đúng; không ép bọc file download hoặc 204. |
| F-03 | Exception hierarchy | Consumer tự định nghĩa ErrorCode; phân biệt lỗi nghiệp vụ và hệ thống; không lộ stack trace. |
| F-04 | Validation | Trả nhiều lỗi field; xử lý JSON sai kiểu và input thiếu; có test. |
| F-05 | Auto-configuration tối thiểu | Import dependency là dùng được; không cần scan package common; cho phép override bean và disable feature. |

### Phase 2 — Custom Annotation & AOP / Context
| ID | Đề bài | Acceptance criteria |
|---|---|---|
| AOP-01 | @ExecutionTime | Log class/method/duration/status kể cả exception; giữ nguyên return và exception; thread-safe. |
| AOP-02 | @AuditLog | Ghi action, actor, target, trace ID, outcome; không log bí mật; publisher có thể thay thế. |
| AOP-03 | SpEL resolver | Đọc tham số và nested property; xử lý null, expression lỗi; không nhận expression tùy ý từ HTTP client. |
| AOP-04 | Aspect ordering | Test thứ tự audit/transaction; phân biệt method success với commit success. |
| CTX-01 | RequestContext | Chứa userId, traceId; userId lấy từ nguồn xác thực đáng tin cậy; không tin header tùy ý. |
| CTX-02 | ThreadLocal lifecycle | Set/get/clear; cleanup trong finally; request sau không thấy context request trước. |
| CTX-03 | MDC và snapshot | Capture/restore context; hỗ trợ context rỗng; không giữ tham chiếu mutable dùng chung. |

Bài kiểm chứng: self-invocation, private/final method, JDK proxy/CGLIB, exception, concurrent invocation, method trả CompletableFuture. Giải thích vì sao đo thời gian trả future không đồng nghĩa thời gian hoàn thành future.

### Phase 3 — Thread Pool & Context Propagation
| ID | Đề bài | Acceptance criteria |
|---|---|---|
| AS-01 | Thread pool qua YAML | Validate core/max/queue/keepAlive; thread name rõ; cấu hình sai fail fast. |
| AS-02 | Multiple executors | Tách pool external I/O và background job; chọn executor rõ ràng; lifecycle do Spring quản lý. |
| AS-03 | Rejection policy | Tái hiện pool và queue đầy; không mất task âm thầm; đo số rejected tasks. |
| AS-04 | TaskDecorator | Capture khi submit, restore khi chạy, khôi phục context cũ trong finally kể cả lỗi hoặc CallerRunsPolicy. |
| AS-05 | CompletableFuture | Chạy ba tác vụ song song với executor chỉ định; timeout và exception có chính sách rõ. |
| AS-06 | Async exception | Phân biệt @Async void và Future; không nuốt lỗi. |
| AS-07 | Metrics & shutdown | Quan sát active/queued/completed/rejected; shutdown có thời hạn; test task đang chạy. |

Failure scenarios: một worker tái sử dụng cho hai user; task throw; nested task; caller không có context; queue saturation; shutdown khi có task. Không truyền JDBC connection, EntityManager hay transaction ThreadLocal sang worker. Không giả định timeout Future tự hủy I/O.

### Phase 4 — JPA Dynamic Query & Pagination
| ID | Đề bài | Acceptance criteria |
|---|---|---|
| JPA-01 | AuditableEntity | createdAt/updatedAt/createdBy/updatedBy; test insert/update; không ép mọi entity cùng kiểu ID. |
| JPA-02 | Dynamic Specification | Generic theo entity; hỗ trợ EQ, NE, GT, GTE, LT, LTE, LIKE, IN, BETWEEN, IS_NULL. |
| JPA-03 | Filter conversion | Chuyển enum, UUID, số, ngày giờ; input sai trả 400; quy định null và IN rỗng. |
| JPA-04 | AND/OR groups | Hỗ trợ nhóm lồng nhau; giới hạn độ sâu và số điều kiện. |
| JPA-05 | Dynamic join | Filter quan hệ; kiểm soát join trùng, duplicate root và count; whitelist field/operator. |
| JPA-06 | Offset pagination | Page/size hợp lệ; giới hạn size; sort ổn định với unique tie-breaker. |
| JPA-07 | Keyset pagination | Cursor theo createdAt + id; nextCursor/hasNext; validate cursor và filter/sort tương ứng. |
| JPA-08 | Query optimization | Phát hiện N+1, so sánh Page/Slice, count query và projection; không fetch join collection rồi phân trang tùy tiện. |
| JPA-09 | Benchmark | Seed 1 triệu bản ghi; EXPLAIN ANALYZE cho offset nông/sâu và keyset; so sánh index, thời gian và số row đọc. |

Input mẫu:
```json
{"filters":[{"field":"status","operator":"EQ","value":"APPROVED"},{"field":"amount","operator":"GTE","value":100000000}],"sort":[{"field":"createdAt","direction":"DESC"},{"field":"id","direction":"DESC"}],"page":0,"size":20}
```
Consumer phải khai báo field được phép filter/sort. Không expose mọi thuộc tính entity. Keyset không đảm bảo snapshot bất biến khi dữ liệu thay đổi; mô tả giới hạn này trong README.

### Phase 5 — Transaction
| ID | Đề bài | Acceptance criteria |
|---|---|---|
| TX-01 | Programmatic transaction | Dùng TransactionTemplate; chứng minh commit/rollback; wrapper chỉ khi có giá trị. |
| TX-02 | Transaction callback | afterCommit/afterRollback đúng thời điểm; định nghĩa hành vi khi không có transaction. |
| TX-03 | Transactional event | Test AFTER_COMMIT và AFTER_ROLLBACK; phân biệt event in-memory với durable event. |
| TX-04 | Propagation lab | Test REQUIRED, REQUIRES_NEW, rollback-only và UnexpectedRollbackException; NESTED nếu transaction manager hỗ trợ. |
| TX-05 | Isolation & locking lab | Tái hiện concurrent update; so sánh optimistic/pessimistic lock trên PostgreSQL. |
| TX-06 | Transaction & Async | Chứng minh worker không kế thừa transaction; test rollback và self-invocation. |

Lưu ý: afterCommit không bảo đảm event được gửi nếu process chết; ghi DB mới trong callback cần transaction độc lập phù hợp. Không tự viết lại Spring transaction manager.

### Phase 6 — Transactional Outbox & Kafka
| ID | Đề bài | Acceptance criteria |
|---|---|---|
| OUT-01 | Event envelope & schema | eventId, aggregateId/type, eventType, payload, schemaVersion, createdAt, traceId; migration có version. |
| OUT-02 | Atomic write | Business data và outbox cùng DB/transaction; rollback cả hai; không publish trước commit. |
| OUT-03 | Polling worker | Batch có giới hạn; chỉ lấy event đến hạn; chỉ đánh dấu SENT sau broker acknowledgement. |
| OUT-04 | Concurrent workers | Hai instance không claim đồng thời cùng event; thiết kế lease/claim hoặc locking phù hợp; không giữ DB lock lâu khi gọi broker. |
| OUT-05 | Retry/backoff | Lưu attempt, nextAttemptAt, lastError đã sanitize; giới hạn retry và trạng thái FAILED; có cách replay. |
| OUT-06 | Recovery | Worker chết khi PROCESSING; event được thu hồi sau lease; stale worker không ghi đè claim mới. |
| OUT-07 | Kafka adapter | Topic/key cấu hình; eventId ổn định khi retry; lỗi publish được báo về worker. |
| OUT-08 | Idempotent consumer | Unique eventId theo consumer; với DB side effect, dedup và business write cùng transaction; offset chỉ commit sau xử lý thành công. |
| OUT-09 | Cleanup & metrics | Retention cấu hình; không xóa pending/processing; theo dõi backlog, tuổi event, retry và failure. |

State model đề xuất: PENDING → PROCESSING → SENT; lỗi có thể về PENDING với nextAttemptAt hoặc FAILED. Consumer chịu được duplicate. Outbox cung cấp at-least-once khi hạ tầng phục hồi và chính sách retry/replay phù hợp, không bảo đảm exactly-once end-to-end. Side effect bên ngoài như email cần cơ chế idempotency riêng của provider hoặc chấp nhận giới hạn. Nếu cần thứ tự theo aggregate, phải thiết kế và test riêng, không mặc định polling bảo toàn thứ tự.

Failure scenarios bắt buộc: DB rollback; Kafka unavailable; crash sau publish trước update SENT; hai worker tranh claim; lease hết hạn; poison event; duplicate delivery; backlog lớn. Không cần chờ 24 giờ thật, dùng clock kiểm soát hoặc mô phỏng thời gian.

### Phase 7 — Library engineering
| ID | Đề bài | Acceptance criteria |
|---|---|---|
| LIB-01 | Conditional auto-configuration | Test classpath thiếu dependency, property disable, consumer override bằng ApplicationContextRunner. |
| LIB-02 | Integration tests | PostgreSQL/Kafka thật qua Testcontainers; test rollback, concurrency, query và failure. |
| LIB-03 | Publish | Maven local; version rõ; README hướng dẫn import; không đóng gói secrets. |
| LIB-04 | Compatibility | Công bố Java/Boot/DB hỗ trợ; kiểm tra breaking API/config/schema; changelog. |
| LIB-05 | CI | Build, test, package trên pull request; release có tag và version. |

## 5. Consumer repo độc lập: loan-service-lab
```text
loan-service-lab/
├── pom.xml
├── docker-compose.yml
└── src/
    ├── main/java/com/phat/loan/
    │   ├── controller/
    │   ├── service/
    │   ├── repository/
    │   ├── entity/
    │   ├── dto/
    │   ├── event/
    │   └── error/
    ├── main/resources/application.yml
    ├── main/resources/db/migration/
    └── test/
```
| Use case | Kiểm chứng common |
|---|---|
| GET /loans | Dynamic filter, offset/keyset, sorting |
| GET /loans/{id}/assessment | Gọi CIC/TOI/customer giả lập song song, context propagation |
| POST /loans/{id}/approve | Audit, transaction, concurrent update, outbox |
| Kafka consumer | Duplicate event, retry, idempotency |

Dùng dữ liệu giả lập, không sử dụng dữ liệu khách hàng thật. Consumer sở hữu business schema và migration; common cung cấp migration outbox có hướng dẫn tích hợp, không tự ý sửa schema production.

## 6. API mục tiêu (không phải lời giải)
```java
@ExecutionTime
@AuditLog(action = "APPROVE_LOAN")
@Transactional
public void approveLoan(Long loanId) {
    // Consumer tự triển khai nghiệp vụ và ghi outbox.
}
```
```yaml
common:
  async:
    enabled: true
    executors:
      external-io:
        core-pool-size: 4
        max-pool-size: 8
        queue-capacity: 32
  outbox:
    enabled: false
```
Các tên API/property là hợp đồng đề xuất; được phép thay đổi có giải thích. Giá trị pool chỉ để lab, không phải sizing production.

## 7. Definition of Done chung
- [ ] Có requirement và test case trước khi code.
- [ ] Unit test cho logic và integration test cho behavior liên quan Spring/DB/Kafka.
- [ ] Có ít nhất một failure scenario tái hiện được cho mỗi tính năng trọng tâm.
- [ ] Không có circular dependency, secret, business logic trong common.
- [ ] Consumer ngoài repo tích hợp được; feature có thể tắt/override khi phù hợp.
- [ ] README ghi API, cấu hình, ví dụ sử dụng, giới hạn và trade-off.
- [ ] `mvn clean verify` và `mvn clean install` thành công trong môi trường đã công bố.

## 8. Quy trình giao task và review
Mỗi ticket: requirement → tự thiết kế → code → test → gửi review → sửa lỗi → hoàn thành. Không cần AI viết solution trước. Khi review, cung cấp diff/source, test output và giải thích quyết định.

| Tiêu chí | Điểm |
|---|---:|
| Correctness | 25 |
| Architecture & dependency | 25 |
| Code quality | 15 |
| Extensibility | 15 |
| Testing | 10 |
| Giải thích trade-off | 10 |

## 9. Câu hỏi tự kiểm tra
- AOP: proxy hoạt động thế nào, self-invocation, aspect ordering, audit sau commit?
- Async: core/max/queue tương tác thế nào, context leak, CallerRunsPolicy, Future exception?
- JPA: SQL sinh ra thế nào, count query, N+1, index, keyset tie-breaker?
- Transaction: rollback rules, propagation, isolation, transaction bound to thread?
- Outbox: crash window, concurrent claim, retry, duplicate, ordering, external side effect?
- Library: auto-configuration, conditional bean, transitive dependency, compatibility?

## 10. Thứ tự bắt đầu
Khởi tạo core, web, context, aop, autoconfigure và starter trước. Sau F-01 đến F-05, ưu tiên AOP-01 rồi Context/Async, JPA, Transaction/Outbox. Không tạo toàn bộ class rỗng ngay từ đầu. Security, Redis, distributed lock, HTTP client và resilience để giai đoạn sau.
