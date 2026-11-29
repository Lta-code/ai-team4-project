# BE-26 — Chính sách xử lý khi ML lỗi và fallback

## Baseline và traceability

Baseline `feature/backend` local và GitHub là `7e21869a1f311b8f8b89938ba693d60b5bc03eb5`. Backend Owner duyệt các chính sách bên dưới trong `BE-26 — POLICY APPROVAL & CONTINUATION`. Roadmap BE-26 đề cập fastText và `/predict`. Contract áp dụng là PhoBERT `POST /v1/analyze` theo BE-CR-01. Một luồng SRS mô tả confidence thấp dẫn đến HANDOFF. BE-26 triển khai `LOW_CONFIDENCE → CLARIFY` đã duyệt ở BE-24, giữ nguyên SRS và Decision Engine.

| Căn cứ | Bất biến cần kiểm chứng |
| --- | --- |
| BR-01, BR-03 | Yêu cầu gặp người, khiếu nại và đơn cá nhân ưu tiên hỗ trợ người thật. Không suy đoán trạng thái đơn, vận đơn hoặc hoàn tiền. |
| BR-04 | NULL giá hoặc tồn là dữ liệu chưa biết. Không biến thiếu dữ kiện thành giá hoặc trạng thái còn hàng. |
| BR-05, BR-CT-04, BE-02 T-05/T-06/T-10 | Khóa cùng row hội thoại trước khi ghi BOT hoặc đổi state. Callback muộn giữ nguyên WAITING_AGENT, AGENT_ACTIVE và CLOSED. |
| BR-CT-06, TC-FAIL-01/02 | Timeout, dịch vụ lỗi và response sai giữ nguyên tin CUSTOMER/ACK. Xác minh state, audit và lịch sử HTTP bằng dữ liệu đã commit. |

Căn cứ kỹ thuật gồm [BE-02](auth-state-contract.md), [BE-03](api-contract.md), [BE-05](realtime-contract.md), [BE-CR-01](BE-CR-01-change-record.md), [BE-20](BE-20-async-processing-decisions.md), [BE-24](BE-24-decision-engine-decisions.md) và [BE-25](BE-25-bot-reply-decisions.md).

## Routing và phân loại lỗi

| Tình huống | Prediction | Thực thi |
| --- | --- | --- |
| `AUTO_REPLY` với evidence hợp lệ | Commit qua BE-19 | Giữ renderer, lock, sequence, reply target và notification của BE-25. |
| `CLARIFY` gồm PhoBERT `FALLBACK` hợp lệ và `LOW_CONFIDENCE` | Commit intent, confidence, modelVersion thực tế và `CLARIFY` | Mẫu tĩnh theo bảng, lưu qua BE-25. Tối đa một BOT reply cho CUSTOMER nguồn theo cùng giao thức khóa. |
| `HANDOFF` từ kết quả hợp lệ | Commit qua BE-19 | Thử chuyển WAITING_AGENT và audit một lần. Mã `DECISION_<ReasonCode>` giữ nguyên lý do, gồm thiếu dữ kiện, FAQ thiếu, template sai, database catalog/FAQ lỗi. |
| Yêu cầu gặp nhân viên rõ ràng trước ML | Không có inference, không ghi prediction | Dùng lại rule human request của `SafetyOverrideRules`, gồm kiểm phủ định và trích dẫn. Audit `PRE_ML_HUMAN_SUPPORT_REQUESTED`. Complaint và personal case vẫn giữ policy của provider sau ML. |
| `CONNECTION_FAILURE`, `CONNECTION_TIMEOUT`, `RESPONSE_TIMEOUT`, HTTP 502/503/504 | Không có prediction nếu hết retry | Retry theo BE-20. Lỗi terminal thử handoff nếu còn quyền bắt đầu stage. |
| HTTP 500, 4xx, HTTP server error khác, `UNEXPECTED_HTTP_RESPONSE`, `MALFORMED_JSON`, `INVALID_PREDICTION` của ML | Không có prediction | Không retry. Thử handoff với `ML_<Kind>`. Diagnostic có thể giữ HTTP status dưới dạng số. |
| `INVALID_REQUEST`, `INVALID_CONFIGURATION`, `INTERRUPTED` của ML | Không có prediction | Kết thúc với outcome nội bộ riêng. |
| BE-19 từ chối provenance hoặc hết retry persistence | Giữ nguyên dữ liệu và provenance BE-19 | Thử handoff một lần với `PREDICTION_<Kind>` khi còn budget. |
| Renderer thiếu evidence hoặc nội dung sai | Giữ prediction đã commit | Thử handoff một lần bằng mã lỗi renderer chuẩn hóa. |
| BOT/CLARIFY ghi lỗi | Giữ CUSTOMER và prediction đã commit | PostgreSQL xác nhận rollback cho phép thử handoff một lần. `BOT_COMMIT_UNKNOWN` giữ riêng trường hợp ứng dụng thiếu bằng chứng về commit và dừng. Replay, state suppression, conflict và mất target có outcome riêng. |
| Handoff ghi lỗi hoặc DB không khả dụng | Giữ CUSTOMER và prediction đã commit | Ghi `HANDOFF_FAILED` khi chưa mở transaction hoặc rollback được xác nhận. Ghi `HANDOFF_COMMIT_UNKNOWN` khi chưa biết kết quả commit. Không thêm retry hoặc fallback đệ quy. |
| Queue đầy, shutdown hoặc hết admission budget | Giữ mọi dữ liệu đã commit | Kết thúc với outcome riêng. Không thực thi trên HTTP thread và không mở job phụ. |

