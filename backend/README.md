# AI Chatbot Backend

Backend Spring Boot cung cấp Guest chat, Staff handoff, catalog, Admin Product/FAQ và WebSocket/STOMP. **Phạm vi bàn giao là Backend local.** Demo Level A dùng PostgreSQL thật và ML stub. Frontend real mode và FastAPI/PhoBERT thật còn chờ tích hợp. [Manifest, bằng chứng và trách nhiệm bàn giao](../docs/backend/BE-45-handover.md)

## 1. Chuẩn bị và build

- **Windows PowerShell và JDK 21**. Đặt `JAVA_HOME` trỏ tới JDK 21 cho terminal hiện tại. Repo có Maven Wrapper 3.3.4, dùng Maven 3.9.12.
- **PostgreSQL 17.9** tại `127.0.0.1:5432` và `psql` cho migration, seed và chạy Backend local. PostgreSQL chỉ cần ở các bước DB và runtime.
- **Python 3.11+** chỉ cần để chạy harness PostgreSQL/Level A. ML stub của Level A dùng thư viện chuẩn.
- Backend local bind `127.0.0.1:8080` mặc định. Vite trong nhánh Frontend dùng cổng `5173`. Harness chọn cổng loopback còn trống cho stub.

Từ repo root:

```powershell
Set-Location backend
.\mvnw.cmd -version
.\mvnw.cmd -o -B -ntp clean verify
```

