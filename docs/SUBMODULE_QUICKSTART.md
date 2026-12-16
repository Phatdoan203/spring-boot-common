# Tích hợp và sử dụng spring-boot-common qua Git submodule

Hướng dẫn thực hành đầu-cuối để một service dùng thư viện `com.phat:spring-boot-common`
bằng Git submodule + Maven reactor, kèm ví dụ CRUD chạy trên H2. Các bước ở đây đã được
kiểm chứng bằng service mẫu `catalog-service`.

- Cơ chế reactor và pom chi tiết: [GIT_SUBMODULE_INTEGRATION.md](GIT_SUBMODULE_INTEGRATION.md).
- Ví dụ CRUD, request/response và luồng chạy đầy đủ: [BASE_PROJECT_USAGE.md](BASE_PROJECT_USAGE.md).
- Tra cứu tính năng, cấu hình và dependency theo tính năng: [BASE_PROJECT_GUIDE.md](BASE_PROJECT_GUIDE.md).

## Khi nào chọn submodule

| Cách | Hợp khi |
| --- | --- |
| `mvn install` trên máy | Chỉ thử nghiệm một mình |
| **Submodule + reactor** (tài liệu này) | Muốn xem và sửa source common ngay trong service; ít service; hay sửa common cùng lúc với service |
| Publish lên Maven repository | Nhiều service, có CI, ít khi sửa common |

Điểm mạnh của submodule: mở service trong IDE là thấy luôn source common, Ctrl+Click vào
`BaseService` mở thẳng file `.java` thật, debug và sửa tại chỗ. Mỗi service ghim một commit
(nên ghim theo tag) của common, các service có thể dùng version khác nhau.

Yêu cầu: JDK 21, Git, và repo common đã nằm trên một Git server mà service truy cập được.

## A. Chuẩn bị repo common (làm một lần)

Phát hành một mốc cố định để service ghim vào. Dùng tag thay vì commit lẻ cho dễ truy vết.

```sh
cd spring-boot-common
git add -A && git commit -m "Release 0.1.0"
git tag v0.1.0
git push origin main --tags
```

Ghi lại tọa độ Maven trong `pom.xml` của common để khai báo ở service, ví dụ
`com.phat:spring-boot-common:0.1.0-SNAPSHOT`.

## B. Dựng service theo cấu trúc aggregator

Một project `jar` không chứa được module con, nên tách thành aggregator gom hai module:
submodule common và module `app` của service.

```text
catalog-service/
├── pom.xml                       # aggregator, packaging=pom
├── mvnw, mvnw.cmd, .mvn/         # wrapper của service (ở thư mục gốc)
├── libs/
│   └── spring-boot-common/       # submodule
└── app/
    ├── pom.xml                   # Spring Boot application
    └── src/
```

### 1. Gắn submodule và ghim tag

```sh
cd catalog-service
git submodule add <URL repo common> libs/spring-boot-common
git -C libs/spring-boot-common checkout v0.1.0
git add .gitmodules libs/spring-boot-common
git commit -m "Add spring-boot-common submodule at v0.1.0"
```

> Nếu submodule trỏ tới đường dẫn file cục bộ (lúc thử nghiệm), Git chặn theo mặc định vì
> lý do bảo mật. Thêm `-c protocol.file.allow=always` vào lệnh `submodule add` và `clone`.

### 2. pom aggregator ở thư mục gốc

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.example</groupId>
    <artifactId>catalog-reactor</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <packaging>pom</packaging>
    <modules>
        <module>libs/spring-boot-common</module>
        <module>app</module>
    </modules>
</project>
```

### 3. pom của app

Giữ Spring Boot parent của service, khai báo dependency common đúng tọa độ, và **tự thêm
starter cho tính năng dùng tới** (các dependency trong common là `optional`).

```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.5.7</version>
</parent>

<properties>
    <spring-boot-common.version>0.1.0-SNAPSHOT</spring-boot-common.version>
</properties>

<dependencies>
    <dependency>
        <groupId>com.phat</groupId>
        <artifactId>spring-boot-common</artifactId>
        <version>${spring-boot-common.version}</version>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-validation</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-data-jpa</artifactId>
    </dependency>
    <dependency>
        <groupId>com.h2database</groupId>
        <artifactId>h2</artifactId>
        <scope>runtime</scope>
    </dependency>
</dependencies>
```

Bảng dependency theo từng tính năng: xem [BASE_PROJECT_GUIDE.md](BASE_PROJECT_GUIDE.md).
Giữ `spring-boot-maven-plugin` ở module `app` nếu service đóng gói Boot JAR.

## C. Viết code kế thừa các lớp base

Chỉ cần entity + ba lớp kế thừa + DTO. Auto-configuration tự nạp, không cần `@ComponentScan`
package common.

```java
@Entity
public class Item {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private String name;
    @Version private Long version;
    protected Item() {}
    public Item(String name) { this.name = name; }
    // getId, getName, setName, getVersion
}

@Repository
class ItemRepository extends BaseJpaRepository<Item, Long> {
    ItemRepository(EntityManager em) { super(Item.class, em); }
}

@Service
class ItemService extends BaseService<Item, Long, CreateItem, UpdateItem, ItemView> {
    ItemService(ItemRepository repository) { super(repository); }
    protected Item createEntity(CreateItem r) { return new Item(r.getName()); }
    protected Item updateEntity(Item cur, UpdateItem r) { cur.setName(r.getName()); return cur; }
    protected ItemView toResponse(Item e) { return new ItemView(e.getId(), e.getName(), e.getVersion()); }
}

