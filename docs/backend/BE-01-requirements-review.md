# BE-01 — Rà soát yêu cầu Backend, Business Rules và phạm vi MVP

**Kết quả:** Đã phân tích 20 Functional Requirements và 18 Business Rules theo bản đặc tả v2.0 được cung cấp, đối chiếu WBS và package PostgreSQL. Có 18 FR P0 và 2 FR P1; không thay đổi priority. Các quyết định còn mở và chênh lệch giữa nguồn được ghi riêng, chưa được coi là thiết kế đã duyệt.

BE-01 chỉ tạo tài liệu review. Không triển khai Spring Boot, API, migration, Frontend, ML hoặc task BE-02 trở đi. Acceptance criteria và điều kiện kiểm thử dưới đây là hành vi cần kiểm chứng khi triển khai, không phải kết quả test ứng dụng đã chạy.

## 1. Tổng quan phạm vi Backend

### 1.1. Nguồn đã đọc và giới hạn đối chiếu

Đường dẫn nguồn trong bảng tính từ repository root. Hai tệp DOCX trùng tên nhưng khác nội dung; cần dựa vào vị trí, tiêu đề và hash để phân biệt.

| Nguồn | Tệp thực tế | Nội dung và trạng thái |
| --- | --- | --- |
| S1 | `../Đặc tả Bài Toán.docx` — thư mục cha repository | SRS/SDD **v2.0, 30/10/2026**, tiêu đề “ĐẶC TẢ YÊU CẦU VÀ THIẾT KẾ PHẦN MỀM”; đã đọc nội dung và kiểm tra 7 hình nhúng về kiến trúc, trạng thái, miền nghiệp vụ, luồng và ERD |
| S2 | `Đặc tả Bài Toán.docx` — tại repository root | Nội dung thực tế là **“KẾ HOẠCH CÔNG VIỆC BACKEND”**, phụ trách Dũng; đã đọc BE-01–BE-47. Tên tệp khác `AI_Chatbot_Backend_WBS_Dung.docx` trong yêu cầu ban đầu |
| S3 | `../AI_Chatbot_PostgreSQL_Package.zip` — thư mục cha repository | Đã đọc đủ `AI_Chatbot_PostgreSQL_Design.md`, `V1__init_ai_chatbot.sql` và `demo_seed_optional.sql`; không chạy SQL hoặc sửa package |
| S4 | [README.md](../../README.md), commit `09007f8` | Đã đọc; định hướng dự án và phân công tổng quan |
| S5 | Yêu cầu BE-01 do Dũng cung cấp | Phạm vi, priority, deliverable, validation và quyền commit/push |
| S6 | `AI_Chatbot_Backend_Lo_Trinh_Trien_Khai_Chi_Tiet.docx` — tại repository root | Đã đọc đủ lộ trình G1–G7, chi tiết/dependency BE-01–BE-47 và checklist BE-01; các bước là khuyến nghị kỹ thuật, không phải mọi chi tiết đã được phê duyệt |

Không tìm thấy `Đặc tả Bài Toán(4).pdf`; review dùng bản DOCX S1 vừa được cung cấp, không khẳng định đã đối chiếu PDF hoặc hai bản tương đương. ZIP thực tế không có hậu tố `(1)`. Nguồn gốc chỉ được đọc; commit BE-01 chỉ chứa tài liệu Markdown này, không tự đưa tệp nguồn người dùng vào Git.

Dấu vân tay SHA-256 của nguồn đã đọc:

| Nguồn | SHA-256 |
| --- | --- |
| S1 | `5d7be5b80c0d427556971980edbe37d6c60308a7d75e820635424b707d81c742` |
| S2 | `a6396346b3de195f1d062bcca0a5dda6adf3b7f6c4468fa8d77017ec715fa36b` |
| S3 | `6d1a3a8c06cbb25995dfe826390398b7253c23808ee3b83c6071d0c0386c2ab8` |
| S6 | `88b69dcf0863fc1cf25d13590d2f5efb7c68cb390273770658a6cef12a39d450` |

Quy ước: `S1 §x` chỉ mục x trong đặc tả; `S3/DDL` chỉ SQL V1; `S3/Design §x` chỉ tài liệu thiết kế trong ZIP. “Đề xuất review” là phân tích bổ sung cần duyệt. S1/S3 cũng có nội dung ghi rõ thiết kế dự kiến/cần xác nhận; đọc được nguồn không biến đề xuất thành quyết định chính thức.

### 1.2. Hiện trạng và trách nhiệm Backend

Đã kiểm tra status, branch, remote, lịch sử và fetch `origin`. `main` đồng bộ `origin/main` tại `09007f8`; chưa có `feature/backend` trước task, nên đã tạo nhánh này từ `origin/main`. Nhánh nền chỉ có README; chưa có ứng dụng để build/test. Hai tệp DOCX S2/S6 người dùng bổ sung là thay đổi riêng, không bị sửa hoặc đưa vào commit BE-01.

Theo S1 §6/§12, Dũng phụ trách Spring Boot, PostgreSQL integration, session/auth, REST, state machine, decision engine, WebSocket và kiểm thử Backend. Kiến trúc là Modular Monolith với ML Service FastAPI riêng. ML chỉ phân loại, không trực tiếp sửa dữ liệu nghiệp vụ hoặc gửi tin nhắn.

Các module logic trong review gồm Session/Authz, Conversation/Message, Decision Engine, Slot Extractor, Catalog/FAQ, ML Integration/Prediction, Handoff/Staff, Admin, Event Publisher/WebSocket và Logging. Chúng mô tả trách nhiệm, không yêu cầu tạo ngay từng class/tầng abstraction.

Luồng nền theo S1 §5.2–5.4/§6.3 và S3/Design §5: xác thực → lưu CUSTOMER/cấp sequence trong transaction → commit/ACK → gọi ML ngoài transaction ghi tin → áp hard rules, slots và dữ liệu → trong transaction cuối khóa/kiểm lại `BOT_ACTIVE` trước khi ghi BOT → commit rồi phát event. REST dùng gửi tin và lịch sử; WS dùng notification, không giả định exactly-once delivery.