Không tạo `MlAnalysis`, điểm confidence hay model registry giả. Mã reason do Backend sinh từ allowlist, nằm trong `VARCHAR(100)`. Log dùng message UUID, nhóm lỗi, stage, attempt, decision/reason và thời lượng. Tránh raw text, NER, template, credential và raw exception payload.

### Mẫu CLARIFY đã duyệt

| Reason code | Nguyên văn |
| --- | --- |
| `MODEL_FALLBACK`, `LOW_CONFIDENCE` | Bạn có thể mô tả rõ hơn nội dung cần hỗ trợ không? |
| `MISSING_REQUIRED_SLOT` cho intent sản phẩm | Bạn có thể cung cấp thêm thông tin về sản phẩm cần tư vấn không? |
| `AMBIGUOUS_PRODUCT` cho intent sản phẩm | Bạn có thể cho biết tên hoặc mã sản phẩm chính xác không? |
| `MULTIPLE_FAQ_TOPICS` cho intent FAQ | Bạn muốn được hỗ trợ về nội dung nào trước? |
| `INVALID_INPUT`, `INVALID_CRITERIA`, `UNCLEAR_REQUESTED_FACTS`, `FAQ_UNCLEAR`, `PARTIAL_COMPARISON`, `DUPLICATE_COMPARISON` và lý do có mẫu chuyên biệt nhưng intent không phù hợp | Bạn có thể cung cấp thêm thông tin để tôi hiểu rõ yêu cầu của bạn không? |

Mẫu phải qua kiểm literal và giới hạn 4.000 Unicode scalar như BE-25. `AUTO_REPLY` tiếp tục bắt buộc evidence. CLARIFY vẫn là decision `CLARIFY` trong prediction.

### Handoff nội bộ, audit và retry

Dùng lại row lock `FOR NO KEY UPDATE` của BE-25 để kiểm trạng thái và tin CUSTOMER cùng hội thoại dưới khóa. Trong một transaction `READ_COMMITTED`, cập nhật `status` thành `WAITING_AGENT` và `updated_at` không lùi, rồi insert một `handoff_events` với `event_type=REQUESTED`, `staff_user_id=NULL`, mã `reason` và `created_at`. Lỗi audit INSERT rollback cả state lẫn timestamp. `WAITING_AGENT` trả already waiting và không lặp audit. `AGENT_ACTIVE` và `CLOSED` được giữ nguyên cùng assignment. Audit row dùng schema V1. BE-28 có thể tái sử dụng đường ghi state/audit dưới khóa sau khi xử lý authorization của public endpoint. History API hiện có xác minh được tin nhắn sau commit. REST hiện chưa có endpoint đọc state hội thoại, nên kiểm chứng state bằng kết nối PostgreSQL độc lập.