@RestController
@RequestMapping("/items")
class ItemController extends BaseController<Long, CreateItem, UpdateItem, ItemView> {
    ItemController(ItemService service) { super(service); }
}
```

`UpdateItem` triển khai `VersionedUpdate` và trả `version()` để bật optimistic locking.
DTO, entity, schema và phân quyền thuộc về service. Ví dụ đầy đủ các DTO và biến thể JDBC:
[BASE_PROJECT_USAGE.md](BASE_PROJECT_USAGE.md).

### Cấu hình H2 (demo)

`app/src/main/resources/application.yml`:

```yaml
spring:
  datasource:
    url: jdbc:h2:mem:catalog;DB_CLOSE_DELAY=-1
    username: sa
    password:
  jpa:
    hibernate:
      ddl-auto: create-drop
    open-in-view: false
```

Tính năng mặc định tắt thì bật trong cùng file, ví dụ `common.web.request-context.enabled: true`
để có trace ID qua `X-Trace-Id`.

## D. Build, chạy và test

Chạy từ thư mục gốc (aggregator). `-pl app -am` chọn app và build các module nó phụ thuộc
(common) trong cùng reactor, nên **không cần `mvn install` common trước**.

```sh
./mvnw -pl app -am test        # Windows: .\mvnw.cmd -pl app -am test
./mvnw -pl app -am spring-boot:run   # chạy app
```

Thử nhanh bằng curl khi app đang chạy:

```sh
curl -X POST localhost:8080/items -H "Content-Type: application/json" -d '{"name":"first"}'
curl localhost:8080/items
```

Ví dụ `catalog-service` có `ItemCrudTest` (@SpringBootTest + MockMvc) dựng context trên H2
và kiểm tra: tạo trả 201 kèm version 0; sửa đúng version trả 200 và tăng version; sửa version
cũ trả 409 `COMMON_004`; đọc sau xóa trả 404 `COMMON_003`; name rỗng trả 400 `COMMON_001`.
Đặt tên test kết thúc bằng `Test` để Surefire chạy ở pha `test`. Nếu dùng đuôi `IT`, phải
cấu hình Failsafe vì Spring Boot parent không tự bind.

## E. Nâng version common trong một service

```sh
git -C libs/spring-boot-common fetch --tags
git -C libs/spring-boot-common checkout v0.2.0
# nếu version Maven đổi, sửa spring-boot-common.version trong app/pom.xml
./mvnw -pl app -am test
git add libs/spring-boot-common app/pom.xml
git commit -m "Bump common to v0.2.0"
```

Commit con trỏ submodule và pom cùng nhau. Mỗi service tự chọn thời điểm nâng.

## F. Sửa common ngay trong service (quan trọng)

Sau khi `checkout` một tag, submodule ở trạng thái **detached HEAD**. Commit thẳng lúc này
dễ bị mất. Luôn tạo nhánh trước khi sửa:

```sh
cd libs/spring-boot-common
git switch -c fix/cache-ttl        # tạo nhánh từ tag đang đứng
# ... sửa code ...
git commit -am "Fix cache TTL"
git push origin fix/cache-ttl      # push vào REPO COMMON trước
```

Sau đó quay ra repo service ghi con trỏ submodule mới:

```sh
cd ../..
git add libs/spring-boot-common
git commit -m "Point common at fix/cache-ttl"
```

**Thứ tự push bắt buộc: push repo common trước, rồi mới push repo service.** Nếu push service
trước, đồng nghiệp và CI sẽ báo không tìm thấy commit của submodule. Khi fix đã vào common,
nên gắn tag mới và cho service ghim lại theo tag (phần E) thay vì để trỏ nhánh lâu dài.

## G. Clone và CI

```sh
git clone --recurse-submodules <URL repo service>
# đã lỡ clone thường:
git submodule update --init --recursive
```

Trên CI, thêm bước lấy submodule và cấp quyền đọc repo common nếu repo riêng tư. Ví dụ
GitHub Actions:

```yaml
- uses: actions/checkout@v4
  with:
    submodules: recursive
    token: ${{ secrets.COMMON_READ_TOKEN }}   # nếu common là repo riêng khác
```

Debug CI: `git submodule status` cho biết commit đang được build; đối chiếu version trong
pom của submodule với `spring-boot-common.version` của app.

## H. Mở trong IntelliJ IDEA

Mở thư mục gốc (aggregator) dưới dạng Maven project. IntelliJ nhận cả hai module. Nhảy định
nghĩa (Ctrl/Cmd+Click) vào `BaseService`, `GlobalExceptionHandler`… mở thẳng source trong
`libs/spring-boot-common`, sửa và debug tại chỗ. Nếu không thấy module common, mở
`libs/spring-boot-common/pom.xml` rồi chọn "Add as Maven Project", hoặc Reload trong tab Maven.

## Lỗi thường gặp

| Triệu chứng | Nguyên nhân / cách xử lý |
| --- | --- |
| `libs/spring-boot-common` rỗng sau khi clone | Quên submodule: `git submodule update --init --recursive` |
| CI báo thiếu commit submodule | Push repo service trước repo common. Push common trước |
| Mất code vừa sửa trong common | Sửa lúc detached HEAD. Luôn `git switch -c <nhánh>` trước |
| `transport 'file' not allowed` | Submodule trỏ đường dẫn cục bộ: thêm `-c protocol.file.allow=always` |
| Test đặt tên `*IT` không chạy | Spring Boot parent không bind Failsafe; đổi thành `*Test` hoặc cấu hình Failsafe |
| Build app chạy lại toàn bộ test của common | Bản chất của `-am`. Thêm `-DskipTests` khi chỉ cần chạy app |
| Wrapper của common bị bỏ qua | Maven chỉ đọc `.mvn` ở gốc reactor. Dùng `mvnw` ở gốc service |
