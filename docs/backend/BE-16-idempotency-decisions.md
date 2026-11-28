# BE-16 — Idempotency và retry tin nhắn CUSTOMER

Baseline BE-15 `a1398687e8a0af5c9218dc10329538e96666e533`. Nguồn đối chiếu gồm SRS BR-06, BR-CT-05, NFR-03, Backend roadmap BE-16, [BE-02](auth-state-contract.md), [BE-03](api-contract.md), [OpenAPI](openapi.yaml) và [BE-15](BE-15-message-decisions.md).

## Quyết định contract

Backend Owner duyệt D02-12 cho Guest B-01 ngày 29/11/2026. Auth và ownership áp dụng trước mọi replay, kể cả conversation đã đóng. Token thiếu hoặc sai trả 401 UNAUTHENTICATED. Token hết hạn trả 401 SESSION_EXPIRED. Sai owner và conversation không tồn tại dùng cùng 404.

| Key trong conversation của Guest đã xác thực | State | Kết quả |
| --- | --- | --- |
| Key mới | BOT_ACTIVE, WAITING_AGENT, AGENT_ACTIVE | 201 sau commit message và counter |
| Key mới | CLOSED | 409 CONVERSATION_CLOSED |
| Key đã lưu của CUSTOMER, cùng nội dung | Mọi state | 200 với toàn bộ ACK gốc, gồm messageId, sequenceNo, content và createdAt |
| Key đã lưu, khác nội dung hoặc khác sender | Mọi state | 409 IDEMPOTENCY_CONFLICT |
| Key đã lưu của CUSTOMER, metadata hash thiếu hoặc không nhất quán | Mọi state | 500 INTERNAL_ERROR đã che nội dung lỗi, log request ID để đối chiếu |

Replay và conflict giữ nguyên row, counter và state. Chính sách đọc history CLOSED, actor đóng conversation, retry handoff và worker dedup giữ phạm vi task tương ứng. Chỉ message mới đã commit đủ điều kiện cho các tích hợp downstream sau này.

## Transaction và tính nhất quán

- Service dùng transaction BE-15 với `READ COMMITTED`. Khóa theo conversation ID và session ID từ principal bằng `FOR NO KEY UPDATE`, sau đó query key qua phương thức repository hiện có. Một statement riêng sau row lock thấy dữ liệu đã commit của request trước. Hai conversation dùng lock khác nhau.
- Payload hash giữ serializer BE-15. SHA-256 hex thường của UTF-8 JSON gọn với field `content` sau decode. Service đối chiếu exact string và xác minh hash đã lưu bằng chính nội dung đã lưu. Equivalent JSON escapes có thể replay. Thay đổi khoảng trắng hoặc Unicode normalization tạo conflict. Dữ liệu lịch sử bị lỗi được báo an toàn và giữ nguyên.
- Với key mới, kiểm state trên row khóa, tăng `last_message_seq` rồi lưu CUSTOMER trong cùng transaction. ACK được tạo từ row đã được persist hoặc replay. DTO và response headers của BE-15 được giữ nguyên. Kết quả nội bộ `SendResult.created` phân biệt 201 và 200.
- Unique constraint `uq_messages_conversation_client` giữ nguyên. Khóa row loại race thường lệ giữa các lần gửi. Nếu controller nhận đúng SQLSTATE 23505 và đúng constraint idempotency từ transaction đã rollback, controller chạy lại service đúng một lần trong transaction mới để kiểm lại owner và resolve key. Lỗi sequence hoặc integrity khác đi theo xử lý lỗi chung. Ca nhánh recovery controller dùng Mockito, còn commit/rollback, lỗi sequence và lock wait đã được chạy trên PostgreSQL.

## Quyền database và thực thi

- Backend Owner duyệt `ai_chatbot_be16_it`, hai role dedicated, grant test tạm và smoke dev ngày 29/11/2026. Trên disposable, migration role áp dụng V1 và V2. Runtime dùng SELECT cần thiết, INSERT theo cột fixture và UPDATE riêng `conversations.last_message_seq`. Sau mỗi lượt, xác minh database và hai role do BE-16 tạo đã được dọn.
- Shared test cấp và thu hồi `UPDATE(last_message_seq)` trên `public.conversations` cho `ai_chatbot_test_app`. ACL trước và sau khớp, Flyway vẫn ở V1 và 10 bảng nghiệp vụ trở về 0 dòng. Cả hai ca rollback BE-11 đã chạy.
- Dev dùng lại đầy đủ quyền BE-13/BE-15. Smoke tạo đúng một session/conversation/CUSTOMER message, stop tiến trình tạo message rồi khởi động JVM khác để xác minh HTTP 200 và 409. Kết nối runtime độc lập đọc một row committed, counter 1. Fixture BE-13/BE-15, 28 products, 36 FAQs, ACL và Flyway history giữ nguyên. Local evidence ghi ID của ba bản ghi smoke mới.

## Kiểm chứng và AI Usage Log

| Nhóm yêu cầu | Kiểm chứng |
| --- | --- |
| TC-01–18, NFR-03 | HTTP 201/200/409 và ACK gốc qua endpoint thật. 100 replay cùng key giữ một message và counter 1. Kiểm hash persisted, Unicode/Vietnamese, escape tương đương, normalization và giới hạn 4.000 scalar. |
| TC-19–34 | Key scope giữa hai conversation, sai owner, token thiếu/sai/hết hạn, sender không tương thích, metadata lỗi an toàn. CLOSED áp dụng đúng thứ tự D02-12. |
| TC-35–43 | 10 request identical cho một 201 và chín 200. Hai payload cạnh tranh cho một 201, bốn 200, năm 409. Distinct keys và mixed workload giữ sequence. PostgreSQL báo retry thật đang đợi row lock, sau đó trả 200 khi transaction trước commit hoặc 201 seq 1 khi transaction trước rollback. Smoke xác minh replay sau restart thực tế. |
| TC-44–50 | Regression BE-11/12/13/14/15, kiểm OpenAPI và DTO. Transaction chỉ gọi database. |

Hai lượt xác minh cuối bằng Maven Wrapper `verify` báo BUILD SUCCESS, 350 test riêng biệt. Shared có 110 Surefire và 224 Failsafe. Disposable có 16 Failsafe, cùng 44 Surefire BE-16 đã nằm trong shared. Disposable được chạy thêm một lượt để đối chiếu NFR-03. Các lượt đều exit 0 với 0 failures, errors hoặc skipped. JVM Temurin 25, compiler `release 21`. Chưa chạy trực tiếp bằng JDK 21. Lệnh và log kết quả nằm ở `backend/target/be16-final`.

AI sử dụng prompt `BE-16 — IDEMPOTENCY & RETRY` và các phê duyệt trong phiên 29/11/2026. AI đối chiếu thứ tự lock và các invariant với đặc tả, triển khai thay đổi, chạy test, đọc log và kiểm Git. Self-review dùng source, diff và kết quả thực thi. [AJBEF v1.0](https://app.notion.com/p/4266743b32188185ba1fce8f7c1d83c4)
