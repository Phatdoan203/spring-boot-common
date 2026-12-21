# CLAUDE.md

Thư viện Spring Boot dùng chung (`com.phat:spring-boot-common`), Java 21, Spring Boot 3.5.7. Đây là một JAR thư viện, không phải ứng dụng: không có main class, không tự mở endpoint, không tạo DataSource.

## Build và test

```sh
./mvnw verify          # Windows: .\mvnw.cmd verify
./mvnw -Ppostgres-it verify   # thêm test Hibernate/PostgreSQL, cần Docker
```

- Test Testcontainers (PostgreSQL, Redis) tự skip khi không có Docker; hiện có 7 test như vậy.
- Nếu `mvnw clean` báo không xóa được file trong `target/`, có thể IDE đang giữ file. Chạy `verify` không kèm `clean`.
- Cache Maven cũ của project nằm ở `D:\project\common-project-local\.m2\repo`. Để build offline: `-o -Dmaven.repo.local=D:\project\common-project-local\.m2\repo`.

## Cấu trúc

Mỗi package trong `src/main/java/com/phat/common/` là một tính năng:

| Package | Nội dung |
| --- | --- |
| `autoconfigure/configuration` | Auto-config, đăng ký trong `META-INF/spring/...AutoConfiguration.imports` |
| `aop` | `@ExecutionTime`, `@AuditLog`, SpEL resolver |
| `async` | `CommonTaskExecutor`, truyền MDC và request context |
| `context` | `RequestContextFilter`, `RequestContextHolder`, `TraceIds` |
| `controller` | `BaseController`, `GlobalExceptionHandler` |
| `core` | `ErrorCode`, `CommonErrorCode`, exception |
| `persistence` | `BaseRepository`, JPA/JDBC base, filter động, phân trang |
| `redis`, `service`, `transaction`, `grpc`, `response`, `properties` | Cache, CRUD service, callback transaction, gRPC client, response DTO, cấu hình |
| `autoconfigure/.../CommonSchedulingLockAutoConfiguration` | ShedLock JDBC cho `@Scheduled` nhiều instance (`common.scheduling.lock.*`) |

Tài liệu: `README.md` (cách dùng từng tính năng), `docs/BASE_PROJECT_GUIDE.md`, `docs/BASE_PROJECT_USAGE.md`, `docs/GIT_SUBMODULE_INTEGRATION.md` (cơ chế reactor), `docs/SUBMODULE_QUICKSTART.md` (hướng dẫn tích hợp và sử dụng đầu-cuối, kiểm chứng bằng `catalog-service`), `docs/REVIEW_BACKLOG.md` (việc còn tồn đọng). Đặc tả: `SPRING_BOOT_COMMON_V2.md`.

## Quy ước bắt buộc

- **Không dùng Java `record`.** Class dữ liệu viết tay với constructor, `getX()` và `x()`, cùng `equals/hashCode/toString`. Khi thêm field, cập nhật đủ các phần này.
- **Dependency tích hợp phải là `optional`** trong `pom.xml`. Consumer tự thêm starter. Trong auto-config, kiểm tra class bằng `@ConditionalOnClass(name = "...")` dạng chuỗi. Kiểu của thư viện optional chỉ được xuất hiện trong nested `@Configuration` có điều kiện riêng (xem `CommonAopAutoConfiguration.ExecutionTimeMetricsConfiguration`).
- **Mọi bean mặc định có `@ConditionalOnMissingBean`** để consumer ghi đè được. Tính năng mới mặc định tắt (`common.<feature>.enabled`), trừ khi không gây tác dụng phụ.
- **Trace ID:** đọc qua `TraceIds.current()`, khóa MDC là `TraceIds.MDC_KEY`. Không hardcode `"traceId"`.
- **Lỗi HTTP:** chỉ map trong `GlobalExceptionHandler`. Không thêm `@ExceptionHandler` vào `BaseController`. Response không chứa giá trị bị từ chối, message gốc của exception hay stack trace.
- **Bảo mật đầu vào:** tên cột hoặc thuộc tính chỉ lấy từ whitelist `SearchField`. Chỉ bind giá trị, không nối chuỗi SQL từ input. SpEL chỉ dùng `SimpleEvaluationContext`.
- Cache và callback chạy sau commit (`TransactionCallbacks.afterCommitOrNow`). Lỗi Redis hoặc recorder chỉ log cảnh báo, không làm hỏng nghiệp vụ.
- Mỗi thay đổi hành vi cần test đi kèm, và cập nhật `README.md` cùng `docs/BASE_PROJECT_GUIDE.md` nếu tài liệu đó mô tả hành vi này.
- Viết tài liệu bằng tiếng Việt. Tên code và comment trong code bằng tiếng Anh.
