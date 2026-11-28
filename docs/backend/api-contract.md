# BE-03 — REST API Contract và OpenAPI

**Trạng thái.** BE-13 triển khai khởi tạo Guest session, BE-14 xác nhận authentication và ownership cho Guest demo, BE-15 triển khai gửi CUSTOMER message và BE-16 triển khai semantic retry. Các endpoint và policy ghi `Proposed` hoặc `Pending` giữ trạng thái riêng.

## 1. Purpose and Scope

Hợp đồng REST cho Frontend/Backend phát triển độc lập, gồm [openapi.yaml](openapi.yaml). Có **21 operation (method + path), 18 path, 19 operation phục vụ P0 và 2 P1**, thuộc 8 nhóm. Priority của supporting endpoint thể hiện FR nó phục vụ, không biến endpoint Proposed thành một FR/P0 mới.

Nguồn đã đối chiếu: [README](../../README.md), [BE-01](BE-01-requirements-review.md) tại ba27c15, [BE-02](auth-state-contract.md) tại 6c24a8e; SRS/SDD v2.0 `../Đặc tả Bài Toán.docx` (đường dẫn tính từ repo root), §4/5/7/8/11; `../AI_Chatbot_PostgreSQL_Package.zip` (DDL/Design/seed); WBS tại root có tên `Đặc tả Bài Toán.docx` nhưng nội dung kế hoạch Backend, cùng `AI_Chatbot_Backend_Lo_Trinh_Trien_Khai_Chi_Tiet.docx`. Nguồn không đổi so với hash trong BE-01. Chưa có PDF để đối chiếu; không nói đã đọc PDF.

Frontend đang hoạt động không có ở working tree/main/feature/backend. Đã đọc tham khảo 7 file API/types/config từ **origin/archive/old-code tại a2f01371a6780d447173ef27f3b4edf845ad078e**; đây là archive, không phải quyết định hiện hành. Không checkout hoặc sửa Frontend. Hai DOCX untracked của người dùng giữ nguyên; không đưa vào commit.

Ngoài phạm vi: Controller/Service/Entity/Repository/Spring Security, chạy SQL, Swagger UI/Springdoc, ML /predict chi tiết và STOMP destinations/event payload. Không thêm API close/cancel vì actor policy Pending; không tự đổi schema hoặc tài liệu BE-01/02.

Quy ước **Confirmed** là nội dung business rule có căn cứ SRS/BE-01/02, không chứng minh phần mềm đã chạy. **Proposed** là phương án wire contract/endpoint đề xuất; **Pending** là quyết định chưa có bằng chứng duyệt. OpenAPI và commit không tự phê duyệt các phương án này.

## 2. API Design Conventions

| Nội dung | Quy ước thiết kế |
| --- | --- |
| Base path/version | /api/v1; URL local http://localhost:8080/api/v1 chỉ tham khảo. Breaking change sau duyệt cần version/review; không tự thêm alias tương thích archive. |
| Resource/method | Plural nouns, lower-case hyphenated actions; GET read-only, POST create/action, PATCH update/deactivate. Không DELETE vì chỉ có yêu cầu ngừng hiển thị/vô hiệu; không hard-delete/cascade. |
| JSON/DTO | camelCase; response resource DTO trực tiếp, list dùng collection + pagination. additionalProperties=false cho DTO, không trả JPA entity/hashes/session internals. attributes là JSON object đã được Data kiểm tra public fields. |
| UUID | Canonical lowercase hyphenated UUID, server sinh resource IDs; client sinh clientMessageId một lần cho lần gửi. UUID không phải bằng chứng quyền. |
| Time | ISO 8601 RFC3339 UTC kết thúc Z. createdAt/updatedAt server quản lý. Thời gian trong ví dụ là fixture, không phải đo đạc hoặc TTL đã duyệt. |
| Sequence/tiền | D03-02 xác nhận sequenceNo là chuỗi thập phân trong CUSTOMER ACK của Guest demo. Các trường sequence khác, cursor và price/minPrice/maxPrice giữ proposal tương ứng trong từng operation. |
| Content negotiation | Accept: application/json; body có Content-Type: application/json; sai media type 415, JSON sai cấu trúc/duplicate key/unknown field 400. GET không body. JSON response kể cả lỗi; không dùng 204 trong profile này. |
| Request ID | Proposed X-Request-ID UUID hợp lệ hoặc server sinh khi thiếu; response header và error body cùng requestId. Invalid ID 400 với ID server mới; ID không chứa payload/secret và không làm dedup key. |
| Cache/security | Cache-Control: no-store cho profile demo; không raw token/hash/password trong log/DTO, ngoại lệ raw Guest token chỉ response tạo phiên, CSRF bootstrap trả token kỹ thuật. Public deployment HTTPS; secrets trong ví dụ đều vô hiệu. |
| Null/PATCH | Field omitted PATCH giữ nguyên; null chỉ xóa category/price/stockQty. NULL price/stock nghĩa unknown, 0 là giá/stock thật bằng 0. Boolean/name/SKU/FAQ fields không null; object attributes không null; patch {} sai 400. |
| Paging/filtering — Proposed | History afterSeq exclusive; list khác page 0-based/pageSize, default 50/max100 đều Pending D03-04. Không tự thêm sort động, semantic search hoặc filter JSON tùy ý. |
| Defaults/normalization | Product create thiếu category/price/stockQty -> null, attributes -> {}, isActive -> true; FAQ isActive -> true theo SQL. Trim SKU/name/category/FAQ/email theo profile trước validation; giữ nguyên password và message content. SKU uniqueness case-sensitive theo DDL, email unique LOWER(email). |
| Concurrency | Không tự thêm ETag/version column hoặc cam kết chống lost-update Admin khi schema chưa có policy; D03-07 ghi rõ. Side effect đã commit không được báo như chưa lưu chỉ vì ML/WS lỗi sau ACK. |


