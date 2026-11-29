# BE-28 — Guest yêu cầu nhân viên

## Phạm vi và truy vết

BE-28 triển khai B-04 cho UC-05, FR-10 (P0) và TC-HO-01. BR-03 và BR-CT-03 chi phối chuyển sang hỗ trợ bởi nhân viên. BR-05 và BR-CT-04 yêu cầu khóa chung với luồng ghi tin nhắn. BR-07 và BR-CT-07 yêu cầu xác thực Guest và kiểm ownership.

## Contract đã duyệt

`POST /api/v1/conversations/{conversationId}/handoff` yêu cầu token Guest còn hiệu lực và đúng owner. Body có thể vắng hoặc là object rỗng `{}` gửi bằng `application/json`. Backend kiểm tối đa 1.024 byte thực nhận, kể cả chunked. Bất kỳ field JSON hoặc tham số query nào cũng bị từ chối.

| State tại thời điểm giữ khóa | Response | Thay đổi đã duyệt |
| --- | --- | --- |
| BOT_ACTIVE | 202 `{"status":"WAITING_AGENT"}` | Chuyển sang WAITING_AGENT, cập nhật `updated_at` và ghi một REQUESTED với `reason=GUEST_REQUEST`, `staff_user_id=NULL` |
| WAITING_AGENT | 202 với cùng DTO | Giữ nguyên trạng thái, timestamp và audit |
| AGENT_ACTIVE | 409 `INVALID_TRANSITION` | Giữ nguyên trạng thái và assignment |
| CLOSED | 409 `CONVERSATION_CLOSED` | Giữ nguyên trạng thái |

Thiếu hoặc sai credential trả 401 `UNAUTHENTICATED`, hết hạn trả 401 `SESSION_EXPIRED`. Cả hai trả `WWW-Authenticate: Guest`. Sai owner và thiếu hội thoại dùng cùng 404 `NOT_FOUND`. UUID, query, JSON sai hoặc body quá giới hạn dùng 400 `VALIDATION_ERROR` hiện có. Body với kiểu nội dung không hỗ trợ trả 415 `UNSUPPORTED_MEDIA_TYPE`.

Lỗi ghi audit đã rollback trả 500 `INTERNAL_ERROR`. DB không khả dụng hoặc kết quả commit chưa rõ trả 503 `SERVICE_UNAVAILABLE`. Với 503 kết quả commit có thể chưa biết. Backend không tự retry. Controller trả thông báo lỗi chung và log loại lỗi cùng request ID.

## Giao dịch và quyền

Guest và AI gọi chung transition của `InternalHandoffService`. Guest recheck ownership và state dưới `FOR NO KEY UPDATE`, cùng protocol với CUSTOMER và BOT. Luồng AI tiếp tục cần tin CUSTOMER đã commit thuộc đúng hội thoại. State, `updated_at` và audit commit trong một giao dịch `REQUIRES_NEW`. Controller trả 202 sau khi giao dịch kết thúc. Assignment, messages và counter được giữ nguyên. Quyết định lặp dựa trên state đang khóa, do đó manual và internal handoff chỉ có một REQUESTED cho lần chuyển trạng thái.

Project Owner phê duyệt PostgreSQL disposable `ai_chatbot_be28_it` và ba role `ai_chatbot_be28_it_migrator`, `ai_chatbot_be28_it_app`, `ai_chatbot_be28_it_fixture`. Ba role có `CONNECT` và `USAGE` trên schema `public`. Chỉ migrator được `CREATE` trong schema để áp V1/V2 nguyên bản. App chỉ có `UPDATE` trên `conversations(status, updated_at, last_message_seq)`. Cột `last_message_seq` phục vụ regression tin nhắn. BE-28 ghi audit bằng `INSERT` của app và đọc minh chứng bằng fixture.

