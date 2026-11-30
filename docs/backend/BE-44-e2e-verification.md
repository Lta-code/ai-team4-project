# BE-44 — Kiểm chứng tích hợp Backend và bàn giao E2E

**Phạm vi đã duyệt là Level A.** Backend tại `2ae177701e7bb15ffd59a5915939bf51b6e864f3`, Java 21.0.10, Spring Boot 3.5.16, Tomcat 10.1.62, PostgreSQL 17.9, Flyway V1/V2 và seed canonical v2.1.0. Demo dùng HTTP và STOMP thật, với ML stub xác định. Level B cần FastAPI/PhoBERT đã bàn giao. Level C cần cả React đã đồng bộ contract.

**BE-44 PARTIALLY VERIFIED.** Lượt cuối đạt A01–A10. Default `mvnw.cmd -o -B -ntp verify` chạy 822 Surefire, 0 failures, 0 errors, 0 skipped. Harness chạy riêng 10 kịch bản tích hợp trong mỗi lượt. BE-44 có 0 lượt Failsafe mới. Lượt đầu đạt 9/10 vì assertion A06 thiếu hậu tố `_503` trong mã audit. Response stub, retry và handoff đều đã xảy ra. Harness cũng sửa nhãn preflight lấy từ BE-43 cho đúng một DB và ba role BE-44. Hai lượt tiếp theo đạt 10/10. Lượt cuối dùng JSON hợp lệ dài 65.537 byte để cô lập lỗi kích thước body A10. Mỗi lượt đều dọn tài nguyên theo OID.

## Tái lập Level A trên Windows

Cần JDK 21, dependencies Maven đã có trong cache offline, Python 3.11+, PostgreSQL 17.9 tại `127.0.0.1:5432` và approval hiện hành cho đúng một DB cùng ba role. Đặt `JAVA_HOME` cho process và cung cấp credential provisioning bằng process variable `DB_PASSWORD`. Chạy từ repo root.

```powershell
Push-Location backend
try {
    $started = Get-Date
    New-Item -ItemType Directory -Path target/be44-final/default-xml -Force | Out-Null
    .\mvnw.cmd -o -B -ntp verify *> target/be44-final/default-verify.log
    if ($LASTEXITCODE -ne 0) { throw 'Default verification failed' }
    Get-ChildItem target/surefire-reports -Filter 'TEST-*.xml' |
        Where-Object LastWriteTime -ge $started |
        Copy-Item -Destination target/be44-final/default-xml
} finally { Pop-Location }

$env:BE44_RUN_APPROVED = 'yes'
try {
    python -B backend/scripts/be44_demo.py
    if ($LASTEXITCODE -ne 0) { throw 'Level A failed. Inspect the run log and cleanup.' }
} finally { Remove-Item Env:BE44_RUN_APPROVED }
```

Harness kiểm tên trống và identity trước DDL. Nó tạo `ai_chatbot_be44_it` cùng `ai_chatbot_be44_it_migrator`, `ai_chatbot_be44_it_app` và `ai_chatbot_be44_it_fixture`, rồi kiểm lại OID. Migrator chạy V1/V2. Fixture role nạp đúng 28 sản phẩm và 36 FAQ canonical, tạo 2 STAFF, 1 ADMIN, 1 phiên Guest đã hết hạn và đăng ký synthetic `modelVersion=be44-deterministic-stub`. Backend dùng runtime role và profile `local`, bind loopback tại 8080 khi trống. Stub dùng cổng loopback động, nhận đúng `POST /v1/analyze`. Origin STOMP là `http://127.0.0.1:5173`. Chỉ process demo có `AI_PROCESSING_ENABLED=true` và `ML_SERVICE_BASE_URL` của stub. Threshold `0.80`, connect timeout `200ms` và read deadline `1200ms` giữ nguyên.

Harness đóng socket client và Spring context trước khi dọn DB. Hikari shutdown được kiểm từ log. Dữ liệu gieo và SQL nghiệp vụ chỉ chạy trên disposable. Runtime có 114 và fixture có 75 quyền theo cột, khớp preflight và postflight. `staff_users.created_at` giữ nguyên. Sau khi thu evidence, harness xóa đúng DB và ba role theo tên/OID, kiểm vắng tài nguyên và đối chiếu metadata bảo vệ qua maintenance catalog. [Harness và ACL theo cột](../../backend/scripts/be44_demo.py)

## Kịch bản Level A

Cả A01–A10 đều PASS trong lượt cuối.

