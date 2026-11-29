# BE-25 — Lưu BOT reply an toàn

## Căn cứ và trạng thái

Baseline là BE-24 ở `645ff01a1ada16f3b0da53bf78aeb4bf1e9cf251` trên `feature/backend`. Roadmap BE-25, SRS BR-04, BR-05 và BR-CT-04 yêu cầu render từ dữ liệu đã kiểm chứng, khóa hội thoại và kiểm `BOT_ACTIVE` trước khi ghi. Backend Owner đã phê duyệt routing, mẫu, transaction boundary, idempotency, retry, event và PostgreSQL disposable trong `BE-25 — POLICY APPROVAL & CONTINUATION`.

## Chính sách và triển khai

| Vấn đề | Triển khai | Căn cứ trong repository |
| --- | --- | --- |
| Grounding | Render từ `DecisionResult` hiện có. `AUTO_REPLY` mới thử lưu BOT. `CLARIFY` và `HANDOFF` ghi nhận outcome sau khi lưu prediction. | `DecisionEngine`, `DecisionResult`, `BusinessAiDecisionProvider` |
| Mẫu và nội dung | Giữ nguyên greeting và FAQ template đã xác thực. Product info và comparison chỉ hiện fact được yêu cầu, recommendation tối đa 5 dòng và báo rõ nếu có phần bị lược. Evidence thiếu hoặc mâu thuẫn, nội dung rỗng, marker chưa xử lý và vượt 4.000 Unicode scalar đều chặn ghi. | `CustomerText.valid`, `FaqMatchResult.Evidence.isUsableTemplate`, `ck_messages_content` |
| Reply target | Dùng ID do Backend xử lý. Trong transaction khóa hội thoại, chỉ chấp nhận tin `CUSTOMER` đã commit của chính hội thoại. BOT có `sender_staff_user_id = NULL` và `request_payload_hash = NULL`. | `ck_messages_staff_attribution`, `ck_messages_customer_hash`, `fk_messages_reply_same_conversation` |
| Trạng thái và sequence | Khóa `FOR NO KEY UPDATE` ở `READ_COMMITTED`, kiểm `BOT_ACTIVE` dưới khóa, cấp số từ `last_message_seq` rồi INSERT cùng transaction. | `ConversationRepository.lockOwnedForSend`, `CustomerMessageService.send`, `uq_messages_conversation_seq` |
| Idempotency | Kiểm tối đa hai row BOT theo reply target dưới khóa. `client_message_id` lấy từ `UUID.nameUUIDFromBytes(UTF-8("ai-chatbot:be25:bot-reply:" + customerMessageId))`. Replay đúng nội dung là no-op. Nhiều BOT cho cùng target, nội dung khác hoặc key bị row khác chiếm trả `CONFLICT`. JPA sinh riêng UUID của BOT row. Unique-key violation chưa xác minh vẫn là lỗi ghi. | `uq_messages_conversation_client`, `ix_messages_replied_to` |
| Hai ranh giới commit | BE-19 commit trước, BOT dùng transaction riêng. Lỗi BOT giữ CUSTOMER và prediction. BE-20 giữ retry hiện tại, BOT có một lần thử. | `AiProcessingService`, `PredictionPersistenceService` |
| Nội bộ sau commit | `BotMessageCommitted` mang BOT message ID, conversation ID và sequence. Đăng ký `TransactionSynchronization` khi transaction còn mở. Publisher chỉ phát trong `afterCommit`. Lỗi runtime của consumer được ghi bằng message ID sau commit. | Quy ước hậu commit của BE-20. Event type khác `CustomerMessageCommitted`. |

### Mẫu sản phẩm đã duyệt

| Intent | Dòng mở đầu |
| --- | --- |
| `PRODUCT_INFO` | Thông tin sản phẩm: |
| `PRODUCT_COMPARISON` | So sánh theo thông tin đã ghi nhận: |
| `PRODUCT_RECOMMENDATION` | Sản phẩm phù hợp với tiêu chí: |

Mỗi sản phẩm nằm trên một dòng `- {tên} ({SKU})`, có thể kèm các fact `Giá ghi nhận: {số} VND`, `Số lượng tồn ghi nhận: {số}`, `Loại phụ kiện: {giá trị}`, `Kết nối: {giá trị}`, `RAM: {số} GB` hoặc `Dung lượng lưu trữ: {số} GB`. Dòng cuối cho recommendation bị cắt là `Danh sách chỉ hiển thị một phần kết quả phù hợp.`