Giữ 2 worker, queue 16, cache outcome 128, tối đa 2 lần mỗi stage ML/prediction, backoff 100 ms và budget 10 giây để bắt đầu thao tác mới. ML timeout mặc định connect 200 ms và read 1.200 ms. Prediction retry giữ allowlist SQLSTATE và dùng lại nguyên `MlAnalysis` và `DecisionResult`. BOT/CLARIFY và handoff có tối đa một lần thử riêng khi còn budget. Giao dịch đang chạy chịu timeout JDBC/transaction; budget admission không phải deadline ép hủy commit đang diễn ra. Valid ML response sau retry thành công đi tiếp luồng bình thường.

## PostgreSQL disposable đã duyệt

Read-only catalog preflight xác nhận PostgreSQL 17.9 và bốn tên chưa tồn tại. Chỉ cấp `CONNECT` trên `ai_chatbot_be26_it` và `USAGE` trên `public` cho ba role. Chỉ `ai_chatbot_be26_it_migrator` có `CREATE` trên schema để áp dụng V1/V2 và quản lý object do Flyway tạo. Hai role test dùng các quyền theo cột sau.

| Role | Quyền | Cột |
| --- | --- | --- |
| `ai_chatbot_be26_it_app` | SELECT, INSERT | `customer_sessions(id,public_token_hash,created_at,expires_at)`, `conversations(id,customer_session_id,assigned_staff_id,status,last_message_seq,created_at,updated_at)`, `messages(id,conversation_id,replied_to_message_id,client_message_id,sequence_no,sender_type,sender_staff_user_id,content,request_payload_hash,created_at)` |
| app | SELECT | `intent_predictions(id,message_id,model_version_id,intent_code,confidence,decision,created_at)`, `model_versions(id,version)`, `products(id,sku,name,category,price,stock_qty,attributes_json,is_active)`, `faqs(id,intent_code,subtopic,answer_template,is_active)` |
| app | INSERT | `intent_predictions(message_id,model_version_id,intent_code,confidence,decision)`, `handoff_events(id,conversation_id,staff_user_id,reason,event_type,created_at)` |
| app | UPDATE | `conversations(last_message_seq,status,updated_at)` |
| `ai_chatbot_be26_it_fixture` | SELECT | `customer_sessions(id)`, `conversations(id,customer_session_id,status,last_message_seq,assigned_staff_id,updated_at)`, toàn bộ 10 cột `messages` như bảng app, `intent_predictions(id,message_id,model_version_id,intent_code,confidence,decision)`, `model_versions(id,version,active)`, `staff_users(id)`, `handoff_events(conversation_id,staff_user_id,reason,event_type,created_at)` |
| fixture | INSERT | `customer_sessions(public_token_hash,expires_at)`, `conversations(customer_session_id,status,last_message_seq)`, `messages(id,conversation_id,replied_to_message_id,client_message_id,sequence_no,sender_type,sender_staff_user_id,content,request_payload_hash)`, `model_versions(version)`, `staff_users(email,password_hash,role)`, `products(sku,name,category,price,stock_qty,attributes_json)`, `faqs(intent_code,subtopic,question,answer_template)` |
| fixture | UPDATE | `conversations(status,assigned_staff_id)` |

App/fixture không có DDL, DELETE, TRUNCATE hay access Flyway history. Runtime không được UPDATE `assigned_staff_id` hoặc SELECT audit. Fixture đọc audit qua kết nối độc lập, không ghi audit trực tiếp. Đối chiếu quyền thực tế trước và sau chạy. Provisioner chỉ làm việc trên catalog hoặc disposable và chỉ dọn tài nguyên chính nó tạo sau khi xác minh OID. Quyền dev và shared test ngoài phạm vi.