Không có thanh toán, đơn hàng thật, tracking vận chuyển, Shopee hoặc LLM sinh câu trả lời. Câu về đơn hàng cá nhân được handoff; không phát triển order integration.

## 2. Requirement Matrix

Mô tả và priority đối chiếu trực tiếp **S1 §4**; acceptance criteria dựa trên **S1 §4.1, §5, §8 và §11**. Priority khớp S5. Cột Dependency ghi đầu vào và task WBS liên quan để điều phối, chưa phải dependency graph đã được phê duyệt. OQ ở mục 6 chỉ những điểm còn mở.

| Requirement ID | Mô tả yêu cầu | Priority (P0/P1) | Backend responsibility | Dependency | Acceptance criteria | Điểm chưa rõ |
| --- | --- | --- | --- | --- | --- | --- |
| FR-01 | Mở widget tạo guest session có thời hạn | P0 | Trực tiếp tạo session/token/conversation; Frontend kích hoạt và giữ credential | Session/Authz, DB; BE-12–BE-14; Frontend | 201 với token khó đoán và conversation BOT_ACTIVE; token không ở URL/log; hết hạn không được đọc/ghi | TTL, token mode/storage/rotation; OQ-04/05 |
| FR-02 | Gửi text và nhận xác nhận đã lưu | P0 | Trực tiếp validate, ACL, lưu CUSTOMER, ACK sau commit | FR-01/03/17; BE-15/16/40; Frontend | Hợp lệ 201 với ID/seq sau commit; rỗng/quá dài 400; sai quyền không ghi; mất WS vẫn lưu | Max length/canonical payload; OQ-06/13 |
| FR-03 | Lưu bền vững tin nhắn và sequence_no | P0 | Trực tiếp cấp sequence nguyên tử và lưu theo conversation | DB/transaction; BE-08/09/11/15 | Gửi đồng thời không trùng seq; unique theo conversation; refresh còn lịch sử; rollback không để counter/message bất nhất | Retry/concurrency, thứ tự xử lý AI; OQ-10/14 |
| FR-04 | Reconnect lấy tin thiếu bằng REST cursor | P0 | Trực tiếp API history; Frontend backfill | FR-03; BE-17/38; lastSeenSeq phía client | afterSeq=k trả seq > k, tăng dần, đúng quyền; client gộp REST/WS không lặp theo messageId | Page limit, nextSeq/hasMore; OQ-09 |
| FR-05 | ML trả intent, confidence, model version | P0 | Tích hợp: Bảo cung cấp FastAPI; Backend validate và lưu truy vết | ML/taxonomy/model; BE-04/18/19; Data | Intent thuộc taxonomy, confidence hữu hạn trong [0,1], version xác định được; response sai/lỗi không auto-reply | Route/fields, version mismatch, activation; OQ-07/15 |
| FR-06 | Kiểm BR-02/03 để auto-reply hoặc handoff | P0 | Trực tiếp hard rules, whitelist/threshold, facts và state guard | FR-05/07/08; BE-21–BE-26; Data/ML | Human request/khiếu nại/đơn riêng không auto-reply dù score cao; chỉ trả khi đủ điều kiện; thiếu dữ liệu clarify/handoff; ngoài BOT_ACTIVE không ghi BOT | Whitelist, threshold boundary, precedence; OQ-01/02/03/07 |
| FR-07 | Query product active, không trả giá/stock thiếu | P0 | Trực tiếp extract/validate slots và query facts | Data/catalog; BE-21/22; S3/products | Lọc đúng loại/thuộc tính/giá, chỉ active; không đoán SKU, giá hoặc stock NULL; không nhầm stock 0 với unknown | Slot policy, đa kết quả, fact freshness; OQ-02/16 |
| FR-08 | Lấy FAQ active, dùng template đã duyệt | P0 | Trực tiếp chọn FAQ phù hợp và render nguồn được phép | Data/FAQ; BE-23/24/34; S3/faqs | Không chọn FAQ đầu tiên cùng intent; đúng mục phí ship/thời gian giao; inactive/thiếu/ambiguous không trả tùy tiện | Matching/subtopic/template validation; OQ-01/06/16 |
| FR-09 | Lưu/đẩy BOT message đúng conversation | P0 | Trực tiếp guard state, lưu/seq, publish sau commit | FR-03/06, WS ACL; BE-20/25/37/38 | Bản ghi trước event; đúng conversation/reply correlation; callback sau handoff không tạo BOT; reconnect đọc lại được | Duplicate worker, response out-of-order, publish failure; OQ-10/14 |
| FR-10 | Khách yêu cầu nhân viên | P0 | Trực tiếp chuyển BOT_ACTIVE → WAITING_AGENT, ghi REQUESTED | Session ACL/state; BE-02/28; Frontend | Guest đúng quyền yêu cầu thành công, lưu lý do/thời gian; dừng auto-reply; không có Agent thì thông báo chờ trung thực | Handoff lặp, SYSTEM notice, offline policy; OQ-03/08/10 |
| FR-11 | Staff xem queue, claim WAITING_AGENT | P0 | Trực tiếp RBAC, scope queue và claim atomic | Staff auth/state/DB; BE-27/29/30 | Queue đúng quyền; hai Staff claim chỉ một 200, bên kia 409; assignee/CLAIMED nhất quán | Metadata/history trước claim, inactive Staff; OQ-05/08 |
| FR-12 | Staff gửi vào conversation được giao | P0 | Trực tiếp role + assignee + state; lưu STAFF/seq | FR-03/11; BE-31/37 | Staff được giao gửi; Staff khác 403 không ghi; server suy ra sender; Bot không chen AGENT_ACTIVE | Admin override, retry Staff; OQ-05/13 |
| FR-13 | Staff return-to-bot/đóng theo policy | P1 | Trực tiếp sau P0: transition/audit | State/Authz; BE-46; close chưa có task rõ | Assigned Staff/Admin theo policy mới transition; return reset assignment đúng; CLOSED từ chối send/claim/return, không reopen | BE-46 chỉ nêu return, thiếu close; OQ-08 |
| FR-14 | Admin thêm/sửa/ngừng hiển thị product | P0 | Trực tiếp API/validation/RBAC; Frontend Admin UI | Data/schema/auth; BE-33/35 | Admin CREATE/UPDATE/DEACTIVATE; SKU unique, tên hợp lệ, giá/stock không âm; guest/Staff không sửa; inactive không dùng | UI P0/schema đề xuất; không thay bằng seed; OQ-06/11/16 |
| FR-15 | Admin thêm/sửa/vô hiệu FAQ/template | P0 | Trực tiếp API/validation/RBAC; Data duyệt nội dung, Frontend UI | FAQ policy/schema; BE-34/35 | Admin tạo/sửa/vô hiệu; intent/template hợp lệ; sai quyền không ghi; inactive không dùng; xử lý duplicate theo schema duyệt | Subtopic/uniqueness và mức UI; OQ-01/06/11/16 |
| FR-16 | Admin xem thống kê classification/state | P1 | Trực tiếp API thống kê; ML metrics, Frontend dashboard | Dữ liệu/metrics thật; BE-47; Bảo/Trí Anh | ADMIN-only; chỉ số có nguồn/phạm vi đo; không coi seed/số minh họa là thực nghiệm thật | Metric/filter, tách model metrics và vận hành |
| FR-17 | Idempotency chống gửi trùng | P0 | Trực tiếp semantic replay/uniqueness nguyên tử | FR-02/03; BE-16/20; Frontend key | Cùng conversation/key/payload: 201 lần đầu, 200 replay cùng ID/seq; khác payload 409; concurrent retry một row, không thêm BOT effects | Canonicalization, Staff retry, worker dedup; OQ-13/14 |
| FR-18 | Log lỗi ML không lộ dữ liệu nhạy cảm | P0 | Trực tiếp error mapping/correlation/log tối thiểu | ML/privacy; BE-18/26/40/41 | 500/network/malformed có mã ổn định và metadata cần thiết; không raw token/secret/PII hoặc stack trace trong response | Log/retention, nơi ghi lỗi không có prediction; OQ-07/12/15 |
| FR-19 | Timeout ML fallback an toàn, không treo chat | P0 | Trực tiếp timeout/fallback, giữ CUSTOMER đã commit | FR-02/18; BE-18/20/26; ML/Frontend | ACK không đợi ML; timeout không rollback CUSTOMER; thông báo/handoff rõ; callback muộn không chen Agent; không sinh facts | Timeout/retry/fallback, async error semantics; OQ-03/07/10 |
| FR-20 | Train/evaluate tái lập, lưu metrics | P0 | Bảo chủ trì, Dương Data/QA; Backend tích hợp registry/version, không viết pipeline thay nhóm | Dataset/version/hash, script/artifact; BE-04/19 liên quan | Script/config/seed, split/hash, test độc lập và metrics thật; trace version khi predict; không công bố F1 chưa đo | fastText được duyệt, nguồn data/freeze test; OQ-15/17 |

