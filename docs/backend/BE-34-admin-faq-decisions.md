# BE-34 — Admin FAQ Management

## Quyết định đã duyệt

Backend Owner duyệt G-01–G-03 và ma trận ACL disposable. BE-34 thực hiện FR-15 P0, UC-06 và TC-ADM-02 theo BR-CT-01. Admin dùng Staff Bearer của BE-27. [REST contract](api-contract.md#g-01--danh-sách-quản-trị-faq) · [OpenAPI](openapi.yaml)

| Mục | Quyết định |
| --- | --- |
| G-01 | Tìm literal trong câu hỏi, filter exact theo intent/subtopic và `isActive`. Mặc định gồm cả active và inactive. Bounded paging theo `updated_at ASC, id ASC`. Edit có thể làm hàng đổi trang. Frontend có thể refresh từ trang 0. |
| G-02 | Các field `intentCode`, `subtopic`, `question`, `answerTemplate` bắt buộc. `isActive` mặc định true. PostgreSQL sinh UUID và `updated_at`. HTTP 201 sau commit có `Location`. |
| G-03 | Field bỏ qua giữ nguyên. Explicit null bị từ chối. Cho sửa intent/subtopic và đổi active hai chiều. Khóa account trước, FAQ sau. No-op giữ `updated_at`. Cùng field dùng giá trị của lượt lấy khóa sau. |
| Projection | Đúng bảy field của draft. V1 có `updated_at` và không có `created_at` trên FAQ. |
| Xung đột | Chỉ `23505` với metadata `uq_faqs_active_intent_subtopic` trả `409 FAQ_ACTIVE_CONFLICT`. Nhiều bản inactive cùng cặp hợp lệ. Driver PostgreSQL giữ phiên bản quản lý hiện có và chuyển compile scope để đọc metadata có kiểu. |
| Transport | JSON UTF-8 giới hạn 32.768 byte thực nhận, độc lập với đa ký tự Unicode và JSON escape. Helper dùng chung duy trì giới hạn 8.192 byte của BE-33. Rate limit riêng G-01–G-03 hoãn đến BE-41. |
| Nội dung | Question tối đa 1.000 scalar sau trim và NFC. `answerTemplate` tối đa 4.000 scalar và dùng validator BE-23. Frontend hiển thị dạng văn bản. ADMIN chịu trách nhiệm về sự thật và phê duyệt nội dung chính sách. |

Sáu intent của `faqs` vẫn theo V1. V2 chỉ mở rộng nhãn prediction. Cả 36 FAQ seed có subtopic canonical. Chỉ bảy cặp seed thuộc routing hiện hành. `SHIPPING_TIME` là khóa lookup được duyệt và chưa có nội dung canonical. Ghi Admin với cặp hợp lệ ngoài routing vẫn giữ kết quả match cũ. BE-23/24/25 đọc dữ liệu commit qua truy vấn mới. Evidence một lượt xử lý đã đọc trước commit có thể vẫn thuộc snapshot cũ. [BE-23](BE-23-faq-matching-decisions.md) · [BE-24](BE-24-decision-engine-decisions.md) · [BE-25](BE-25-bot-reply-decisions.md)

## Quyền kiểm thử

`ai_chatbot_be34_it` dùng ba role `_migrator`, `_app`, `_fixture` và canonical V1. G-01 dùng quyền SELECT trên FAQ, G-02 dùng INSERT theo cột, G-03 dùng SELECT và UPDATE theo cột. Login dùng các cột `staff_users` cần cho BE-27. App có `UPDATE (created_at)` trên `staff_users` để `FOR SHARE`. **Grant này cũng cho phép SQL trực tiếp sửa `created_at`**. Mã ứng dụng chỉ dùng nó để lấy khóa. Fixture có quyền tạo FAQ tổng hợp và tạo tài khoản, lấy ID, đổi `role` và `is_active` cho ca race. Phạm vi quyền không gồm `products`, quyền ghi ID FAQ, hard delete hoặc runtime DDL.

## Kiểm chứng

| Nghiệm thu | Kết quả và log |
| --- | --- |
| Java 21.0.10 default | `mvnw.cmd -o -B -ntp verify` đạt 753/753. Controller BE-33 đạt 29/29 sau refactor transport. `default-verify.log` dòng 383 và 495–505. |
| PostgreSQL 17.9 | `mvnw.cmd -o -B -ntp -Ppostgres-it -DskipTests=false -Dtest=AdminFaqControllerTest -Dit.test=AdminFaqIT verify` đạt 27/27 MVC và 10/10 integration. `disposable-verify.log` dòng 46–50 và 109–130. |
| API và quyền | Admin login thật, kiểm STAFF, Guest, Anonymous, token sai/hết hạn/thu hồi và trạng thái tài khoản. Kiểm DTO, filter, tìm Unicode/literal và giới hạn 32.768/32.769 byte chunked. |
| Transaction | Hai create đồng thời cùng cặp active cho 201 và 409. Sửa khóa và kích hoạt lại trùng đều trả 409. PATCH khác field giữ cả hai. Đồng thời giữa sửa quyền và ghi FAQ được tuần tự hóa bằng khóa account. CHECK `23514` sau UPDATE rollback toàn bộ. Lỗi `23505` ngoài index đích giữ 500. |
| Matcher và renderer | Đọc bản đã commit sau edit, loại hàng inactive và đọc lại khi reactivation hợp lệ. Phí và thời lượng được tra riêng. `SHIPPING_TIME` vẫn thiếu. Subtopic ngoài routing và template không dùng được giữ hành vi fail closed. |
| V1, ACL và cleanup | V1 checksum `159877715`, exact ACL, 30 phép thử bị từ chối với `42501`. PostgreSQL giữ 13 cặp active duy nhất trong 16 fixture rows. Dọn database OID `36729` và ba role OID `36726`, `36727`, `36728`, xác minh vắng mặt theo tên và OID. `disposable-run.log` dòng 11–56 và 74–78. |
| OpenAPI và dependency | Parser kiểm ba route, Bearer, enum legacy, DTO và status. Các route khác khớp baseline. `openapi.log` dòng 1. Artifact chứa PostgreSQL JDBC `42.7.11`. |

Hai lượt nghiệm thu cuối có **763 ca riêng, 790 lượt chạy, 27 lượt MVC lặp**, với 0 failures, 0 errors và 0 skipped. Đồng hồ fixture được tách vào profile tích hợp sau khi lượt default đầu phát hiện xung đột test bean. Kiểm `503` qua mô phỏng MVC. Kiểm matcher, Decision Engine và renderer bằng dữ liệu tổng hợp trên disposable. Luồng live ML và ghi BOT message không tham gia lượt tích hợp này.

## AI Usage Log

Codex đối chiếu SRS, BE-03, V1/V2, seed và BE-23/24/25/27/33. Backend Owner duyệt contract, policy nội dung, transaction và ACL. Codex triển khai và kiểm thử qua Java, HTTP, PostgreSQL, kiểm OpenAPI và rà soát diff. Các log nghiệm thu được giữ trong `backend/target/be34-final/`.
