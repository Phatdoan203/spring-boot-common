# Dùng Spring Boot Common qua Git submodule

Mỗi repo ứng dụng ghim một commit của common bằng Git submodule. Maven build source common và ứng dụng trong cùng reactor. Ứng dụng tiếp tục import tính năng qua dependency `com.phat:spring-boot-common` và chỉ kế thừa lớp cần dùng.

## Cấu trúc repo ứng dụng

```text
catalog-service/
├── .gitmodules
├── pom.xml                       # Maven aggregator
├── app/
│   ├── pom.xml                   # Spring Boot application
│   └── src/
└── libs/
    └── spring-boot-common/       # Git submodule, có pom.xml riêng
```

Đặt POM ứng dụng và `src` trong `app/` nếu repo hiện build trực tiếp ở thư mục gốc. Các lệnh CI và đường dẫn deploy cần trỏ tới POM và thư mục build phù hợp.

## 1. Gắn submodule và ghim phiên bản

Thực hiện tại thư mục gốc của repo ứng dụng và thay `<COMMON_REPO_URL>` bằng URL repo Git chứa common.

```sh
git submodule add <COMMON_REPO_URL> libs/spring-boot-common
git -C libs/spring-boot-common checkout <TAG_OR_COMMIT>
git add .gitmodules libs/spring-boot-common
```

Commit thay đổi trong repo ứng dụng. File `.gitmodules` lưu URL và đường dẫn. Repo ứng dụng lưu commit đã ghim của common. Các ứng dụng có thể chủ động dùng commit khác nhau.

Với checkout mới, đồng bộ submodule trước khi gọi Maven.

```sh
git submodule update --init --recursive
```

Với clone mới, có thể dùng `git clone --recurse-submodules <APP_REPO_URL>`. CI cần quyền đọc repo common nếu repo riêng tư.

## 2. Tạo Maven aggregator ở thư mục gốc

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

Trong `app/pom.xml`, giữ Spring Boot parent hoặc BOM của ứng dụng. Khai báo dependency common bằng đúng tọa độ và version trong POM của submodule. Ví dụ hiện tại dùng `0.1.0-SNAPSHOT`.

```xml
<properties>
    <java.version>21</java.version>
    <spring-boot-common.version>0.1.0-SNAPSHOT</spring-boot-common.version>
</properties>

<dependencies>
    <dependency>
        <groupId>com.phat</groupId>
        <artifactId>spring-boot-common</artifactId>
        <version>${spring-boot-common.version}</version>
    </dependency>
</dependencies>
```

Giữ `spring-boot-maven-plugin` của ứng dụng ở module `app` nếu service đóng gói Boot JAR. Common vẫn tạo JAR thư viện. Tính năng nào dùng hạ tầng thì thêm starter tương ứng vào `app/pom.xml`. Xem [bảng dependency của từng tính năng](BASE_PROJECT_GUIDE.md#base-01-và-base-02--đóng-gói-và-tự-cấu-hình).

## 3. Build ứng dụng và sử dụng các lớp base

Chạy từ thư mục chứa Maven aggregator.

```sh
mvn -pl app -am clean verify
```

`-pl app` chọn ứng dụng. `-am` kéo các module mà ứng dụng phụ thuộc vào trong cùng build. Maven biên dịch common trước ứng dụng. Quy trình này không cần chạy `mvn install` cho common trước.

Ví dụ trong service dùng JPA, để repository kế thừa `BaseJpaRepository`, service kế thừa `BaseService` và controller kế thừa `BaseController` nếu cần đủ năm route CRUD. Redis, AOP và async dùng dependency và cấu hình tương ứng. Entity, DTO, JOIN, schema và phân quyền vẫn thuộc ứng dụng. Xem [ví dụ CRUD, request/response và luồng xử lý](BASE_PROJECT_USAGE.md).

## 4. Cập nhật common trong một ứng dụng

```sh
git -C libs/spring-boot-common fetch --tags
git -C libs/spring-boot-common checkout <NEW_TAG_OR_COMMIT>
mvn -pl app -am clean verify
git add libs/spring-boot-common app/pom.xml
```

Nếu version Maven thay đổi ở commit mới, cập nhật `spring-boot-common.version` trong `app/pom.xml` trước khi build. Commit con trỏ submodule và POM cùng nhau. Khi debug CI, dùng `git submodule status` để xác nhận commit đang được build và kiểm tra version dependency có khớp với POM trong submodule.
