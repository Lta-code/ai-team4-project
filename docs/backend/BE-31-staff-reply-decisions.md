# BE-31 — Staff Reply

## Phạm vi và contract

D-03 `sendStaffMessage` thực hiện FR-12, FR-03, FR-17 và bước 4 UC-05. TC-ACL-03 yêu cầu từ chối Staff ngoài assignment. TC-IDEM-01/02/03 bao phủ replay, conflict và race. TC-HO-05 yêu cầu giữ guard BOT khi Agent đã nhận.

`POST /api/v1/staff/conversations/{conversationId}/messages` chỉ nhận Bearer theo BE-27 của STAFF active đang được gán với hội thoại AGENT_ACTIVE. Request JSON chỉ có UUID `clientMessageId` và string `content`. Giới hạn 65.536 byte thực nhận, kể cả chunked, và 4.000 Unicode scalar values sau decode. Backend giữ nguyên chuỗi hợp lệ và áp dụng cùng quy tắc blank, NUL, surrogate và UTF-8 như contract đã duyệt. Actor lấy từ `StaffPrincipal.staffId`.

ACK có đúng tám trường `messageId`, `conversationId`, `clientMessageId`, `sequenceNo` dạng chuỗi, `senderType=STAFF`, `content`, `repliedToMessageId=null` và `createdAt` UTC. Tin mới trả 201 sau commit. Replay hợp lệ trả 200 với ACK gốc.

401 dùng Staff Bearer challenge. 403 áp dụng cho role hoặc assignment ngoài phạm vi, 404 cho ID không tồn tại. Hai mã này có thể tiết lộ sự tồn tại của hội thoại cho Staff đã xác thực. Caller còn assignment trên CLOSED nhận 409 `CONVERSATION_CLOSED`. Mất assignment hoặc state đủ điều kiện làm mất quyền replay. Trạng thái và ACL của các route khác giữ nguyên.

## Giao dịch, idempotency và event

BE-30 và BE-31 dùng chung bước khóa account `FOR SHARE` để kiểm lại role và active. Transaction `READ_COMMITTED` có timeout 5 giây và đặt `SET LOCAL lock_timeout = '4s'`. Bước tiếp theo khóa hội thoại `FOR NO KEY UPDATE` và kiểm assignment/state trước lookup key. Staff, Customer và Bot dùng chung counter, với counter increment và INSERT nguyên tử.

Hash dùng chung logic BE-16. Backend băm SHA-256 hex thường của JSON UTF-8 gọn chứa `content` rồi đối chiếu nhãn sender, actor, hash và nội dung gốc. Xung đột trả 409 `IDEMPOTENCY_CONFLICT`. Khi đúng unique constraint `uq_messages_conversation_client` trả 23505 và transaction đã rollback, controller chỉ thử đọc và replay một lần trong transaction mới, có recheck ACL. Commit chưa rõ kết quả trả 503 và không tự retry.

`StaffMessageCommitted` chứa ID và sequence, được phát sau commit cho tin mới. Replay và rollback không phát event. STAFF message không phát `CustomerMessageCommitted` hay kích hoạt ML. Listener lỗi sau commit không thay đổi ACK hoặc row đã lưu. Event nội bộ trong process không có bảo đảm durable exactly-once.

## PostgreSQL và kiểm chứng

PostgreSQL disposable `ai_chatbot_be31_it` chạy V1 nguyên bản, checksum `159877715`. App chỉ cập nhật `conversations(last_message_seq)` và chỉ đọc/chèn message theo cột đã duyệt. App không có quyền audit hoặc đổi assignment/state. App và fixture có grant `UPDATE staff_users(created_at)` để giữ `FOR SHARE`. SQL trực tiếp có thể cập nhật cột này. Application giữ nguyên timestamp, đã kiểm từ kết nối độc lập. Fixture context riêng chạy claim service BE-30, Guest endpoints BE-15/16/17 và BOT guard BE-25.

| Ca kiểm thử | Kết quả |
| --- | --- |
| HTTP, ACL và history | STAFF đã claim gửi được. Guest owner thấy đúng ACK trong lịch sử, Guest khác nhận 404. Các credential và assignment ngoài phạm vi bị từ chối. |
| Race và idempotency | Hai Staff request đồng thời cùng key cho đúng một 201 và một 200. CUSTOMER/STAFF dùng seq 1 và 2 trên cùng row. Cross-sender không lộ ACK. 23505 thật rollback và đọc lại row thắng. |
| Atomicity và notification | CHECK attribution 23514 rollback cả counter, giữ lịch sử và không phát event. Listener lỗi sau commit vẫn trả ACK đã lưu. BOT muộn bị chặn. |
| Thay đổi quyền | Cả hai thứ tự với đổi role và deactivate được kiểm. Nhánh account đổi trước từ chối lần gửi. Nhánh reply trước giữ khóa tới commit và từ chối replay sau khi quyền thay đổi. |
| Quyền DB | Actor/role/state/assignment và audit ngoài ACL bị từ chối. Đã xác nhận cleanup đúng tên và OID của database và ba role. |

Java 21.0.10 chạy `mvnw.cmd -o -B -ntp verify` với 678 default tests. Lệnh `mvnw.cmd -o -B -ntp -Ppostgres-it -Dtest=StaffReplyControllerTest -Dit.test=StaffReplyIT verify` chạy 15 PostgreSQL tests và lặp 16 MockMvc tests. Hai lượt cuối có 693 ca khác nhau, 709 lượt chạy và 0 failures, errors, skipped. Uncertain commit được kiểm bằng mock. Dùng regression qua production path cần thiết trong `StaffReplyIT`. Log local ở `backend/target/be31-final`.

## Khoảng trống Frontend

UI Staff có thể hiển thị ACK của lần gửi. Việc nạp lại lịch sử khi mở hoặc refresh cần contract riêng. Đề xuất `GET /api/v1/staff/conversations/{conversationId}/messages` với Staff Bearer, đúng assignee, AGENT_ACTIVE và cùng cursor `afterSeq/pageSize` của BE-17. BE-31 đã kiểm Guest history và giữ proposal Staff history chờ phê duyệt.

## AI Usage Log

Codex đối chiếu yêu cầu, triển khai reply và tái sử dụng hashing/khóa account, chạy kiểm thử và đối chiếu PostgreSQL. Project Owner duyệt D-03 và ACL trước khi provision. Fixture role chỉ dùng trong context regression đã duyệt.