Quy ước serialization dựa trên OpenAPI 3.1.0. Kiểu int64 có thể vượt miền số nguyên chính xác của client dùng binary64. BE-15 dùng chuỗi thập phân cho CUSTOMER ACK và giữ cột BIGINT. [OpenAPI 3.1.0](https://spec.openapis.org/oas/v3.1.0.html) · [Registry int64](https://spec.openapis.org/registry/format/int64)

## 3. Authentication and Authorization

**Guest REST demo đã duyệt trong BE-14:** Nhận một `Authorization: Guest <opaque-token>`. Chỉ scheme `Guest` không phân biệt hoa thường. OpenAPI dùng `apiKey` để mô tả custom header. TTL demo đã duyệt trong BE-12 là `PT2H`. `BrowserSession`, cookie name `chatSession` và `X-CSRF-TOKEN` của Staff/Admin tiếp tục thuộc D02-04/07.

Một security object chứa BrowserSession + CsrfToken là **AND**; history có hai object GuestAuth hoặc BrowserSession là **OR**, nhưng OAS không biểu diễn được thứ tự credential: với protected operation, Guest header hiện diện thì chỉ dùng Guest, sai không fallback cookie, không cộng hai principal. Public operation không cấp quyền riêng vì credential đi kèm. Login dùng pre-auth cookie + matching CSRF, protected cookie operations phải có STAFF/ADMIN active chứ không chỉ cookie tồn tại. Login/logout/me không nhận Guest header để nâng quyền.

Profile cookie: C-01 bootstrap cùng origin tạo/lấy CSRF-bound browser session; C-02 login rotate session/cookie; C-04 xác nhận identity hiện hành; C-03 invalidate cookie/server session. Khi session rotation đổi CSRF, FE bootstrap lại trước mutation. Cookie HttpOnly/Secure khi public/SameSite policy theo BE-02; FE dùng credentials include khi deployment cần, CORS allowlist/CSRF không tắt toàn cục. Đây là supporting endpoints Proposed, không thêm public registration/refresh JWT/reset-password.

Guest đọc/gửi/handoff chỉ khi `conversation.customer_session_id` khớp session ID đã xác thực. Contract lỗi Guest REST demo đã duyệt:

| Trường hợp Guest | Kết quả |
| --- | --- |
| Token thiếu hoặc không hợp lệ | `401 UNAUTHENTICATED` và `WWW-Authenticate: Guest` |
| Token hết hạn | `401 SESSION_EXPIRED` và `WWW-Authenticate: Guest` |
| Conversation sai owner hoặc không tồn tại | Cùng `404 NOT_FOUND` |
| UUID conversation không hợp lệ sau xác thực | `400 VALIDATION_ERROR` |
| Database lookup không khả dụng | `503 SERVICE_UNAVAILABLE` |

Error giữ `{code, message, requestId, details}` cùng `X-Request-ID` và `Cache-Control: no-store`. Nhánh Staff/Admin của history, assignment, CLOSED history, state conflict và CORS thuộc quyết định riêng. Phê duyệt này áp dụng cho Guest Backend demo.

Không có browser role nào được quyền gọi ML worker/internal /predict. REST không định nghĩa chi tiết WS auth/SUBSCRIBE hoặc events trong BE-03; tham chiếu BE-02 và task BE-05.

## 4. Endpoint Inventory

| API ID | Nhóm | Method/path (sau /api/v1) | Priority phục vụ | Actor | Nguồn/trạng thái |
| --- | --- | --- | --- | --- | --- |
| A-01 | A | POST /guest-sessions | P0 | Anonymous, Guest | Specified baseline; DTO Proposed |
| B-01 | B | POST /conversations/{conversationId}/messages | P0 | Guest | Specified baseline; DTO Proposed |
| B-02 | B | GET /conversations/{conversationId}/messages | P0 | Guest, STAFF, ADMIN | Specified baseline; DTO Proposed |
| B-03 | B | GET /conversations/{conversationId} | P0 | Guest, STAFF, ADMIN | Proposed support; không tạo FR/P0 mới |
| B-04 | B | POST /conversations/{conversationId}/handoff | P0 | Guest | Specified baseline; DTO Proposed |
| C-01 | C | GET /auth/csrf | P0 | Anonymous, STAFF, ADMIN | Proposed support, phụ thuộc D02-04/07 |
| C-02 | C | POST /auth/login | P0 | Anonymous, STAFF, ADMIN | Proposed support; không chốt token policy |
| C-03 | C | POST /auth/logout | P0 | STAFF, ADMIN | Proposed support |
| C-04 | C | GET /auth/me | P0 | STAFF, ADMIN | Proposed support |
| D-01 | D | GET /staff/queue | P0 | STAFF, ADMIN | Specified baseline; DTO Proposed |
| D-02 | D | POST /staff/conversations/{conversationId}/claim | P0 | STAFF, ADMIN | Specified baseline; DTO Proposed |
| D-03 | D | POST /staff/conversations/{conversationId}/messages | P0 | STAFF | Specified baseline; DTO Proposed |
| E-01 | E | GET /products | P0 | Anonymous, Guest, STAFF, ADMIN | Specified baseline; DTO Proposed |
| F-01 | F | GET /admin/products | P0 | ADMIN | Proposed route/projection supporting FR-14 |
| F-02 | F | POST /admin/products | P0 | ADMIN | Specified baseline; DTO Proposed |
| F-03 | F | PATCH /admin/products/{productId} | P0 | ADMIN | Specified baseline; DTO Proposed |
| G-01 | G | GET /admin/faqs | P0 | ADMIN | Specified baseline; DTO Proposed |
| G-02 | G | POST /admin/faqs | P0 | ADMIN | Specified baseline; DTO Proposed |
| G-03 | G | PATCH /admin/faqs/{faqId} | P0 | ADMIN | Specified baseline; DTO Proposed |
| H-01 | H | POST /staff/conversations/{conversationId}/return-to-bot | P1 | STAFF, ADMIN | Specified baseline; DTO Proposed |
| H-02 | H | GET /admin/statistics | P1 | ADMIN | Proposed optional endpoint |


F-03/G-03 nhận `{isActive:false}` để vô hiệu, không có endpoint DELETE hoặc deactivate riêng. B-03/C-01..C-04/F-01 và H-02 có route Proposed được giải thích tại từng mục; chúng không bổ sung FR/P0 mới. H-01/H-02 là P1, chưa bật chỉ vì có paths trong YAML. FR-13 phần close/cancel chưa đủ policy nên chưa có route — không khẳng định H-01 bao phủ toàn FR-13.

## 5. Detailed API Specifications

### A-01 — Khởi tạo Guest Session và conversation

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | A-01 / createGuestSession |
| Requirement / priority | FR-01 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Khởi tạo Guest Session và conversation |
| Method / URL | POST /api/v1/guest-sessions |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | Anonymous, Guest; security: [] |
| Authorization / ownership | Không nhận owner/conversationId của phiên cũ; không sử dụng token cũ để chuyển history. |
| Path parameters | Không có. |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Content-Type: application/json; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | EmptyRequest optional (absent hoặc {}) |
| Validation | Không body hoặc {}; field khác/null body bị từ chối. TTL không được suy từ ví dụ expiresAt. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Không cần account hoặc credential cũ. |
| Response body / statuses | GuestSession; success 201; errors 400, 415, 429, 500, 503 |
| Business rules | BR-07, BR-CT-07 |
| Side effects DB/state | Atomic insert customer_sessions + conversations; BOT_ACTIVE, assignee NULL, last_message_seq=0; chỉ trả raw token tại đây. |
| Error cases | 400: VALIDATION_ERROR; 415: UNSUPPORTED_MEDIA_TYPE; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-02 client storage/renew. TTL demo đã duyệt trong BE-12. |


**JSON minh họa request:** body gửi trên wire bên dưới; headers/path/query như bảng. Không phải credential thật.

```json
{}
```


**JSON response 201 — GuestSession:**

```json
{
  "sessionToken": "example-only-not-a-valid-guest-token",
  "conversationId": "00000001-1111-4111-8111-000000000001",
  "status": "BOT_ACTIVE",
  "createdAt": "2026-11-24T08:00:00Z",
  "expiresAt": "2026-11-24T10:00:00Z"
}
```


### B-01 — Lưu CUSTOMER message và ACK bền vững

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | B-01 / sendCustomerMessage |
| Requirement / priority | FR-02, FR-03, FR-17, FR-18, FR-19 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Lưu CUSTOMER message và ACK bền vững |
| Method / URL | POST /api/v1/conversations/{conversationId}/messages |
| Trạng thái | BE-15 triển khai Guest POST và DTO ACK. BE-16 triển khai replay. |
| Actor / authentication | Guest; security: [{"GuestAuth": []}] |
| Authorization / ownership | Guest đúng owner với token còn hiệu lực. CLOSED cho phép replay theo D02-12. |
| Path parameters | conversationId (required) — {"$ref": "#/components/schemas/Uuid"} |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Content-Type: application/json; Authorization: Guest example-only-not-a-valid-guest-token; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | CustomerMessageInput required |
| Validation | Chỉ nhận UUID clientMessageId và content UTF-8. Content sau decode dài 1–4.000 Unicode scalar values, chứa ít nhất một ký tự ngoài Unicode White_Space, loại NUL và surrogate đơn lẻ. Giữ nguyên content hợp lệ. Query fields, JSON duplicate key, field thừa hoặc JSON trailing token trả 400. |
| Preconditions | Khóa conversation theo owner trước lookup. Kiểm state trên row đã khóa khi key chưa tồn tại. |
| Response body / statuses | CustomerMessageAck. HTTP 201 sau insert commit. HTTP 200 replay cùng DTO của message đã lưu. Lỗi 400, 401, 404, 409, 415, 500 hoặc 503. |
| Business rules | BR-06, BR-07, BR-08, BR-CT-05, BR-CT-07 |
| Side effects DB/state | Key mới cập nhật counter và insert CUSTOMER atomically. Replay và conflict giữ nguyên message, counter và state. Chỉ message mới đã commit đủ điều kiện cho downstream trong task sau. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 404: NOT_FOUND; 409: IDEMPOTENCY_CONFLICT/CONVERSATION_CLOSED; 415: UNSUPPORTED_MEDIA_TYPE; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Quyết định | D02-01, D02-11, D03-02 và D03-03 Guest giữ nguyên. D02-12 xác nhận Guest B-01 có thể replay trên CLOSED. |


**JSON minh họa request:** body gửi trên wire bên dưới; headers/path/query như bảng. Không phải credential thật.

```json
{
  "clientMessageId": "00000003-1111-4111-8111-000000000003",
  "content": "Shop có tai nghe Bluetooth dưới 300k không?"
}
```


**JSON response 201 — Message:**

```json
{
  "messageId": "00000002-1111-4111-8111-000000000002",
  "conversationId": "00000001-1111-4111-8111-000000000001",
  "clientMessageId": "00000003-1111-4111-8111-000000000003",
  "sequenceNo": "1",
  "senderType": "CUSTOMER",
  "content": "Shop có tai nghe Bluetooth dưới 300k không?",
  "repliedToMessageId": null,
  "createdAt": "2026-11-24T08:00:00Z"
}
```


**Payload hoặc sender khác với key đã lưu — HTTP 409**

```json
{
  "code": "IDEMPOTENCY_CONFLICT",
  "message": "clientMessageId đã được sử dụng",
  "requestId": "00000007-1111-4111-8111-000000000007",
  "details": {}
}
```

**Replay 200 cho cùng key và payload của CUSTOMER**

```json
{
  "messageId": "00000002-1111-4111-8111-000000000002",
  "conversationId": "00000001-1111-4111-8111-000000000001",
  "clientMessageId": "00000003-1111-4111-8111-000000000003",
  "sequenceNo": "1",
  "senderType": "CUSTOMER",
  "content": "Shop có tai nghe Bluetooth dưới 300k không?",
  "repliedToMessageId": null,
  "createdAt": "2026-11-24T08:00:00Z"
}
```


### B-02 — Lấy history/backfill theo exclusive sequence cursor

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | B-02 / getConversationMessages |
| Requirement / priority | FR-04, FR-03, FR-09 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Lấy history/backfill theo exclusive sequence cursor |
| Method / URL | GET /api/v1/conversations/{conversationId}/messages |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | Guest, STAFF, ADMIN; security: [{"GuestAuth": []}, {"BrowserSession": []}] |
| Authorization / ownership | Guest owner; STAFF được giao (CLOSED history theo policy); ADMIN có quyền đọc theo BE-02. Cookie không cộng quyền cho Guest header. |
| Path parameters | conversationId (required) — {"$ref": "#/components/schemas/Uuid"} |
| Query parameters | afterSeq (optional) — Exclusive cursor, mặc định 0; server kiểm miền BIGINT.; pageSize (optional) — Proposed default 50/max 100, Pending D03-04. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Authorization: Guest example-only-not-a-valid-guest-token; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | Không body; GET không gửi JSON body |
| Validation | afterSeq decimal 0..BIGINT_MAX; pageSize 1..100 candidate. Seq tăng dần; nextSeq là seq cuối trang hoặc echo afterSeq nếu rỗng; hasMore cho dữ liệu đã thấy lúc query. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Credential và scope hợp lệ, kể cả mỗi lần backfill. |
| Response body / statuses | History; success 200; errors 400, 401, 403, 404, 429, 500, 503 |
| Business rules | BR-07, BR-CT-07 |
| Side effects DB/state | Read-only; không reopen/renew hoặc thay assignment. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN; 404: NOT_FOUND; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-11 Staff/CLOSED history, D03-02, D03-04 |


**JSON minh họa request:** metadata HTTP để dễ review, không phải JSON body gửi lên server.

```json
{
  "headers": {
    "Accept": "application/json",
    "X-Request-ID": "00000007-1111-4111-8111-000000000007",
    "Authorization": "Guest example-only-not-a-valid-guest-token"
  },
  "path": {
    "conversationId": "00000001-1111-4111-8111-000000000001"
  },
  "query": {
    "afterSeq": "0",
    "pageSize": 50
  }
}
```


**JSON response 200 — History:**

```json
{
  "messages": [
    {
      "messageId": "00000002-1111-4111-8111-000000000002",
      "conversationId": "00000001-1111-4111-8111-000000000001",
      "clientMessageId": "00000003-1111-4111-8111-000000000003",
      "sequenceNo": "1",
      "senderType": "CUSTOMER",
      "content": "Shop có tai nghe Bluetooth dưới 300k không?",
      "repliedToMessageId": null,
      "createdAt": "2026-11-24T08:00:00Z"
    }
  ],
  "nextSeq": "1",
  "hasMore": false
}
```


### B-03 — Đọc trạng thái để reconcile handoff/claim/reconnect

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | B-03 / getConversation |
| Requirement / priority | FR-04, FR-10, FR-11, FR-12 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Đọc trạng thái để reconcile handoff/claim/reconnect |
| Method / URL | GET /api/v1/conversations/{conversationId} |
| Trạng thái | Proposed support; không tạo FR/P0 mới; toàn bộ DTO draft Proposed |
| Actor / authentication | Guest, STAFF, ADMIN; security: [{"GuestAuth": []}, {"BrowserSession": []}] |
| Authorization / ownership | Cùng resource ACL với history, không mở quyền Staff chưa claim; Admin read được phép theo BE-02. |
| Path parameters | conversationId (required) — {"$ref": "#/components/schemas/Uuid"} |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Authorization: Guest example-only-not-a-valid-guest-token; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | Không body; GET không gửi JSON body |
| Validation | UUID path; projection state/seq/timestamps và assignedToMe server-computed, Guest luôn false. Admin có quyền đọc có thể reconcile claim của chính mình bằng boolean này, không tự cấp quyền reply. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Có quyền đọc conversation. |
| Response body / statuses | Conversation; success 200; errors 400, 401, 403, 404, 429, 500, 503 |
| Business rules | BR-07, BR-08, BR-CT-07 |
| Side effects DB/state | Read-only; không trả token/hash/customerSessionId hoặc thông tin queue khác. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN; 404: NOT_FOUND; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-11 Staff/CLOSED history, D03-01, D03-02 |


**JSON minh họa request:** metadata HTTP để dễ review, không phải JSON body gửi lên server.

```json
{
  "headers": {
    "Accept": "application/json",
    "X-Request-ID": "00000007-1111-4111-8111-000000000007",
    "Authorization": "Guest example-only-not-a-valid-guest-token"
  },
  "path": {
    "conversationId": "00000001-1111-4111-8111-000000000001"
  },
  "query": {}
}
```


**JSON response 200 — Conversation:**

```json
{
  "conversationId": "00000001-1111-4111-8111-000000000001",
  "status": "BOT_ACTIVE",
  "lastMessageSeq": "0",
  "assignedToMe": false,
  "createdAt": "2026-11-24T08:00:00Z",
  "updatedAt": "2026-11-24T08:00:00Z"
}
```


### B-04 — Yêu cầu người thật, xác nhận xử lý hỗ trợ bất đồng bộ

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | B-04 / requestHandoff |
| Requirement / priority | FR-10 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Yêu cầu người thật, xác nhận xử lý hỗ trợ bất đồng bộ |
| Method / URL | POST /api/v1/conversations/{conversationId}/handoff |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | Guest; security: [{"GuestAuth": []}] |
| Authorization / ownership | Guest owner; BOT_ACTIVE chuyển WAITING_AGENT; WAITING_AGENT retry không tạo thêm event. |
| Path parameters | conversationId (required) — {"$ref": "#/components/schemas/Uuid"} |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Content-Type: application/json; Authorization: Guest example-only-not-a-valid-guest-token; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | EmptyRequest optional (absent hoặc {}) |
| Validation | Không body hoặc {}; duplicate waiting trả 202 cùng state, không lặp REQUESTED/notice; state khác 409. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Không AGENT_ACTIVE/CLOSED; không cho client đặt reason/staffId/status. |
| Response body / statuses | Handoff; success 202; errors 400, 401, 403, 404, 409, 415, 429, 500, 503 |
| Business rules | BR-03, BR-05, BR-07, BR-CT-03, BR-CT-04 |
| Side effects DB/state | State + REQUESTED/lý do hệ thống cùng commit; assignee NULL; dừng auto-reply. 202 sau commit nghĩa là yêu cầu hỗ trợ chờ Agent, không nghĩa DB chưa lưu. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN; 404: NOT_FOUND; 409: INVALID_TRANSITION/CONVERSATION_CLOSED; 415: UNSUPPORTED_MEDIA_TYPE; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-08, D02-12 |


**JSON minh họa request:** body gửi trên wire bên dưới; headers/path/query như bảng. Không phải credential thật.

```json
{}
```


**JSON response 202 — Handoff:**

```json
{
  "status": "WAITING_AGENT"
}
```


### C-01 — Bootstrap CSRF cho profile cookie đang Proposed

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | C-01 / getCsrfToken |
| Requirement / priority | FR-11, FR-12, FR-14, FR-15 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Bootstrap CSRF cho profile cookie đang Proposed |
| Method / URL | GET /api/v1/auth/csrf |
| Trạng thái | Proposed support, phụ thuộc D02-04/07; toàn bộ DTO draft Proposed |
| Actor / authentication | Anonymous, STAFF, ADMIN; security: [] |
| Authorization / ownership | Same-origin/allowlist; tạo pre-login browser session nếu chưa có, không cấp role. Không nhận Guest header để lấy quyền Staff. |
| Path parameters | Không có. |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | Không body; GET không gửi JSON body |
| Validation | Không body/query; Cache-Control no-store; credential/cookie name chỉ là profile draft. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Profile cookie/CSRF được nhóm duyệt trước implementation. |
| Response body / statuses | CsrfBootstrap; success 200; errors 400, 403, 429, 500, 503 |
| Business rules | BR-07 |
| Side effects DB/state | Có thể tạo session kỹ thuật/pre-auth cookie; không tạo conversation/Staff account hoặc đăng nhập. |
| Error cases | 400: VALIDATION_ERROR; 403: FORBIDDEN/CSRF_INVALID; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-04, D02-06, D02-07, D03-01 |


**JSON minh họa request:** metadata HTTP để dễ review, không phải JSON body gửi lên server.

```json
{
  "headers": {
    "Accept": "application/json",
    "X-Request-ID": "00000007-1111-4111-8111-000000000007"
  },
  "path": {},
  "query": {}
}
```


**JSON response 200 — CsrfBootstrap:**

```json
{
  "csrfToken": "example-only-csrf-value",
  "headerName": "X-CSRF-TOKEN"
}
```


### C-02 — Đăng nhập STAFF/ADMIN bằng profile server session

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | C-02 / loginStaff |
| Requirement / priority | FR-11, FR-12, FR-14, FR-15 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Đăng nhập STAFF/ADMIN bằng profile server session |
| Method / URL | POST /api/v1/auth/login |
| Trạng thái | Proposed support; không chốt token policy; toàn bộ DTO draft Proposed |
| Actor / authentication | Anonymous, STAFF, ADMIN; security: [{"BrowserSession": [], "CsrfToken": []}] |
| Authorization / ownership | Pre-login BrowserSession + CSRF matching hợp lệ; account active; không role/userId/Guest header trong request. |
| Path parameters | Không có. |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Content-Type: application/json; Cookie: chatSession=example-only-browser-session; X-CSRF-TOKEN: example-only-csrf-value; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | LoginInput required |
| Validation | Email <=255 và format email; password string không rỗng, không log/trim password; lỗi account/password/inactive cùng 401 AUTHENTICATION_FAILED. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Bootstrap C-01; chuẩn hóa email trim/lowercase; password verify bằng policy được duyệt. |
| Response body / statuses | StaffIdentity; success 200; errors 400, 401, 403, 415, 429, 500, 503 |
| Business rules | BR-07 |
| Side effects DB/state | Rotate sessionId, gắn principal server; Set-Cookie mới. Không trả token JWT/name không có trong schema. Sau login bootstrap CSRF lại nếu session rotation đổi token. |
| Error cases | 400: VALIDATION_ERROR; 401: AUTHENTICATION_FAILED; 403: FORBIDDEN/CSRF_INVALID; 415: UNSUPPORTED_MEDIA_TYPE; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-04, D02-05, D02-07, D03-01 |


**JSON minh họa request:** body gửi trên wire bên dưới; headers/path/query như bảng. Không phải credential thật.

```json
{
  "email": "staff@example.invalid",
  "password": "example-only-not-a-real-password"
}
```


**JSON response 200 — StaffIdentity:**

```json
{
  "staffId": "00000004-1111-4111-8111-000000000004",
  "email": "staff@example.invalid",
  "role": "STAFF"
}
```


### C-03 — Vô hiệu phiên Staff/Admin hiện tại

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | C-03 / logoutStaff |
| Requirement / priority | FR-11, FR-12, FR-14, FR-15 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Vô hiệu phiên Staff/Admin hiện tại |
| Method / URL | POST /api/v1/auth/logout |
| Trạng thái | Proposed support; toàn bộ DTO draft Proposed |
| Actor / authentication | STAFF, ADMIN; security: [{"BrowserSession": [], "CsrfToken": []}] |
| Authorization / ownership | Session authenticated, CSRF hợp lệ; không Guest principal. |
| Path parameters | Không có. |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Content-Type: application/json; Cookie: chatSession=example-only-browser-session; X-CSRF-TOKEN: example-only-csrf-value; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | EmptyRequest optional (absent hoặc {}) |
| Validation | Không body hoặc {}; không nhận target staffId để logout người khác. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Session hiện hành còn hợp lệ; session hết hạn trả 401, client vẫn xóa local UI state. |
| Response body / statuses | Logout; success 200; errors 400, 401, 403, 415, 429, 500, 503 |
| Business rules | BR-07 |
| Side effects DB/state | Invalidate server session + expire cookie, ngừng socket liên quan; không tự close/return/reassign conversation. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN/CSRF_INVALID; 415: UNSUPPORTED_MEDIA_TYPE; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-04, D02-07, D02-10, D03-01 |


**JSON minh họa request:** body gửi trên wire bên dưới; headers/path/query như bảng. Không phải credential thật.

```json
{}
```


**JSON response 200 — Logout:**

```json
{
  "loggedOut": true
}
```


### C-04 — Đọc principal Staff/Admin để khôi phục UI sau refresh

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | C-04 / getCurrentStaff |
| Requirement / priority | FR-11, FR-12, FR-14, FR-15 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Đọc principal Staff/Admin để khôi phục UI sau refresh |
| Method / URL | GET /api/v1/auth/me |
| Trạng thái | Proposed support; toàn bộ DTO draft Proposed |
| Actor / authentication | STAFF, ADMIN; security: [{"BrowserSession": []}] |
| Authorization / ownership | Session authenticated và account/role hiện hành còn hợp lệ. |
| Path parameters | Không có. |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Cookie: chatSession=example-only-browser-session; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | Không body; GET không gửi JSON body |
| Validation | Không body/query; không trả password_hash hoặc raw sessionId. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Không dùng role từ localStorage làm quyền. |
| Response body / statuses | StaffIdentity; success 200; errors 400, 401, 403, 429, 500, 503 |
| Business rules | BR-07 |
| Side effects DB/state | Read-only identity; session idle sliding nếu có vẫn Pending, không renew Guest. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-04, D03-01 |


**JSON minh họa request:** metadata HTTP để dễ review, không phải JSON body gửi lên server.

```json
{
  "headers": {
    "Accept": "application/json",
    "X-Request-ID": "00000007-1111-4111-8111-000000000007",
    "Cookie": "chatSession=example-only-browser-session"
  },
  "path": {},
  "query": {}
}
```


**JSON response 200 — StaffIdentity:**

```json
{
  "staffId": "00000004-1111-4111-8111-000000000004",
  "email": "staff@example.invalid",
  "role": "STAFF"
}
```


### D-01 — Xem metadata hàng chờ hỗ trợ

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | D-01 / listStaffQueue |
| Requirement / priority | FR-11 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Xem metadata hàng chờ hỗ trợ |
| Method / URL | GET /api/v1/staff/queue |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | STAFF, ADMIN; security: [{"BrowserSession": []}] |
| Authorization / ownership | Active role có queue permission; không cấp full history trước claim. |
| Path parameters | Không có. |
| Query parameters | page (optional) — {"type": "integer", "minimum": 0, "maximum": 2147483647, "default": 0}; pageSize (optional) — Proposed default 50/max 100, Pending D03-04. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Cookie: chatSession=example-only-browser-session; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | Không body; GET không gửi JSON body |
| Validation | page/pageSize hợp lệ; candidate order createdAt ASC, conversationId ASC; không cam kết FIFO theo thời điểm handoff. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Queue ACL theo BE-02 A-07. |
| Response body / statuses | QueuePage; success 200; errors 400, 401, 403, 429, 500, 503 |
| Business rules | BR-07, BR-CT-07 |
| Side effects DB/state | Read-only; chỉ WAITING_AGENT, metadata tối thiểu, không content/token. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-08, D03-04 |


**JSON minh họa request:** metadata HTTP để dễ review, không phải JSON body gửi lên server.

```json
{
  "headers": {
    "Accept": "application/json",
    "X-Request-ID": "00000007-1111-4111-8111-000000000007",
    "Cookie": "chatSession=example-only-browser-session"
  },
  "path": {},
  "query": {
    "page": 0,
    "pageSize": 50
  }
}
```


**JSON response 200 — QueuePage:**

```json
{
  "conversations": [
    {
      "conversationId": "00000001-1111-4111-8111-000000000001",
      "status": "WAITING_AGENT",
      "createdAt": "2026-11-24T08:00:00Z",
      "updatedAt": "2026-11-24T08:00:00Z"
    }
  ],
  "page": 0,
  "pageSize": 50,
  "hasMore": false
}
```


### D-02 — Nhận hội thoại bằng transition nguyên tử

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | D-02 / claimConversation |
| Requirement / priority | FR-11 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Nhận hội thoại bằng transition nguyên tử |
| Method / URL | POST /api/v1/staff/conversations/{conversationId}/claim |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | STAFF, ADMIN; security: [{"BrowserSession": [], "CsrfToken": []}] |
| Authorization / ownership | Staff active có claim permission; Admin claim phải qua Pending D02-08 trước khi bật, không tự có Admin reply. |
| Path parameters | conversationId (required) — {"$ref": "#/components/schemas/Uuid"} |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Content-Type: application/json; Cookie: chatSession=example-only-browser-session; X-CSRF-TOKEN: example-only-csrf-value; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | EmptyRequest optional (absent hoặc {}) |
| Validation | Không nhận staffId/status từ client; hai agent chỉ một 200, bên kia 409 CLAIM_CONFLICT; retry winner cũng 409, dùng B-03/history reconcile. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | WAITING_AGENT; role/queue scope hợp lệ. |
| Response body / statuses | Claim; success 200; errors 400, 401, 403, 404, 409, 415, 429, 500, 503 |
| Business rules | BR-05, BR-07, BR-CT-04 |
| Side effects DB/state | Atomic state AGENT_ACTIVE + assigned principal.staffId + CLAIMED; không chỉ đổi state thiếu audit; không phát event trước commit. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN/CSRF_INVALID; 404: NOT_FOUND; 409: CLAIM_CONFLICT; 415: UNSUPPORTED_MEDIA_TYPE; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-04, D02-08, D02-13 |


**JSON minh họa request:** body gửi trên wire bên dưới; headers/path/query như bảng. Không phải credential thật.

```json
{}
```


**JSON response 200 — Claim:**

```json
{
  "conversationId": "00000001-1111-4111-8111-000000000001",
  "status": "AGENT_ACTIVE",
  "lastMessageSeq": "0",
  "assignedToMe": true,
  "createdAt": "2026-11-24T08:00:00Z",
  "updatedAt": "2026-11-24T08:00:00Z",
  "assignedStaffId": "00000004-1111-4111-8111-000000000004"
}
```


### D-03 — Lưu STAFF message và ACK bền vững

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | D-03 / sendStaffMessage |
| Requirement / priority | FR-12, FR-03, FR-17 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Lưu STAFF message và ACK bền vững |
| Method / URL | POST /api/v1/staff/conversations/{conversationId}/messages |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | STAFF; security: [{"BrowserSession": [], "CsrfToken": []}] |
| Authorization / ownership | Active STAFF đúng assigned_staff_id, AGENT_ACTIVE; ADMIN reply vẫn Pending và bị từ chối. |
| Path parameters | conversationId (required) — {"$ref": "#/components/schemas/Uuid"} |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Content-Type: application/json; Cookie: chatSession=example-only-browser-session; X-CSRF-TOKEN: example-only-csrf-value; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | MessageInput required |
| Validation | UUID clientMessageId; content raw nonblank, candidate 4000 Unicode scalars; reject unknown fields; same key/content/sender replay 200, khác payload/sender 409. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | ACL/state được kiểm lại trong transaction; không client senderType/role/owner. |
| Response body / statuses | Message; success 201, 200; errors 400, 401, 403, 404, 409, 415, 429, 500, 503 |
| Business rules | BR-06, BR-07, BR-08, BR-CT-05, BR-CT-07 |
| Side effects DB/state | Atomic conversation counter + message; event/dispatch sau commit. Replay không tăng seq hoặc dispatch ML lại. Server gắn sender_staff_user_id từ principal; không tự đổi assignment. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN/CSRF_INVALID; 404: NOT_FOUND; 409: IDEMPOTENCY_CONFLICT/CONVERSATION_CLOSED; 415: UNSUPPORTED_MEDIA_TYPE; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-04, D02-12, D03-02, D03-03 |


**JSON minh họa request:** body gửi trên wire bên dưới; headers/path/query như bảng. Không phải credential thật.

```json
{
  "clientMessageId": "00000003-1111-4111-8111-000000000003",
  "content": "Shop có tai nghe Bluetooth dưới 300k không?"
}
```


**JSON response 201 — Message:**

```json
{
  "messageId": "00000002-1111-4111-8111-000000000002",
  "conversationId": "00000001-1111-4111-8111-000000000001",
  "clientMessageId": "00000003-1111-4111-8111-000000000003",
  "sequenceNo": "1",
  "senderType": "STAFF",
  "content": "Shop có tai nghe Bluetooth dưới 300k không?",
  "repliedToMessageId": null,
  "createdAt": "2026-11-24T08:00:00Z"
}
```


**Replay 200 (giữ nguyên ID/sequence/content):**

```json
{
  "messageId": "00000002-1111-4111-8111-000000000002",
  "conversationId": "00000001-1111-4111-8111-000000000001",
  "clientMessageId": "00000003-1111-4111-8111-000000000003",
  "sequenceNo": "1",
  "senderType": "STAFF",
  "content": "Shop có tai nghe Bluetooth dưới 300k không?",
  "repliedToMessageId": null,
  "createdAt": "2026-11-24T08:00:00Z"
}
```


### E-01 — Tra cứu catalog sản phẩm active

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | E-01 / listPublicProducts |
| Requirement / priority | FR-07 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Tra cứu catalog sản phẩm active |
| Method / URL | GET /api/v1/products |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | Anonymous, Guest, STAFF, ADMIN; security: [] |
| Authorization / ownership | Proposed public active-only projection theo BE-02 A-15; không có admin filter isActive. |
| Path parameters | Không có. |
| Query parameters | q (optional) — Proposed substring literal, case-insensitive trong SKU/name; không diễn giải ký tự SQL wildcard.; category (optional) — Proposed exact category sau trim, vocabulary do Data duyệt.; minPrice (optional) — {"$ref": "#/components/schemas/Money"}; maxPrice (optional) — {"$ref": "#/components/schemas/Money"}; page (optional) — {"type": "integer", "minimum": 0, "maximum": 2147483647, "default": 0}; pageSize (optional) — Proposed default 50/max 100, Pending D03-04. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | Không body; GET không gửi JSON body |
| Validation | q literal substring SKU/name; exact category; minPrice <= maxPrice; price NULL bị loại khi có price filter; không query active=false. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Policy public fields/Data được duyệt. |
| Response body / statuses | PublicProductPage; success 200; errors 400, 429, 500, 503 |
| Business rules | BR-04 |
| Side effects DB/state | Read-only products; không ảnh hưởng conversation. |
| Error cases | 400: VALIDATION_ERROR; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D03-02, D03-04, D03-06 |


**JSON minh họa request:** metadata HTTP để dễ review, không phải JSON body gửi lên server.

```json
{
  "headers": {
    "Accept": "application/json",
    "X-Request-ID": "00000007-1111-4111-8111-000000000007"
  },
  "path": {},
  "query": {
    "q": "tai nghe",
    "category": "tai_nghe",
    "minPrice": "100000.00",
    "maxPrice": "300000.00",
    "page": 0,
    "pageSize": 50
  }
}
```


**JSON response 200 — PublicProductPage:**

```json
{
  "products": [
    {
      "id": "00000005-1111-4111-8111-000000000005",
      "sku": "DEMO-HEADPHONE-01",
      "name": "Tai nghe Bluetooth Demo A",
      "category": "tai_nghe",
      "price": "249000.00",
      "stockQty": 12,
      "attributes": {
        "connection": "bluetooth"
      },
      "isActive": true,
      "createdAt": "2026-11-24T08:00:00Z",
      "updatedAt": "2026-11-24T08:00:00Z"
    }
  ],
  "page": 0,
  "pageSize": 50,
  "hasMore": false
}
```


### F-01 — Danh sách quản trị Product

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | F-01 / listAdminProducts |
| Requirement / priority | FR-14 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Danh sách quản trị Product |
| Method / URL | GET /api/v1/admin/products |
| Trạng thái | Proposed route/projection supporting FR-14; toàn bộ DTO draft Proposed |
| Actor / authentication | ADMIN; security: [{"BrowserSession": []}] |
| Authorization / ownership | Active ADMIN; không dùng public list thay danh sách inactive. |
| Path parameters | Không có. |
| Query parameters | q (optional) — Proposed substring literal, case-insensitive trong SKU/name; không diễn giải ký tự SQL wildcard.; category (optional) — Proposed exact category sau trim, vocabulary do Data duyệt.; isActive (optional) — Omit: cả active/inactive ở Admin; public không nhận filter này.; page (optional) — {"type": "integer", "minimum": 0, "maximum": 2147483647, "default": 0}; pageSize (optional) — Proposed default 50/max 100, Pending D03-04. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Cookie: chatSession=example-only-browser-session; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | Không body; GET không gửi JSON body |
| Validation | Filters/pageSize có miền xác định; public Guest/Staff không được đọc danh sách admin. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | ADMIN role hiện hành. |
| Response body / statuses | ProductPage; success 200; errors 400, 401, 403, 429, 500, 503 |
| Business rules | BR-04, BR-07 |
| Side effects DB/state | Read-only; omit isActive nghĩa cả active/inactive. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-04, D03-04 |


**JSON minh họa request:** metadata HTTP để dễ review, không phải JSON body gửi lên server.

```json
{
  "headers": {
    "Accept": "application/json",
    "X-Request-ID": "00000007-1111-4111-8111-000000000007",
    "Cookie": "chatSession=example-only-browser-session"
  },
  "path": {},
  "query": {
    "q": "tai nghe",
    "category": "tai_nghe",
    "isActive": true,
    "page": 0,
    "pageSize": 50
  }
}
```


**JSON response 200 — ProductPage:**

```json
{
  "products": [
    {
      "id": "00000005-1111-4111-8111-000000000005",
      "sku": "DEMO-HEADPHONE-01",
      "name": "Tai nghe Bluetooth Demo A",
      "category": "tai_nghe",
      "price": "249000.00",
      "stockQty": 12,
      "attributes": {
        "connection": "bluetooth"
      },
      "isActive": true,
      "createdAt": "2026-11-24T08:00:00Z",
      "updatedAt": "2026-11-24T08:00:00Z"
    }
  ],
  "page": 0,
  "pageSize": 50,
  "hasMore": false
}
```


### F-02 — Tạo Product

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | F-02 / createProduct |
| Requirement / priority | FR-14 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Tạo Product |
| Method / URL | POST /api/v1/admin/products |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | ADMIN; security: [{"BrowserSession": [], "CsrfToken": []}] |
| Authorization / ownership | Active ADMIN + CSRF; input/unique policy hợp lệ. |
| Path parameters | Không có. |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Content-Type: application/json; Cookie: chatSession=example-only-browser-session; X-CSRF-TOKEN: example-only-csrf-value; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | ProductCreate required |
| Validation | sku <=80, name <=255 nonblank; category <=120/null; price NUMERIC(12,2) decimal/null, stock int32 không âm/null; attributes object; SKU unique case-sensitive theo DDL. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Schema/các field nguồn dữ liệu được duyệt. |
| Response body / statuses | Product; success 201; errors 400, 401, 403, 409, 415, 429, 500, 503 |
| Business rules | BR-04, BR-07 |
| Side effects DB/state | Insert catalog/FAQ, UUID/timestamps server sinh; không tạo model/hội thoại hoặc handoff. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN/CSRF_INVALID; 409: DUPLICATE_SKU; 415: UNSUPPORTED_MEDIA_TYPE; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-04, D03-02, D03-05 |


**JSON minh họa request:** body gửi trên wire bên dưới; headers/path/query như bảng. Không phải credential thật.

```json
{
  "sku": "DEMO-HEADPHONE-01",
  "name": "Tai nghe Bluetooth Demo A",
  "category": "tai_nghe",
  "price": "249000.00",
  "stockQty": 12,
  "attributes": {
    "connection": "bluetooth"
  },
  "isActive": true
}
```


**JSON response 201 — Product:**

```json
{
  "id": "00000005-1111-4111-8111-000000000005",
  "sku": "DEMO-HEADPHONE-01",
  "name": "Tai nghe Bluetooth Demo A",
  "category": "tai_nghe",
  "price": "249000.00",
  "stockQty": 12,
  "attributes": {
    "connection": "bluetooth"
  },
  "isActive": true,
  "createdAt": "2026-11-24T08:00:00Z",
  "updatedAt": "2026-11-24T08:00:00Z"
}
```


### F-03 — Cập nhật hoặc vô hiệu Product

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | F-03 / updateProduct |
| Requirement / priority | FR-14 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Cập nhật hoặc vô hiệu Product |
| Method / URL | PATCH /api/v1/admin/products/{productId} |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | ADMIN; security: [{"BrowserSession": [], "CsrfToken": []}] |
| Authorization / ownership | Active ADMIN + CSRF; resource tồn tại. |
| Path parameters | productId (required) — {"$ref": "#/components/schemas/Uuid"} |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Content-Type: application/json; Cookie: chatSession=example-only-browser-session; X-CSRF-TOKEN: example-only-csrf-value; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | ProductPatch required |
| Validation | Omit giữ nguyên; null chỉ được phép cho category/price/stockQty của Product; null bool/name/SKU/template/intent bị từ chối. Không sửa id/timestamps/owner/role. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Ít nhất một field writable; policy source dữ liệu hợp lệ. |
| Response body / statuses | Product; success 200; errors 400, 401, 403, 404, 409, 415, 429, 500, 503 |
| Business rules | BR-04, BR-07 |
| Side effects DB/state | Chỉ update field có trong body, updated_at; isActive=false vô hiệu, không hard-delete/cascade; Bot không dùng inactive sau điểm kiểm dữ liệu được duyệt. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN/CSRF_INVALID; 404: NOT_FOUND; 409: DUPLICATE_SKU; 415: UNSUPPORTED_MEDIA_TYPE; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-04, D03-02, D03-05, D03-07 |


**JSON minh họa request:** body gửi trên wire bên dưới; headers/path/query như bảng. Không phải credential thật.

```json
{
  "isActive": false
}
```


**JSON response 200 — Product:**

```json
{
  "id": "00000005-1111-4111-8111-000000000005",
  "sku": "DEMO-HEADPHONE-01",
  "name": "Tai nghe Bluetooth Demo A",
  "category": "tai_nghe",
  "price": "249000.00",
  "stockQty": 12,
  "attributes": {
    "connection": "bluetooth"
  },
  "isActive": false,
  "createdAt": "2026-11-24T08:00:00Z",
  "updatedAt": "2026-11-24T08:00:00Z"
}
```


### G-01 — Danh sách quản trị FAQ

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | G-01 / listAdminFAQs |
| Requirement / priority | FR-15 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Danh sách quản trị FAQ |
| Method / URL | GET /api/v1/admin/faqs |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | ADMIN; security: [{"BrowserSession": []}] |
| Authorization / ownership | Active ADMIN; không dùng public list thay danh sách inactive. |
| Path parameters | Không có. |
| Query parameters | intentCode (optional) — {"$ref": "#/components/schemas/IntentCode"}; subtopic (optional) — {"type": "string", "minLength": 1, "maxLength": 80, "pattern": "\\S"}; isActive (optional) — Omit: cả active/inactive ở Admin; public không nhận filter này.; page (optional) — {"type": "integer", "minimum": 0, "maximum": 2147483647, "default": 0}; pageSize (optional) — Proposed default 50/max 100, Pending D03-04. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Cookie: chatSession=example-only-browser-session; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | Không body; GET không gửi JSON body |
| Validation | Filters/pageSize có miền xác định; public Guest/Staff không được đọc danh sách admin. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | ADMIN role hiện hành. |
| Response body / statuses | FaqPage; success 200; errors 400, 401, 403, 429, 500, 503 |
| Business rules | BR-CT-01, BR-07 |
| Side effects DB/state | Read-only; omit isActive nghĩa cả active/inactive. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-04, D03-04, D03-05 |


**JSON minh họa request:** metadata HTTP để dễ review, không phải JSON body gửi lên server.

```json
{
  "headers": {
    "Accept": "application/json",
    "X-Request-ID": "00000007-1111-4111-8111-000000000007",
    "Cookie": "chatSession=example-only-browser-session"
  },
  "path": {},
  "query": {
    "intentCode": "SHIPPING_POLICY",
    "subtopic": "SHIPPING_FEE",
    "isActive": true,
    "page": 0,
    "pageSize": 50
  }
}
```


**JSON response 200 — FaqPage:**

```json
{
  "faqs": [
    {
      "id": "00000006-1111-4111-8111-000000000006",
      "intentCode": "SHIPPING_POLICY",
      "subtopic": "SHIPPING_FEE",
      "question": "Phí giao hàng bao nhiêu?",
      "answerTemplate": "Cửa hàng demo chưa có chính sách phí được phê duyệt; vui lòng liên hệ nhân viên.",
      "isActive": true,
      "updatedAt": "2026-11-24T08:00:00Z"
    }
  ],
  "page": 0,
  "pageSize": 50,
  "hasMore": false
}
```


### G-02 — Tạo FAQ

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | G-02 / createFAQ |
| Requirement / priority | FR-15 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Tạo FAQ |
| Method / URL | POST /api/v1/admin/faqs |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | ADMIN; security: [{"BrowserSession": [], "CsrfToken": []}] |
| Authorization / ownership | Active ADMIN + CSRF; input/unique policy hợp lệ. |
| Path parameters | Không có. |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Content-Type: application/json; Cookie: chatSession=example-only-browser-session; X-CSRF-TOKEN: example-only-csrf-value; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | FaqCreate required |
| Validation | intent trong taxonomy SQL; subtopic <=80 nonblank, question/template nonblank; active intent+subtopic unique; chưa tự thêm cột createdAt. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Schema/các field nguồn dữ liệu được duyệt. |
| Response body / statuses | Faq; success 201; errors 400, 401, 403, 409, 415, 429, 500, 503 |
| Business rules | BR-CT-01, BR-07 |
| Side effects DB/state | Insert catalog/FAQ, UUID/timestamps server sinh; không tạo model/hội thoại hoặc handoff. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN/CSRF_INVALID; 409: FAQ_ACTIVE_CONFLICT; 415: UNSUPPORTED_MEDIA_TYPE; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-04, D03-02, D03-05 |


**JSON minh họa request:** body gửi trên wire bên dưới; headers/path/query như bảng. Không phải credential thật.

```json
{
  "intentCode": "SHIPPING_POLICY",
  "subtopic": "SHIPPING_FEE",
  "question": "Phí giao hàng bao nhiêu?",
  "answerTemplate": "Cửa hàng demo chưa có chính sách phí được phê duyệt; vui lòng liên hệ nhân viên.",
  "isActive": true
}
```


**JSON response 201 — Faq:**

```json
{
  "id": "00000006-1111-4111-8111-000000000006",
  "intentCode": "SHIPPING_POLICY",
  "subtopic": "SHIPPING_FEE",
  "question": "Phí giao hàng bao nhiêu?",
  "answerTemplate": "Cửa hàng demo chưa có chính sách phí được phê duyệt; vui lòng liên hệ nhân viên.",
  "isActive": true,
  "updatedAt": "2026-11-24T08:00:00Z"
}
```


### G-03 — Cập nhật hoặc vô hiệu FAQ

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | G-03 / updateFAQ |
| Requirement / priority | FR-15 / P0 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Cập nhật hoặc vô hiệu FAQ |
| Method / URL | PATCH /api/v1/admin/faqs/{faqId} |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | ADMIN; security: [{"BrowserSession": [], "CsrfToken": []}] |
| Authorization / ownership | Active ADMIN + CSRF; resource tồn tại. |
| Path parameters | faqId (required) — {"$ref": "#/components/schemas/Uuid"} |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Content-Type: application/json; Cookie: chatSession=example-only-browser-session; X-CSRF-TOKEN: example-only-csrf-value; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | FaqPatch required |
| Validation | Omit giữ nguyên; null chỉ được phép cho category/price/stockQty của Product; null bool/name/SKU/template/intent bị từ chối. Không sửa id/timestamps/owner/role. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Ít nhất một field writable; policy source dữ liệu hợp lệ. |
| Response body / statuses | Faq; success 200; errors 400, 401, 403, 404, 409, 415, 429, 500, 503 |
| Business rules | BR-CT-01, BR-07 |
| Side effects DB/state | Chỉ update field có trong body, updated_at; isActive=false vô hiệu, không hard-delete/cascade; Bot không dùng inactive sau điểm kiểm dữ liệu được duyệt. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN/CSRF_INVALID; 404: NOT_FOUND; 409: FAQ_ACTIVE_CONFLICT; 415: UNSUPPORTED_MEDIA_TYPE; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-04, D03-02, D03-05, D03-07 |


**JSON minh họa request:** body gửi trên wire bên dưới; headers/path/query như bảng. Không phải credential thật.

```json
{
  "isActive": false
}
```


**JSON response 200 — Faq:**

```json
{
  "id": "00000006-1111-4111-8111-000000000006",
  "intentCode": "SHIPPING_POLICY",
  "subtopic": "SHIPPING_FEE",
  "question": "Phí giao hàng bao nhiêu?",
  "answerTemplate": "Cửa hàng demo chưa có chính sách phí được phê duyệt; vui lòng liên hệ nhân viên.",
  "isActive": false,
  "updatedAt": "2026-11-24T08:00:00Z"
}
```


### H-01 — Trả quyền xử lý về Bot — P1

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | H-01 / returnConversationToBot |
| Requirement / priority | FR-13 / P1 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Trả quyền xử lý về Bot — P1 |
| Method / URL | POST /api/v1/staff/conversations/{conversationId}/return-to-bot |
| Trạng thái | Specified baseline; DTO Proposed; toàn bộ DTO draft Proposed |
| Actor / authentication | STAFF, ADMIN; security: [{"BrowserSession": [], "CsrfToken": []}] |
| Authorization / ownership | Assigned STAFF hoặc ADMIN theo policy được duyệt; không tự cấp quyền close/cancel. |
| Path parameters | conversationId (required) — {"$ref": "#/components/schemas/Uuid"} |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Content-Type: application/json; Cookie: chatSession=example-only-browser-session; X-CSRF-TOKEN: example-only-csrf-value; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | EmptyRequest optional (absent hoặc {}) |
| Validation | Không body hoặc {}; sai assignment 403, invalid state 409; method/route tham chiếu SRS, chưa triển khai. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | P1 đã được duyệt/bật, AGENT_ACTIVE; CLOSED từ chối. |
| Response body / statuses | Returned; success 200; errors 400, 401, 403, 404, 409, 415, 429, 500, 503 |
| Business rules | BR-05, BR-07, BR-08 |
| Side effects DB/state | Atomic BOT_ACTIVE + assignee NULL + RETURNED có staff actor; không tự reprocess tin cũ hoặc reopen CLOSED. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN/CSRF_INVALID; 404: NOT_FOUND; 409: INVALID_TRANSITION/CONVERSATION_CLOSED; 415: UNSUPPORTED_MEDIA_TYPE; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D02-08, D02-09, D02-12 |


**JSON minh họa request:** body gửi trên wire bên dưới; headers/path/query như bảng. Không phải credential thật.

```json
{}
```


**JSON response 200 — Returned:**

```json
{
  "conversationId": "00000001-1111-4111-8111-000000000001",
  "status": "BOT_ACTIVE",
  "lastMessageSeq": "0",
  "assignedToMe": false,
  "createdAt": "2026-11-24T08:00:00Z",
  "updatedAt": "2026-11-24T08:00:00Z"
}
```


### H-02 — Thống kê conversation/intent — P1

| Thuộc tính | Đặc tả |
| --- | --- |
| API ID / operationId | H-02 / getAdminStatistics |
| Requirement / priority | FR-16 / P1 (priority của FR hỗ trợ, không FR mới) |
| Mục đích | Thống kê conversation/intent — P1 |
| Method / URL | GET /api/v1/admin/statistics |
| Trạng thái | Proposed optional endpoint; toàn bộ DTO draft Proposed |
| Actor / authentication | ADMIN; security: [{"BrowserSession": []}] |
| Authorization / ownership | Active ADMIN; P1 được duyệt/bật, không bao gồm training data export. |
| Path parameters | Không có. |
| Query parameters | Không có; unknown query bị từ chối. |
| Request headers | Accept: application/json; X-Request-ID: 00000007-1111-4111-8111-000000000007; Cookie: chatSession=example-only-browser-session; ví dụ credential vô hiệu, CSRF/cookie chỉ theo profile Pending; X-Request-ID optional |
| Request body | Không body; GET không gửi JSON body |
| Validation | byStatus đếm current state, tổng bằng totalConversations; byIntent đếm intent_predictions, tổng bằng predictionCount; không time filter chưa duyệt. Các field schema và additionalProperties trong YAML áp dụng; unknown query/JSON duplicate key 400. |
| Preconditions | Metric definition được duyệt. |
| Response body / statuses | Stats; success 200; errors 400, 401, 403, 429, 500, 503 |
| Business rules | BR-07, BR-09, BR-10 |
| Side effects DB/state | Read-only aggregate, không hiển thị raw chat/token hoặc diễn giải traffic thành accuracy/F1. |
| Error cases | 400: VALIDATION_ERROR; 401: UNAUTHENTICATED/SESSION_EXPIRED; 403: FORBIDDEN; 429: RATE_LIMITED; 500: INTERNAL_ERROR; 503: SERVICE_UNAVAILABLE |
| Pending | D03-01, D03-08 |


**JSON minh họa request:** metadata HTTP để dễ review, không phải JSON body gửi lên server.

```json
{
  "headers": {
    "Accept": "application/json",
    "X-Request-ID": "00000007-1111-4111-8111-000000000007",
    "Cookie": "chatSession=example-only-browser-session"
  },
  "path": {},
  "query": {}
}
```


**JSON response 200 — Stats:**

```json
{
  "generatedAt": "2026-11-24T08:00:00Z",
  "totalConversations": 0,
  "byStatus": {
    "BOT_ACTIVE": 0,
    "WAITING_AGENT": 0,
    "AGENT_ACTIVE": 0,
    "CLOSED": 0
  },
  "predictionCount": 0,
  "byIntent": {
    "PRODUCT_SEARCH": 0,
    "PRODUCT_INFO": 0,
    "SHIPPING_POLICY": 0,
    "RETURN_POLICY": 0,
    "HUMAN_SUPPORT": 0,
    "OTHER": 0
  }
}
```


## 6. Request and Response Examples

Các ví dụ success/request cho **từng operation** ở mục 5 và trong OpenAPI. GET không có request body; JSON request metadata ở Markdown chỉ để mô tả path/query/headers. Ví dụ UUID/token/password/timestamps/giá đều là fixture giả lập, không phải tài khoản, giá thật hoặc kết quả đo. Response error dùng chung mục 7; thông số candidate ở mục 10 chưa được phê duyệt.

Các semantic boundary cần FE tuân thủ: A-01 raw sessionToken chỉ lúc tạo; C-02/C-04 chỉ StaffIdentity không JWT/name; B-01/D-03 201 và 200 replay cùng Message DTO; B-02 History có seq/cursor string; D-02 200 có Claim DTO; PATCH deactivate vẫn 200 có DTO isActive=false, không trả 204. Ví dụ unknown price/stock phải dùng null, không số 0 thay thế:

```json
{
  "id": "00000005-1111-4111-8111-000000000005",
  "sku": "DEMO-HEADPHONE-01",
  "name": "Tai nghe Bluetooth Demo A",
  "category": "tai_nghe",
  "price": null,
  "stockQty": null,
  "attributes": {
    "connection": "bluetooth"
  },
  "isActive": true,
  "createdAt": "2026-11-24T08:00:00Z",
  "updatedAt": "2026-11-24T08:00:00Z"
}
```


## 7. Error Contract

Một shape duy nhất cho lỗi HTTP. details là object map field/reason → string (có thể {}), không chứa secret/raw SQL/stack trace. Request ID header và body khớp. Mỗi endpoint chỉ khai báo statuses có ý nghĩa; bổ sung 415 cho sai media type, không ép 202 cho mọi POST:

```json
{
  "code": "IDEMPOTENCY_CONFLICT",
  "message": "clientMessageId đã được dùng với nội dung khác.",
  "requestId": "00000007-1111-4111-8111-000000000007",
  "details": {
    "clientMessageId": "Gửi lại đúng nội dung gốc hoặc đối chiếu history."
  }
}
```


| Code | HTTP | Nguyên nhân | Frontend xử lý |
| --- | --- | --- | --- |
| VALIDATION_ERROR | 400 | Input/path/query/body không hợp lệ | Sửa field theo details, không retry nguyên request. |
| UNAUTHENTICATED | 401 | Thiếu/sai/thu hồi credential | Yêu cầu xác thực lại, không tự gán history. |
| SESSION_EXPIRED | 401 | Session đã hết hạn | Tạo Guest session mới hoặc Staff login lại theo actor. |
| AUTHENTICATION_FAILED | 401 | Login thất bại, thông báo chung | Không phân biệt email sai/password sai/inactive. |
| FORBIDDEN | 403 | Role/assignment không có quyền | Dừng action, không thử đổi role trong payload. |
| CSRF_INVALID | 403 | CSRF token/origin không hợp lệ | Bootstrap CSRF đúng phiên; không tắt CSRF. |
| NOT_FOUND | 404 | Không có resource hoặc Guest không sở hữu | Không hiển thị dữ liệu hoặc đoán resource khác. |
| IDEMPOTENCY_CONFLICT | 409 | Key trong cùng conversation đã thuộc về payload hoặc sender khác. | Giữ key để đối chiếu với lần gửi ban đầu. |
| CONVERSATION_CLOSED | 409 | Hội thoại đã đóng | Không gửi lại trong ID cũ; chủ động tạo chat mới. |
| INVALID_TRANSITION | 409 | State không cho action | Tải lại state nếu có quyền. |
| CLAIM_CONFLICT | 409 | Không còn WAITING_AGENT, kể cả replay của winner | Refresh queue; không reassign. |
| DUPLICATE_SKU | 409 | SKU trùng theo unique hiện tại | Sửa SKU hoặc update đúng resource. |
| FAQ_ACTIVE_CONFLICT | 409 | Trùng active intent+subtopic theo SQL đề xuất | Chọn mục khác hoặc vô hiệu bản cũ theo quy trình duyệt. |
| RATE_LIMITED | 429 | Vượt rate policy chưa chốt thông số | Theo Retry-After nếu có. |
| UNSUPPORTED_MEDIA_TYPE | 415 | Body không phải application/json | Gửi đúng Content-Type. |
| INTERNAL_ERROR | 500 | Lỗi nội bộ đã che chi tiết | Dùng requestId hỗ trợ; mutation chưa rõ kết quả cần reconcile trước retry. |
| SERVICE_UNAVAILABLE | 503 | Lỗi dịch vụ/DB trước khi request hoàn tất | Retry GET; mutation có key giữ nguyên; login/create/claim reconcile nếu kết quả chưa rõ. |


200 cho read/update/replay; 201 sau resource/message commit; 202 của handoff nghĩa là yêu cầu hỗ trợ đã lưu nhưng người thật chưa nhận, có thể vẫn không có Agent online. 503 chỉ cho request không thể hoàn tất vì dependency trước response, không đổi ACK 201 đã gửi thành ML_UNAVAILABLE. Mất network/500/503 quanh commit là kết quả mutation chưa rõ; giữ clientMessageId khi retry message, reconcile claim bằng state/history; không giả định mọi 5xx đều chưa có side effect. ML timeout sau ACK thuộc worker/fallback BE-04/26, không làm mất CUSTOMER hoặc mở lại/ghi đè AGENT_ACTIVE. WS_DISCONNECTED là lỗi client transport thuộc BE-05, không endpoint HTTP mới.

## 8. Pagination and Idempotency

### 8.1. History và list pagination

B-02: afterSeq mặc định decimal string "0", pageSize candidate 50/max100; query lấy sequence_no > cursor theo ASC, không OFFSET cho message history. nextSeq bằng seq cuối trang; trang rỗng giữ nguyên input cursor, không reset về 0. hasMore có thể dùng phép đọc thêm một row trong cùng query/snapshot; false chỉ là hết dữ liệu quan sát được khi đọc, không nghĩa sẽ không có tin mới. afterSeq lớn hơn last sequence trả messages=[]/nextSeq=input/hasMore=false, không 404 hoặc kéo cursor lùi. Client nhớ seq đã xử lý, dedup messageId, so sánh BigInt và kết hợp REST backfill sau reconnect; state/owner mỗi trang vẫn được kiểm. Không khai báo STOMP payload trong task này.

Catalog/Admin/queue dùng page 0-based/pageSize thống nhất, collection key products/faqs/conversations; hasMore theo query, không total count chưa cần. Product/Admin sort createdAt ASC,id ASC; FAQ updatedAt ASC,id ASC; queue createdAt ASC,conversationId ASC candidate, không cam kết FIFO từ REQUESTED. Offset list không phải snapshot: claim/update có thể làm dịch trang, FE refresh queue thay vì coi scan phân trang là danh sách bất biến. Public active-only và q/category/minPrice/maxPrice; Admin products q/category/isActive; FAQ intentCode/subtopic/isActive; unsupported query/filter/sort 400. price NULL không qua price bounds; minPrice>maxPrice 400. Default/caps/order đều Proposed D03-04/06.

### 8.2. Request idempotency và concurrency

Client tạo clientMessageId UUID một lần/lần gửi. Scope DB là (conversation_id,client_message_id), áp dụng mọi sender. Guest B-01 ghi request_payload_hash là SHA-256 hex thường 64 ký tự của UTF-8 JSON gọn chỉ có field content đã decode. JSON dùng escape ngắn chuẩn cho quote, backslash và control có escape ngắn, các control U+0000–U+001F còn lại dùng \u00XX hex hoa. Content hợp lệ giữ nguyên Unicode, newline và khoảng trắng. JSON canonical không có BOM, khoảng trắng ngoài value hay newline cuối. Hai cách escape cho cùng decoded content tạo cùng hash. Thay đổi content, kể cả khoảng trắng hoặc NFC, đổi bytes đầu vào. ID, sender, sequence và timestamp nằm ngoài hash. BE-16 kiểm sender và principal riêng trước replay. [Quyết định và test vectors BE-15](BE-15-message-decisions.md)

BE-16 xác thực Guest, khóa conversation bằng session ID đã xác thực rồi tra key trong cùng transaction. Message CUSTOMER cùng hash và exact decoded content trả 200 với toàn bộ DTO gốc, kể cả khi CLOSED. Payload hoặc sender khác trả 409 IDEMPOTENCY_CONFLICT. Metadata CUSTOMER không nhất quán trả 500 đã che nội dung lỗi. Nếu key chưa tồn tại, CLOSED trả 409 CONVERSATION_CLOSED. Key mới trong state được phép dùng transaction BE-15 để cập nhật counter và insert rồi trả 201. Replay và conflict không tạo message, cấp sequence hoặc gọi downstream. Header X-Request-ID áp dụng theo từng request.

Giữ CUSTOMER sau commit, trả ACK không chờ ML; không giữ khóa DB qua network inference. Staff reply cũng dùng body/key convention Proposed và kiểm assignment mỗi lần. Chống duplicate worker/BOT replies là trách nhiệm riêng BE-20, không tự có từ unique prediction hoặc FK reply. Claim không dùng clientMessageId: winner retry cũng 409; B-03 giúp winner kiểm lại state có quyền. Handoff waiting replay 202 không lặp REQUESTED. Guest session creation không có idempotency key: response bị mất có thể tạo một phiên mới độc lập; không dùng requestId làm dedup hoặc lấy lại raw token.

## 9. Requirement Traceability Matrix

| Requirement | Priority | API ID / module khác | Role | Business rule | Acceptance test (NOT RUN) |
| --- | --- | --- | --- | --- | --- |
| FR-01 | P0 | A-01 | Anonymous/Guest | BR-07, BR-CT-07 | Tạo session/CONVERSATION atomically, không history cũ |
| FR-02 | P0 | B-01 | Guest | BR-06/07 | 201 sau commit; validation/401/404 không ghi |
| FR-03 | P0 | B-01, B-02, D-03 | Guest/STAFF; Backend | BR-06, BR-CT-05 | Concurrent seq/unique/rollback; DTO đúng history |
| FR-04 | P0 | B-02; B-03 Proposed support | Guest/assigned STAFF/ADMIN | BR-07, BR-CT-07 | Cursor ASC, empty/hasMore, ACL mỗi trang |
| FR-05 | P0 | Không public REST: BE-04 /predict | Bảo/ML; Backend adapter | BR-09 | ML contract validation/version, không tạo browser /predict |
| FR-06 | P0 | Không decision endpoint; B-01/B-04 hỗ trợ | Internal Backend | BR-02/03, BR-CT-03/04 | Decision Engine/BE-24, hard rule/guard; không claim đã được chứng minh bởi YAML |
| FR-07 | P0 | E-01 catalog hỗ trợ; internal BE-21/22 | Backend; Data | BR-04, BR-CT-02 | Slots/facts correctness thuộc engine, public catalog không thay nghiệm thu Bot |
| FR-08 | P0 | G-01..G-03 hỗ trợ nguồn FAQ; internal BE-23 | Backend; Data | BR-CT-01 | Match FAQ unique/active, không thêm public /answer endpoint |
| FR-09 | P0 | B-02 đọc BOT đã lưu; WS thuộc BE-05 | Internal Backend/FE | BR-05, BR-CT-04 | Lưu trước publish, đúng conversation, callback muộn bỏ |
| FR-10 | P0 | B-04 | Guest/internal rule | BR-03/05/07 | WAITING_AGENT/REQUESTED commit, no Bot, retry waiting không lặp |
| FR-11 | P0 | D-01, D-02; C-01..C-04 Proposed support | STAFF/ADMIN theo policy | BR-05/07, BR-CT-04 | Queue metadata, double claim một 200/một 409, Admin Pending gate |
| FR-12 | P0 | D-03, B-02; auth support C | Assigned STAFF | BR-05/07 | Sai assignee 403, AGENT_ACTIVE, không spoof sender |
| FR-13 | P1 | H-01; close/cancel không route vì Pending | Assigned STAFF/ADMIN; close actor chưa chốt | BR-08 | Return null assignee/RETURNED; CLOSED không reopen; close chưa thiết kế đủ actor |
| FR-14 | P0 | F-01..F-03 | ADMIN | BR-04/07 | Create/update/deactivate, SKU unique, role, active facts |
| FR-15 | P0 | G-01..G-03 | ADMIN | BR-07, BR-CT-01 | FAQ validate/unique active subtopic, inactive không Bot dùng |
| FR-16 | P1 | H-02 Proposed | ADMIN | BR-07/09/10 | Aggregate thật/sum checks, không traffic accuracy |
| FR-17 | P0 | B-01, D-03 | Guest/assigned STAFF | BR-06, BR-CT-05 | 201/200 replay/409, concurrent, cross-sender collision |
| FR-18 | P0 | Error contract mọi API; adapter/log BE-18/26/41 | Internal Backend | BR-10, BR-CT-08 | requestId/no secret, ML log không raw token/payload |
| FR-19 | P0 | B-01 ACK + internal BE-20/26; BE-04 | Guest/Internal Backend | BR-CT-06 | ML down không rollback ACK/CUSTOMER; fallback final-state guard |
| FR-20 | P0 | Không train/evaluate endpoint: Bảo/Dương ML/Data | ML/Data; Backend registry | BR-09/10, BR-CT-08 | Script/test set/hash/metrics thật; không triển khai pipeline hoặc training export |


Priority khớp đủ 20 FR: 18 P0, 2 P1. Bảng thể hiện API hỗ trợ với yêu cầu xử lý nội bộ riêng; không giả vờ tất cả FR được hiện thực chỉ bằng REST. Auth/CSRF bootstrap và state-read là supporting Proposed, không task triển khai mới. Close/cancel thuộc FR-13 vẫn là gap đã ghi trong BE-01/02, không tự tạo actor/endpoint.

## 10. Integration Risks and Open Questions

### 10.1. Đối chiếu Frontend archive, không phải current approval

| Điểm | Bằng chứng tại origin/archive/old-code | Rủi ro / đề xuất phối hợp |
| --- | --- | --- |
| Auth | auth.api.ts giả định POST /auth/login trả token/role/name, lưu localStorage; client.ts dùng Bearer; logout chỉ xóa client | BE-02 cookie profile chưa duyệt; draft không trả JWT/name, thêm server logout/me/CSRF. Cần Trí Anh/Dũng review, không sửa FE ở BE-03. |
| History credential | staff.api.ts gọi shared /conversations/{id}/messages; client.ts phân loại mọi đường này là guest và chọn Guest token | Staff history cần cookie theo role/resource ACL, không tự attach Guest header làm downgrade/mất quyền. Không dùng owner/role tự khai. |
| Sender | types.ts enum GUEST/BOT/AGENT/SYSTEM | SQL/SRS là CUSTOMER/BOT/STAFF/SYSTEM; cần adapter/types review, không đổi CHECK cho khớp archive. |
| Seq/tiền | Message sequenceNo/nextSeq và Product.price dùng number | CUSTOMER ACK dùng decimal string theo D03-02. Client so sánh theo BigInt. Cursor và tiền vẫn Proposed trong phạm vi tương ứng. |
| Product | types.ts thiếu sku/stockQty/attributes/isActive, có description/imageUrl/inStock; public product response là Product[] | SQL không có description/imageUrl, stock NULL không phải bool inStock. Không tự thêm cột hoặc bịa URL; list draft dùng page wrapper và DTO rõ. |
| FAQ | types.ts dùng answer/category/createdAt; request không intentCode/subtopic | SQL có answer_template/intent_code/subtopic (Proposed addition), không faq.created_at. Draft camelCase map trực tiếp; không tạo dữ liệu thiếu nghĩa. |
| Limits | constants.ts MAX_MESSAGE_LENGTH=2000, MESSAGES_PAGE_SIZE=50; DDL content trim limit4000 | Guest B-01 áp dụng 4.000 Unicode scalar values theo D03-03. FE cần đồng bộ. Page size theo D03-04. |
| Claim | staff.api.ts expect Promise<void>/noContent:true | Draft 200 JSON Claim, archive bỏ body nên phải review nếu UI cần assignment/state. Không tự dùng 204 trái SRS 200. |


### 10.2. Đối chiếu PostgreSQL và state/ACL

| Schema / nguồn | Kết luận thiết kế |
| --- | --- |
| messages unique conversation+client_message_id và conversation+sequence_no | ACK có ID/seq server sinh; replay/payload hash và sender binding bổ sung service semantics. Composite reply FK giữ cùng conversation; client không tự đặt repliedToMessageId. |
| conversations CHECK assignee/status + handoff_events | Claim phải atomic assignment/state/CLAIMED; return phải NULL assignee/RETURNED; Bot cuối transaction chỉ BOT_ACTIVE. FK không thay active Staff hoặc ACL. |
| products NUMERIC(12,2), nullable price/stock, JSONB, sku unique | DTO giữ NULL, giá decimal string Proposed; không suy đoán stock/price. Không có description/imageUrl; không thêm schema để hợp archive. |
| faqs.subtopic và unique active index trong ZIP, chưa có trong dictionary SRS | Draft profile có field bắt buộc nhưng gắn D03-05 Pending; không tự coi baseline additions đã duyệt. Inactive duplicate FAQ có thể tồn tại; product SKU vẫn unique kể cả inactive. |
| staff_users không name/session table; customer_sessions hash/expiry | Identity DTO email/role/ID, không name bịa hoặc token/hash. Cookie store là Proposed BE-02, không thêm bảng/refresh JWT. Guest lấy expiresAt từ DB và dùng TTL demo PT2H đã duyệt trong BE-12. |
| Active flag thay hard delete | PATCH isActive=false giữ tham chiếu, không cascade. Update timestamps server quản lý; concurrent Admin last-write/lost-update chưa chốt, không hứa optimistic locking. |


### 10.3. Decision Log

| ID | Nội dung | Phương án/giới hạn | Owner phối hợp | Trạng thái |
| --- | --- | --- | --- | --- |
| D02-01 | Guest REST transport | Một `Authorization: Guest <opaque-token>`, scheme không phân biệt hoa thường. HTTP `401` có `WWW-Authenticate: Guest`. | Backend Owner | Confirmed cho Guest Backend demo, BE-14 ngày 29/11/2026 |
| D02-11 | Guest ownership và error semantics | Cùng `404 NOT_FOUND` cho sai owner hoặc không tồn tại; `401`, `400` và `503` theo §3. | Backend Owner | Phần Guest REST demo Confirmed trong BE-14 ngày 29/11/2026. Staff và CLOSED history còn Pending. |
| D03-01 | Supporting endpoint routes/DTO | B-03 metadata, C-01..C-04 auth, F-01 admin product list, H-02 stats cần review; không FR/P0 mới | Dũng/Trí Anh | Pending |
| D03-02 | BIGINT/NUMERIC wire type | CUSTOMER ACK dùng sequenceNo chuỗi thập phân, giữ BIGINT nội bộ. Cursor và giá giữ proposal riêng. | Backend Owner | Confirmed cho CUSTOMER ACK Guest demo ngày 29/11/2026 |
| D03-03 | Message max length/canonicalization | Guest B-01 giới hạn 4.000 Unicode scalar values. Giữ content sau decode, SHA-256 hex thường của JSON gọn UTF-8. | Backend Owner | Confirmed cho Guest B-01 demo ngày 29/11/2026 |
| D03-04 | Paging defaults/caps/order | Candidate default50/max100/page0; queue order và list non-snapshot; history cursor semantics đã rõ trong draft | Dũng/Trí Anh | Pending |
| D03-05 | SQL additions/FAQ baseline | subtopic, uniqueness, payload hash và schema profile ZIP cần chọn nguồn chuẩn; không sửa migration | Dũng/Dương/Bảo | Pending |
| D03-06 | Catalog public fields/filter scope | Public active projection, q/category/price filters là candidate; attributes chỉ thông tin đã được Data duyệt | Dũng/Trí Anh/Dương | Pending |
| D03-07 | Admin patch/deactivate concurrency | isActive=false, omit vs null, duplicate conflicts; policy lost-update hoặc ETag nếu cần phải duyệt riêng | Dũng/Dương | Pending |
| D03-08 | Dashboard P1 | Candidate aggregate definitions, chưa có date filters hoặc ML quality API; số thật sau triển khai | Nhóm | Pending |
| D03-09 | Close/cancel coverage FR-13 | Không route vì actor/policy chưa chốt; return P1 không thay toàn bộ close/cancel | Nhóm | Pending |


Các quyết định Guest REST demo đã duyệt gồm replay B-01 trên CLOSED trong BE-16. Guest client storage/revoke, Staff cookie/password/provisioning, CSRF/Origin, Admin claim/reply, close/cancel/return, CLOSED history, handoff retry và worker lifecycle vẫn thuộc các quyết định đang mở.

## 11. Acceptance Checklist

- [x] Đọc sources/BE-01/BE-02, kiểm Git feature/backend và giữ các file untracked của người dùng.

- [x] Bao phủ REST supporting P0 và tách hai P1; có trace đủ FR-01..FR-20, giải thích các yêu cầu internal/ML/WS ngoài REST.

- [x] Mỗi operation có API ID/FR/actor/security/ownership/params/body/validation/preconditions/response/status/BR/side effects/errors và JSON examples.

- [x] Idempotency, history cursor, claim/handoff/Staff ACL và state guards đối chiếu BE-02/SQL; không public /predict hoặc STOMP payload.

- [x] Chỉ tạo api-contract.md/openapi.yaml, không sửa BE-01/02, code, migration, Frontend hoặc main.

- [x] Confirmed/Proposed/Pending được tách rõ; không dùng endpoint draft hoặc successful validator thay phê duyệt nhóm.

- [ ] Nhóm review/phê duyệt các D02/D03 Pending; chưa có bằng chứng xác nhận nên không đánh dấu đã chốt.

### 11.1. Verification thực tế

| Kiểm tra | Kết quả đã chạy |
| --- | --- |
| OpenAPI structure | PASS: openapi-spec-validator 0.9.0 / OpenAPIV31SpecValidator; 0 errors; strict YAML duplicate-key check. |
| Local references | PASS: 384 occurrences $ref resolve to existing local targets; no external $ref in specification. |
| Examples | PASS: 217 OpenAPI request/response example instances, 50 parameter example instances, all declared parameter defaults and all 46 JSON examples in Markdown checked with JSON Schema 2020-12 + format checker. |
| Schema boundary cases | PASS: 27 negative and 4 positive/null/zero cases; NOT application tests. |
| Inventory/traceability | PASS: 21 unique operationIds, 18 paths, 19 P0-supporting/2 P1, 8 groups; 20 FR priorities match SRS source. |
| Consistency/scope | PASS: MD/OAS API IDs/method/paths, DTO examples/security references and local links; source/BE-01/BE-02/README hashes unchanged; only two BE-03 deliverables. |
| Markdown/whitespace | PASS: Markdown tables/fences/UTF-8; git diff --check and individual new-file whitespace checks clean. |
| Application/SQL/FE/ML runtime | NOT RUN: no application implementation, DB execution, fake API tests or FE changes. Policy approval remains Pending. |


OpenAPI 3.1.0 sử dụng JSON Schema 2020-12 và local $ref. Security apiKey/cookie chỉ mô tả transport; role/ownership/CSRF binding và state transaction cần test khi có ứng dụng. Các acceptance scenarios là NOT RUN. Validator chỉ được cài vào thư mục tạm, không thêm dependency/lockfile cho repo. Không Swagger UI/Springdoc, không SQL/runtime/application test giả.

Commit dự kiến đúng một lần: `docs(backend): define REST API contract and OpenAPI specification`; chỉ stage hai file BE-03, push feature/backend theo yêu cầu, không merge main, không làm BE-04/BE-05.
