# BE-06 — Foundation decisions and validation evidence

**IMPLEMENTATION_READY_FOR_REVIEW** sau delivery gates Git bên dưới; không phải ACCEPTED. Task P0, EPIC02, G2; owner Nguyễn Huy Dũng. Record tách approval/60 validation scenarios/58 acceptance criteria khỏi [Backend README](../../backend/README.md) để README phục vụ chạy ứng dụng. Không sửa G1 hoặc triển khai BE-07.

## 1. Initial baseline, approval and sources

Repo `D:/Uet/Third_Year/AI/Project/ai-team4-project`, remote `https://github.com/Lta-code/ai-team4-project.git`, branch feature/backend. Initial HEAD và origin/feature/backend `fb580aaf72f3c1e5aa55075be741dc160c9d6bad`, divergence0/0 sau fetch; main/origin/main `09007f81b562deae0fd9414e383c6bed9855c355`. Không modified/staged tracked file hoặc Backend/build/wrapper tồn tại khi bắt đầu. Hai user DOCX root untracked giữ nguyên, không stage.

BE-01–BE-05 reference commits ba27c15/6c24a8e/46d4984/8adb822/fb580aa đã xác minh ancestor, deliverables truy cập được. Đọc các phần foundation liên quan trong README, BE-01/auth-state/api-contract/OpenAPI/ml-contract/realtime-contract. SRS thực tế là `../Đặc tả Bài Toán.docx` (từ repo root), v2.0,30/10/2026; root DOCX trùng tên là WBS. Đọc SRS §1/6/7/8/10/11/14/16, roadmap BE-06–11/G1/G2 và PostgreSQL ZIP Design/DDL convention. Không có PDF; DOCX SRS đủ đối chiếu. Không có AGENTS.md áp dụng được tìm thấy trong repo/ancestor đã kiểm. ZIP/nguồn chỉ đọc, không import migration.

Gate ban đầu BLOCKED đúng Master Prompt BE-06 mụcE/STOP-03: Java/Spring Boot/build tool chưa được duyệt. Sau đó Owner gửi **TECHNOLOGY BASELINE APPROVAL — BE-06**, ngày25/11/2026, xác nhận rõ Java target21, development JDK25 hiện có, Boot3.5.16, Maven3.9.12, Boot BOM/Parent, module backend, executable JAR, groupId io.github.ltacode, artifactId chatbot-backend, version0.1.0, root package io.github.ltacode.aichatbot, local/test và custom GET /health → {"status":"UP"}. Đây là nguồn approval mới, không coi G1 trước đó đã accepted. Owner cho phép build/test/smoke trên JDK25, yêu cầu Java21 runtime ghi NOT RUN nếu chưa kiểm, không cài JDK/đổi JAVA_HOME và không upgrade Boot4.

User-file SHA-256 đầu/cuối phải khớp:

| File root | SHA-256 |
| --- | --- |
| Đặc tả Bài Toán.docx | a6396346b3de195f1d062bcca0a5dda6adf3b7f6c4468fa8d77017ec715fa36b |
| AI_Chatbot_Backend_Lo_Trinh_Trien_Khai_Chi_Tiet.docx | 88b69dcf0863fc1cf25d13590d2f5efb7c68cb390273770658a6cef12a39d450 |

## 2. Technology and dependency decisions

