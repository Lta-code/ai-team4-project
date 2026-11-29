# BE-20 — Xử lý AI sau commit và retry

## Phạm vi đã duyệt

Backend Owner duyệt xử lý best-effort trong một tiến trình và hoãn khôi phục job sau crash/restart. Nghiệm thu dùng PostgreSQL V1/V2, client ML mock và decision provider tổng hợp chỉ có trong test. Runtime mặc định tắt. Quyết định nghiệp vụ do provider thật cung cấp khi được triển khai ở BE-24.

## Giao dịch và lifecycle

1. `CustomerMessageService` khóa row theo owner, xử lý replay trước khi cấp sequence và lấy state từ row đã khóa. Khi lưu tin CUSTOMER mới trong `BOT_ACTIVE`, service đăng ký event chứa UUID của message trong transaction. Rollback, lỗi commit, replay và lỗi auth không kích hoạt worker.
2. Listener `AFTER_COMMIT` đưa job vào executor. Listener chỉ thực hiện admission trong bộ nhớ. Worker đọc message đã commit và kiểm sender/state qua truy vấn ngắn. HTTP ACK hoàn tất mà không đợi inference. Lỗi enqueue được ghi bằng outcome an toàn.
3. Nếu đã có prediction, worker kết thúc với `ALREADY_PERSISTED`. Nếu đủ điều kiện, worker gọi BE-18 ngoài transaction và giữ `MlAnalysis` đã được client xác thực. Worker kiểm lại state sau ML, lấy decision tường minh và kiểm trước khi gọi BE-19. `PredictionPersistenceService` mở transaction riêng khi lưu prediction. Một state change phát hiện trong lần kiểm dẫn đến `INELIGIBLE`.
4. Reservation theo message UUID tồn tại từ lúc queue đến khi hoàn thành, kể cả khi đợi timer. Mỗi reservation có nhiều nhất một timer. Executor có queue hữu hạn và dùng rejection tường minh. Khi vượt giới hạn hoặc bị từ chối enqueue, job có outcome `SATURATED`. Kết quả cuối lưu theo thứ tự hoàn tất trong cache hữu hạn. Khi đã eviction, một event nội bộ gửi lại có thể được nhận. Prediction đã commit vẫn chặn inference qua kiểm tra durable.
5. Shutdown đóng admission, hủy job đang đợi và yêu cầu interrupt worker. Service đợi workers tối đa một giây, giữ trạng thái interrupt của thread đóng và ghi outcome `SHUTDOWN` cho reservation đang hoạt động. Thao tác đã vào DB vẫn chịu timeout riêng và có thể hoàn tất trong lúc dừng.

Unique constraint trên `intent_predictions.message_id` bảo vệ tối đa một row prediction. Có thể có nhiều lần inference theo retry hoặc qua các tiến trình. HTTP timeout có thể xảy ra sau khi ML đã bắt đầu xử lý request. Job và checkpoint NER trong bộ nhớ mất khi restart. Không có cơ chế scan để tìm tin đã commit nhưng chưa được đưa vào queue hoặc chưa được xử lý.

## Cấu hình

| Property | Mặc định | Giới hạn |
| --- | --- | --- |
| `chatbot.ai-processing.enabled` | `false` | Biến môi trường `AI_PROCESSING_ENABLED`. Chỉ lập listener trong `local` hoặc `test`, ngoài profile `migration`. |
| `chatbot.ai-processing.workers` | 2 | 1–2 worker `ai-worker-*` |
| `chatbot.ai-processing.queue-capacity` | 16 | 1–16 job |
| `chatbot.ai-processing.terminal-capacity` | 128 | 1–128 outcome không chứa nội dung |
| `chatbot.ai-processing.max-attempts` | 2 | 1–2 lần mỗi stage, gồm lần đầu |
| `chatbot.ai-processing.retry-backoff` | `100ms` | Dương và thấp hơn admission budget |
| `chatbot.ai-processing.admission-budget` | `10s` | Tối đa 10 giây từ admission để bắt đầu stage hoặc retry. Timeout của thao tác đang chạy do ML client, JDBC và BE-19 quản lý. |

