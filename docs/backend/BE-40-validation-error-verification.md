# BE-40 — Kiểm chứng validation và xử lý lỗi REST

**Quality Gate 2 · VERIFIED.** Baseline `a6120c888f89f7986b1975a37e1f6d579a2019bf`. Project Owner duyệt hai thay đổi runtime, hồi quy và đồng bộ tài liệu. Phạm vi truy vết BE-03, FR-18/19, BR-CT-06 và BR-CT-08.

## Hai lỗi đã sửa

- Gate 1 tái hiện Guest History HTTP 200 và 400 có hai giá trị `X-Request-ID` giống nhau. MVC interceptor đặt header trước, sau đó Spring ghi thêm từ controller `ResponseEntity`. `GuestConversationInterceptor` giữ request attribute và tự ghi header cho lỗi do interceptor trả. Response từ controller dùng header của `ApiResponses`. Test kiểm đúng một header trên History, CUSTOMER submit/replay và handoff, với ID trong JSON lỗi khớp header.
- Gate 1 tái hiện query History hợp lệ trả 400 khi service ném `IllegalArgumentException` nội bộ. `MessageHistoryController` tách parse và kiểm page size khỏi khối gọi service. Tràn số hoặc page size ngoài 1–100 vẫn trả 400. Lỗi nội bộ bất ngờ đi vào nhánh 500 hiện có với message an toàn và log theo request ID. Kiểm tra phòng vệ của service được giữ.

## HTTP contract cho Frontend

JSON lỗi có `code`, `message`, `requestId` và object `details`. Dùng `code` cho logic UI, giữ `requestId` để đối chiếu log. Ví dụ `GET /api/v1/conversations/{conversationId}/messages?afterSeq=-1` với token Guest hợp lệ và đúng owner trả HTTP 400 cùng `X-Request-ID` khớp body.

```json
{
  "code": "VALIDATION_ERROR",
  "message": "Tham số phân trang không hợp lệ",
  "requestId": "00000007-1111-4111-8111-000000000007",
  "details": {}
}
```

| HTTP | Mã đã kiểm theo route | Cách xử lý ở client |
| --- | --- | --- |
| 400 | `VALIDATION_ERROR` cho body, field, UUID, query hoặc cursor sai | Sửa đầu vào. |
| 401 | `UNAUTHENTICATED`, Guest `SESSION_EXPIRED`, Staff login `AUTHENTICATION_FAILED` | Xác thực lại theo challenge Guest hoặc Staff Bearer. |
| 403 | `FORBIDDEN` cho role hoặc assignment sai sau xác thực | Dừng thao tác. |
| 404 | `NOT_FOUND` cho resource thiếu hoặc Guest sai owner | Giữ cùng UX cho hai trường hợp đã che. |
| 409 | `CONVERSATION_CLOSED`, `INVALID_TRANSITION`, `CLAIM_CONFLICT`, `IDEMPOTENCY_CONFLICT`, `DUPLICATE_SKU`, `FAQ_ACTIVE_CONFLICT` | Refresh queue/state khi khả dụng hoặc đối chiếu tin gốc theo key. |
| 413 | `PAYLOAD_TOO_LARGE` khi Staff login/logout vượt 8.192 byte | Giảm kích thước body. |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Dùng `application/json` cho request có JSON body. |
| 429 | `RATE_LIMITED` trên Staff login | Chờ số giây trong `Retry-After`. Rate limit Guest session chưa triển khai. |
| 500 | `INTERNAL_ERROR` đã che chi tiết | Báo lỗi với request ID. Đối chiếu dữ liệu khi chưa rõ kết quả mutation. |
| 503 | `SERVICE_UNAVAILABLE` cho dependency hoặc kết quả commit chưa xác định ở route tương ứng | Đọc lại khi service khả dụng. Giữ nguyên clientMessageId khi retry gửi tin. |