| Decision ID | Topic | Status / evidence | Reason / owner / affected tasks |
| --- | --- | --- | --- |
| B06-D01 | Java target21, dev/runtime validation JDK25 | CONFIRMED Owner approval; java/javac25; effective compiler release21 và class major65 | Giữ approved target; không API/language25; Java21 runtime NOT RUN. Dũng; BE-06+. |
| B06-D02 | Spring Boot3.5.16 + Parent dependency management | CONFIRMED Owner approval, parent/dependency tree/build | Stable approved baseline, không pin riêng dependencies hoặc upgrade4. Dũng; toàn Backend. |
| B06-D03 | Maven3.9.12, wrapper3.3.4 only-script | Maven CONFIRMED approval; wrapper type là implementation choice đã thực thi | Wrapper dùng distribution riêng, không cần Maven cài toàn máy; không Gradle. Dũng; BE-06+. |
| B06-D04 | Module/coordinates/package/JAR | CONFIRMED approval; pom/entry point/manifest | io.github.ltacode:chatbot-backend:0.1.0, root io.github.ltacode.aichatbot; root + health hiện có, feature convention không empty packages. Dũng. |
| B06-D05 | Seven explicit dependencies | CONFIRMED approved baseline; resolved tree | Web/Validation/JPA/PostgreSQL/Flyway Core/PostgreSQL/Test. Flyway11 cần PostgreSQL module, cùng managed version. Dũng; BE-06/07/08/09. |
| B06-D06 | Scoped local/test foundation exclusions | CONFIRMED permission Owner2.4; profile tests và JAR local | Chỉ DataSource/HibernateJpa/Flyway exclusions trong2 profile, ddl-none/sql-init-never; không global exclusion/DB giả. Dũng; phải review ở BE-07/08/09. |
| B06-D07 | Custom health, no Actuator | CONFIRMED Owner2.5; HTTP200 exact JSON | Không service layer thừa hoặc dependency/management exposure; không DB/ML/WS readiness. Dũng. |
| B06-D08 | Boot3.5.x OSS lifecycle | CONFIRMED Owner chấp nhận academic/demo; official release note | Review upgrade nếu phát triển dài hạn, không ngầm production-ready. Dũng/nhóm; future planning ngoài BE-06. |
| B06-D09 | Java21 runtime + other OS validation | NOT RUN, không tự nâng thành CONFIRMED runtime | Build/smoke chỉ JDK25 Windows; owner cho phép. Dũng/QA; kiểm khi environment phù hợp, không cài thêm JDK trong BE-06. |
| B06-D10 | Business/security/database policies G1 còn mở | PENDING, giữ nguyên G1 | Session/CSRF/auth, matching/threshold, seq wire/paging, ML/STOMP và canonical SQL profile theo owner từng task; không chặn foundation. Không tự cấp quyền hoặc chọn DB credentials. |

Resolved versions: Spring Framework6.2.19, Spring Data JPA3.5.13, Hibernate ORM6.6.53.Final, PostgreSQL JDBC42.7.11, Flyway Core/PostgreSQL11.7.2, JUnit Jupiter5.12.2, compiler plugin3.14.1 và Surefire3.5.6. Versions lấy từ dependency tree/effective POM thực tế, không khai báo riêng trong pom. Không nhận “dependency tree thành công” là vulnerability audit.

