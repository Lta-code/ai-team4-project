# P0 hotfix — Human Handoff và Staff Queue

Ngày 03/12/2026, branch `feature/ai-business-improvement`, baseline `5d4d8b7`. Không merge/push.

## Kết quả và root cause

| Finding | SOURCE_CONFIRMED và thay đổi tối thiểu |
| --- | --- |
| BUG-01 | Câu “Tôi chưa cần gặp nhân viên” có raw ORDER_STATUS 0.9775749445. Precheck không yêu cầu người thật; guard cũ chỉ bảo vệ COMPLAINT. Nhánh unsupported intent sinh HANDOFF và audit `DECISION_UNSUPPORTED_INTENT`. Tại `backend/src/main/java/io/github/ltacode/aichatbot/decision/DecisionEngine.java:53`, guard phủ định giờ áp dụng cho cả ORDER_STATUS/PAYMENT_INFO/PROMOTION/COMPLAINT. Safety cá nhân/khiếu nại và ML failure vẫn được kiểm tra trước; threshold và model giữ nguyên |
| BUG-02 / AUD-11 | Backend cho subscribe staff-events nhưng không publish invalidation khi Handoff/Claim; hook cũng chưa poll queue. `backend/src/main/java/io/github/ltacode/aichatbot/handoff/InternalHandoffService.java:113`, `backend/src/main/java/io/github/ltacode/aichatbot/staff/StaffClaimService.java:72` phát `StaffQueueChanged` trong transaction; `backend/src/main/java/io/github/ltacode/aichatbot/realtime/MessageCreatedPublisher.java:51` chỉ gửi AFTER_COMMIT. Payload chỉ type/conversationId/status; subscription ACL và outbound authorization hiện có giữ nguyên |
| BUG-03 / AUD-12 | Client chỉ lấy page 0/50 và bỏ `hasMore`, khiến tìm tên/username chỉ bao phủ trang đầu. `frontend/src/services/staffApiClient.ts:586` đọc đủ các trang 50 mục theo FIFO, kiểm tra metadata và tiến độ, dedup ID; không tăng pageSize hay đảo thứ tự |
| Reload/poll | `frontend/src/hooks/useStaffQueue.ts:268` gộp các invalidation khi HTTP đang chạy, giữ request-generation/session guard. Poll dự phòng 5 giây chạy tuần tự và dọn timer; active selection không bị thay bằng khách mới |

Không sửa Claim state machine, Live Chat, UI/CSS, destinations, auth/RBAC, schema, model hoặc lifecycle.

## Dọn dữ liệu trước khi sửa source

Schema thực tế không có `conversations.customer_id`: phải JOIN `customer_sessions.customer_id`. Script `backend/scripts/cleanup_guest_backlog.py` đọc information_schema trước, BEGIN + khóa session/conversation, backup đầy đủ các conversation bị tác động rồi fsync, UPDATE có đủ ba guard, đối chiếu row count rồi COMMIT. Không cần TEMP privilege hay đổi ACL.

| Chỉ số | Trước cleanup | Sau cleanup, trước QA |
| --- | ---: | ---: |
| Tổng conversation | 1056 | 1056 |
| Guest / Customer | 973 / 83 | 973 / 83 |
| BOT_ACTIVE | 864 | 864 |
| WAITING_AGENT | 149 | 14 |
| AGENT_ACTIVE | 43 | 43 |
| CLOSED | 0 | 135 |
| Messages / accounts / sessions | 2135 / 39 / 1056 | 2135 / 39 / 1056 |

Backup: `D:\Uet\Third_Year\AI\Project\ai-team4-integration\backend\target\guest-cleanup-20261203T103607Z\conversations-before.jsonl`. SHA256 `81538e4ca990ff304eb7ead91636a0736ab5dbb23286d6b903575141ab7361a4`. Backup row và log tạm chỉ ở target, không commit.

Ngay sau cleanup, Browser hội thoại `fc4ab83a-4ce7-4694-b628-4d9ce43152c5` vẫn không tự hiện trong queue 20 mục. Bấm Làm mới mới thành 21; sau đó Claim/history/hai chiều hoạt động. Đây là bằng chứng lỗi đồng bộ độc lập với backlog; giữ những thành phần đang hoạt động.

Để nghiệm thu phân trang thật, QA tạo đủ 52 mục chờ. Browser sau regression có 54, rồi 55 khi khách mới Handoff. Sau nghiệm thu, chỉ 38 Guest QA có UUID do chính task tạo và còn đúng điều kiện được backup/đóng mềm: queue 54 -> 16, Guest chờ chưa phân công còn 0. Customer và 52 AGENT_ACTIVE giữ nguyên; không giảm tổng 1126 conversations, 2309 messages, 45 accounts, 1126 sessions trong transaction teardown. Số tăng so với cleanup đầu là dữ liệu QA mới, không phải tác động xóa dữ liệu.