**Fresh BE-45.** Default verify chạy Surefire và đóng gói `target/chatbot-backend-0.1.0.jar` từ bản source sạch với cache Maven sẵn có. Trên máy thiếu cache, dùng `.\mvnw.cmd -B -ntp clean verify` với quyền truy cập Maven Central được duyệt. Cài đặt từ cache rỗng và Linux/macOS chưa được kiểm chứng. [Báo cáo đóng gói](../docs/backend/BE-45-handover.md#kiểm-chứng-be-45)

## 2. Cấu hình terminal

[.env.example](.env.example) là mẫu tên biến. Spring Boot đọc **process environment** và cấu hình YAML của profile. Nếu giữ bản sao `.env.local` đã được ignore, hãy nạp rõ từng giá trị vào terminal. File mẫu và `.env.local` không được Spring Boot tự nạp.

Chuẩn bị các role theo ACL đã được chủ môi trường duyệt. Ví dụ dưới dùng đúng tên target local của dự án. Nhập secret qua prompt hoặc cơ chế cấp secret của máy. Trong migration, `DB_USERNAME` và `DB_PASSWORD` vẫn cần cho startup verifier. Flyway dùng `FLYWAY_USER` và `FLYWAY_PASSWORD` riêng trên cùng `DB_URL`.

```powershell
$env:DB_URL = 'jdbc:postgresql://127.0.0.1:5432/ai_chatbot_dev'
$env:DB_USERNAME = 'ai_chatbot_app'
$env:DB_PASSWORD = [Net.NetworkCredential]::new('', (Read-Host 'Runtime PostgreSQL password' -AsSecureString)).Password
$env:SERVER_PORT = '8080'
$env:AI_PROCESSING_ENABLED = 'false'
```

| Biến hoặc cấu hình | Giá trị và phạm vi |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Bắt buộc cho `local` và `test`. JDBC URL chỉ chứa địa chỉ và tên DB, credential cấp riêng. |
| `FLYWAY_USER`, `FLYWAY_PASSWORD` | Cấp cho process có profile `migration`. Role migrator tách runtime. |
| `SPRING_PROFILES_ACTIVE`, `SERVER_PORT` | Chọn profile local và port HTTP. Các lệnh bên dưới dùng profile tường minh. Profile test mặc định dùng cổng ngẫu nhiên. |
| `AI_PROCESSING_ENABLED`, `AI_CONFIDENCE_THRESHOLD` | Mặc định `false` và `0.80`. Chỉ bật worker trong process tích hợp đã duyệt với V2, modelVersion đăng ký và endpoint phù hợp. |
| `ML_SERVICE_BASE_URL`, `ML_CONNECT_TIMEOUT`, `ML_READ_TIMEOUT` | Origin nội bộ của ML, để trống khi chưa có bàn giao. Timeout mặc định `200ms` và `1200ms`. Client tự thêm `/v1/analyze`. |
| `CHAT_WS_ALLOWED_ORIGINS` | Danh sách origin chính xác, phân tách bằng dấu phẩy. Mặc định `http://localhost:8080,http://127.0.0.1:8080`. Khi dùng Vite, thêm origin thực của browser vào cấu hình demo đã duyệt. |

Guest dùng `Authorization: Guest <token>`, với TTL local `PT2H`. Staff và Admin dùng `Authorization: Bearer <token>` sau `POST /api/v1/auth/login`. Dùng hai loại token riêng theo scope. [Auth/state contract](../docs/backend/auth-state-contract.md) · [Chính sách Staff](../docs/backend/BE-27-staff-auth-decisions.md)

## 3. Migration và seed

**Thực thi DB đã kiểm ở các task trước. BE-45 rà lại lệnh và guard theo source.** Chủ môi trường duyệt target và ACL trước khi chạy. Mỗi database Flyway mới cần schema rỗng và role theo phạm vi tối thiểu:

| Role | Phạm vi |
|---|---|
| Migrator | Kết nối DB đích, `USAGE/CREATE` trên schema `public`, sở hữu object migration và Flyway history. |
| Runtime | `CONNECT`, `USAGE` và quyền theo cột phục vụ các flow được bật. Repo đã xác minh ACL theo kịch bản disposable. Triển khai thật cần gói ACL riêng. |
| Fixture | Chỉ dùng cho harness, nạp payload và dữ liệu tổng hợp, đọc hậu kiểm. |

Từ `backend/`, chạy V1/V2 với target và credential ở trên:

```powershell
$env:FLYWAY_USER = 'ai_chatbot_migrator'
$env:FLYWAY_PASSWORD = [Net.NetworkCredential]::new('', (Read-Host 'Migration PostgreSQL password' -AsSecureString)).Password
try {
    & "$env:JAVA_HOME\bin\java.exe" -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=local,migration
    if ($LASTEXITCODE -ne 0) { throw 'Flyway migration failed' }
} finally {
    Remove-Item Env:FLYWAY_USER,Env:FLYWAY_PASSWORD -ErrorAction SilentlyContinue
}
```

Profile migration chạy Flyway ngoài HTTP. Kiểm lịch sử bằng migrator trên chính target đã duyệt. Kỳ vọng V1 checksum `159877715`, V2 checksum `-1092158851`, cả hai `success=true`. Khi schema đã cập nhật, chạy lại cùng profile sẽ validate và báo 0 migration. [V1/V2](src/main/resources/db/migration) · [Runbook BE-08](../docs/backend/BE-08-flyway-migration-decisions.md) · [V2 và minh chứng BE-43](../docs/backend/BE-43-postgres-integration-verification.md)

**Seed local BE-10.** Chỉ dùng lệnh sau với target được duyệt. Script kiểm server `127.0.0.1:5432`, DB `ai_chatbot_dev`, role `ai_chatbot_app` và quyền bảng `SELECT/INSERT` trên `public.products` và `public.faqs`. Chủ DB cấp và thu hồi đúng quyền ghi tạm theo [runbook BE-10](../docs/backend/BE-10-demo-seed-decisions.md). ACL fixture theo cột của BE-44 phục vụ harness riêng.

```powershell
psql -X -W -h 127.0.0.1 -p 5432 -U ai_chatbot_app -d ai_chatbot_dev -v ON_ERROR_STOP=1 -f scripts/seed/seed-demo.sql
```

Tập canonical v2.1.0 gồm **28 sản phẩm và 36 FAQ**. Tất cả 28 sản phẩm có tồn kho `NULL`, nghĩa là chưa biết. Seed lặp lại với nội dung khớp sẽ giữ nguyên row. Xung đột làm rollback. Level A nạp cùng payload trên DB disposable riêng qua harness. [Script seed và payload](scripts/seed) · [Kiểm chứng Level A](../docs/backend/BE-44-e2e-verification.md)

## 4. Chạy, kiểm tra và dừng Backend

**Startup đã có bằng chứng lịch sử trên local. BE-45 không khởi động lại ứng dụng với PostgreSQL.** Sau khi schema và quyền đã sẵn sàng, dùng terminal đã nhận runtime credentials. Nếu port đã có process khác sử dụng, chọn port trống.

```powershell
& "$env:JAVA_HOME\bin\java.exe" -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=local
```

Từ terminal khác:

```powershell
Invoke-RestMethod http://127.0.0.1:8080/health
```

Kỳ vọng HTTP 200 và `{"status":"UP"}`. `/health` phản ánh Backend process phục vụ HTTP. Xem log startup của PostgreSQL verifier để đối chiếu database và role. Dừng process vừa mở bằng **Ctrl+C**, kiểm log graceful shutdown và Hikari shutdown, rồi đóng terminal chứa credential. [Startup và shutdown lịch sử](../docs/backend/BE-07-database-connection-decisions.md)

| Triệu chứng | Kiểm tra |
|---|---|
| Wrapper không chạy offline | Xác nhận Java 21, Maven Wrapper 3.9.12 và cache. Dùng lệnh online ở mục 1 khi đã được duyệt. |
| `DB_URL` thiếu, SQLSTATE `28P01` hoặc `08001` | Kiểm process env, password runtime, role và PostgreSQL listener. Mở log đã lọc secret. |
| Hibernate báo thiếu bảng hoặc cột | Kiểm target và Flyway history V1/V2 trước khi chạy profile local. |
| `BE10_TARGET_MISMATCH` hoặc `BE10_PERMISSION_DENIED` | Kiểm target guard và gói quyền seed của DB owner. Giữ nguyên script guard. |
| WebSocket từ chối handshake | Đối chiếu origin browser, `CHAT_WS_ALLOWED_ORIGINS`, `/ws/chat` và STOMP CONNECT auth. |
| Chat lưu tin nhưng chưa có BOT | Kiểm AI flag, ML origin, wire contract và model registry. Mặc định worker tắt. |

## 5. Demo, tài khoản mẫu và tích hợp

- **Level A đã chạy ở BE-44.** Dùng [hướng dẫn BE-44](../docs/backend/BE-44-e2e-verification.md#tái-lập-level-a-trên-windows) và `python -B backend/scripts/be44_demo.py` từ repo root sau default verify. Mỗi lần chạy cần approval riêng cho DB disposable. Harness tự tạo hai STAFF, một ADMIN và phiên Guest tổng hợp, giữ secret trong process, rồi dọn tài nguyên theo OID. Các credential này chỉ tồn tại trong lượt harness. Demo thủ công cần tài khoản tổng hợp do owner cấp riêng theo [BE-27](../docs/backend/BE-27-staff-auth-decisions.md).
- **Frontend real mode.** Nhánh Frontend có Vite và `npm run dev`. Khi Trí Anh bàn giao SHA đã đồng bộ contract, dùng proxy `/api` và `/ws` cùng origin, đặt `VITE_API_MODE=real` và origin chính xác ở Backend. Chế độ real chưa chạy với baseline bàn giao. [Checklist React](../docs/backend/BE-44-e2e-verification.md#checklist-cho-trí-anh)
- **FastAPI/PhoBERT.** Bảo cần bàn giao command, dependencies, artifact, origin và `modelVersion`. Wire draft là `POST /v1/analyze`. Startup thật và tích hợp React + ML chưa được kiểm chứng. [ML contract](../docs/backend/ml-contract.md) · [Checklist ML](../docs/backend/BE-44-e2e-verification.md#checklist-cho-bảo)

[OpenAPI](../docs/backend/openapi.yaml) · [Realtime và REST backfill](../docs/backend/realtime-contract.md) · [Bảng route hiện hành và giới hạn](../docs/backend/BE-45-handover.md#contract-và-phạm-vi-tích-hợp)

## Kiểm chứng realtime đã lưu

Các selector dưới đây phục vụ đối chiếu báo cáo cũ. Chạy lại cần target disposable và ACL tương ứng được duyệt cho lượt mới. [Tổng hợp BE-39](../docs/backend/BE-39-realtime-verification.md)

### 41. BE-36 — WebSocket/STOMP

Selector lịch sử `-Dit.test=ChatWebSocketIT` qua profile Maven `postgres-it`, target riêng V1.

### 42. BE-37 — MESSAGE_CREATED sau commit

Selector lịch sử `-Dit.test=MessageCreatedIT` qua `postgres-it`. [AC và kết quả tại BE-43](../docs/backend/BE-43-postgres-integration-verification.md#truy-vết-và-kiểm-chứng)

### 43. BE-38 — Reconnect và REST backfill

Selector lịch sử `-Dit.test=ReconnectBackfillIT` qua `postgres-it`. Kiểm chứng là Backend harness dùng STOMP/PostgreSQL thật.

### 44. BE-39 — Kiểm chứng realtime security và tải demo

Báo cáo BE-39 ghi danh sách bốn selector realtime đã chạy và số liệu tải local. [Lệnh và minh chứng BE-39](../docs/backend/BE-39-realtime-verification.md)