**Tổng:** 20/20 FR đối chiếu S1, **18 P0 + 2 P1**. FR-05/20 do ML chủ trì, Backend tích hợp; không chuyển chúng khỏi P0 của MVP toàn hệ thống.

## 3. Business Rules Matrix

### 3.1. BR-01 đến BR-10

Nội dung theo **S1 §3.3**; trách nhiệm đối chiếu §6/§7 và S2. Điều kiện test là tiêu chí review; trạng thái thực thi **NOT RUN**.

| Rule ID | Nội dung và hệ quả | Module Backend chịu trách nhiệm | Điều kiện kiểm thử | Dependency / điểm chưa chốt |
| --- | --- | --- | --- | --- |
| BR-01 | Không trả trạng thái đơn, vận đơn/hoàn tiền cá nhân vì không order integration | Decision Engine + Handoff | Hỏi đơn #123/hoàn tiền riêng dù score cao: không sinh trạng thái, chuyển người; phân biệt chính sách chung | FR-06/10; BE-24/28; OQ-03 |
| BR-02 | Auto-reply chỉ với intent whitelist, confidence đạt ngưỡng cấu hình, nguồn hợp lệ | Decision Engine + Catalog/FAQ + ML Integration | Whitelist/non-whitelist; dưới/bằng/trên ngưỡng; NaN/ngoài [0,1]; facts đủ/thiếu/inactive/ambiguous; chỉ đủ điều kiện mới trả | FR-05–FR-08; BE-18/21–BE-25; OQ-01/02/07 |
| BR-03 | Ưu tiên handoff khi yêu cầu người thật, khiếu nại hoặc thiếu căn cứ | Decision Engine + Handoff | Câu đa ý có yêu cầu người thật/khiếu nại không bị score ghi đè; kiểm hard rule/lý do handoff | FR-06/10; BE-24/28; thiếu slot có CLARIFY theo BR-CT-02, OQ-03 |
| BR-04 | Thiếu giá/stock: không đoán, fallback và chuyển người | Catalog + ReplyComposer + Handoff | Price NULL, stock NULL/0, product inactive: không diễn giải NULL thành 0/còn hàng, không tạo fact ngoài DB | FR-07/19; BE-22/25/26; OQ-16 |
| BR-05 | AGENT_ACTIVE không cho Bot tự trả lời tin mới | Conversation/Message + Decision Engine | Tin mới lúc Agent active và ML về muộn sau claim: không insert/broadcast BOT; guard chỉ cho BOT_ACTIVE | FR-09/11/12; BE-25/30/31; BR-CT-04 |
| BR-06 | client_message_id cho mỗi lần gửi; retry không nhân đôi | Conversation/Message | Retry tuần tự/concurrent cùng key/payload cùng ID/seq, không tăng counter thêm; khác conversation không dùng cùng row | FR-17; BE-16; scope theo S3; OQ-13 |
| BR-07 | Chủ phiên xem chat mình; Staff xem chat được phân quyền | Session/Authz + Staff + WebSocket | Guest A đọc B qua REST/WS bị chặn; Staff B không đọc/gửi chat A; không tin ID/role client | FR-01/04/11/12; BE-14/27/39/41; queue trước claim OQ-05 |
| BR-08 | CLOSED không tự mở lại; chat tiếp tạo conversation mới | Conversation State Machine | CLOSED từ chối send/claim/return, không side effect; session mới không tự có quyền history cũ | FR-13; BE-02/46; close P1 nhưng không bỏ terminal guard; OQ-08 |
| BR-09 | Một model active; lưu version/kết quả để truy vết | ML Integration/Prediction + registry | Version hợp lệ, prediction gắn CUSTOMER; không hai active; zero-active/mismatch fail-safe, không giả result | FR-05/20; BE-18/19; S3 chỉ bảo đảm tối đa một active; OQ-15 |
| BR-10 | Không tự dùng chat train khi chưa có phép/ẩn danh | Logging/Privacy; Data/ML chủ trì pipeline | Tin mới không tự thêm training_examples; data thật không phép/PII không vào artifact; consent flag không thay evidence | FR-18/20; BE-41; Dương/Bảo; OQ-12/17 |