Backup teardown: `D:\Uet\Third_Year\AI\Project\ai-team4-integration\backend\target\guest-cleanup-20261203T153722Z\conversations-before.jsonl`, SHA256 `5c0cd9b4e9e742e95eab5b2459ab2c43aa886303158f696f9f42e6ed5f2bbf27`. Tổng CLOSED cuối 173 = 135 cũ + 38 QA. Không xóa message/account/session.

## Runtime trace trước và sau

Trước: Backend chính 8080/PID33084; conversation `18fa194f-1cd1-4a96-8d0a-54135ccc7efe`, customer message `063d0426-3d00-42eb-8b2f-5d6915328543`, request `a5cbaf5b-e7fd-4041-85cb-5e5fc23035ce`. Raw ORDER_STATUS, prediction HANDOFF, audit REQUESTED/DECISION_UNSUPPORTED_INTENT, SYSTEM seq2, WAITING_AGENT.

Đã đối chiếu source HEAD, target/classes ghi 16:42:16 trước Backend khởi động 17:21:38 và `javap` đúng guard chỉ COMPLAINT. SHA class trước `BEE1CED1BACC32902EF471DF702FCC58C157C6A7024F7168429B4F4062B7D6B9`. Đây là bằng chứng classpath/bytecode trên đĩa và hành vi worker thực tế, không phải dump bytecode trực tiếp từ JVM.

Sau: Backend QA 8081, conversation `b3a343a9-a545-4134-ba6b-34327ee06970`, message `fa93e68d-ff6f-4981-8bf2-86efa55ebcc2`, request `4632a7d2-4fa8-486b-af4f-11d1a32e1d53`. DB vẫn intent ORDER_STATUS/confidence 0.97757 nhưng decision CLARIFY; worker `decisionReason=HUMAN_SUPPORT_DECLINED`, `handoffAttempts=0`; BOT seq2, BOT_ACTIVE, không Handoff event/SYSTEM. Raw inference đối chiếu là một call read-only riêng; không gán nhầm thành precheck gọi ML.

Component collector AI.1 chưa phủ raw ORDER_STATUS của câu Owner phát hiện; các test cũ dùng GREETING hoặc COMPLAINT nên không bắt được nhánh unsupported. Regression mới chạy bốn raw intent và HTTP worker thật, cả phiên mới và nhiều lượt.

## Nghiệm thu

- TEST_PASS: Backend 987/987; Frontend 150/150; Python 6/6; typecheck, build và diff check. Guard phủ định test đỏ trước sửa (3 failing enum cases), pagination đỏ 2 ca, hook poll/coalescing đỏ 2 ca; giữ expected.
- TEST_PASS: Spring transaction synchronization thật xác nhận không gửi trước commit, rollback và event ngoài transaction không gửi. Broker mock; không cố ý làm lỗi transaction DB demo.
- RUNTIME_PASS: 22 ca hotfix HTTP/STOMP, 17 Auth/Ownership/Identity/WS, 7 Staff Workspace và 10 Live Chat = 56 ca. ADMIN Claim/Reply bị chặn, Staff khác history/reply 403; concurrent Claim 200/409; dedup và BOT silence đúng.
- RUNTIME_PASS: replay read-only 234 ca AI.1 với PhoBERT/PostgreSQL thật; decision/renderer không delta. Oracle từ DB đạt 30/30 SKU giá, 10/10 danh mục, 46/46 giá/màu/size/giới tính/tồn. Không tạo thêm chat từ collector.
- RUNTIME_PASS Browser: Customer `qa_hotfix_mx7popn9`, negative conversation `69ad01dc-7312-40c5-81a1-2aaf80889fa9` giữ BOT_ACTIVE. Hội thoại mới `a52bb9aa-df73-4926-a900-41b7fb3d200b` tự hiện trong Inbox đã mở/search username khi queue 55, không F5/refresh. Claim/history đúng ID; hai chiều seq3/4, Customer chuyển nhân viên đang chat; đọc lại không BOT/duplicate.
- Browser dùng localhost:5174 cho Customer và 127.0.0.1:5174 cho Staff để tách cookie/storage, cùng Backend8081. QA cấu hình exact allowed localhost origins; không thay source auth/origin. Badge kết nối được đối chiếu với MESSAGE staff-events thực tế, không dùng badge làm bằng chứng duy nhất.