| Kịch bản | Bằng chứng cần đối chiếu |
|---|---|
| A01 · Guest | `201`, session và conversation `BOT_ACTIVE` đã commit, TTL 2 giờ và History rỗng. |
| A02 · Chat | Stub `GREETING`, CUSTOMER và BOT cùng xuất hiện trong History, prediction `AUTO_REPLY` trỏ đúng model và reply trỏ đúng CUSTOMER. |
| A03 · Grounded | Giá `RT-DT-001` đọc từ PostgreSQL là 27.990.000 VND. BOT đọc đúng giá. Tồn kho vẫn NULL. |
| A04 · Thiếu slot | Stub `PRODUCT_INFO` không có product. Prediction `CLARIFY`, mẫu hỏi làm rõ đúng policy và giữ `BOT_ACTIVE`. |
| A05 · Gặp nhân viên | Yêu cầu bằng câu chat đi qua rule trước ML. `WAITING_AGENT`, đúng một `REQUESTED` và không có prediction/BOT. |
| A06 · ML 503 | Stub trả HTTP 503 đúng hai lượt. ACK `201` và CUSTOMER giữ nguyên trong History. Một audit `ML_HTTP_SERVER_ERROR_503`, không prediction/BOT. |
| A07 · Staff | Handoff REST, Staff queue, claim, xác minh assignee `AGENT_ACTIVE`, audit, Staff sai assignment `403`, Staff reply và notification Guest trên STOMP. |
| A08 · Reconnect | Đóng transport Guest, commit hai Staff reply khi offline, mở socket mới và đọc bù nhiều trang. Replay trang để kiểm dedup ID. Cursor là seq cuối đã merge và thứ tự khớp toàn bộ PostgreSQL. |
| A09 · Admin | STAFF ghi Product/FAQ bị `403`. ADMIN tạo, sửa, activate/deactivate record riêng. Catalog public, BOT lookup và FAQ matcher đọc đúng trạng thái đã commit. |
| A10 · Lỗi | Guest sai owner `404`, hết hạn `401`, quá body cap `400`, SUBSCRIBE sai scope nhận STOMP `ERROR`. Request ID khớp và DB giữ nguyên. |

## Đường dẫn minh chứng

Log nằm trong `backend/target/be44-final/`. Response HTTP và STOMP chỉ lưu dữ liệu tổng hợp đã lọc credential. Các ID hiện trong log là mã đối chiếu của lượt demo.

| Minh chứng | File và dòng |
|---|---|
| Default regression | `default-verify.log` dòng 540 và 549, XML ở `default-xml/` |
| Server, Flyway, ACL, seed, startup | `level-a-final.log` dòng 3–21 |
| Scenario A01–A10 | `level-a-final.log` dòng 22–35, `run-1796074991340184100/outcomes.json` |
| Canonical giá/stock, audit fallback, reconnect và Admin DB state | `run-1796074991340184100/sql.jsonl` dòng 5, 16, 24 và 37–38 |
| Retry 503 và đóng Hikari | `run-1796074991340184100/backend.log` dòng 50–51 và 64 |
| Claim, sai quyền, hai payload Frontend bị từ chối | `run-1796074991340184100/http.jsonl` dòng 22, 24, 67 và 68 |
| Frame STAFF và STOMP ERROR | `run-1796074991340184100/stomp.jsonl` dòng 3 và 9 |
| Đóng process, ACL hậu kiểm và OID cleanup | `level-a-final.log` dòng 36–46 |

## Checklist cho Trí Anh