## Kế hoạch kiểm thử

| Nhóm | Cách kiểm chứng sau phê duyệt |
| --- | --- |
| ML 500, timeout, unavailable, invalid response, transient→success | HTTP server loopback với client thật, latch cho ACK khi response treo, kiểm số lần gọi. Xác minh history REST, CUSTOMER gốc, số prediction và trạng thái/audit từ kết nối riêng. Unavailable dùng endpoint test cô lập. |
| Valid FALLBACK/CLARIFY/HANDOFF | Kiểm provenance và mapping reason code qua decision provider thật. Test tối đa một clarification với đúng target và sequence. Pre-ML kiểm yêu cầu gặp người, phủ định và trích dẫn. Complaint và personal case kiểm luồng sau ML. |
| Race và atomicity | Dùng hai transaction, latch và `pg_blocking_pids` cho handoff-first, BOT-first và concurrent handoff. Dùng fixture Staff hợp lệ cho AGENT_ACTIVE. Gây lỗi CHECK có sẵn bằng audit `CLAIMED` với staff NULL sau UPDATE để quan sát rollback thật. |
| Regression | Java 21 default suite. Profile `postgres-it` chỉ chọn `AiProcessingIT`, `BotReplyIT` và suite BE-26 trong disposable đúng danh tính. Giữ assertions BE-20/25 và cập nhật các expectation bị thay bởi CLARIFY/HANDOFF đã duyệt. |

## AI Usage Log

Codex đọc source/contract, SRS, roadmap, Flyway và ACL BE-25 để soạn đề xuất. Backend Owner vẫn giữ quyền duyệt các mẫu, pre-ML, state/audit, retry và quyền disposable.

## Kiểm chứng và nghiệm thu

| Lệnh trên Java 21.0.10, Maven 3.9.12, compiler release 21 | Kết quả | Log trong `backend/target/be26-final/` |
| --- | --- | --- |
| `mvnw.cmd -o -B -ntp verify` | 603 Surefire, exit 0 | `default-verify.log` dòng 314, 324, 329 |
| `mvnw.cmd -o -B -ntp -Ppostgres-it -Dtest=AiProcessingServiceTest,BotReplyRendererTest -Dit.test=AiProcessingIT,BotReplyIT,MlFallbackIT verify` | 52 Surefire lặp, 48 Failsafe trên PostgreSQL 17.9, exit 0 | `disposable-verify.log` dòng 81, 264–310. `disposable-run.log` dòng 43–90. |
| `java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=test,migration --spring.flyway.target=2` | Flyway V1 `159877715`, V2 `-1092158851`, exit 0 | `disposable-run.log` dòng 8–10 |

Lượt nghiệm thu có 651 ca riêng biệt, 703 lượt thực thi, 52 lượt lặp và 0 failures/errors/skipped. Trong 48 ca PostgreSQL có 8 ca `AiProcessingIT`, 17 ca `BotReplyIT` và 23 ca `MlFallbackIT`. Đối chiếu XML trong `test-counts.log`. Baseline trước triển khai là 595/595. Lượt chạy script provisioning đầu dừng ở parse Python, exit 1, trước khi mở kết nối đến PostgreSQL. Log lưu riêng ở `disposable-run-script-attempt.log`. Lượt nghiệm thu dùng lại V1/V2 và runner đã sửa. Các suite dành riêng cho dev, shared test hoặc disposable của task khác nằm ngoài nhóm lệnh đã duyệt.

Kiểm tra quyền trước và sau test. Runtime có UPDATE đúng các cột `last_message_seq`, `status`, `updated_at`, và INSERT đúng sáu cột audit. App/fixture giữ quyền theo bảng được duyệt ở trên. Hậu kiểm xác nhận BOT cùng conversation với CUSTOMER target, tối đa một BOT mỗi target theo giao thức khóa, duy nhất một REQUESTED cho mỗi handoff test, state đã commit và audit actor NULL. Đã dọn đúng database và ba role theo OID. Xem `disposable-run.log` dòng 11–42 và 85–90.