### 3.2. BR-CT-01 đến BR-CT-08

Theo **S1 §3.4**, bổ trợ §5.3/§7.6/§9.4/§11.5–11.6. Không gán lại ID hoặc biến đề xuất kỹ thuật thành quyết định đã duyệt.

| Rule ID | Nội dung và hệ quả | Module Backend chịu trách nhiệm | Điều kiện kiểm thử | Dependency / điểm chưa chốt |
| --- | --- | --- | --- | --- |
| BR-CT-01 | FAQ cần match khóa/subtopic; cùng intent chưa đủ; không duy nhất thì CLARIFY/HANDOFF | FAQMatcher + Decision Engine | SHIPPING_FEE/SHIPPING_TIME cùng intent: đúng mục hoặc làm rõ, không chọn ngẫu nhiên; inactive không dùng | FR-08/15; BE-23/34; S1 chưa có cột subtopic, S3 đã thêm; OQ-01/06 |
| BR-CT-02 | Trích/validate category, maxPrice, thuộc tính, SKU/tên riêng với intent | Slot Extractor + Product Query | “Tai nghe Bluetooth dưới 300k” đủ category/connection/maxPrice=300000; “mẫu này” thiếu context hỏi rõ, không đoán SKU | FR-07; BE-21/22; rule-based theo S1 §9.1, giới hạn/đa lượt OQ-02 |
| BR-CT-03 | Human/khiếu nại/đơn cá nhân áp rule an toàn độc lập score | Decision Engine + Handoff | Đơn #123/gặp người với intent SHIPPING_POLICY score cao vẫn handoff; không sinh tracking/refund | FR-06/10; BE-24/28; OQ-03 |
| BR-CT-04 | Sau ML, trước insert BOT khóa/kiểm BOT_ACTIVE trong transaction; state đổi thì bỏ reply | Conversation/Message + Bot Reply | Giữ response ML, chuyển WAITING_AGENT/claim/close rồi trả response: không BOT; claim đúng một winner; không giữ lock qua ML call | FR-09/11/12; BE-20/25/30/43; OQ-10/14 |
| BR-CT-05 | Cùng key/payload replay; cùng key/khác payload conflict | Conversation/Message | 201 rồi 200 cùng ID/seq; payload khác 409 giữ row cũ; 10 request concurrent không thêm row hoặc 5xx do unique race | FR-17; BE-16; S3 hash là đề xuất; OQ-13 |
| BR-CT-06 | ML timeout không mất CUSTOMER đã commit; WAITING_AGENT hoặc fallback nhất quán, không đoán | ML Adapter + Pipeline + Fallback/Handoff | FastAPI down/500/timeout/malformed: CUSTOMER còn history, trạng thái/thông báo an toàn; không treo hoặc trả chen sau handoff | FR-18/19; BE-18/20/26; OQ-03/07/10 |
| BR-CT-07 | REST/WS kiểm credential/session → conversation; không tin ID/role tự khai | Session/Authz + Staff + WebSocket | Token thiếu/sai/hết hạn; Guest A/B; Staff sai assignee; giả sender; subscribe/reconnect trái quyền: không đọc/ghi trái phép | FR-01/04/11/12; BE-14/27/36/39/41; OQ-04/05/09 |
| BR-CT-08 | Tách synthetic/permitted_real, đúng nguồn, loại PII, log tối thiểu | Logging/Privacy; phối hợp Data/ML | Data có số điện thoại thật bị loại/ẩn danh; permitted_real không phép bị chặn; không gọi seed/synthetic là data người dùng thật | FR-18/20; BE-41; Dương/Bảo; OQ-12/17 |

**Tổng:** đủ **10 BR + 8 BR-CT = 18 quy tắc**, có module/điều kiện test từng ID. Chưa hiện thực hoặc chạy kiểm thử nghiệp vụ.

### 3.3. Bất biến và thứ tự ra quyết định

Theo S1 §5.3/§6.8/§11.6: hard rules trước ML; chỉ auto-reply khi BOT_ACTIVE, intent được phép, confidence hợp lệ/đạt ngưỡng và nguồn đủ căn cứ. Không có nhánh “score cao nên bỏ qua rule”. WAITING_AGENT/AGENT_ACTIVE/CLOSED không auto-reply; thông báo chờ phải được phân biệt với trả lời nghiệp vụ, chốt sender/event riêng.

CLOSED là terminal; claim từ WAITING_AGENT phải nguyên tử, assignee/audit cùng transaction. ACK không đợi ML; MESSAGE_CREATED chỉ sau commit. Idempotency request và chống lặp worker là hai trách nhiệm riêng: unique prediction không tự bảo đảm chỉ một BOT reply nếu worker chạy lại.

## 4. P0/P1 Scope

### 4.1. P0 bắt buộc của MVP

