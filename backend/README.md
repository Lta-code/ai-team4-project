# AI Chatbot Backend — BE-06 Foundation

## 1. Backend Overview

Module `backend/` là Spring Boot modular monolith hỗ trợ tích hợp và trình diễn AI Chatbot. Backend sẽ điều phối nghiệp vụ; PostgreSQL là nguồn dữ liệu bền vững, ML Service chỉ phân loại intent. BE-06 hiện chỉ có application entry point và technical health endpoint.

## 2. Current Milestone

BE-06 thuộc G2. Đã triển khai Maven build/wrapper, cấu hình local/test độc lập DB, custom GET `/health`, context/profile/HTTP tests và executable JAR. Chưa có database connection, migration, entity/repository, business API, authentication, ML client hoặc WebSocket. Không dùng health để kết luận MVP đã hoạt động.

## 3. Technology Baseline

Backend Owner phê duyệt baseline BE-06 trong hội thoại ngày 25/11/2026. Các lựa chọn sau **CONFIRMED cho BE-06**, không phê duyệt các Pending nghiệp vụ của G1.

| Component | Version / convention | Evidence |
| --- | --- | --- |
| Java target | 21, Maven compiler release21 | Effective POM và production/test class major65 đã kiểm. |
| Development/build/runtime thử nghiệm | Eclipse Temurin JDK25, build25+36-LTS | java/javac/wrapper version; automated tests và JAR smoke dùng JDK25. |
| Spring Boot | 3.5.16 | Approved parent; dependency resolution/build thực tế. |
| Maven | 3.9.12 | Wrapper distribution riêng đã chạy, không gọi Maven toàn máy khi dùng wrapper. |
| Maven Wrapper | 3.3.4, only-script | Sinh bởi Apache Maven Wrapper Plugin; không cần commit wrapper JAR. |
| Identity | io.github.ltacode:chatbot-backend:0.1.0 | Approved coordinates, executable JAR. |
| Root package | io.github.ltacode.aichatbot | Entry point scan các package con của module. |
| Spring Framework | 6.2.19 | Spring Boot dependency management, không pin riêng. |
| Spring Data JPA / Hibernate ORM | 3.5.13 / 6.6.53.Final | Resolved dependency tree. |
| PostgreSQL JDBC | 42.7.11 | Runtime dependency do Boot quản lý. |
| Flyway Core / PostgreSQL module | 11.7.2 / 11.7.2 | Cùng version từ Boot BOM. |
| JUnit Jupiter | 5.12.2 | Test scope qua spring-boot-starter-test. |

**Java 21 runtime verification: NOT RUN.** `--release21` giới hạn language/API và bytecode target; build/runtime trên JDK25 không thay kiểm chứng chạy trực tiếp JDK21. Không cài JDK mới hoặc đổi system-wide JAVA_HOME trong task.

