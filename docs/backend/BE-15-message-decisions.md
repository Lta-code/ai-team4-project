# BE-15 — CUSTOMER message và cấp sequence

Tài liệu ghi lại lần bàn giao BE-15. BE-16 thay hành vi duplicate tạm thời bằng replay ngữ nghĩa và giữ nguyên wire DTO, hash, transaction cùng quyền runtime. [Quyết định BE-16](BE-16-idempotency-decisions.md)

## Nguồn và quyết định

Baseline `049d08aba172f1383403d3df9125ac1ed577d252`. Đối chiếu SRS FR-03, §7.3–7.6, roadmap BE-15/16, BE-02 T-02/T-03/T-13, BE-03 B-01/§9.2, OpenAPI `MessageInput`/`Message` và Flyway V1. Quyền sở hữu và lỗi xác thực kế thừa BE-14. Payload hash bắt buộc cho CUSTOMER theo `ck_messages_customer_hash`. `uq_messages_conversation_seq` và `uq_messages_conversation_client` giữ uniqueness trong mỗi conversation.

| Quyết định | Phạm vi | Trạng thái |
| --- | --- | --- |
| D03-02 | ACK CUSTOMER dùng `sequenceNo` dạng chuỗi thập phân. PostgreSQL giữ BIGINT. | Backend Owner xác nhận cho Guest demo ngày 29/11/2026. |
| D03-03 | Tối đa 4.000 Unicode scalar values sau JSON decode. Từ chối UTF-8 lỗi, content thiếu, null, rỗng, chỉ Unicode White_Space, NUL hoặc surrogate đơn lẻ. Giữ nguyên content hợp lệ. | Backend Owner xác nhận cho Guest demo ngày 29/11/2026. V1 vẫn kiểm `length(btrim(content))` đến 4.000. |
| Duplicate / BE-16 | BE-15 từ chối mọi duplicate `clientMessageId` trong cùng conversation bằng `409 IDEMPOTENCY_CONFLICT` và rollback counter. Replay `200` theo payload và sender thuộc BE-16. | BE-15 đã được phê duyệt. Chính sách replay D02-12 vẫn mở. |
| Conversation state | Cho phép `BOT_ACTIVE`, `WAITING_AGENT`, `AGENT_ACTIVE`. `CLOSED` trả `409 CONVERSATION_CLOSED`. | Theo BE-02/03. |

### Payload hash

Hash nhận đúng một field là `content` đã decode. Backend ghi chuỗi SHA-256 hex thường dài 64 ký tự của bytes UTF-8 cho JSON gọn `{"content":"…"}`. JSON giữ ký tự Unicode hợp lệ ở dạng literal UTF-8, escape dấu nháy kép, backslash và control U+0000–U+001F theo JSON. Control có biểu diễn ngắn dùng escape ngắn. Các control còn lại dùng `\u00XX` với chữ số hex viết hoa. Dấu slash giữ nguyên. Chuỗi JSON ngoài value không có khoảng trắng thừa, BOM hoặc newline cuối. Backend giữ khoảng trắng và mọi dạng Unicode của content, đồng thời loại NUL trước khi tính hash. Sender, `clientMessageId`, các ID khác, sequence và timestamp được xử lý riêng.

| Content sau decode | SHA-256 hex |
| --- | --- |
| `Hello` | `4463b468c94d399dd6e540df3c055c88c7c4bf423189d5e63d9c6b7c1075138e` |
| `é` U+00E9, từ literal JSON hoặc từ escape `\u00E9` | `01d325d14936d6d8dda9eb8eb6b33b2f31ff1d88ffa53b05a5331ed8d59adbfc` |
| `e` + U+0301 | `2347ecceb40204166aabc7ae5c8694b7c00c0db5f8864268c1800cd2242336e9` |

## Transaction và SQL

Một `SELECT ... FOR NO KEY UPDATE` khóa đúng row theo `id AND customer_session_id`, đọc state và counter trực tiếp từ PostgreSQL. Projection tránh dùng lại entity Conversation đã có trong persistence context. SQL UPDATE giữ scope owner và chỉ ghi `last_message_seq`. Cách này giữ quyền theo cột và tránh UPDATE rộng từ dirty checking. Contract BE-15 chưa yêu cầu cập nhật `updated_at` khi gửi, nên quyền ghi cột này giữ nguyên. Message được lưu qua JPA, `createdAt` dùng mapping UTC hiện có. Transaction của service bao cả counter và INSERT. Controller nhận DTO sau commit và chuyển lỗi thành response đã che nội dung.