| Nhóm P0 | FR | Backend và ranh giới |
| --- | --- | --- |
| Guest/session, gửi/lưu tin, seq, history/reconnect, idempotency | FR-01–FR-04, FR-17 | Backend trực tiếp; Frontend giữ clientMessageId/lastSeenSeq và hiển thị trạng thái |
| Phân loại, facts/FAQ, phản hồi có kiểm soát, lưu/đẩy BOT | FR-05–FR-09 | Backend điều phối; Bảo phục vụ FR-05; Dương chuẩn bị nguồn data |
| Handoff, queue, claim, Staff reply có quyền | FR-10–FR-12 | Backend trực tiếp; Staff UI do Trí Anh |
| Admin tạo/sửa/vô hiệu product/FAQ | FR-14–FR-15 | API/ACL/validation bắt buộc; Admin UI do Trí Anh theo S1 §12; mức UI còn mở, chưa được bỏ/hạ P0 |
| ML error/log an toàn/fallback không mất tin | FR-18–FR-19 | Backend trực tiếp; phối hợp ML error contract và Frontend states |
| Train/evaluate tái lập, metrics | FR-20 | P0 toàn hệ thống do Bảo/Dương; Backend registry/version, không viết thay pipeline |

S2 có BE-01–BE-45 thuộc P0, gồm nền tảng/security/test hỗ trợ FR, không phải 45 chức năng mới. Test/validation/security đi cùng task chức năng; BE-40–BE-44 là tổng hợp, không phải lý do trì hoãn ACL/concurrency.

WebSocket/STOMP giữ trong baseline P0 theo S2 BE-05/36–BE-39 và S1 §8.3. Câu hỏi thay polling ở S1 §16 chưa phải quyết định cho phép bỏ WS. Theo thiết kế hiện có, client gửi REST, WS notification; không tự thêm client SEND qua STOMP.

### 4.2. P1 mở rộng

| Chức năng P1 | FR | WBS | Giới hạn |
| --- | --- | --- | --- |
| Return-to-Bot/đóng theo policy | FR-13 | BE-46 chỉ ghi Return-to-Bot | Close chưa có task rõ; cần chốt/cập nhật WBS sau, không triển khai ở BE-01 |
| Dashboard classification/conversation | FR-16 | BE-47 | Sau P0, metrics thật và ADMIN-only |

Không hạ FR-14/15 hoặc baseline WS xuống P1. Không coi seed thay CRUD là đạt P0. Giữ terminal guard CLOSED không đồng nghĩa tự triển khai API/UI close P1.

### 4.3. Phần thành viên khác và ngoài phạm vi

Bảo phụ trách ML/FastAPI/train/evaluate/artifacts; Dương phụ trách Data/nhãn/provenance/catalog/FAQ và QA độc lập; Trí Anh phụ trách Widget, Staff/Admin UI, reconnect/UI tests. Backend phối hợp contract/integration tests, không làm thay module của nhóm.

Không thêm RAG/vector DB, Redis/broker, cloud, microservices hoặc order/payment integration khi chưa có nhu cầu/quyết định. Công nghệ/phiên bản, matching/slots, auth/TTL, timeout/threshold và chênh lệch schema cần xác nhận; BE-01 không phê duyệt thay nhóm/giảng viên.

## 5. Dependencies với Data/ML/Frontend

### 5.1. Hợp đồng và dữ liệu bàn giao

| Bên phối hợp | Đầu vào Backend cần | Backend cung cấp/phối hợp | Điểm kiểm soát |
| --- | --- | --- | --- |
| Dương — Data | Taxonomy/guideline; catalog/SKU/category/attributes; FAQ/subtopic/template duyệt; nguồn/consent evidence | Data contract/validation, test fixtures ambiguous/missing/inactive | Seed 3 product/3 FAQ không chứng minh đạt mục tiêu 20–30 sản phẩm hoặc có chính sách thật |
| Bảo — ML | Versioned mock/predict, intent/confidence/modelVersion/errors, model/hash/metrics thật | BE-04 contract, validation, timeout/fallback, registry/prediction | Confidence không mặc nhiên calibrated probability; threshold tune trên validation; ML không sửa business DB/chat |
| Trí Anh — Frontend | Widget/Staff/Admin flow, token storage/retry/reconnect | REST/WS/error contract, ACL, ACK, seq/cursor, event sau commit | Một key/lần gửi, retry giữ key/payload; dedup messageId, sort seq; client không quyết định role/sender |
| Dũng — Backend/điều phối | Nguồn chuẩn và quyết định nghiệp vụ/technical được duyệt | Traceability FR–BR–WBS–test, API/schema proposal | Không đổi schema/API/intent âm thầm; phối hợp reviewer theo S1 §12.3/S2 |

S1 §3.2 đề xuất `PRODUCT_SEARCH`, `PRODUCT_INFO`, `SHIPPING_POLICY`, `RETURN_POLICY`, `HUMAN_SUPPORT`, `OTHER`; S3 đã encode sáu nhãn bằng CHECK. Cần xác nhận taxonomy với Data/ML trước migration; không tự thêm nhãn/thay mô hình.

### 5.2. Dependency và coverage WBS

Tổng hợp S2 và dependency tường minh trong S6; chưa thực thi task tiếp theo:

| Nhóm WBS | Đầu vào/điều kiện | Đầu ra phục vụ |
| --- | --- | --- |
| BE-02–BE-05: auth/state, REST, ML, WS contract | BE-01 và quyết định các OQ liên quan | Hợp đồng nhất quán cho implementation |
| BE-06–BE-11: nền tảng/DB/seed/constraint test | Phiên bản duyệt, baseline S1/S3 | Mapping/persistence; không chạy SQL ở BE-01 |
| BE-12–BE-17: guest REST | Auth/state + DB + REST contract | Lưu/ACK/seq/idempotency/history trước AI |
| BE-18–BE-26: ML/decision/fallback | CUSTOMER bền vững, ML contract, Data, slots/FAQ policy | Auto-reply có guard hoặc clarify/handoff, không lặp effects |
| BE-27–BE-31: Staff/handoff | Auth/state, persistence/ownership | Queue/claim/reply; BE-25 phối hợp guard BE-30 |
| BE-32–BE-35: catalog/Admin | Data/schema, ADMIN RBAC/validation | API product/FAQ, consistency nguồn Bot |
| BE-36–BE-39: real-time | BE-05, ACL, persisted message, afterSeq | Event sau commit, reconnect an toàn |
| BE-40–BE-45: QA/delivery | Evidence từng task; không dồn test cuối | Security/regression/E2E/bàn giao |
| BE-46/BE-47: P1 | P0 đạt, policy/metrics được chốt | Return/dashboard; close còn gap |