Quyền `INSERT` theo cột trên `conversations` của app có `assigned_staff_id` để khớp câu lệnh tạo hội thoại trong disposable. Luồng Guest chủ động tạo `BOT_ACTIVE` với assignment `NULL`, còn giới hạn cho state này được PostgreSQL CHECK thực thi. App không được cập nhật assignment hiện có hoặc ghi bảng tài khoản Staff. Phạm vi phê duyệt chỉ bao gồm database disposable và các quyền theo cột đã duyệt.

## Kiểm chứng và giới hạn

| Hạng mục | Kết quả hoặc điều kiện còn lại |
| --- | --- |
| HTTP và validation | Java 21 default suite đạt 633 ca, gồm 22 ca MockMvc B-04. Phủ body 1.023/1.024/1.025 byte, input sai, Guest auth, state và response lỗi giả lập. |
| PostgreSQL | PostgreSQL 17.9 đạt 92/92 ca. `GuestHandoffIT` đạt 19/19, kiểm HTTP thật cho cả bốn state, Guest owner, token hết hạn, body chunked, một audit, replay và Guest creation `BOT_ACTIVE` với assignment `NULL`. |
| Atomicity và concurrency | CHECK audit trả SQLSTATE `23514` và HTTP 500. Kết nối đọc độc lập xác nhận rollback state, timestamp, audit, counter và messages. Khóa thật serialize manual/manual, manual/internal theo hai thứ tự và BOT/manual theo hai thứ tự. ML đang chờ trả kết quả bị chặn sau khi handoff commit. |
| Regression | `AiProcessingIT` 8, `BotReplyIT` 17, `MlFallbackIT` 23, `CustomerMessageIT` 16 và `MessageHistoryIT` 9. Chỉ mở rộng guard để các suite nhận đúng JDBC URL và cặp role BE-28. Probe Guest tách riêng khỏi probe BOT hiện có. Giữ nguyên assertion regression. |
| ACL và cleanup | Đối chiếu quyền hiệu lực theo cột và Flyway checksum trước/sau. Runtime nhận SQLSTATE `42501` khi sửa assignment, role hoặc mật khẩu Staff và khi đọc audit hoặc Flyway history. Xóa đúng database và ba role disposable theo OID, xác nhận các tên đã vắng mặt. |
| Staff compatibility | Source BE-27 giữ cap 512, mỗi account một phiên và Argon2id đã duyệt. `StaffCredentialPolicyTest` chạy lại, gồm cấp phiên đồng thời, thay thế và thu hồi. Kiểm thử HTTP logout của `StaffAuthIT` là minh chứng lịch sử của BE-27. |
| Frontend | Response manual cung cấp WAITING_AGENT. Handoff do AI và reconnect vẫn cần hướng đọc state riêng. B-03, notification và WebSocket nằm ngoài BE-28. AI mặc định tắt. |
| Đối chiếu yêu cầu | Dùng SRS, roadmap tiếng Việt hiện có và contract trong repo. Không tìm thấy file mang đúng tên `Latest Backend roadmap (6).docx`. |

Default build dùng `mvnw.cmd -o -B -ntp verify`. PostgreSQL dùng `mvnw.cmd -o -B -ntp -Ppostgres-it -Dtest=GuestHandoffControllerTest -Dit.test=GuestHandoffIT,AiProcessingIT,BotReplyIT,MlFallbackIT,CustomerMessageIT,MessageHistoryIT verify`. Hai lượt có 725 ca khác nhau và 747 lượt chạy, gồm 22 ca MockMvc chạy lại. Cả hai lượt có 0 failures, 0 errors, 0 skipped. Log local nằm trong `backend/target/be28-final`.

## AI Usage Log

Codex đối chiếu SRS và repo, triển khai B-04 dựa trên dịch vụ BE-26, bổ sung kiểm thử và cập nhật OpenAPI. Project Owner duyệt contract, transaction design và ma trận ACL trước khi provision. Codex chạy hai lượt kiểm chứng cuối, đối chiếu bằng chứng PostgreSQL và dọn tài nguyên theo OID.