Row lock giữ tới cuối transaction. Hai conversation có hai row lock độc lập. Luồng không gọi ML hoặc tạo BOT message. Timeout transaction 5 giây là giới hạn kỹ thuật. `FOR NO KEY UPDATE` cần quyền UPDATE trên ít nhất một cột cùng bảng. [PostgreSQL 17 SELECT](https://www.postgresql.org/docs/17/sql-select.html)

## Quyền và môi trường kiểm thử

Preflight PostgreSQL 17.9 tại `127.0.0.1:5432` xác nhận dev thiếu INSERT `messages` và UPDATE counter. Shared test có INSERT `messages` và thiếu UPDATE counter. Cả hai có SELECT `conversations`. Backend Owner phê duyệt hai môi trường riêng và quyền theo cột cho BE-15 ngày 29/11/2026.

Chủ bảng `ai_chatbot_migrator` đã chạy hai lệnh sau trong một transaction trên **`ai_chatbot_dev`**. Cả 10 cột INSERT khớp SQL Hibernate thực tế trên disposable PostgreSQL. Postflight xác minh chỉ 11 column ACL này thay đổi, giữ nguyên 11 quyền INSERT BE-13 và các quyền còn lại.

```sql
GRANT UPDATE (last_message_seq) ON TABLE public.conversations TO ai_chatbot_app;
GRANT INSERT (id, conversation_id, replied_to_message_id, client_message_id, sequence_no,
              sender_type, sender_staff_user_id, content, request_payload_hash, created_at)
ON TABLE public.messages TO ai_chatbot_app;
```

SQL hoàn nguyên quyền runtime dev dành cho table owner khi có phê duyệt. Quyền dev đang được giữ để chạy demo.

```sql
REVOKE UPDATE (last_message_seq) ON TABLE public.conversations FROM ai_chatbot_app RESTRICT;
REVOKE INSERT (id, conversation_id, replied_to_message_id, client_message_id, sequence_no,
               sender_type, sender_staff_user_id, content, request_payload_hash, created_at)
ON TABLE public.messages FROM ai_chatbot_app RESTRICT;
```

Table owner `ai_chatbot_test_migrator` đã cấp và thu hồi đúng quyền tạm sau regression trên **`ai_chatbot_test`**. Catalog ACL trước và sau khớp, cả 10 bảng nghiệp vụ có 0 dòng và Flyway vẫn ở V1.

```sql
GRANT UPDATE (last_message_seq) ON TABLE public.conversations TO ai_chatbot_test_app;
REVOKE UPDATE (last_message_seq) ON TABLE public.conversations FROM ai_chatbot_test_app RESTRICT;
```

Truy vấn đối chiếu kết nối runtime dev. Sau GRANT, `counter_update=true`, `message_insert_columns=10` và `table_update=false`.

```sql
SELECT current_database(), current_user, session_user,
       has_column_privilege(current_user, 'public.conversations', 'last_message_seq', 'UPDATE') AS counter_update,
       has_table_privilege(current_user, 'public.conversations', 'UPDATE') AS table_update,
       (SELECT count(*) FROM pg_attribute
        WHERE attrelid = 'public.messages'::regclass AND attnum > 0 AND NOT attisdropped
          AND has_column_privilege(current_user, attrelid, attnum, 'INSERT')) AS message_insert_columns;
```

`CustomerMessageIT` chạy HTTP thật với **`ai_chatbot_be15_it`**, runtime `ai_chatbot_be15_it_app` và pool riêng của application. Flyway áp dụng V1 và V2 bằng `ai_chatbot_be15_it_migrator`. Runtime có SELECT cần thiết, INSERT theo cột fixture và UPDATE riêng `conversations.last_message_seq`. Read-back dùng kết nối vật lý độc lập với application. Đã đóng kết nối, drop và xác minh vắng mặt đúng database và hai role tạo cho lượt chạy.

Smoke dev dùng `ai_chatbot_app` tạo một session và conversation riêng rồi gửi một CUSTOMER message. Cả hai POST trả 201. Kết nối độc lập xác nhận ownership, payload hash và sequence bằng counter 1. Ba bản ghi mới phục vụ demo được giữ lại, ID ghi trong local evidence. Fingerprint của các bản ghi cũ, dữ liệu demo và Flyway history giữ nguyên.

## Kiểm chứng và AI Usage Log

- Prompt nguồn `BE-15 — CUSTOMER MESSAGE API & SEQUENCE ALLOCATION` và phê duyệt `BE-15 — FINAL APPROVAL, VERIFICATION & DELIVERY`, ngày 29/11/2026. Đã đối chiếu AJBEF v1.0 về requirements, least privilege, verification và human approval. [AJBEF v1.0](https://app.notion.com/p/4266743b32188185ba1fce8f7c1d83c4)
- AI đối chiếu đặc tả, implementation, review diff, chạy tests và lấy bằng chứng PostgreSQL. Backend Owner duyệt contract, lock và quyền database trong phạm vi demo. Self-review dựa trên code và kết quả thực thi.
- Hai lượt Maven `verify` đạt 330 ca riêng biệt. Shared regression gồm 99 Surefire và 224 Failsafe, bao gồm hai ca rollback BE-11. Disposable chạy 7 Failsafe của BE-15 và chạy lại 33 Surefire của BE-15. Mỗi lượt exit 0 với 0 failures, errors hoặc skipped. Build bằng Temurin 25, compiler `release 21`. Chưa chạy trực tiếp bằng JDK 21. Local evidence ở `backend/target/be15-delivery`.

| Nhóm yêu cầu | Bằng chứng hoặc giới hạn hiện tại |
| --- | --- |
| TC-01–14 và TC-41–43 | `CustomerMessageControllerTest` dùng route production qua guard BE-14 với write service mô phỏng. Kiểm DTO, header, validation Unicode, giả `senderType`, deny trước write và response lỗi. `GuestConversationIT` kiểm expiry và ownership với PostgreSQL cho guard. |
| TC-15–19, TC-22, TC-26 và TC-42 | `CustomerMessageServiceTest` kiểm state table, thứ tự lock/update/insert, hash và scoped lookup khi gọi service trực tiếp. |
| TC-20–38 | `CustomerMessageIT` xác nhận HTTP 201 sau commit và read-back độc lập. Với ba worker, 10 request hợp lệ và một duplicate cạnh tranh cho kết quả 10 HTTP 201, một HTTP 409, sequence 1–10 và counter 10. Conversation thứ hai có sequence 1–2 và counter 2. |
| TC-39 | Kiểm quy tắc state sau row lock qua unit test. Chưa chạy thay đổi state cạnh tranh. Phần workflow handoff/close thuộc các task sau. |
| TC-44–46 | Regression BE-12/13/14 đã chạy. |
| TC-47 | Review service chỉ thấy repository calls trong transaction. `CustomerMessageIT` xác minh số row CUSTOMER đúng số ACK thành công. |