Toàn bộ chi tiết nằm trong `HANDOFF_QUEUE_RUNTIME_EVIDENCE.json`, verdict từng ca ở `HANDOFF_QUEUE_TEST_MATRIX.csv`. 987/987 hay 150/150 không đồng nghĩa toàn bộ chức năng dự án đã đạt runtime.

## Lệnh và các lượt chưa đạt

Maven offline `test` với ByteBuddy agent cục bộ đã có; Vitest toàn bộ với `VITE_API_MODE=mock`, `--minWorkers=1 --maxWorkers=2 --testTimeout=15000`; `npm run typecheck`; `npm run build`; Python `-m unittest test_integration_contract`; collector opt-in `AiAuditRuntimeIT`; `handoff_queue_qa.py --fill-queue`; các QA script customer_auth_qa/staff_workspace_qa/business_e2e hiện có; PostgreSQL qua psql với credential kế thừa trong environment; `git diff --check`.

Lượt Maven sandbox đầu kẹt self-attach Mockito; chỉ dừng đúng ba process test đã xác minh, chạy lại có javaagent, không sửa dependency. Lượt Frontend đầu vô tình kế thừa .env.local Real Mode gây 7 lỗi mock, thêm 1 fixture queue thiếu metadata; sửa fixture theo response Backend và đặt explicit test mode. Không đổi expected để ép PASS. STOMP probe ban đầu gửi receipt không được contract cho phép; bỏ receipt ở test client, không nới interceptor. Các log đỏ giữ tại target. Auto-review từng bị gián đoạn do usage limit, sau Owner yêu cầu tiếp tục đã chạy lại bình thường.

## Files và giới hạn

Production: DecisionEngine, InternalHandoffService, StaffClaimService, MessageCreatedPublisher, StaffQueueChanged; Frontend staffApiClient và useStaffQueue. Regression: DecisionEngineTest, InternalHandoffServiceTest, StaffClaimServiceTest, StaffQueueNotificationTest, staffApiClient.test, useStaffQueue.test và fixture liveChatPolling.test. Công cụ QA: hai script cleanup_guest_backlog/handoff_queue_qa. Ba tài liệu bàn giao tại docs/handoff-queue.

Offset pagination có thể dịch trang khi Claim đồng thời; invalidation và poll đọc lại hội tụ, không cam kết snapshot xuyên nhiều HTTP request. Guest, reconnect, quyền Staff khác và race được kiểm thử bằng client HTTP/STOMP thật; không lặp toàn bộ trong Browser. Không triển khai CLOSED/return-to-bot mới hoặc Conversation Lifecycle. NOT_RUN: Chrome nghiệm thu chính 8080 sau restart của Owner.

Đã dừng đúng Backend QA 22104 rồi 25580 và Frontend QA39684; collector ephemeral cũng kết thúc. Main Backend33084 và AI40608 vẫn sống; các port 8081/8082/8084/5174..5177 đã đóng. Frontend5173 không còn listener sau lần gián đoạn phiên, cần chạy lại. Class SHA bản QA cuối `236EA56D26CAB87C5B22E68044B16AD395B4A89496D3DE6410C422CEDDA4D4B4`. Không dừng dịch vụ chính của Owner.

## Restart và checklist Owner

Backend8080 còn giữ các class cũ đã load; trong terminal chính, Owner dừng bằng Ctrl+C rồi chạy lại với cấu hình DB local đang dùng:

```powershell
# backend
.\mvnw.cmd -o -B -ntp spring-boot:run '-Dspring-boot.run.profiles=local,phobert'
# frontend, terminal riêng
$env:VITE_API_MODE='real'
$env:VITE_PROXY_TARGET='http://127.0.0.1:8080'
npm.cmd run dev -- --port 5173 --strictPort
```

Trên hai Chrome profile, cùng 5173: gửi câu phủ định ở chat mới và chat nhiều lượt; mở Staff Inbox trước khi Customer yêu cầu gặp nhân viên; tìm tên/username và xác nhận tự hiện; Claim đúng ID; gửi hai chiều không F5, kiểm tra trạng thái Customer, không BOT. Dùng Staff02 kiểm tra không reply vào phiên Staff01. Giữ cấu hình exact allowed-origins localhost đang có; không tắt kiểm tra origin.

Checkpoint local gồm đúng source/test/QA/report của task. Không stage file tải dở `phobert_intent_ner_8epoch.zip.crdownload`, .env, target, dist, credential hay backup. Commit SHA xem Git log và báo cáo bàn giao cuối. Không merge/push.