WBS có **45 task P0 + 2 task P1 = 47 task**, gồm 8 Epic P0 và nhóm mở rộng. Không suy ra task Done từ thứ tự, lịch đề xuất hoặc kế hoạch.

Các dependency quan trọng trong S6: BE-01 chỉ phụ thuộc README/đặc tả truy cập được; BE-02 phụ thuộc BE-01; BE-03 phụ thuộc BE-01/02; BE-04 phụ thuộc BE-01/03 và Bảo; BE-05 phụ thuộc BE-02/03 và Trí Anh. BE-20 phụ thuộc BE-15/16/18/19; BE-25 phụ thuộc BE-20/24/15; BE-30 phụ thuộc BE-27/29; BE-37 phụ thuộc BE-15/25/31/36; BE-38 phụ thuộc BE-17/37. BE-40/41/42/43 được làm xuyên suốt, không đợi tuần/mốc cuối. S6 chỉ cho BE-46/47 sau G7.

Một số tiêu chí cần phối hợp chéo mốc: BE-19 lưu decision của engine BE-24; test race ML/claim ở G4 cần trạng thái/claim từ BE-30 thuộc G5. Cần phân biệt kiểm thử thành phần với nghiệm thu tích hợp thật, không đánh dấu Done chỉ vì mock hoặc skeleton. Đây là dependency cần điều phối, không lý do làm trước task chưa được giao.

## 6. Open Questions & Technical Risks

### 6.1. Chênh lệch giữa nguồn cần quyết định

| Mã | Bằng chứng đối chiếu | Tác động / việc cần nhóm chốt |
| --- | --- | --- |
| C-01 | S1 §6.5/§7.3 chưa có cột subtopic; S3/DDL dòng 166–186 thêm NOT NULL subtopic/unique active intent+subtopic; S2 BE-23/34 dùng subtopic | Chọn baseline schema/matching và cập nhật tài liệu; không xem SQL additions là đã được giảng viên duyệt |
| C-02 | S1 §4.1/§11.5 chờ max length; S3/DDL dòng 86–89 dùng LENGTH(BTRIM(content)) 1..4000, Design §3 gọi là tự đề xuất | Chốt giới hạn/Unicode/trim và đồng bộ FE/API/DB; chưa coi 4000 là yêu cầu chính thức |
| C-03 | S3/Design §3 bổ sung payload hash, composite reply FK, sender_staff_user_id, state/permission CHECK so với dictionary S1 | Chọn package được duyệt; service vẫn kiểm ACL/payload/state, không sửa migration trong review |
| C-04 | BR-09 nói một model active; S3/DDL dòng 116–118 chỉ bảo đảm tối đa một; seed không tạo model | Chốt zero-active/version mismatch/activation atomic; không tạo model/prediction giả vượt FK/NOT NULL |
| C-05 | S1 §8.2 minh họa signed-session-token; §3/§7/S2 BE-12 token random lưu hash; §16 còn mở token mode | Chốt opaque/signed và credential lifecycle; không mặc định JWT/cookie |
| C-06 | S1 §14.1 có D-01–D-07; §16 tái dùng D-01–D-09 cho nội dung khác | Tham chiếu luôn kèm số mục; tránh nhầm D-03 Java với D-03 FAQ; thống nhất log sau review |
| C-07 | FR-13 có return/close, BE-46 chỉ return. Hình S1 §6.4 có E2 hủy yêu cầu; §6.8 chưa có dòng/guard E2 | Chốt coverage/ownership/priority close/cancel; không tự reopen CLOSED hoặc triển khai E2 thiếu guard |
| C-08 | S1 §2.2 Staff chỉ xem chat được giao, FR-11 cần queue trước claim | Chốt metadata/history trước claim, không mở toàn bộ lịch sử hàng chờ |
| C-09 | S1 §8.4 có 503 ML_UNAVAILABLE; §5.2/§6.3 đã ACK 201 rồi xử lý ML async | Tách HTTP lỗi tiếp nhận với lỗi sau ACK; không đổi response đã gửi hoặc làm client hiểu tin chưa lưu |
| C-10 | BR-03/04 ưu tiên handoff khi thiếu căn cứ; §3.4/§9.4/§11.6 có CLARIFY/HANDOFF, pseudocode rút gọn | Chốt decision table; không bỏ hard rule hoặc tự coi mọi thiếu slot đều phải handoff ngay |
| C-11 | README S4 còn ghi thiếu tài liệu và đang soạn; nguồn nay được bổ sung | Giữ README nguyên theo task một file; nhóm cập nhật nguồn/trạng thái khi có task tài liệu phù hợp |
| C-12 | S6 BE-20 yêu cầu cơ chế idempotent BOT reply, gợi ý unique reply/processing guard; S3 có FK reply và unique prediction nhưng chưa có unique BOT reply theo CUSTOMER | Chốt guard/recovery cụ thể trước worker; không tự thêm constraint hoặc coi FK/unique prediction đủ chống duplicate BOT |

### 6.2. Quyết định đang mở

Tất cả OQ đều **CHỜ XÁC NHẬN**. Giá trị mặc định đề xuất trong S1 không phải bằng chứng phê duyệt. Không tự ấn định TTL, timeout, threshold, phiên bản công nghệ hoặc F1 gate.