Sources kỹ thuật: [Boot3.5 compatibility](https://docs.spring.io/spring-boot/3.5/system-requirements.html), [managed dependencies](https://docs.spring.io/spring-boot/3.5/appendix/dependency-versions/coordinates.html), [Maven Wrapper](https://maven.apache.org/tools/wrapper/), [Boot database initialization](https://docs.spring.io/spring-boot/3.5/how-to/data-initialization.html). [Boot3.5.16 release](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/) xác nhận bản OSS cuối của3.5.x. Không đổi dependency selection ngoài approval.

## 3. Allowed files and requirement coverage

Tất cả CREATE, không MODIFY file có sẵn. Build output/reports chỉ trong backend/target bị ignore. Không root build/ignore change.

| File ID | Path | Purpose / BE-06 justification |
| --- | --- | --- |
| F01 | backend/pom.xml | Approved parent/coordinates/dependencies/compiler target/Boot packaging. |
| F02 | backend/mvnw | Official POSIX wrapper; executable Git mode khi stage. |
| F03 | backend/mvnw.cmd | Official Windows wrapper. |
| F04 | backend/.mvn/wrapper/maven-wrapper.properties | Maven3.9.12 distribution/type/version, HTTPS Central. |
| F05 | backend/src/main/java/io/github/ltacode/aichatbot/AiChatbotApplication.java | Single application entry point, không exclusions hoặc business logic. |
| F06 | backend/src/main/java/io/github/ltacode/aichatbot/health/HealthController.java | Custom GET health constant JSON contract. |
| F07 | backend/src/main/resources/application.yml | Base name/port/error safety; không default local/test/global DB disable. |
| F08 | backend/src/main/resources/application-local.yml | Explicit loopback local foundation; persistence exclusions scoped. |
| F09 | backend/src/main/resources/application-test.yml | Independent test foundation + random port. |
| F10 | backend/src/test/java/io/github/ltacode/aichatbot/ApplicationContextTest.java |3 actual context/profile/persistence-absence tests. |
| F11 | backend/src/test/java/io/github/ltacode/aichatbot/LocalFoundationContextTest.java |1 local safety/context test. |
| F12 | backend/src/test/java/io/github/ltacode/aichatbot/health/HealthEndpointTest.java |4 random-port HTTP integration tests. |
| F13 | backend/.gitignore | Secret/local/target protection, wrapper/source không bị ignore. |
| F14 | backend/.env.example | Safe template2 process variables; không DB credentials hoặc dotenv loader. |
| F15 | backend/README.md |14 operational topics, tested Windows build/run/health commands. |
| F16 | docs/backend/BE-06-foundation-decisions.md | Approval/preflight/audit record; rationale tách khỏi README ở đầu file. |

| Source requirement | BE-06 responsibility | Implementation evidence | Coverage |
| --- | --- | --- | --- |
| Roadmap BE-06, EPIC02/G2 | Khởi tạo Web/Validation/JPA/JDBC/Flyway/Test foundation | F01–F16, C06 build, C07 smoke | IMPLEMENTED, sẵn sàng review, không owner acceptance. |
| SRS §6 architecture/module responsibilities | Backend monolith tách ML/FE, business rules chưa triển khai | Chỉ2 production Java files, không dependency source FE/ML | Foundation prerequisite, không claim hoàn tất FR nghiệp vụ. |
| SRS NFR-10, §11 reproducibility | Wrapper/build/run/test instructions thực tế | F02–04/F15 +8 executed tests/JAR smoke | Hỗ trợ reproducibility Windows/JDK25; máy thứ2/OS khác/JDK21 NOT RUN. |
| SRS NFR-05, §8.5 security/input boundary | Không secret, technical health tối thiểu, safe errors/local bind | F06–09/F13–14, HTTP/schema/scope review | Chỉ foundation safety; chưa triển khai business authz/rate/Origin/WS. |
| Roadmap BE-07/08/09 boundaries | Chuẩn bị dependencies nhưng chưa connect/migrate/map | No DataSource/EMF/Flyway beans, no SQL/entity/repository | NOT IMPLEMENTED các task đó; không claim Database Ready. |

## 4. Actual command, build and runtime evidence

Working directory Maven/Java commands: `backend/` (repo root như §1). Git commands: repository root. Lệnh Windows thực thi trong PowerShell; không skip tests. Logs có đường dẫn local phục vụ test, không credential thật; không commit log/output.

| Evidence ID | Exact command / operation | Exit / actual result |
| --- | --- | --- |
| C01 | java -version; javac -version; where.exe java; where.exe javac; mvn -version | Runtime/compiler25 Temurin, JAVA_HOME trỏ cùng JDK; Maven3.9.12 dùng Java25; từng version check exit0. |
| C02 | mvn -B -ntp org.apache.maven.plugins:maven-wrapper-plugin:3.3.4:wrapper '-Dmaven=3.9.12' '-Dtype=only-script' |0, official wrapper files created, no wrapper JAR hoặc Gradle. |
| C03 | .\mvnw.cmd -version |0, Maven3.9.12 từ wrapper distribution cache riêng, Java25. |
| C04 | .\mvnw.cmd -B -ntp dependency:tree '-DoutputFile=target/dependency-tree.txt' |0,7 direct dependencies resolve; no duplicate explicit coordinates. |
| C05 | .\mvnw.cmd -B -ntp help:effective-pom '-Doutput=target/effective-pom.xml' |0, java.version21 và maven.compiler.release21. C04/C05 output regenerated sau clean bằng combined goals ghi trong README. |
| C06 | .\mvnw.cmd -B -ntp clean verify |0, BUILD SUCCESS, Maven reported8.068s;2 production +3 test source compile release21;8 tests,0 failures/errors/skipped; executable repackage. Không đo performance/SLA. |
| C07 | $env:SPRING_PROFILES_ACTIVE='local'; $env:SERVER_PORT='18086'; java -jar target/chatbot-backend-0.1.0.jar | App thực sự chạy, PID19700, local active, listen127.0.0.1:18086. Override env đã có hiệu lực, không CLI server.port trong lượt đạt. |
| C08 | curl.exe -i --max-time 10 http://127.0.0.1:18086/health | curl exit0, HTTP200, Content-Type application/json, body {"status":"UP"}. |
| C09 | curl.exe -i --max-time 10 -X POST http://127.0.0.1:18086/health | curl exit0, HTTP405, Allow GET, không business write. |
| C10 | curl.exe -i --max-time 10 http://127.0.0.1:18086/api/v1/guest-sessions | curl exit0, HTTP404, không fake business response. |
| C11 | Ctrl+C đúng terminal application; Get-Process -Id24236,19700; Get-NetTCPConnection -LocalPort18086 -State Listen | Spring log Commencing graceful shutdown → Graceful shutdown complete; cả2 task PIDs đã kết thúc, không LISTEN18086. Ctrl+C làm shell session kết thúc với interruption exit, không diễn giải thành startup failure. |
| C12 | git check-ignore -v backend/target/chatbot-backend-0.1.0.jar backend/.env backend/.env.local backend/.idea/workspace.xml; git check-ignore backend/.env.example | Lệnh đầu exit0:target/.env/.env.local/.idea probes bị ignore; lệnh template exit1 đúng kỳ vọng không bị ignore. Các probes là path checks, không tạo .env thật. |
| C13 | In-memory XML/YAML/class/JAR/JSON/Markdown/scope validator + git diff --check/new-file whitespace checks | Kiểm actual reports8, compiler release/class major65, exact allowlist16, profile isolation, user-file hashes, no SQL/business classes/secrets; summary target/static-validation.json bị ignore. |
| C14 | Git staged/commit/push/ls-remote gate §8 | Chỉ được tính PASS sau commit/push thật; full SHA/link ở báo cáo cuối và git log, không tự tham chiếu hash trong file. |

Artifact: `backend/target/chatbot-backend-0.1.0.jar`,54,865,675 bytes; manifest Main-Class Boot JarLauncher, Start-Class io.github.ltacode.aichatbot.AiChatbotApplication, Build-Jdk-Spec25, Boot3.5.16. Production/test classes đều major65 (Java21). `.jar.original` không là artifact chạy. Không SQL migration application trong JAR/source.

Surefire reports `backend/target/surefire-reports/TEST-io.github.ltacode.aichatbot.ApplicationContextTest.xml` (3), `TEST-io.github.ltacode.aichatbot.LocalFoundationContextTest.xml` (1), `TEST-io.github.ltacode.aichatbot.health.HealthEndpointTest.xml` (4). Tổng discovered/executed/passed8,failures0,errors0,skipped0. HealthEndpointTest dùng Tomcat random port thực tế64760; không MockMvc giả lập toàn server. Không load DB/ML/FE.

Runtime evidence khác ở `backend/target/smoke-evidence.json`: local/port18086/status/body/contentType/shutdown. Attempt đầu sandbox PID24236, port64766 log started nhưng cross-tool curl connect thất bại; đã dừng, không gọi đó là smoke PASS. Lượt ngoài sandbox C07–11 đạt HTTP thật và shutdown. Không sửa application config để giả kết quả.

Static verification sau review đạt:16 allowlisted files;7 unique direct dependencies không pin versions riêng;5 compiled classes major65; effective compiler release21; base không default local/test/global persistence exclusions;2 profile exclusions đúng phạm vi;60 unique TC IDs/58 unique AC IDs; Markdown tables/fences/relative links/JSON example và new-file whitespace checks; nội dung G1/2 DOCX giữ nguyên. Generated Windows wrapper dùng CRLF hợp lệ, kiểm whitespace có cr-at-eol; staged Git diff vẫn phải check riêng. Static checks không thay8 automated tests hoặc C08 HTTP smoke thật. Tóm tắt generated `target/static-validation.json` không được commit.

**Java21 runtime verification: NOT RUN.** Linux/macOS execution, vulnerability scan, PostgreSQL connection/migration/schema/ML/WS/business integration/benchmark: NOT RUN hoặc NOT IMPLEMENTED theo scope, không suy ra từ8 tests.

## 5. Test and validation matrix — 60 scenarios

Đây là **60 validation scenarios**, không60 automated tests. Type: GIT, CONFIG, BUILD, AUTOMATED, RUNTIME, SECURITY, MANUAL. Setup đủ điều kiện sau owner approval; PASS của Git delivery rows chỉ đúng ở bản commit/push được kiểm, không được suy ra từ working draft. Cxx trỏ exact commands/evidence ở §4. Các test methods và4 health cases mô tả trong README/F10–12.

| Test ID | Type / objective | Preconditions | Input / command | Expected | Actual | Status | Evidence |
| --- | --- | --- | --- | --- | --- | --- | --- |
| TC-01 | GIT/root | Workspace truy cập | git rev-parse --show-toplevel | Đúng repo | ai-team4-project path §1 | PASS | Preflight |
| TC-02 | GIT/branch | Repo đúng | git branch --show-current | feature/backend | Đúng branch | PASS | Preflight |
| TC-03 | MANUAL/G1 sources | Repo fetched | Files + merge-base ancestor | G1 thiết yếu tồn tại | Đủ BE-01–05/roadmap/SRS DOCX | PASS | §1 |
| TC-04 | GIT/user preservation |2 DOCX untracked | SHA-256 đầu/cuối | Không đổi/xóa | Hashes §1 khớp | PASS | C13 |
| TC-05 | CONFIG/JDK | Approved JDK25 | java/javac version | Runtime và compiler khả dụng | Temurin25 cùng JAVA_HOME | PASS | C01 |
| TC-06 | BUILD/tool | Wrapper được tạo | wrapper -version | Maven3.9.12 chạy | Distribution riêng3.9.12/Java25 | PASS | C03 |
| TC-07 | BUILD/compatibility | Owner baseline | Official requirements + C06/C07 | Target21 compile, JDK25 compatible | Release21 + actual tests/JAR25 đạt; JDK21 runtime chưa chạy | PASS | C05–08 |
| TC-08 | MANUAL/decision evidence | Approval đã nhận | Baseline đối chiếu | Không tự duyệt G1 | Owner approval §1, quyết định §2 | PASS | B06-D01–10 |
| TC-09 | BUILD/resolution | Approved POM | dependency:tree | Resolve artifacts | BUILD SUCCESS | PASS | C04 |
| TC-10 | BUILD/dependency conflict | Dependency tree | XML/tree review | Không duplicate/conflict nghiêm trọng thấy được |7 unique declared coordinates, managed versions; build/run đạt | PASS | C04/C06 |
| TC-11 | MANUAL/one ecosystem | Module tạo | Build file inspection | Chỉ Maven | pom + wrapper, không Gradle | PASS | C13 |
| TC-12 | BUILD/entry compile | JDK25 | clean verify | Entry point compile21 |2 Java files release21/major65 | PASS | C06/C13 |
| TC-13 | AUTOMATED/context | test profile | ApplicationContextTest | Context load thật |3 assertions tests pass | PASS | Surefire |
| TC-14 | AUTOMATED/scanning | Root package | loadsEntryPointAndHealthComponent | Bean entry/health tìm được | Cả hai beans tồn tại | PASS | F10 |
| TC-15 | AUTOMATED/test profile | Spring test | usesTestProfileWithoutLocalProfile | Active test, không local | Exactly test profile | PASS | F10 |
| TC-16 | AUTOMATED/no ML dependency | No ML app/client | Context startup | Không cần FastAPI | Context/HTTP tests pass độc lập | PASS | C06 |
| TC-17 | AUTOMATED/no FE dependency | No Frontend running | Context/HTTP startup | Không cần FE | Embedded server/tests chạy được | PASS | C06 |
| TC-18 | AUTOMATED/no real DB | local/test | Bean inspection | No DataSource | Cả2 contexts không DataSource | PASS | F10/F11 |
| TC-19 | AUTOMATED/no migration | Scoped exclusions | Flyway bean + source scan | Không Flyway runtime/migration | No Flyway bean/no SQL | PASS | F10/F11/C13 |
| TC-20 | AUTOMATED/no Hibernate DDL | local/test | EMF/property checks | No ORM startup/DDL | No EMF, ddl-none/sql-init-never | PASS | F10/F11 |
| TC-21 | AUTOMATED/GET health | RANDOM_PORT/test | HTTP GET /health |200 |200 | PASS | F12 |
| TC-22 | AUTOMATED/body | Same server | JSON equality | Exact status UP | Exact one-field JSON | PASS | F12 |
| TC-23 | AUTOMATED/content type | Same server | Response headers | JSON | application/json compatible | PASS | F12 |
| TC-24 | AUTOMATED/DB independent health | No datasource | HTTP GET | Works without DB |200, context no persistence | PASS | F10/F12 |
| TC-25 | AUTOMATED/health disclosure | Same server | Exact JSON body | Không extra sensitive fields | Only status UP | PASS | F12 |
| TC-26 | AUTOMATED/method | GET-only mapping | HTTP POST /health |405/AllowGET |405/AllowGET | PASS | F12/C09 |
| TC-27 | AUTOMATED/business boundary | No business controllers | GET conversations/.../messages |404, không fake success |404 | PASS | F12 |
| TC-28 | CONFIG/local | local profile | Context + JAR startup | Local safe startup | Passed local test, C07 HTTP running | PASS | F11/C07 |
| TC-29 | AUTOMATED/profile isolation | Independent test profile | ActiveProfiles/property assertions | Không dùng local config state | Exactly test, own YAML, no credentials | PASS | F10/F12 |
| TC-30 | RUNTIME/env override | Port18086 available | SERVER_PORT=18086, C07 | Actual overridden port | Listen127.0.0.1:18086 | PASS | C07/C08 |
| TC-31 | SECURITY/no secrets | Allowed files | Pattern + manual review | No hardcoded secrets | Config/template/source không credential thật | PASS | C13/§7 |
| TC-32 | GIT/no actual env | Worktree/index | ls-files/status/ignore | Không .env thật track/stage | Chỉ .env.example eligible | PASS | C12/C14 |
| TC-33 | GIT/template trackable | Ignore rules | check-ignore .env.example | Template không ignore | Non-ignored, stage exact F14 | PASS | C12/C14 |
| TC-34 | GIT/generated ignored | Build đã tạo target | check-ignore target/.idea/log probes | Không commit outputs | Target/local artifacts ignored | PASS | C12 |
| TC-35 | CONFIG/exclusion scope | Base +2 profiles | YAML/entry inspection | Không global exclusion/default-local | Exclusions chỉ local/test, annotation không exclude | PASS | C13 |
| TC-36 | BUILD/clean verify | Approved toolchain | C06 | Exit0/full lifecycle | BUILD SUCCESS8.068s | PASS | C06 |
| TC-37 | AUTOMATED/discovery | Surefire XML tồn tại | Parse reports | Actual tests >0, no skips |8 discovered/executed/passed,0 failures/errors/skips | PASS | C06/C13 |
| TC-38 | BUILD/artifact | Package complete | JAR/manifest inspection | Executable Boot JAR | Loader/Start-Class/BOOT-INF đúng, actual run | PASS | C06/C07/C13 |
| TC-39 | RUNTIME/process | Port free | C07 | App process thực sự chạy | PID19700/Tomcat/local | PASS | C07 |
| TC-40 | RUNTIME/smoke HTTP | Process C07 | curl health |200 |200 | PASS | C08 |
| TC-41 | RUNTIME/smoke body | Process C07 | Body/header parse | Exact JSON UP/no false readiness |200/application-json/only status | PASS | C08 |
| TC-42 | RUNTIME/shutdown | Own task processes | Ctrl+C/process/port checks | Own processes stop, port free | Graceful shutdown complete; no PIDs/listener | PASS | C11 |
| TC-43 | MANUAL/prerequisites | README written | Compare environment | JDK/wrapper/network specified | Matches C01–03, no DB prerequisite | PASS | F15 |
| TC-44 | BUILD/README build | Windows/backend cwd | README clean verify command | Command works | Exact C06 succeeded | PASS | C06/F15 |
| TC-45 | RUNTIME/README run | Windows/backend cwd | README env + JAR | Command works | Actual C07/C08; POSIX marked NOT RUN | PASS | C07/F15 |
| TC-46 | MANUAL/health docs | Controller exists | README vs mapping/response | Path/method/body correct | /health/GET/UP match | PASS | F06/F15/C08 |
| TC-47 | MANUAL/DB status | Dependency prep only | README §11 | Distinguish prepared/runtime | No Database Ready claim | PASS | F15 |
| TC-48 | MANUAL/temp strategy |2 profiles | README §12 | Scope/replacement clear | BE-07/08/09 follow-up documented | PASS | F15 |
| TC-49 | GIT/allowlist | Initial baseline saved | Full diff/file set |16 BE-06 files only | Exact F01–16, user files excluded | PASS at delivery | C13/C14 |
| TC-50 | GIT/FE/ML/Data scope | Sources readonly | Diff paths | Không member module changes | No FE/ML/Data diff | PASS | C13 |
| TC-51 | GIT/G1 protection | Existing G1 tracked | HEAD blob comparison | G1 unchanged | Existing tracked content preserved | PASS | C13 |
| TC-52 | MANUAL/no SQL | Foundation source | SQL source scan | No migration | No application SQL files | PASS | C13 |
| TC-53 | MANUAL/no mappings | Production Java2 files | Annotation/class scan | No business Entity/Repository | Only entry point/health | PASS | C13 |
| TC-54 | GIT/whitespace | All allowed files | diff --check + new-file checks | No diagnostics | Checked after EOF fix | PASS | C13/C14 |
| TC-55 | GIT/staging | No unrelated index | cached name-only/full diff | Exact F01–16 | Delivery gate enforces exact paths, no target/DOCX/env | PASS at delivery | C14 |
| TC-56 | GIT/one commit | Approved build/runtime | rev-list/diff-tree | One BE-06 commit only | Gate verifies baseline..HEAD count1 | PASS at delivery | C14 |
| TC-57 | GIT/push | Clean task commit | git push origin feature/backend | No blocker push | Actual result in final report/Git refs | PASS at delivery | C14 |
| TC-58 | GIT/remote | Push done | git ls-remote target | Remote contains SHA | Live ref checked at handover | PASS at delivery | C14 |
| TC-59 | GIT/main | Baseline main09007f8 | Main refs comparison | No main change | Main preserved, no merge | PASS at delivery | C14 |
| TC-60 | GIT/user files end | Original2 DOCX | Hash/status checks | Preserved untracked | Both original hashes/status kept | PASS | C13/C14 |

## 6. Acceptance criteria — 58 items

Đánh giá implementation BE-06, không business MVP hoặc owner acceptance. PASS của AC53–55 chỉ chốt sau Git delivery gate thực sự đạt. Runtime JDK21/OS khác không là PASS; Owner đã cho phép validation bằng JDK25. Full results cuối cùng báo sau commit/push; không tạo empty commit để lấp tiêu chí.

| AC ID | Status | Evidence | Notes |
| --- | --- | --- | --- |
| AC-01 | PASS | TC-01 | Repo identity đúng. |
| AC-02 | PASS | TC-02 | Target feature/backend. |
| AC-03 | PASS | §1/TC-03 | G1 gate kiểm và baseline blocker đã được Owner giải quyết. |
| AC-04 | PASS | §2/C01–06 | Approved technology + compatibility/build evidence. |
| AC-05 | PASS | Approval/§2 | Không tự phê duyệt business Pending. |
| AC-06 | PASS | F01–15 | Module backend đúng path. |
| AC-07 | PASS | Preflight/TC-11 | Không existing module hoặc module thứ2. |
| AC-08 | PASS | C02–06 | Maven only. |
| AC-09 | PASS | C05/C13 | Compiler release21/major65. |
| AC-10 | PASS | F01/C04 | Boot Parent quản lý versions. |
| AC-11 | PASS | F01/C04 | Web starter. |
| AC-12 | PASS | F01/C04 | Validation starter. |
| AC-13 | PASS | F01/C04 | Data JPA starter. |
| AC-14 | PASS | F01/C04 | PostgreSQL runtime driver. |
| AC-15 | PASS | F01/C04 | Flyway Core + PostgreSQL11.7.2 cùng BOM. |
| AC-16 | PASS | F01/C06 | Starter Test test scope. |
| AC-17 | PASS | TC-10/11 |7 necessary direct dependencies; no optional infrastructure. |
| AC-18 | PASS | F05/C06/C07 | Valid single entry point. |
| AC-19 | PASS | F05/F06/F15 | Root + health, no empty/generic layers. |
| AC-20 | PASS | F07/C13 | Base YAML hợp lệ, safe errors. |
| AC-21 | PASS | F08/F11/C07 | Local actual startup. |
| AC-22 | PASS | F09/F10/F12 | Test profile actual contexts/server. |
| AC-23 | PASS | F14/F15/C07 | Environment convention used/verified. |
| AC-24 | PASS | TC-31 | No hardcoded secret. |
| AC-25 | PASS | TC-32–34 | Ignore target/local secrets; example trackable. |
| AC-26 | PASS | TC-18–20/35 | Scoped exclusions, no H2/global disable. |
| AC-27 | PASS | F15 §12 | Temporary rationale/scope/replacement. |
| AC-28 | PASS | TC-18/47 | No BE-07 runtime DB connection. |
| AC-29 | PASS | TC-19/52 | No migration. |
| AC-30 | PASS | TC-20/53 | No mapping. |
| AC-31 | PASS | C06/C07/C13 | No DS/EMF/Flyway beans/SQL schema work. |
| AC-32 | PASS | F06 | Health endpoint exists. |
| AC-33 | PASS | TC-21/40 | Actual HTTP200. |
| AC-34 | PASS | TC-22/41 | Exact approved JSON. |
| AC-35 | PASS | TC-25 | One-field health, no secret/details. |
| AC-36 | PASS | F06/F15 | HTTP process only, not full readiness. |
| AC-37 | PASS | TC-13/37 | Context tests executed. |
| AC-38 | PASS | TC-21–27/37 |4 health tests executed. |
| AC-39 | PASS | C06 | Full clean verify exit0. |
| AC-40 | PASS | TC-38 | Executable Boot JAR packaged. |
| AC-41 | PASS | C07 | Actual Java/Tomcat process. |
| AC-42 | PASS | C08 | Real HTTP smoke. |
| AC-43 | PASS | C11 | Graceful shutdown/no listener. |
| AC-44 | PASS | F15 |14 README topics. |
| AC-45 | PASS | C03–08/F15 | Required Windows commands verified, other OS not claimed. |
| AC-46 | PASS | F15 §11 | Dependency prep vs configuration/runtime clear. |
| AC-47 | PASS | C13/C14 | Exact allowlist. |
| AC-48 | PASS | TC-50 | FE/ML/Data preserved. |
| AC-49 | PASS | TC-51 | BE-01–05 unchanged. |
| AC-50 | PASS | TC-52/53/§8 | No BE-07+ implementation. |
| AC-51 | PASS | TC-54 | Whitespace checks. |
| AC-52 | PASS | §7 | No unresolved CRITICAL/HIGH that prevents safe foundation use. |
| AC-53 | PASS at delivery | C14 | One actual task commit, no amend/empty commit. |
| AC-54 | PASS at delivery | C14 | Push target only when gate passed. |
| AC-55 | PASS at delivery | C14 | Live remote verification, not local SHA assumption. |
| AC-56 | PASS | TC-60 | Original DOCX preserved. |
| AC-57 | PASS | §1–8/final report | Actual/approval/Pending/NOT RUN separated. |
| AC-58 | PASS | C01–14 | No fake tests/runtime/acceptance or timestamp. |

## 7. Technical and security self-review

Internal self-review, không independent human review. Review requirement/architecture/build/DB/security/tests/docs/Git. Core implementation có2 production classes; không class outside package/module, không business framework, không annotation exclusion toàn app, không external service call. Health/unknown route errors được kiểm bằng HTTP thật.

| Finding ID | Severity | Description / evidence | Impact | Fix applied / resolution | Remaining risk / owner |
| --- | --- | --- | --- | --- | --- |
| B06-F01 | MEDIUM | Boot3.5.16 final OSS release; Owner approval2.2/release note | Long-term maintenance/support cần review | ACCEPTED BY OWNER cho short academic/demo scope; không upgrade4 ở BE-06 | Dũng/nhóm đánh giá nâng cấp nếu tiếp tục dự án; không claim dependency security audit. |
| B06-F02 | LOW | Mockito dynamic-agent warning trong C06/JDK25 | Future JDK agent policy có thể đổi | OPEN, current8 tests pass; không suppress warning hoặc thêm dependency ngoài nhu cầu | Dũng review agent setup khi đổi toolchain/test needs. |
| B06-F03 | LOW | Initial sandbox process started nhưng cross-tool curl không connect | Startup log alone không đủ smoke proof | RESOLVED procedural: stop initial PID, rerun approved local JAR outside sandbox; C08 HTTP200/C11 shutdown | Environment limitation documented, không application workaround/false PASS. |
| B06-F04 | LOW | Static new-file check bắt extra blank line EOF .gitignore | Whitespace gate fail | RESOLVED: remove blank EOF, rerun relevant static/diff checks | No remaining scope impact. |

0 CRITICAL/0 HIGH unresolved. Java21 runtime/other OS/vulnerability scan chưa chạy là explicit validation limitations, không thành claim pass. Không có scanner được cấu hình sẵn để thực thi, không tự thêm security infrastructure.

Security checks: review allowlisted POM/Java/YAML/template/README/wrapper files; no real password/token/key/private-key/JWT pattern, no credential defaults/JDBC URL. Wrapper tải từ HTTPS Maven Central, không tự tải/exe script nguồn không xác minh. Không có Actuator/management endpoints/Security bypass configuration. Health chỉ status, safe errors không exception/trace/message kể cả query trace=true. Local/test chỉ loopback, parser/input business chưa là scope. `git check-ignore` bảo vệ actual env/IDE/target, không ignore source/wrapper/example. Default logging không in config secrets; debug/env dumps không bật. Không tuyên bố business app đã secure vì authz/business endpoints chưa triển khai.

## 8. Delivery gate and readiness

Trước commit: validate Markdown/JSON examples/links/table widths và full diff16 files; so G1 content/2 DOCX hashes, verify exact staged allowlist, staged diff --check. Giữ Maven Unix wrapper executable Git mode. Không stage target/reports/.env thật/DOCX, không root README hoặc old contracts.

Tạo **đúng1 commit** `feat(backend): initialize Spring Boot project foundation`; kiểm diff-tree files16, baseline fb580aa..HEAD count1, fetch remote trước push không divergence, push origin feature/backend, verify live remote ref. Commit hash/link và actual delivery outcomes ở báo cáo cuối/git log vì file không thể tự chứa hash commit của chính nó. Main09007f8 không đổi, không PR/merge/force/amend/rebase.

BE-07 readiness: foundation có wrapper/dependencies/config/health/test/JAR/docs làm đầu vào review PostgreSQL connection task. Cần xác nhận PostgreSQL version/access setup/secret policy và điều chỉnh scoped persistence exclusions trước test DB; BE-08 mới bật Flyway với SQL source chuẩn, BE-09 mới mapping/validate. Không bắt đầu các task này, không coi no-DB foundation PASS là DB runtime PASS. Business/ML/WS Pending G1 giữ nguyên status và owner.
