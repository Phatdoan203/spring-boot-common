# Review backlog

Các mục trong lần review ngày 2026-12-17 **chưa xử lý**. Các mục 3, 4, 6, 8, 9 đã xử lý (xem cuối file).

## 1. Lỗi phân quyền của Spring Security bị trả về 500 — nên sửa

**Vị trí:** `GlobalExceptionHandler.unexpected` (`@ExceptionHandler(Exception.class)`).

**Tình huống:** Consumer dùng `@PreAuthorize` hoặc method security. Khi bị từ chối, `AccessDeniedException` được ném bên trong DispatcherServlet. Handler catch-all bắt lỗi này trước khi nó đến `ExceptionTranslationFilter`, nên client nhận **500** và log ghi ERROR, thay vì 403 hoặc 401.

**Hướng sửa:** Thư viện không phụ thuộc Spring Security, nên kiểm tra theo tên package rồi ném lại để Security tự xử lý:

```java
@ExceptionHandler(Exception.class)
public ResponseEntity<Object> unexpected(Exception failure, WebRequest request) throws Exception {
    if (failure.getClass().getName().startsWith("org.springframework.security.")) throw failure;
    ...
}
```

**Test cần thêm:** Một exception giả trong package `org.springframework.security.test`, hoặc thêm `spring-security-core` ở scope test và kiểm tra `AccessDeniedException` được ném lại.

## 2. Vi phạm ràng buộc DB (trùng unique key) trả về 500 — nên sửa

**Vị trí:** `GlobalExceptionHandler`. Chưa có handler cho `DataIntegrityViolationException`.

**Tình huống:** `POST /items` với mã đã tồn tại. `BaseJpaRepository.insert` flush, DB báo lỗi unique. Client nhận 500 "Internal server error" và log ghi ERROR kèm stack trace.

**Hướng sửa:**
- Thêm `CommonErrorCode.CONFLICT("COMMON_005", "Resource conflicts with existing data")`.
- Map `org.springframework.dao.DataIntegrityViolationException` sang **409**, kiểm tra theo tên class vì `spring-tx` là dependency optional.
- Không đưa tên constraint hay câu SQL vào response. Chỉ log ở mức WARN kèm traceId.
- Cân nhắc: NOT NULL hoặc FK sai cũng ra cùng exception. Nếu cần phân biệt 400/409 thì để consumer kiểm tra trước trong service hoặc cung cấp resolver riêng.

## 5. Chuyển các class dữ liệu sang `record` — không làm

**Quyết định:** Giữ class viết tay với cả `getX()` và `x()`, vì team chưa quen dùng `record`.

**Ghi chú:** Khoảng 12 class (`ApiResponse`, `PageResponse`, `SearchRequest`, `SearchField`, `AuditEvent`, `BaseJdbcRepository.Statements`, hai class `Search`, `AuditProperties`, `RedisCacheProperties`, `CurrentUserAuditor`…) đang tự viết `equals/hashCode/toString`. Khi thêm field mới vào các class này, phải cập nhật đủ constructor, getter, `equals`, `hashCode` và `toString`. Nếu sau này đổi ý, nên làm trước khi phát hành 1.0 vì việc bỏ `getX()` sẽ làm hỏng code của consumer.

## 7. Thiết kế CRUD generic và giới hạn của `BaseJdbcRepository.findPage` — cân nhắc

**CRUD generic:** `BaseService` và `BaseController` (5 type parameter) phù hợp với CRUD admin hoặc CRUD đơn giản. Với nghiệp vụ phức tạp, nên viết service hoặc controller riêng và chỉ dùng lại repository, response, exception. README đã có cảnh báo; nên nhắc lại khi onboard thành viên mới.

**Giới hạn JDBC:** `findPage` chạy câu count với `Map.of()` và câu page chỉ với `limit` và `offset`, nên **không truyền được tham số tenant hoặc phân quyền**. Service nhiều tenant không dùng được hàm list có sẵn.

**Hướng sửa:** Thêm hook để lớp con bổ sung tham số phạm vi:

```java
/** Override to bind tenant or permission parameters used by the page and count SQL. */
protected Map<String, Object> scopeParameters() { return Map.of(); }
```

Ghép kết quả vào cả câu count lẫn câu page, và thêm test với `PostgresCrudTest`.

## Đã xử lý trong đợt này

| Mục | Thay đổi |
| --- | --- |
| 3 | `BaseJpaRepository` so sánh version kiểu số theo giá trị (`Integer` 2 khớp `Long` 2) |
| 4 | `TraceIds` là nguồn trace ID duy nhất. Filter dùng lại `traceId` của Micrometer Tracing nếu có |
| 6 | Bỏ exception handler cục bộ trong `BaseController`. Mọi lỗi đi qua `GlobalExceptionHandler` |
| 8 | `@ExecutionTime` log ở mức DEBUG và ghi timer `common.execution.time` khi có Micrometer. Redis cache dùng `ObjectMapper` của ứng dụng |
| 9 | `git init`, thêm Maven wrapper (3.9.16) và `.gitattributes`. Chuyển `.m2/` và `transfer-lab-base.patch` sang `D:\project\common-project-local\` |
