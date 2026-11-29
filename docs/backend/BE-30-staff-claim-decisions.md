# BE-30 — Nhân viên nhận hội thoại

## Phạm vi và contract

D-02 `claimConversation` thực hiện phần claim của FR-11 P0 và bước 3 của UC-05. TC-HO-02/04 yêu cầu hai Staff tranh cùng hội thoại cho đúng một 200, một 409 và assignment khớp người thắng. BR-05, BR-07, BR-CT-04 và NFR-05/08 chi phối state, quyền và audit.

`POST /api/v1/staff/conversations/{conversationId}/claim` chỉ cho STAFF active theo BE-27. ADMIN vẫn xem D-01. Client gửi body vắng hoặc JSON `{}` với tối đa 1.024 byte thực nhận, kể cả chunked. Actor lấy từ principal. Backend từ chối query ngoài contract và field JSON bất kỳ.

Hội thoại `WAITING_AGENT` chưa gán được chuyển sang `AGENT_ACTIVE`. Response 200 gồm đúng `conversationId`, `status`, `lastMessageSeq` dạng chuỗi, `assignedToMe=true`, `createdAt` UTC, `updatedAt` UTC và `assignedStaffId` bằng ID caller. Hội thoại đã tồn tại nhưng ngoài điều kiện, kể cả claim lặp, trả 409 `CLAIM_CONFLICT`. UUID hợp lệ không có hội thoại trả 404 `NOT_FOUND`. Lỗi input/app auth/media lần lượt dùng 400, 401/403 hoặc 415 theo contract hiện có.

## Giao dịch và concurrent authorization

Service chạy một transaction `READ_COMMITTED`, timeout 5 giây. Trên JDBC connection của transaction, `SET LOCAL lock_timeout = '4s'` giới hạn chờ khóa và tự hết hiệu lực khi transaction kết thúc.

Thứ tự khóa là account `FOR SHARE`, hội thoại `FOR NO KEY UPDATE`, rồi audit. Sau khi giữ khóa account, service kiểm lại active và role. Account thay đổi trước thì claim thấy giá trị mới. Nếu claim giữ khóa trước, account writer chờ commit. Cơ chế session và revoke của BE-27 giữ nguyên. Thu hồi session không hủy ngược request đã qua xác thực.

Update có guard `WAITING_AGENT AND assigned_staff_id IS NULL`. Assignment, state, timestamp và audit `CLAIMED` với actor là caller và reason `STAFF_CLAIM` commit cùng nhau. Controller trả 200 sau khi proxy transaction trả về. `last_message_seq` và messages giữ nguyên. Lỗi CHECK audit đã rollback trả 500. Lỗi khả dụng, lock timeout hoặc kết quả commit chưa rõ trả 503. Backend không tự retry.

## PostgreSQL và nghiệm thu

Disposable `ai_chatbot_be30_it` chạy V1 nguyên bản trên PostgreSQL 17.9 với checksum `159877715`. Runtime chỉ cập nhật `conversations(status, assigned_staff_id, updated_at)` cho claim và chèn audit theo quyền đã duyệt. Grant `UPDATE staff_users(created_at)` cho phép `SELECT FOR SHARE`. PostgreSQL cũng cho phép cập nhật cột này bằng SQL trực tiếp. Application chỉ khóa và đọc role/active. Kiểm thử độc lập xác nhận `created_at` giữ nguyên.

Fixture role dùng context riêng cho BE-28 và BOT persistence. Đã xác minh effective ACL, lỗi `42501` cho quyền ngoài phạm vi, và cleanup đúng database cùng ba role theo tên/OID. Dev và shared test nằm ngoài lượt chạy.

| Ca nghiệm thu | Kết quả |
| --- | --- |
| HTTP, DTO, queue, assigned ACL | Claim thật trả đúng bảy field. Replay 409 không đổi row. HTTP queue loại hội thoại sau commit và guard chat chỉ cho đúng Staff được gán. |
| Double claim | Hai connection thật cùng chờ row lock. Đúng một 200, một 409, một assignment và một CLAIMED. |
| Quyền thay đổi đồng thời | Kiểm hai thứ tự cho cả đổi role và deactivate. Account writer thắng thì claim trả 403/401. Claim thắng thì writer chờ đến commit. |
| Lock timeout | Cùng transaction xác nhận PostgreSQL lock timeout 4 giây và isolation read committed. Với blocker còn giữ row, HTTP trả 503 sau khoảng 4,06 giây, không ghi state/audit. |
| Rollback và BOT | Lỗi CHECK `23514` trả 500, giữ snapshot từ kết nối độc lập. BOT đã commit trước handoff giữ nguyên và BOT sau claim bị chặn. |

`mvnw.cmd -o -B -ntp verify` đạt 662 default tests trên Java 21.0.10. `mvnw.cmd -o -B -ntp -Ppostgres-it -Dtest=StaffClaimControllerTest -Dit.test=StaffClaimIT verify` đạt 14 PostgreSQL tests và chạy lại 14 MockMvc tests. Hai lượt cuối gồm 676 ca khác nhau, 690 lượt chạy và 0 failures, errors hoặc skipped. Uncertain commit được kiểm bằng mock. Các integration suite đầy đủ của BE-27/28/29 và BE-25 không chạy lại. Regression dùng những production path cần thiết trong `StaffClaimIT`. Log local nằm trong `backend/target/be30-final`.

## AI Usage Log

Codex đối chiếu yêu cầu và contract, triển khai transaction claim, bổ sung kiểm thử và đối chiếu bằng chứng PostgreSQL. Project Owner phê duyệt contract, lock order và ACL trước khi provision. Bộ test sử dụng fixture tổng hợp và context test riêng cho handoff/BOT.