## Kiểm thử PostgreSQL

Kiểm thử chỉ dùng database `ai_chatbot_be25_it` và ba role tách biệt. V2 cần cho các intent PhoBERT như `GREETING`, `SHIPPING_INFO` và `FALLBACK` trong `intent_predictions`. Runtime dùng `UPDATE(last_message_seq)` và INSERT theo cột cho messages và predictions. Fixture mô phỏng trạng thái qua `UPDATE(status, assigned_staff_id)` với staff thỏa `ck_conversations_assignee`.

| Role | Quyền giới hạn trong disposable |
| --- | --- |
| `ai_chatbot_be25_it_migrator` | `CONNECT`, `USAGE, CREATE` trên schema `public`. Sở hữu các object do Flyway tạo. |
| `ai_chatbot_be25_it_app` | `CONNECT`, `USAGE`. `SELECT` theo cột các entity `customer_sessions`, `conversations`, `messages`, `intent_predictions`, projection `products(id, sku, name, category, price, stock_qty, attributes_json, is_active)`, `faqs(id, intent_code, subtopic, answer_template, is_active)` và `model_versions(id, version)`. `UPDATE conversations(last_message_seq)`. `INSERT customer_sessions(id, public_token_hash, created_at, expires_at)`, `conversations(id, customer_session_id, assigned_staff_id, status, last_message_seq, created_at, updated_at)`, `messages(id, conversation_id, replied_to_message_id, client_message_id, sequence_no, sender_type, sender_staff_user_id, content, request_payload_hash, created_at)` và `intent_predictions(message_id, model_version_id, intent_code, confidence, decision)`. |
| `ai_chatbot_be25_it_fixture` | `CONNECT`, `USAGE`. `SELECT` theo cột trên `conversations(id, customer_session_id, status, last_message_seq)`, `messages`, `intent_predictions(id, message_id, model_version_id, intent_code, confidence, decision)`, `customer_sessions(id)`, `model_versions(id, version, active)` và `staff_users(id)`. `UPDATE conversations(status, assigned_staff_id)`. `INSERT customer_sessions(public_token_hash, expires_at)`, `conversations(customer_session_id, status, last_message_seq)`, `messages(id, conversation_id, replied_to_message_id, client_message_id, sequence_no, sender_type, sender_staff_user_id, content, request_payload_hash)`, `model_versions(version)`, `staff_users(email, password_hash, role)`, `products(sku, name, category, price, stock_qty, attributes_json)` và `faqs(intent_code, subtopic, question, answer_template)`. |

Race dùng các kết nối độc lập và `pg_blocking_pids` để kiểm chứng waiter thật sự bị chặn. Probe rollback gửi BOT có sender staff sau khi đã cấp sequence để PostgreSQL từ chối bằng `ck_messages_staff_attribution`. Fixture chỉ mô phỏng thao tác đổi state và assignee. Claim thật thuộc BE-30.

| Nhóm | Minh chứng |
| --- | --- |
| Renderer | Greeting và FAQ giữ nguyên nội dung, fact theo đúng yêu cầu, giá `BigDecimal`, NULL và stock bằng 0, comparison đủ target, recommendation giới hạn và báo cắt, validation Unicode/marker |
| Target, trạng thái và replay | Cùng hội thoại và sender `CUSTOMER`, ba trạng thái chặn BOT, duplicate cùng và khác nội dung, key collision, các hội thoại độc lập |
| Hai thứ tự khóa | Kết nối độc lập và latch có timeout. Chứng minh lock wait bằng PostgreSQL, test state-update thắng trước và trong lúc chờ khóa, rồi BOT thắng khi state-update chờ. |
| Atomic rollback | Gây lỗi INSERT bằng CHECK có sẵn sau khi đã tăng counter. Kết nối độc lập kiểm counter, message và event, rồi ghi tin hợp lệ tiếp theo. |
| Composition | HTTP ACK trước ML, business provider thật với ML mock, prediction đã commit trước BOT, cache evidence qua BE-19 retry, lỗi BE-19 và lỗi BOT độc lập, event quan sát được row đã commit. |