Đối chiếu tại [Frontend `ac3452c6140129cf5db1da00f47d4f93c6e240dd`](https://github.com/Lta-code/ai-team4-project/tree/ac3452c6140129cf5db1da00f47d4f93c6e240dd/frontend). A10 tái hiện hai lỗi wire bằng HTTP client trực tiếp. Các mục còn lại dưới đây là phát hiện từ source, chờ chạy React real mode.

- **History và handoff.** `realChatApiClient.ts` đổi `limit` thành `pageSize`, giữ `afterSeq` và `nextSeq` là chuỗi. Guest handoff gửi body vắng hoặc `{}`. Probe `limit` và `{reason}` đều trả `400 VALIDATION_ERROR`.
- **STOMP và backfill.** Giữ native CONNECT `Authorization: Guest …` hoặc `Bearer …`. Dùng `/user/queue/conversations/{id}/messages` đúng owner/assignee và `/user/queue/staff-events` khi dùng subscription queue. `MESSAGE_CREATED` có đúng năm field và dùng làm tín hiệu đọc REST. Dùng `BigInt` khi so sequence. Sau merge thành công mới lưu cursor, dedup theo `messageId`. Kiểm reconnect nhiều trang và race giữa backfill với notification mới. Giữ `X-Request-ID` và mã lỗi từ Backend khi handling.
- **Staff.** Ánh xạ `staffId/accessToken` từ login. Queue hỗ trợ `page/pageSize`, trả WAITING_AGENT chưa gán. Dùng kết quả claim để giữ hội thoại đang phục vụ trong UI, rồi gửi reply theo route Staff. Bearer không dùng được cho Guest History. Cần ranh giới UI rõ khi dữ liệu hội thoại cũ chưa tải được.
- **Admin.** List qua `/api/v1/admin/products` và `/api/v1/admin/faqs`. POST/PATCH chỉ gửi field OpenAPI hỗ trợ. Product PATCH bỏ `sku`, `code` và `priceVnd`, giá dùng decimal string. FAQ bỏ `intent/title/keywords`. Dùng `isActive` cho activate/deactivate. Public catalog tìm với `q`.
- **Lỗi HTTP.** Giữ `UNAUTHENTICATED`, `CLAIM_CONFLICT`, `IDEMPOTENCY_CONFLICT` và các mã Backend khác cùng `requestId` thật. Chỉ tạo correlation ID local cho lỗi client chưa có response server.

[OpenAPI](openapi.yaml) · [API contract](api-contract.md) · [Auth/state](auth-state-contract.md) · [Realtime](realtime-contract.md)

## Checklist cho Bảo

- Bàn giao commit FastAPI, phiên bản Python, dependency lock hoặc requirements, vị trí và checksum artifact PhoBERT, cách khởi động và origin loopback. Cung cấp `modelVersion` thực, nonblank, tối đa 40 ký tự, để đăng ký trước demo.
- Đối chiếu `POST /v1/analyze` với request ví dụ `{"text":"Giá RT-DT-001 là bao nhiêu?"}`. Response mẫu minh họa `{"intent":"PRODUCT_INFO","confidence":0.95,"modelVersion":"<actual-version>","entities":[{"type":"PRODUCT","text":"RT-DT-001"}]}`.
- Xác nhận 11 nhãn `COMPLAINT`, `FALLBACK`, `GREETING`, `ORDER_STATUS`, `PAYMENT_INFO`, `PRODUCT_COMPARISON`, `PRODUCT_INFO`, `PRODUCT_RECOMMENDATION`, `PROMOTION`, `RETURN_REFUND`, `SHIPPING_INFO`. `entities` là mảng, có thể rỗng. Dùng `PRODUCT/COLOR`, giữ nguyên text và thứ tự của input.
- Gửi confidence dạng JSON number trong [0,1] và có thể lưu chính xác vào `NUMERIC(6,5)`. Xác minh thời gian phản hồi theo policy Backend, hành vi khi model chưa ready, 503 và timeout. Giữ threshold demo theo cấu hình đã duyệt. Những ca stub đã thực thi chỉ xác minh Backend xử lý đầu vào có kiểm soát.

[ML contract](ml-contract.md) · [BE-18 client](BE-18-ml-client-decisions.md) · [BE-26 fallback](BE-26-ml-fallback-decisions.md)

## Quyết định còn mở

**Staff History REST** chưa có. Staff UI hiện gọi Guest History bằng Bearer nên màn hình không lấy được nội dung trước claim hoặc sau reload. **Conversation State REST** cũng chưa có. Guest nhận được kết quả handoff khi bấm nút, nhưng refresh hoặc AI tự handoff sẽ thiếu nguồn REST để đọc lại state hiện tại. A07/A08 qua HTTP và STOMP chứng minh claim/reply và Guest recovery trong phiên. Dũng cần chốt một demo giới hạn trong phiên sau khi Frontend sửa, hoặc duyệt riêng hai endpoint nếu lịch sử Staff và phục hồi state là tiêu chí bắt buộc.

Guest session còn thiếu quota riêng. HTTPS/WSS public và proxy trust nằm ngoài lượt local. React real mode, live FastAPI/PhoBERT, ảnh UI và video vẫn chưa chạy.

## AI Usage Log

Codex đối chiếu source React đúng SHA với REST, Auth, Realtime và ML contract đã duyệt. Tái sử dụng công cụ PostgreSQL/Flyway BE-43, viết adapter HTTP/STOMP và fixture thuần local cho Level A. Kết luận dùng XML, response, frame và kết quả SQL thực tế. Project Owner giữ quyết định về phạm vi E2E, thay đổi contract, ACL và giao phần BE-44.