| AC | Bằng chứng | Kết quả |
| --- | --- | --- |
| AC-26-01 | SRS BR-01/03/04/05, BR-CT-04/06, TC-FAIL-01/02 và roadmap đối chiếu với contract và test. | PASS |
| AC-26-02 | Taxonomy phân biệt transport, response, provenance, tài nguyên và commit. | PASS |
| AC-26-03 | Routing đã duyệt và triển khai trong worker, renderer và handoff service. | PASS |
| AC-26-04 | HTTP 500 qua client thật, 1 lần, history còn và audit commit. | PASS |
| AC-26-05 | Delay có latch, cấu hình 750 ms cho test, 2 lần và ACK độc lập. | PASS |
| AC-26-06 | Đóng đúng loopback listener của suite, 2 lần và terminal connection failure. | PASS |
| AC-26-07 | Malformed JSON, intent/confidence sai và thiếu modelVersion. | PASS |
| AC-26-08 | Valid FALLBACK có provenance thật, ghi CLARIFY. | PASS |
| AC-26-09 | CUSTOMER còn nguyên UUID, nội dung, seq và replay qua REST. | PASS |
| AC-26-10 | Fault/pre-ML không tạo prediction. Model chưa đăng ký bị từ chối. | PASS |
| AC-26-11 | Valid prediction vẫn còn khi BOT hoặc audit thất bại. | PASS |
| AC-26-12 | 8 ca mapping literal, valid FALLBACK và low confidence qua PostgreSQL. | PASS |
| AC-26-13 | CLARIFY dùng chung target, state guard, sequence và event BE-25. | PASS |
| AC-26-14 | Internal handoff commit WAITING_AGENT từ BOT_ACTIVE. | PASS |
| AC-26-15 | State/timestamp và REQUESTED trong cùng transaction. | PASS |
| AC-26-16 | ALREADY_WAITING không lặp audit. | PASS |
| AC-26-17 | AGENT_ACTIVE/CLOSED giữ assignee, cross-conversation source bị từ chối. | PASS |
| AC-26-18 | Handoff-first/BOT-first với PostgreSQL lock wait quan sát qua `pg_blocking_pids`. | PASS |
| AC-26-19 | Hai handoff đồng thời cho một transition và một audit. | PASS |
| AC-26-20 | V1 CHECK `23514` rollback status và `updated_at`, kiểm qua kết nối độc lập. | PASS |
| AC-26-21 | ML/prediction giữ allowlist, backoff, attempts và reuse input. | PASS |
| AC-26-22 | HTTP 503 rồi hợp lệ chỉ ghi một BOT và không có audit. | PASS |
| AC-26-23 | BOT rollback và một handoff, audit lỗi không retry, mất xác nhận commit không ghi lần hai. | PASS |
| AC-26-24 | Unit test budget, shutdown và PostgreSQL queue saturation. | PASS |
| AC-26-25 | Log UUID, stage, code, outcome và attempt; scan secrets đạt. | PASS |
| AC-26-26 | History sau commit qua REST, state qua kết nối PostgreSQL độc lập. | PASS |
| AC-26-27 | PostgreSQL disposable, ACL theo cột, V1/V2 và cleanup. | PASS |
| AC-26-28 | Toàn bộ 8 ca BE-20 và 17 ca BE-25 đã chọn. | PASS |
| AC-26-29 | 603 default tests trên Java 21.0.10. | PASS |
| AC-26-30 | Git diff schema/seed trống, không truy cập dev/shared. | PASS |
| AC-26-31 | README, decision record, AI Usage Log và kết quả thực tế. | PASS |
| AC-26-32 | Ma trận G4 phân biệt bằng chứng mới và lịch sử. | PASS |
| AC-26-33 | Giữ AI mặc định tắt và phạm vi BE-26. | PASS |
| AC-26-34 | Một commit, feature/backend và xác minh remote SHA được ghi ở log bàn giao. | Git delivery gate |

[Ma trận xác minh G4](G4-verification-summary.md)