## Kiểm chứng baseline

`mvnw.cmd -o -B -ntp verify` với Java 21.0.10 cho 577 lượt test đạt, không có failure, error hay skip. Đây là kết quả trước khi bổ sung implementation BE-25. Log đã lưu tại `backend/target/be25-final/default-baseline.log`, dòng 303, 312 và 317. Preflight repository, migration và disposable ghi tại `backend/target/be25-final/preflight.log`.

## Kết quả nghiệm thu

| Lệnh trên Java 21.0.10, Maven 3.9.12 | Kết quả | Log trong `backend/target/be25-final/` |
| --- | --- | --- |
| `mvnw.cmd -o -B -ntp verify` | 595 Surefire, exit 0 | `default-verify.log` |
| `mvnw.cmd -o -B -ntp -Ppostgres-it -Dtest=AiProcessingServiceTest,BotReplyRendererTest -Dit.test=AiProcessingIT,BotReplyIT verify` | 44 Surefire chạy lại và 25 Failsafe trên PostgreSQL 17.9, exit 0 | `disposable-verify.log` dòng 208–233, `disposable-run.log` dòng 41–71 |
| `java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=test,migration --spring.flyway.target=2` | Flyway V1 `159877715` và V2 `-1092158851` thành công, exit 0 | `flyway-v1-v2.log`, `disposable-run.log` dòng 8–10 |

Lượt nghiệm thu cuối có 620 ca riêng biệt, 664 lượt thực thi, trong đó 44 lượt lặp và 0 failures/errors/skipped. Trong 25 ca Failsafe có 8 ca BE-20 và 17 ca BE-25. Log các lượt chẩn đoán được giữ riêng. Lượt PostgreSQL đầu phát hiện quyền đọc còn thiếu cho Guest ownership và assertion BE-20 đọc prediction theo ID. Đã bổ sung các cột cần thiết trong quyền được duyệt và chạy lại toàn bộ tập đã chọn. Lượt nghiệm thu không chạy các suite dành riêng cho `ai_chatbot_test` hoặc disposable của task khác.

ACL xác minh trước và sau test, gồm quyền UPDATE duy nhất `last_message_seq` của runtime, không có DDL, DELETE, TRUNCATE hay access Flyway history. Hậu kiểm xác nhận BOT reply có đúng target CUSTOMER, cùng hội thoại, duy nhất theo target và nằm trong sequence đã ghi. Nhật ký xác nhận xóa đúng một database và ba role vừa tạo theo OID, rồi kiểm tra lại sự vắng mặt. Xem `disposable-run.log` dòng 11–40 và 66–71.

## Traceability và acceptance