Spring Boot3.5.16 là bản OSS cuối dòng3.5.x theo [release announcement chính thức](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/). Owner chấp nhận cho đồ án/demo ngắn hạn; cần đánh giá nâng cấp khi phát triển dài hạn, không tự nâng4.x ở BE-06. [System requirements](https://docs.spring.io/spring-boot/3.5/system-requirements.html) xác nhận hỗ trợ Java25/Maven3.6.3+; dependency tree không chứng minh toàn bộ dependencies không có vulnerability.

| Dependency | Purpose | Scope | Version source | Required now / future usage |
| --- | --- | --- | --- | --- |
| spring-boot-starter-web | Embedded HTTP, MVC/JSON, health | compile | Boot parent | BE-06; REST tasks sau. |
| spring-boot-starter-validation | Bean Validation foundation theo roadmap | compile | Boot parent | Required baseline; DTO validation sau. |
| spring-boot-starter-data-jpa | ORM/persistence dependency foundation | compile | Boot parent | Required baseline; BE-07/09, không mapping ở BE-06. |
| postgresql | PostgreSQL JDBC driver | runtime | Boot parent | Required baseline; BE-07. |
| flyway-core | Migration engine dependency | compile | Boot parent | Required baseline; BE-08, hiện không chạy. |
| flyway-database-postgresql | PostgreSQL support cho Flyway11 | runtime | Boot parent | Required cho planned PostgreSQL/Flyway; BE-08. |
| spring-boot-starter-test | JUnit/Spring Test/HTTP assertions | test | Boot parent | BE-06 và test các task sau. |

Không thêm Actuator, Security, STOMP starter, H2, Testcontainers hoặc thư viện nghiệp vụ. Tomcat WebSocket implementation có trong transitive starter Tomcat không đồng nghĩa đã có endpoint WebSocket/STOMP.

## 4. Project Structure

```text
backend/
├── .env.example
├── .gitignore
├── .mvn/wrapper/maven-wrapper.properties
├── mvnw
├── mvnw.cmd
├── pom.xml
├── README.md
├── src/main/java/io/github/ltacode/aichatbot/
│   ├── AiChatbotApplication.java
│   └── health/HealthController.java
├── src/main/resources/
│   ├── application.yml
│   ├── application-local.yml
│   └── application-test.yml
└── src/test/java/io/github/ltacode/aichatbot/
    ├── ApplicationContextTest.java
    ├── LocalFoundationContextTest.java
    └── health/HealthEndpointTest.java
```

Package theo feature, chỉ tạo package có class thật; hiện chỉ root và health. Không service layer cho constant health, không empty packages hoặc generic base classes. `target/` là generated output bị ignore, không nằm trong source tree bàn giao.

## 5. Prerequisites

JDK có compiler, approved development JDK25; target21. Maven Wrapper dùng PowerShell trên Windows và shell trên Unix; cần truy cập HTTPS Maven Central ở lần tải distribution/dependencies đầu hoặc cache hợp lệ. Không cần cài Maven thủ công để sử dụng wrapper. Không cần PostgreSQL, FastAPI hoặc Frontend cho foundation mode. Linux/macOS execution chưa được kiểm chứng trong task này.

## 6. Configuration

`application.yml` chứa application name, `SERVER_PORT` override và safe error response settings. Không tự kích hoạt local/test mặc định, không global database auto-configuration exclusion hoặc exclusion trên application annotation.

| Profile / variable | Behavior |
| --- | --- |
| local | Loopback127.0.0.1; excludes DB/ORM/Flyway chỉ trong foundation profile; port từ SERVER_PORT/default8080. |
| test | Config độc lập local; cùng DB safety, loopback, random HTTP port0; tests activate bằng ActiveProfiles. |
| SPRING_PROFILES_ACTIVE | Biến Spring đọc để chọn profile; dùng local khi chạy foundation. |
| SERVER_PORT | Port override, ví dụ18086 đã smoke-test thực tế. CLI server.port có precedence cao hơn. |

`.env.example` chỉ là template tên/giá trị không nhạy cảm; **Spring Boot không tự đọc `.env`**. Export vào process environment như lệnh mục8; không cần dotenv library. `.env`, `.env.*` thực tế, target, IDE files và logs bị ignore; `.env.example` được phép track. Không đưa secret vào CLI/log/README. DB_URL/DB_USERNAME/DB_PASSWORD mới là planned convention BE-07, chưa được wiring trong BE-06.

## 7. Build Instructions

Từ repository root mở PowerShell, chuyển vào module:

```powershell
Set-Location backend
.\mvnw.cmd -version
.\mvnw.cmd -B -ntp clean verify
```

`clean verify` thực hiện compile, automated tests, package và Boot repackage; không skip tests. Artifact chạy được: `target/chatbot-backend-0.1.0.jar`; `.jar.original` là JAR trước repackage, không dùng cho smoke test và không commit artifacts.

Kiểm dependency/effective build configuration sau build:

```powershell
.\mvnw.cmd -B -ntp dependency:tree help:effective-pom '-DoutputFile=target/dependency-tree.txt' '-Doutput=target/effective-pom.xml'
```

Các lệnh Windows trên đã được chạy, exit0. Effective POM có `java.version=21`, `maven.compiler.release=21`; compiler log ghi release21. POSIX equivalent `./mvnw clean verify` là hướng dẫn từ wrapper, **NOT RUN trên Linux/macOS** tại BE-06.

## 8. Run Instructions

Từ `backend/`, kiểm port trước; nếu đã được sử dụng hãy chọn port khác, không dừng process người khác:

```powershell
if (Get-NetTCPConnection -LocalPort 18086 -State Listen -ErrorAction SilentlyContinue) {
    throw 'Port 18086 is occupied; choose another port.'
}
$env:SPRING_PROFILES_ACTIVE = 'local'
$env:SERVER_PORT = '18086'
java -jar target/chatbot-backend-0.1.0.jar
```

Lệnh trên đã chạy với JDK25, profile local, port18086, chỉ listen127.0.0.1. Giữ terminal chạy, mở terminal khác để gọi health. Ctrl+C tại terminal đã mở application để shutdown; smoke thực tế ghi nhận Graceful shutdown complete và port được giải phóng. Các biến trên chỉ đổi environment của terminal/process, không system-wide JAVA_HOME.

Base configuration chưa là production profile; không bỏ profile rồi xem việc DB chưa được cấu hình là đã hoàn tất BE-07.

## 9. Health Endpoint

`GET /health` → HTTP200, application/json, body đúng một field:

```json
{"status":"UP"}
```

Kiểm tra từ terminal khác:

```powershell
curl.exe -i --max-time 10 http://127.0.0.1:18086/health
```

Đã nhận HTTP200/body trên trong smoke test JAR. Health chỉ xác nhận Backend process phục vụ HTTP; không query DB/call ML và không chứng minh PostgreSQL, migration, model, WS hoặc full-system readiness. POST `/health` trả405/Allow GET; business route chưa triển khai trả404. Framework `/error` là technical error handling, không business API mới.

## 10. Testing

Chạy `clean verify` như mục7. **8 tests thực sự được discovery/execution:8 passed,0 failures,0 errors,0 skipped.**

| Test class | Count | Evidence / assertion |
| --- | --- | --- |
| ApplicationContextTest |3 | Entry point/health component load; isolated test profile; không DataSource/EntityManagerFactory/Flyway beans. |
| LocalFoundationContextTest |1 | local profile riêng, loopback/DDLnone/SQLinitnever, không persistence/migration beans. |
| health.HealthEndpointTest |4 | Embedded HTTP random port:GET200 exact JSON, POST405, missing business route404, error không expose exception/trace/message. |

Reports: `target/surefire-reports/TEST-*.xml` và `.txt`. Không mock application hoặc dùng H2; HTTP tests khởi động server thật. Log có Mockito dynamic-agent warning trên JDK25, không test failure; cần review agent setup nếu JDK/toolchain thay đổi, không bật cờ che warning hoặc thêm dependency để làm test xanh. Đây không là benchmark/security certification.

## 11. Database Integration Status

| Area | Status |
| --- | --- |
| JPA/PostgreSQL JDBC/Flyway dependencies | DEPENDENCY PREPARED, đã resolve; chưa chứng minh kết nối PostgreSQL. |
| DataSource/JPA/Flyway runtime | NOT IMPLEMENTED; không beans tương ứng trong local/test contexts đã kiểm. |
| Migration/schema/seed/entities/repositories | NOT IMPLEMENTED, không SQL hoặc business mappings được thêm. |
| Local/test foundation safety config | CONFIGURATION IMPLEMENTED và local/test startup/HTTP RUNTIME VERIFIED ở foundation mode. |

Không có trạng thái “Database Ready”. Không sử dụng username/password giả hoặc PostgreSQL đang chạy trên máy để vượt startup check.

## 12. Temporary Foundation Configuration

`application-local.yml` và `application-test.yml` chỉ loại3 auto-configurations của Boot3.5: DataSourceAutoConfiguration, HibernateJpaAutoConfiguration, FlywayAutoConfiguration. `ddl-auto:none` và `sql.init.mode:never` là guard trong hai profile này. Không đặt exclusions trong entry point/base config, không auto-fallback database khác và không tắt toàn bộ auto-configuration.

BE-07 phải review/thay các DataSource/JPA exclusions trong profile integration thích hợp và wiring PostgreSQL bằng environment; không giữ foundation exclusions rồi tuyên bố DB đã kết nối. BE-08 phải bật/review Flyway configuration và dùng migration chuẩn từ ZIP, không xóa tắt checks một cách mù quáng. BE-09 mapping/`ddl-auto:validate` sau migration. Khi có test DB thật, tách/review test strategy thay vì chạy database tests trong profile cố tình loại DB. BE-06 không thực hiện những bước đó.

## 13. Known Limitations

Java21 runtime và Linux/macOS builds chưa chạy; dependency vulnerability scan chưa chạy. Boot3.5.x OSS lifecycle đã hết theo approval/release note; review upgrade khi phát triển dài hạn. Authentication/authorization/Guest/Staff/business REST/ML/STOMP chưa được triển khai, Pending G1 giữ nguyên. Không expose foundation public như ứng dụng đã có security/business readiness.

Runtime attempt đầu trong sandbox khởi động được nhưng tool khác không kết nối được random port, không tính smoke PASS. Lượt kiểm tra ngoài sandbox trên loopback18086 sau đó thực sự trả200; process đã shutdown. Không đổi application source để né lỗi môi trường.

## 14. Next Task Readiness

Foundation đủ đầu vào để review BE-07: baseline/toolchain, wrapper, dependencies, profile safety, executable JAR, tests và hướng dẫn chạy. BE-07 cần PostgreSQL version/installation/access policy và credentials an toàn, điều chỉnh temporary exclusions rồi kiểm tra DB thật. SQL source/schema additions và các Pending nghiệp vụ cần owner tương ứng duyệt trước task phụ thuộc. Không bắt đầu BE-07 trong BE-06.

Chi tiết approval, pre-flight,60 validation scenarios,58 acceptance criteria và self-review nằm trong [BE-06 foundation decisions/evidence](../docs/backend/BE-06-foundation-decisions.md), tách khỏi hướng dẫn vận hành. Owner approval baseline không đồng nghĩa đã nghiệm thu implementation hoặc phê duyệt toàn G1.