| ID | Quyết định cần chốt | Nguồn / bên phối hợp | Ảnh hưởng và kiểm thử |
| --- | --- | --- | --- |
| OQ-01 | FAQ policy, normalization, subtopic/key, tie-break/no-match/ambiguous | S1 Q-01/CR-01/§16 D-03; S3; Dũng/Bảo/Dương | BE-23/24/34; test phí ship vs thời gian cùng intent |
| OQ-02 | Slot scope/owner, maxPrice/category/attributes/SKU/name, đồng nghĩa/đa kết quả/context | S1 BR-CT-02/CR-02/§16 D-04; S2 BE-21; Dũng/Bảo/Dương | WBS giao Backend extractor; không mặc định ML trả slots hoặc hỗ trợ đa lượt |
| OQ-03 | Clarify vs handoff, đa intent, human override, thiếu facts, offline Agent | S1 Q-03/04, BR-03/04, §9.4/§11.6; Dũng/Data/Frontend | Hard rule độc lập score; notice sender/event và lỗi ML |
| OQ-04 | Token mode/TTL/rotation/revoke, expiry, truyền/lưu credential và WS | S1 Q-02/§8.2/§14.1 D-06/§16 D-07; Dũng/Trí Anh | Token mới không tự nhận history cũ; hết hạn trên kết nối đang mở |
| OQ-05 | Staff/Admin auth, inactive account, Admin override, queue visibility/subscription | S1 §2.2/§5.4/§8.3; Dũng/Trí Anh | Role không thay ownership; chốt 401/403/404, dữ liệu trước claim |
| OQ-06 | Baseline S1/S3, subtopic/hash/attribution/constraints và max length | S1 §7; S3/Design §3; Dũng/Dương/Frontend | C-01/02/03; test FE/API/DB; không tự sửa schema |
| OQ-07 | ML route/fields score-confidence/version-modelVersion, timeout/retry, threshold/boundary | S1 §8/§9/§14.1 D-05/§16 D-07; BE-04; Dũng/Bảo | Contract sơ bộ; threshold chọn validation; malformed/NaN/nhãn lạ/version lệch fail-safe |
| OQ-08 | State ownership/claim/return/close/cancel E2, terminal guard/audit | S1 §6.4/§6.8/FR-13; BE-02/46; Dũng/Trí Anh | C-07; close/cancel thiếu coverage; không tự thêm P1/reopen |
| OQ-09 | Destination/ACL/origin, cursor/pageSize/hasMore, expiry và WS/polling | S1 Q-06/§8.3/§8.5/§16 D-06; BE-05/36–BE-39; Dũng/Trí Anh/nhóm | WS giữ P0 tới khi duyệt thay đổi; REST send, WS notify, client dedup |
| OQ-10 | Transaction boundary/late callback/fallback sau state đổi, nhiều tin/facts freshness | S1 BR-CT-04/06/§5.3/§7.6; S3/Design §5; Dũng | Không lock qua ML call; guard trước insert; lỗi ML không đẩy Agent về WAITING_AGENT |
| OQ-11 | Admin UI mức P0, allowed operations/validation/deactivate | S1 Q-05/§16 D-05; BE-33/34; nhóm/Trí Anh/Dương | CREATE/UPDATE/DEACTIVATE giữ P0; không thay seed/thêm hard-delete |
| OQ-12 | Retention/xóa demo/log fields, dữ liệu nhạy cảm/quyền xem | S1 BR-10/BR-CT-08/§7.4/§10/§16 D-07; Dũng/Dương | FK RESTRICT không định nghĩa retention; expiry không tự xóa/cấp lại history |
| OQ-13 | Canonical hash/whitespace/Unicode/key scope; replay sau close/expiry; Staff retry | S1 BR-06/BR-CT-05; S3; Dũng/Trí Anh | DB scope conversation+client_message_id; replay vẫn phải auth, không lộ tin cũ |
| OQ-14 | Worker duplicate/crash sau commit trước dispatch, response out-of-order/publish recovery | S1 §5.3/§6.3/§8.5; S6 BE-20/37/43; Dũng/Bảo/Trí Anh | S6 yêu cầu processing guard; cơ chế/recovery/reply correlation còn cần chốt, không tự thêm broker/schema |
| OQ-15 | Zero-active/mismatch, đổi model trong inference, log lỗi không có result/version | S1 BR-09/§7.6; S3; Dũng/Bảo | Không bịa confidence/intent/model để ghi prediction; activation atomic/error audit |
| OQ-16 | Template/escape, NULL vs 0, facts freshness và update trong inference | S1 §5.5/§7/§9.7; S3; Dũng/Dương/Frontend | Test response correctness, không chỉ intent accuracy; chỉ facts active có thật |
| OQ-17 | fastText/thư viện được duyệt, provenance/consent, freeze test, metrics/acceptance, công nghệ versions | S1 Q-07/§14.1 D-01/02/03/§16 D-01/02/09; nhóm/giảng viên | Java 17/21 còn mở; không đặt F1 giả định hoặc tune test; không làm thay ML/Data |
| OQ-18 | Môi trường demo/deadline thật/lịch 5+1 | S1 Q-08/§14.1 D-04/07/§16 D-08; cả nhóm | Mốc lịch không là bằng chứng tiến độ; chưa tự chọn Docker/cloud |

Bao quát **Q-01–Q-08 (§1.7), D-01–D-07 (§14.1), D-01–D-09 (§16)**; dùng kèm mục nguồn để tránh trùng mã. CR-01–CR-06 (§4.2) lần lượt theo dõi tại OQ-01, OQ-02, OQ-03, OQ-08/10, OQ-12/17 và OQ-12/15/16.

### 6.3. Technical Risks và điều kiện kiểm chứng

Mức độ là đánh giá review, không thay priority FR. Các test đều **NOT RUN** trong BE-01.