Executor và timer tạo thread khi có việc. Nếu flag bật nhưng thiếu provider duy nhất, service từ chối admission và ghi một cảnh báo startup. Startup không gọi live ML.

## Chính sách retry

| Stage | Lỗi được retry | Dữ liệu dùng lại |
| --- | --- | --- |
| Inference | `CONNECTION_FAILURE`, `CONNECTION_TIMEOUT`, `RESPONSE_TIMEOUT`, HTTP 502/503/504 | Đọc lại CUSTOMER đã commit và kiểm eligibility trước lần gọi mới |
| Prediction persistence | SQLSTATE `40001`, `40P01`, `55P03` do BE-19 phân loại | Cùng analysis và decision. BE-19 giữ idempotency và kiểm conflict. |

HTTP 429, HTTP 500, lỗi cấu hình, interruption, lỗi response, confidence quá precision, model chưa đăng ký và conflict kết thúc mà không retry. `FALLBACK` là prediction hợp lệ. Score phải biểu diễn chính xác theo `NUMERIC(6,5)`. ML Owner cần phối hợp về precision và model version. Hết số lần cho phép ghi `RETRY_EXHAUSTED`, hết thời gian để bắt đầu lần kế tiếp ghi `BUDGET_EXHAUSTED`, lỗi vĩnh viễn ghi `FAILED`. Log chỉ dùng message UUID, stage, nhóm lỗi, số lần và thời lượng.

## Tích hợp tiếp theo

Duy trì phạm vi kích hoạt `BOT_ACTIVE`. Lần đọc state độc lập có thể xảy ra trước một cập nhật đồng thời. BE-25 cần khóa row conversation và kiểm lại state trong cùng transaction với cấp sequence và ghi BOT reply. `fk_messages_reply_same_conversation` buộc reply và message gốc cùng conversation. `uq_messages_conversation_client` có thể hỗ trợ idempotency nếu BE-25 chọn client key ổn định theo CUSTOMER message và loại reply. Việc triển khai và kiểm chứng chống trùng BOT reply thuộc BE-25. BE-26 sẽ xử lý fallback hướng đến người dùng theo policy riêng.

Để bật runtime, cần provider BE-24, ML Owner xác nhận wire contract và endpoint, model đã đăng ký đúng version, Flyway V2 và quyền đọc/ghi prediction đã duyệt. Dev và shared test hiện vẫn ở V1. Mỗi lần bật cần kiểm lại database target, privileges, model version và cấu hình ML.

## Kiểm thử

- Build và default tests từ thư mục Backend bằng `.mvnw.cmd -o -B -ntp verify`.
- PostgreSQL tích hợp trên `ai_chatbot_be20_it` dùng `.mvnw.cmd -o -B -ntp -Ppostgres-it "-Dtest=AiProcessingServiceTest" "-Dit.test=AiProcessingIT" verify`. Migrator riêng áp V1/V2. App có SELECT cần thiết, INSERT đúng 10 cột message và 5 cột prediction, UPDATE riêng counter. Fixture role chỉ tạo session/conversation/message/model tổng hợp và UPDATE riêng state. Test guard kiểm database, role, loopback và schema V2. Test không tự chạy migration.
- Regression trên shared test V1 dùng cùng Maven profile và tập G3/JPA/integrity theo quyền hiện có, fixture rollback. Hai ca BE-11 cần UPDATE counter và các suite disposable của task khác nằm ngoài lần chạy này.
- Evidence và lệnh thực tế lưu dưới `backend/target/be20-final/`. Live ML, runtime Java 21, crash recovery, nhiều instance và BOT reply/handoff thật nằm ngoài minh chứng BE-20.

## AI Usage Log

Codex đọc các contract và code BE-15 đến BE-19, so sánh authorization với ACL thực tế, triển khai change, thiết kế test và tự rà soát diff. Backend Owner phê duyệt durability, retry và phạm vi database. Technical self-review là kiểm tra của người triển khai.