OpenAPI giữ schema `Error`, thêm `PAYLOAD_TOO_LARGE` vào enum dùng bởi Staff auth 413, ghi rõ login 429 và bỏ 429 khỏi danh sách response hiện hành của Guest session. Auth-state đồng bộ BE-27 cho credential Guest gọi Staff route. [API contract](api-contract.md#7-error-contract) · [OpenAPI](openapi.yaml) · [Auth-state](auth-state-contract.md)

## Bằng chứng BE-40

Chạy `mvnw.cmd -o -B -ntp verify` từ `backend/` với Java 21.0.10. **791 test mặc định phân biệt và 791 lượt có kết quả, 0 lặp, 0 failures, 0 errors, 0 skipped.** Lượt sandbox đầu không hoàn tất do lỗi Mockito JVM attach pipe và chưa ghi nhận kết quả test. PostgreSQL integration mới có 0 lượt.

| AC | Kết quả | Bằng chứng |
| --- | --- | --- |
| 01 · Request validation | PASS | Controller suites cũ và mới kiểm thiếu/rỗng/null, JSON lỗi, sai kiểu, UUID/enum/query/cursor sai, 3.999/4.000/4.001 Unicode scalar CUSTOMER/STAFF, Staff auth 8.191/8.192/8.193 byte và password 1.023/1.024/1.025 byte UTF-8. Có assertion service chưa được gọi với đầu vào bị từ chối. |
| 02 · Error envelope | PASS | History, CUSTOMER submit và handoff kiểm một header và correlation ở 2xx và lỗi. Staff login kiểm JSON, bốn field, object details, UUID và no-store. |
| 03 · Status semantics | PASS | MockMvc chạy controller và security thật với collaborator kiểm soát được. Throttle thật trả 429 với Retry-After 300 rồi 1 và cho login lại tại biên 300 giây. Lỗi dependency và service được mô phỏng khi kiểm 500/503. |
| 04 · State conflicts | PASS | MockMvc kiểm CLOSED, handoff sai state, sai assignment và idempotency. Bằng chứng PostgreSQL BE-16/28/30/31 kiểm no-write, rollback và claim conflict bằng trạng thái đã commit. |
| 05 · Persistence conflicts | PASS | MockMvc phân biệt unique idempotency được nhận diện, lỗi unique khác và lỗi commit. Bằng chứng PostgreSQL BE-16/30/31/33/34 kiểm unique, CHECK/rollback, duplicate SKU và FAQ active conflict. |
| 06 · ML failure | PASS | `MlHttpClientTest` và `AiProcessingServiceTest` chạy fresh với stub. BE-26 đã xác minh ACK và CUSTOMER vẫn đọc được khi ML timeout, endpoint không khả dụng hoặc response sai. |
| 07 · Redaction | PASS | Marker tổng hợp kiểm response lỗi và log History. Lỗi 500 giữ log request ID và che token, SQL parameter, thông tin nội bộ và tên exception trong response. Staff auth kiểm password/token marker và loại trường nhạy cảm. |
| 08 · Regression | PASS | Default verify gồm Guest History, gửi tin, handoff, claim, Staff Reply, Admin Product/FAQ và 12 `ChatStompInterceptorTest`. Soát contract, phạm vi production và file được bảo vệ. |

### PostgreSQL và STOMP lịch sử

Các lượt dưới đây đã chạy ở task chức năng và được dùng cho claim về trạng thái đã commit, rollback và transport thật. BE-40 không kết nối PostgreSQL, tạo database/role, đổi ACL hoặc chạy migration.

| Log lịch sử dưới `backend/target/` | Dòng | Nội dung |
| --- | --- | --- |
| `be16-final/customer-message-it.log` | 976, 1015, 1278 | CLOSED/cross-owner không ghi thêm, replay và idempotency conflict. |
| `be26-final/disposable-verify.log` | 272–281, 300–301 | ML 500, malformed success, timeout và endpoint unavailable. CUSTOMER đã ACK giữ nguyên. |
| `be27-final/disposable-verify.log` | 1974, 2027–2036 | Throttle Staff login và integration auth thực tế. |
| `be28-final/disposable-verify.log` | 238–256 | Handoff commit/replay, rollback audit, ACL và AGENT_ACTIVE/CLOSED 409. |
| `be30-final/disposable-verify.log` | 113, 120, 168–171 | Claim 200/409, lock timeout 503, CHECK rollback 500. |
| `be31-final/disposable-verify.log` | 178–198 | Staff assignment/auth, rollback, idempotency và unique recovery. |
| `be33-final/disposable-verify.log` | 113–121 | Duplicate SKU và rollback đã đối chiếu row commit. |
| `be34-final/disposable-verify.log` | 111–121 | FAQ active conflict, unrelated unique 500 và CHECK rollback. |
| `be39-final/disposable-verify.log` | 179–193, 247–252 | STOMP protocol và 32 integration pass trên PostgreSQL. |

**Bằng chứng mới** nằm dưới `backend/target/be40-final/`. `java-version.log` dòng 1–3. `default-verify.log` dòng 286 cho History, 484 cho Staff login và 513–523 cho tổng test/build. `openapi-check.log` dòng 1–2 ghi kiểm tra YAML và response references.

**Giới hạn.** BE-40 xác minh HTTP bằng MockMvc và lỗi ML bằng stub. Ca PostgreSQL/WS end-to-end dùng evidence lịch sử. Rate limit Guest session, Staff History, Conversation State và live PhoBERT thuộc phạm vi riêng.

**AI Usage Log.** Project Owner duyệt hai bản sửa sau probe Gate 1, giới hạn test và việc tái sử dụng bằng chứng PostgreSQL. Codex sửa hai HTTP boundary, bổ sung test, chạy mặc định trên Java 21, kiểm OpenAPI, rà diff và hồ sơ nghiệm thu. [AJBEF v1.0](https://app.notion.com/p/4266743b32188185ba1fce8f7c1d83c4)