| Risk ID | Rủi ro / mức độ | Kiểm soát và điều kiện kiểm thử | Liên quan |
| --- | --- | --- | --- |
| R-01 | Baseline schema/contract chưa thống nhất — Cao | Quyết định có người duyệt trước migration; tách yêu cầu nguồn với SQL additions | C-01–C-06; OQ-06/07 |
| R-02 | Bot/Agent race/callback muộn — Cao | Transaction cuối khóa/guard BOT_ACTIVE; claim atomic; delay ML qua WAITING_AGENT/AGENT_ACTIVE/CLOSED, không BOT/event khi bị chặn | BR-05/BR-CT-04; TC-HO-04/05 |
| R-03 | Retry request/worker tạo duplicate/seq race — Cao | Unique + transaction; khác payload 409; 100 retry/10 concurrent theo S1 §10.1; kiểm không nhân đôi BOT effects | BR-06/BR-CT-05; TC-IDEM-01–03; OQ-13/14 |
| R-04 | IDOR/giả quyền/lộ chat REST/WS — Cao | Principal → conversation ACL mỗi thao tác/subscription; Guest/Staff A/B, Admin, token hết hạn, giả role/reconnect | BR-07/BR-CT-07; OQ-04/05/09 |
| R-05 | Intent đúng nhưng FAQ/slot/fact sai — Cao | Hai FAQ cùng intent; đủ category/connection/price; NULL/0/inactive/giá đổi; không chỉ đo classifier accuracy | BR-04/BR-CT-01/02/03; TC-FAQ-02, TC-SLOT-01/02 |
| R-06 | ML lỗi/chậm mất tin hoặc client retry sai — Cao | ACK sau CUSTOMER commit, timeout/retry/fallback được duyệt; fault injection; không rollback CUSTOMER/ghi model giả | FR-18/19; C-09; OQ-07/15 |
| R-07 | Crash/publish failure làm mất xử lý/lệch DB-UI — Cao | Event sau commit, REST backfill/dedup; recovery commit-before-dispatch/duplicate/out-of-order cần chốt trước BE-20/37 | FR-03/04/09/17; OQ-14 |
| R-08 | Zero-active/model đổi làm mất traceability — Cao | Response version resolve registry; activation atomic; test zero-active/mismatch; không chế prediction khi lỗi | BR-09; C-04; OQ-15 |
| R-09 | PII/token lộ, train data không phép — Cao | Log tối thiểu/không raw token; evidence consent/provenance, ẩn danh/manifest; không auto-export chat train | BR-10/BR-CT-08; OQ-12/17 |
| R-10 | Hạ P0 do Admin/WS tốn công, hiểu WBS sai — Cao | Giữ FR-14/15/WS baseline, change request có duyệt; báo close/cancel gap, không triển khai ngầm | FR-13–FR-16; C-07; OQ-08/09/11 |

NFR từ S1 §10–10.1: ACK p95 < 1,5 giây và predict p95 < 1 giây là mục tiêu thử nghiệm, với máy thử được ghi nhận, ≥3 lượt chạy và 10 clients theo protocol nguồn; không là SLA hoặc số đo đã đạt. NFR-03/04/05/06/07/08/10 yêu cầu idempotency, recovery, ACL, privacy, fail-safe, trace và setup tái lập. BE-01 chỉ ghi nhận, chưa benchmark hoặc đánh giá model.

## 7. Acceptance Checklist cho BE-01

### 7.1. Phân tích và phạm vi

- [x] Kiểm tra status/branch/remote/lịch sử, fetch/sync origin/main; tạo feature/backend từ 09007f8, không ghi đè nhánh khác.
- [x] Đọc S1/S2/S3/S4/S6; ghi đúng tên/vị trí nguồn và giới hạn chưa có PDF.
- [x] Đối chiếu đủ FR-01–FR-20 với mô tả/priority, trách nhiệm trực tiếp/tích hợp, dependency và acceptance criteria.
- [x] Xác nhận 18 P0 + 2 P1 khớp S1 §4/S5; FR-13/FR-16 là P1, không hạ P0.
- [x] Rà soát đủ BR-01–BR-10 và BR-CT-01–BR-CT-08; từng ID có module và điều kiện test.
- [x] Đối chiếu WBS 45 P0 + 2 P1 và SQL/seed; ghi rõ additions/schema gaps chưa tự duyệt.
- [x] Tách trách nhiệm Data/ML/Frontend, open decisions/risks; không tự chốt tham số.
- [x] Báo chênh lệch nguồn/phạm vi; không sửa schema hoặc triển khai BE-02.

### 7.2. Validation và bằng chứng

Validation cần đạt trước commit: đủ/không trùng ID; priority khớp bảng FR nguồn; Markdown đủ 7 mục, bảng đúng cột, heading/code fence/liên kết hợp lệ; git diff --check không lỗi. Kiểm tra riêng file mới/diff staged vì diff mặc định không gồm untracked.

Kết quả validation tài liệu đã chạy:

| Kiểm tra | Kết quả |
| --- | --- |
| FR IDs và priority so với bảng SRS gốc | Đạt: 20 ID duy nhất; 18 P0, 2 P1 đúng FR-13/16 |
| BR/BR-CT so với bảng SRS gốc | Đạt: đủ 10 BR + 8 BR-CT, không trùng/thiếu, các cột có nội dung |
| WBS và lộ trình chi tiết | Đạt: hai nguồn cùng có BE-01–BE-47; đối chiếu nội dung P0/P1 |
| Dấu vân tay nguồn | Đạt: hash của S1/S2/S3/S6 không đổi sau đọc |
| Markdown cơ bản bằng script Python | Đạt: 7 mục chính, heading/bảng/code fence, UTF-8, final newline và link README |
| Whitespace | git diff --check không lỗi; kiểm tra no-index file mới không có chẩn đoán whitespace |
| Phạm vi file | Chỉ Markdown deliverable được đưa vào commit; DOCX người dùng giữ nguyên; không sửa source/schema/README |
| Build/test nghiệp vụ, SQL runtime, benchmark/metrics | NOT RUN/không áp dụng cho BE-01; không có ứng dụng được triển khai trong task |

Commit chỉ chứa `docs/backend/BE-01-requirements-review.md`. Tệp S2/S6 người dùng thêm được giữ nguyên, không stage. Không sửa source Backend, dependency, migration, README hoặc module thành viên khác. Test nghiệp vụ đều NOT RUN; không build/test ứng dụng vì task chỉ review và repository chưa có ứng dụng.

OQ/chênh lệch C cần nhóm quyết định trước implementation liên quan; đây là kết quả cần bàn giao của BE-01, không tự chuyển thành “đã phê duyệt” để hoàn tất review.

Sau validation, tạo đúng một commit `docs(backend): review requirements and define MVP scope`, push feature/backend theo S5; không merge main, tạo PR hoặc triển khai task tiếp theo trong BE-01.