| AC | Yêu cầu → Implementation → Kiểm chứng | Kết quả |
| --- | --- | --- |
| AC-25-01 | Roadmap/SRS BR-04, BR-05, BR-CT-04 → renderer và khóa hội thoại → đối chiếu policy/schema | PASS |
| AC-25-02 | Render có kiểm soát → `BotReplyRenderer` → `BotReplyRendererTest`, test composition với catalog và FAQ thật | PASS |
| AC-25-03 | Greeting và FAQ nguyên văn → mẫu BE-24, `renderFaq` → so sánh chuỗi với mẫu và row fixture | PASS |
| AC-25-04 | Chỉ fact được yêu cầu → `renderFact` → test giá thập phân, RAM và stock | PASS |
| AC-25-05 | NULL/0 → kiểm fact bắt buộc → test NULL, zero và catalog fixture có stock NULL | PASS |
| AC-25-06 | Comparison đủ identity, recommendation giới hạn → `validProducts`, giới hạn 5 → test partial, duplicate và hai nguồn truncation | PASS |
| AC-25-07 | Evidence và content hợp lệ → `usableLiteral` và kiểm intent/reason → test Unicode, surrogate, marker và overflow | PASS |
| AC-25-08 | Server-owned BOT → `BotReplyPersistence` → DB kiểm sender, payload hash, staff attribution và key collision | PASS |
| AC-25-09 | Target CUSTOMER → kiểm `existsByIdAndConversationIdAndSenderType` → test target hợp lệ và target chưa commit | PASS |
| AC-25-10 | Cùng conversation → query target và FK V1 → test target khác conversation | PASS |
| AC-25-11 | Khóa hội thoại → `lockForBotReply` → race B/C/D chứng minh wait bằng PostgreSQL | PASS |
| AC-25-12 | `BOT_ACTIVE` dưới khóa → writer đọc state từ row đã khóa → race B và trạng thái ngoài BOT | PASS |
| AC-25-13 | Chặn ba state còn lại → `STATE_SUPPRESSED` → 3 ca parameterized | PASS |
| AC-25-14 | Chung sequence CUSTOMER/BOT → `updateOwnedMessageSequence` → sequence 1–5 và hội thoại độc lập | PASS |
| AC-25-15 | Atomic counter + INSERT → một transaction → kiểm counter trong/ngoài transaction ở probe | PASS |
| AC-25-16 | Rollback PostgreSQL → V1 attribution CHECK → SQLSTATE `23514`, counter khôi phục và sequence tiếp theo hợp lệ | PASS |
| AC-25-17 | Replay và conflict tuần tự → lookup dưới khóa → không cấp sequence hoặc event mới | PASS |
| AC-25-18 | Replay đồng thời → cùng giao thức khóa → race D chỉ một row, một sequence, một event | PASS |
| AC-25-19 | CUSTOMER/BOT tranh khóa → khóa cùng row → CUSTOMER đợi BOT, sequence liền mạch | PASS |
| AC-25-20 | State transition thắng → kiểm dưới khóa → race A/B ghim thứ tự bằng latch hoặc PostgreSQL blocker | PASS |
| AC-25-21 | BOT transaction thắng → commit trước transition → race C và lần ghi BOT tiếp theo bị chặn | PASS |
| AC-25-22 | BE-19/20 → `deliverAfterPrediction` → HTTP ACK độc lập, prediction đọc được trước BOT | PASS |
| AC-25-23 | Immutable evidence → `Work.analysis`, `Work.decision` → retry prediction rồi render cùng evidence, ML/provider mỗi bên một lần | PASS |
| AC-25-24 | Ranh giới lỗi riêng → `BOT_DELIVERY_FAILED` → test prediction lỗi và BOT INSERT lỗi thật | PASS |
| AC-25-25 | Event chỉ sau commit → `afterCommit` → listener đọc committed row bằng kết nối khác, rollback không có event | PASS |
| AC-25-26 | Chống event lặp và recursion → event BOT riêng → replay, race duplicate và đếm ML | PASS |
| AC-25-27 | PostgreSQL least privilege → disposable V1/V2, 3 role → ACL, postflight fixture và cleanup | PASS |
| AC-25-28 | Default và BE-20 regression → Surefire + Failsafe có guard → 595 + 25 ca riêng | PASS |
| AC-25-29 | Bảo mật/phạm vi → bind parameters, event metadata, log outcome, không có public write endpoint → diff scope và secret scan | PASS |
| AC-25-30 | Tài liệu và Git → README, decision record và một commit → Git verify ghi trong bàn giao | GIT DELIVERY GATE |

## Phạm vi vận hành

`AI_PROCESSING_ENABLED` mặc định `false`. Lifecycle của queue và outcome vẫn nằm trong một tiến trình. Sau restart, prediction đã commit vẫn chặn inference mới theo durable guard của BE-20. Một prediction có thể tồn tại khi BOT bị chặn hoặc ghi thất bại. Invariant một BOT cho mỗi CUSTOMER áp dụng cho writer dùng chung giao thức khóa row. `sequence_no` theo thứ tự cấp khi ghi và response có thể về khác thứ tự của CUSTOMER được tham chiếu. Event nội bộ mang metadata, không có cam kết thứ tự phân phối toàn hệ thống. BE-26 xử lý fallback và BE-37 phụ trách gửi ra WebSocket.

## AI Usage Log

Codex đối chiếu SRS, roadmap, các contract Backend, source và schema, triển khai renderer và giao dịch BOT sau khi Backend Owner duyệt policy/quyền. Các test dùng fixture tổng hợp và mock ML. Kết quả nghiệm thu lấy từ log Maven, quan sát blocker của PostgreSQL và truy vấn kiểm quyền/dữ liệu. Backend Owner giữ thẩm quyền duyệt chính sách nghiệp vụ và phạm vi môi trường.
