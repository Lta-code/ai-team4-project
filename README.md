<div align="center">

# ATELIER 4

**Vietnamese AI-powered Fashion Shopping Assistant**

Website thời trang tích hợp trợ lý tư vấn tiếng Việt: PhoBERT, catalog PostgreSQL, luật nghiệp vụ và hỗ trợ trực tiếp từ nhân viên.

![Java](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5.16-6DB33F?logo=springboot&logoColor=white)
![React](https://img.shields.io/badge/React-18.3.1-149ECA?logo=react&logoColor=white)
![TypeScript](https://img.shields.io/badge/TypeScript-5.6.3-3178C6?logo=typescript&logoColor=white)
![Python](https://img.shields.io/badge/Python-3.11-3776AB?logo=python&logoColor=white)
![PhoBERT](https://img.shields.io/badge/NLP-PhoBERT-6654A2)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17.9-4169E1?logo=postgresql&logoColor=white)

**Bài tập lớn môn Trí tuệ nhân tạo · Application Track · Nhóm 4**

[`v0.5.0-complete-ai-demo`](https://github.com/Lta-code/ai-team4-project/tree/v0.5.0-complete-ai-demo) · **Feature Freeze for Academic Demo**

</div>

> [!IMPORTANT]
> Hệ thống phục vụ demo học thuật chạy local. PostgreSQL là database thật; sản phẩm, biến thể và bảng size là dữ liệu tổng hợp. Cart/checkout/đơn hàng còn dùng mô phỏng. Đọc [Mock và Real](#mock-và-real) trước khi trình diễn.

## Mục lục

- [Tổng quan](#tổng-quan)
- [Thành viên và đóng góp](#thành-viên-và-đóng-góp)
- [Chức năng theo vai trò](#chức-năng-theo-vai-trò)
- [Mock và Real](#mock-và-real)
- [Kiến trúc hệ thống](#kiến-trúc-hệ-thống)
- [AI và thuật toán nghiệp vụ](#ai-và-thuật-toán-nghiệp-vụ)
- [Công nghệ](#công-nghệ)
- [Database và bảo đảm kỹ thuật](#database-và-bảo-đảm-kỹ-thuật)
- [Cấu trúc repository](#cấu-trúc-repository)
- [Cài đặt và chạy local](#cài-đặt-và-chạy-local)
- [Kịch bản demo](#kịch-bản-demo)
- [API và tài liệu kỹ thuật](#api-và-tài-liệu-kỹ-thuật)
- [Kiểm thử và bằng chứng](#kiểm-thử-và-bằng-chứng)
- [Giới hạn hiện tại](#giới-hạn-hiện-tại)
- [Các checkpoint](#các-checkpoint)
- [Tài liệu học thuật và nhật ký AI](#tài-liệu-học-thuật-và-nhật-ký-ai)

## Tổng quan

Khách hàng tìm trang phục bằng ngôn ngữ tự nhiên, hỏi giá/chất liệu/tồn kho, nhận tư vấn size tham khảo hoặc chuyển sang nhân viên. Hệ thống kết hợp **NLP học sâu**, **luật quyết định** và **catalog/FAQ** để kiểm soát thông tin trả lời.

- PhoBERT dùng chung encoder cho **Intent Classification** và **Named Entity Recognition**.
- Backend chuẩn hóa điều kiện, xác minh sản phẩm và dựng phản hồi từ dữ liệu được phép sử dụng.
- Dataset fashion gồm **30 sản phẩm, 180 biến thể, 60 alias**, SKU chuẩn `FP-001`–`FP-030`.
- Messages và structured response lưu bền vững; Product Cards/Quick Replies khôi phục qua history.
- Guest, Customer, Staff, Admin có xác thực/phân quyền; Human Handoff và Live Chat có nghiệm thu local.

Tài liệu đối chiếu source tại **`01d6293`**. Docker, cloud và public deployment chưa triển khai. Các kết quả kiểm thử bên dưới gắn với phạm vi/phiên bản cụ thể, không phải chứng nhận production.

## Thành viên và đóng góp

Giữ phân công đã ghi trong tài liệu nhóm; không suy tỷ lệ đóng góp từ số commit. Repository chưa xác nhận đầy đủ họ tên/MSSV của mọi thành viên nên bảng giữ cách ghi hiện có.

| Thành viên | Vai trò đã ghi nhận | Phạm vi và minh chứng |
|---|---|---|
| **TV1 — Bảo** | AI / ML Lead | Annotation guideline, baseline NLP, huấn luyện/đánh giá và FastAPI; [module AI](ai/), [notebook PhoBERT](ai/Finetune%20PHOBERT.ipynb). fastText thuộc giai đoạn baseline lịch sử. |
| **TV2 — Dũng** | Backend Lead | Spring Boot, PostgreSQL/Flyway, REST/STOMP, state machine, Decision Engine; checkpoint tích hợp/kiểm thử trong [Backend docs](docs/backend/) và [feature parity](docs/feature-parity/). |
| **TV3 — Lê Trí Anh** | Frontend Lead | React/TypeScript, wireframe, Storefront/Chat Widget, Staff/Admin, reconnect/backfill, UI/UX và kiểm thử; [W6 report](reports/W6_TV3_GiaoDien_Va_UseCase.md), [W1 wireframe](docs/ui/W1_TV3_Wireframe_Va_Scenarios.md), [AI Usage Log](AI_Usage_Log/). |
| **TV4 — Lê Bá Tùng Dương** | Data & QA Coordinator | Chuẩn hóa/kiểm nhãn dữ liệu, E2E, bảo mật/RTM, tổng hợp nhật ký AI và checklist bàn giao theo phân công nhóm. |

Các đợt tích hợp, kiểm thử runtime, tài liệu và chuẩn bị demo được lưu theo checkpoint; README trình bày kết quả chung của nhóm.

## Chức năng theo vai trò

### Guest và Customer

- Truy cập `/client4` không cần đăng nhập; xem bộ sưu tập/danh mục, tìm kiếm, ảnh và chi tiết sản phẩm.
- Chọn màu/size/biến thể, xem giá/tồn; **Hỏi AI** từ card/modal gửi canonical SKU và lựa chọn liên quan.
- Guest Session, chat, history, yêu cầu gặp nhân viên; đồng bộ messages/trạng thái không cần F5.
- Đăng ký `/register`, login username/email `/login`, logout và kiểm tra phiên thật. Thông báo đăng ký thành công **10 giây**, không tự login.
- Unified Login điều hướng theo role; Guest attachment cần ownership, giữ history và Staff đang hỗ trợ. Account switching không cho tiếp quản conversation tài khoản khác.
- Cart/mua ngay/checkout/tra mã đơn là trải nghiệm demo có giới hạn ở bảng dưới.

Login/Register dùng Luxury Dark & Gold. Google disabled, ghi **Sắp ra mắt**, chưa có OAuth2. Xem [Customer Auth](docs/customer-auth-acceptance.md), [Unified Login](docs/backend/unified-login.md).

### Staff Workspace

- `/staff4`: queue `WAITING_AGENT`, tìm khách/mã hội thoại, đọc các trang queue và tự đồng bộ.
- Claim hội thoại chưa được gán; giữ phiên đang xử lý khi rời queue; đọc history/gửi tin đúng quyền.
- Customer hiện họ tên + username; Guest có nhãn/mã rút gọn. Có STOMP và polling dự phòng.
- BOT bị chặn khi chờ/đã có Staff; Backend kiểm soát Claim tranh chấp.
- Staff Orders dùng Mock Order. AI Inspector/timeline có UI nhưng Real history chưa expose đầy đủ prediction/audit.

**Giới hạn đã biết:** UI Staff có thể không khôi phục hội thoại đang xử lý sau reload; không đồng nghĩa mất messages trong PostgreSQL. Xem [queue report](docs/handoff-queue/HANDOFF_QUEUE_HOTFIX_REPORT.md).

### Admin

- `/admin4`: xác thực Admin, xem/quản lý Product và FAQ bằng API thật.
- Backend có **list, create, patch, deactivate/reactivate** qua `isActive`; không hard-delete endpoint.
- FAQ active duy nhất theo intent/subtopic là nguồn policy; Product inactive bị loại khỏi public lookup.
- Fashion có guard chống sửa tổng tồn/options trái canonical inventory; chưa có full variant CRUD.
- ADMIN xem queue nhưng **không Claim/trả lời thay Staff**. Orders vẫn mô phỏng, không phải dashboard thống kê thương mại thật.

Nguồn: [Product service](backend/src/main/java/io/github/ltacode/aichatbot/product/AdminProductService.java), [FAQ service](backend/src/main/java/io/github/ltacode/aichatbot/faq/AdminFaqService.java), [RBAC](backend/src/main/java/io/github/ltacode/aichatbot/staff/StaffSecurityConfiguration.java).

## Mock và Real

**REAL_INTEGRATED**: kết nối thật và có evidence tích hợp trong phạm vi demo. **REAL_IMPLEMENTED**: code/API thật, không khẳng định mọi thao tác đã nghiệm thu browser. **MOCK_DEMO**: mô phỏng Frontend. **PARTIAL**: kết hợp phần thật và phần giới hạn/mô phỏng. **SPEC_ONLY** dành cho đặc tả; **NOT_SUPPORTED** dành cho chức năng chưa có.

| Capability | Mock mode / adapter | Real mode | Ghi chú |
|---|---|---|---|
| Catalog/search/detail | Fashion fixtures | **REAL_INTEGRATED** — API/PostgreSQL active catalog | Không còn catalog chính 24 SP của README cũ. |
| Customer Register/Unified Login | Không có Customer Auth mock thay thế | **REAL_INTEGRATED** | `/login`, `/register`, InternalPortal vẫn dùng API thật; đổi mode không làm auth offline. |
| Staff/Admin auth | Mock adapter cho prototype/test | **REAL_INTEGRATED** trên route nội bộ | `/staff4`, `/admin4` dùng Real client, không quick-login giả. |
| AI chat/search/facts | Rule/simulator Frontend | **REAL_INTEGRATED** — PhoBERT + Java + PostgreSQL | Mock response không phải model inference. |
| Size/comparison/alternatives | Mô phỏng Mock service | **REAL_INTEGRATED** theo FP.5 | Backend quyết định constraints/ranking/inventory. |
| FAQ/discovery/small talk | Mock templates | **REAL_INTEGRATED** | Missing policy có safe fallback. |
| Cards/Quick Replies | Mock DTO | **REAL_INTEGRATED** — BOT snapshot v1 | Không lấy catalog mới viết lại snapshot cũ. |
| Handoff/queue/Claim/Live Chat | Mock state/events | **REAL_INTEGRATED** | ADMIN Claim bị từ chối; BOT suppression sau Claim. |
| Admin Product/FAQ | Mock store | **REAL_IMPLEMENTED** — list/create/patch/activation | Không hard delete/full variant CRUD. |
| Cart | Browser `localStorage` | **MOCK_DEMO** — vẫn trong browser | Không PostgreSQL cart service. |
| Checkout/mua ngay | Mock Order | **PARTIAL** — đọc Real Catalog, tạo Mock Order | Mã `DH…`, `PENDING`; không ghi đơn/trừ tồn PostgreSQL. |
| Tracking/Staff Orders/Admin Orders | List/lookup/update Mock Order | **MOCK_DEMO** | Không `/api/v1/orders` Backend; Real chatbot không tra Mock Order như đơn thật. |
| AI Inspector/handoff timeline | Mock prediction/events | **PARTIAL** | DB có audit/prediction, Real DTO chưa expose đầy đủ. |
| QA Tools | Giả lập mạng/ML/session/rate limit | Nút giả lập khóa trong Real | Simulator không phải runtime evidence. |
| Google OAuth2/payment gateway | Không auth/payment thật | **NOT_SUPPORTED** | Google disabled, chưa có cổng thanh toán. |
| Docker/cloud/public URL | Chưa triển khai | **NOT_SUPPORTED** tại checkpoint | Là bước tiếp theo. |

Ranh giới order: [orderApiClient](frontend/src/services/orderApiClient.ts), [Mock service](frontend/src/services/mockBackendService.ts), [useCart](frontend/src/hooks/useCart.ts). Giảm tồn Mock Order chỉ tác động mô phỏng, không phải nghiệp vụ đặt hàng bền vững phía server.

## Kiến trúc hệ thống

React có entry point Customer và Internal Portal. Spring Boot tổ chức theo module nghiệp vụ; FastAPI phục vụ inference HTTP. Frontend không gọi model trực tiếp, AI Service không đọc PostgreSQL trong flow này.

```mermaid
flowchart TB
    G[Guest / Customer] --> C[Customer Portal React]
    S[Staff] --> I[Internal Portal React]
    A[Admin] --> I
    C <-->|REST + WebSocket/STOMP| B[Spring Boot Backend]
    I <-->|REST + WebSocket/STOMP| B
    B <-->|HTTP POST /v1/analyze| F[FastAPI AI Service]
    F --> P[PhoBERT joint intent + NER]
    B <-->|JPA / JDBC| D[(PostgreSQL)]
    C -.-> M[Cart / Mock Order trong browser]
    I -.-> M
```

STOMP **1.2** dùng Spring simple broker; REST lưu tin/đọc history, notification giúp đồng bộ. Polling dự phòng **3 giây** cho hội thoại hoạt động, **5 giây** cho queue. Reconnect có backoff, backfill `afterSeq`, gộp ID/sequence chống trùng. Nguồn: [Vite routes/proxy](frontend/vite.config.ts), [worker](backend/src/main/java/io/github/ltacode/aichatbot/ai/AiProcessingService.java), [STOMP client](frontend/src/services/stompClient.ts), [ChatWidget](frontend/src/components/ChatWidget.tsx), [queue hook](frontend/src/hooks/useStaffQueue.ts).

## AI và thuật toán nghiệp vụ

### Mô hình và dataset

Đây là **Hybrid NLP + Rule-based Decision System**. PhoBERT dự đoán intent/thực thể; Backend quyết định nghiệp vụ và dựng facts/template. Không có LLM sinh văn bản, RAG, vector search hay recommender học lịch sử mua hàng.

| Thành phần | Source hiện tại |
|---|---|
| Backbone/heads | `vinai/phobert-base`, encoder chung, dropout 0.1, hai linear heads intent/NER. |
| 11 intents | `COMPLAINT`, `FALLBACK`, `GREETING`, `ORDER_STATUS`, `PAYMENT_INFO`, `PRODUCT_COMPARISON`, `PRODUCT_INFO`, `PRODUCT_RECOMMENDATION`, `PROMOTION`, `RETURN_REFUND`, `SHIPPING_INFO`. |
| 5 NER tags | `O`, `B-PRODUCT`, `I-PRODUCT`, `B-COLOR`, `I-COLOR`; size/số đo/giá không phải head NER riêng. |
| Training notebook | 8 epochs, batch size 16, AdamW `2e-5`, warmup 10%, gradient clip 1.0; cộng hai CrossEntropy losses, NER ignore `-100` ở subtoken phụ/padding. |
| Artifact/version | `joint_model.pt`: state dict, epoch, mappings, max length. Loader yêu cầu epoch 8/strict weights; `modelVersion=phobert-joint-v1`. |
| Inference | Regex tách token → tokenizer subword → tối đa 128 tokens theo checkpoint; intent softmax/max, NER argmax subtoken đầu rồi ghép BIO spans từ câu gốc. CPU/CUDA nếu có, load/warmup trước nhận request. |

Đếm **records JSON thực tế**, không đếm dòng:

| Split | Records | Nguồn |
|---|---:|---|
| Train | 8.107 | [train.json](ai/data/train.json) |
| Validation | 925 | [val.json](ai/data/val.json) |
| Test | 925 | [test.json](ai/data/test.json) |

Record gồm `text`, `intent`, `tokens`, `ner_tags`. [Notebook](ai/Finetune%20PHOBERT.ipynb) có saved evaluation outputs; không coi chúng là accuracy toàn hệ thống hoặc benchmark tái lập artifact đang phục vụ. Không train/evaluate lại để viết README. Notebook còn tên export lịch sử `5epoch` dù training cấu hình 8 epochs; runtime path do [predict.py](ai/predict.py) quyết định.

### Luồng xử lý

```mermaid
flowchart TD
    R[Tin nhắn REST] --> A[Auth / ownership / validation]
    A --> C[Commit CUSTOMER + sequence + idempotency]
    C --> ACK[REST ACK]
    C --> E[AFTER_COMMIT worker nếu BOT_ACTIVE]
    E --> H{Yêu cầu người thật rõ ràng?}
    H -->|Có| HO[Handoff transaction + SYSTEM]
    H -->|Không| ML[HTTP analyze PhoBERT]
    ML -->|Hợp lệ| RULE[Safety / semantic / rule hẹp]
    ML -->|Lỗi ML thuộc fallback sau retry| HO
    RULE --> Q[Catalog / FAQ evidence khi cần]
    RULE --> D{Decision}
    Q --> D
    D --> AUDIT[Persist prediction audit / model version]
    AUDIT --> SEND{Action}
    SEND -->|HANDOFF| HO
    SEND -->|AUTO_REPLY / CLARIFY| V[Render text + metadata v1]
    V --> P[Transaction mới: kiểm BOT_ACTIVE và insert snapshot]
    P --> N[AFTER_COMMIT notification]
    HO --> N
    N --> UI[Client đọc history / cập nhật trạng thái]
    ACK --> UI
```

Worker có admission/retry giới hạn; prediction audit và BOT delivery có transaction riêng. Safety/personal case ưu tiên. Confidence threshold mặc định **0.80**; grammar rõ có nhánh deterministic với evidence, không hạ ngưỡng toàn cục. Raw intent/confidence tách với effective routing. Low confidence có thể hỏi lại, không phải luôn handoff. Nguồn: [provider](backend/src/main/java/io/github/ltacode/aichatbot/decision/BusinessAiDecisionProvider.java), [DecisionEngine](backend/src/main/java/io/github/ltacode/aichatbot/decision/DecisionEngine.java).

### Các thuật toán chính

| Cơ chế | Quy tắc và dữ liệu |
|---|---|
| Slots | [Java SlotExtractor](backend/src/main/java/io/github/ltacode/aichatbot/slot/SlotExtractor.java)/semantic resolver chuẩn hóa SKU/loại/gender/màu/size/giá từ câu gốc/NER. [Python filters](ai/chatbot_filters.py) chỉ bổ trợ, không ghi đè Java criteria. |
| Identity | SKU `FP-xxx`, tên/alias active được DB xác minh. `Pxxx` legacy chỉ dịch qua mapping hợp lệ; không suy số từ mã. Tham chiếu mơ hồ phải hỏi lại; không embedding/fuzzy engine mới. |
| Constraint search | Active/category/gender/budget/availability kiểm cùng điều kiện. “Dưới 300k” là `<300000`; “không quá 300k” là `<=300000`. Màu đen/size L phải cùng biến thể. |
| Inventory | [FashionInventory](backend/src/main/java/io/github/ltacode/aichatbot/product/FashionInventory.java) lấy `attributes_json.fashion.variants` làm canonical; `source.variants` là projection được kiểm, không cộng hai lần. Tách tổng/màu/size/exact pair; unknown khác 0/không tồn tại/dữ liệu lỗi. Row `stock_qty=NULL` không tự biến fashion thành hết hàng. |
| Size | [BodyMeasurements](backend/src/main/java/io/github/ltacode/aichatbot/decision/BodyMeasurements.java) chuẩn hóa `175cm`, `1m75`, `1.75m`, `1,75m`, kg/cân và số có nhãn rõ, giữ decimal/kiểm bất thường. [ProductAdvisory](backend/src/main/java/io/github/ltacode/aichatbot/decision/ProductAdvisory.java) tra chart mẫu cho **áo thun/polo/sơ mi**, boundary có thể trả hai size, không ngoại suy/đổi size để bán; tồn kiểm đúng scope. |
| Comparison | Hai identity riêng; giá/chênh giá, material/description/gender, màu chung/riêng, size hỗ trợ/còn hàng, inventory. Không suy chất lượng/“bán chạy” từ stock hoặc số size. |
| Alternatives | Exact search trước; khi no-result/context hợp lệ, giữ category/gender/size/must-have/availability. Chỉ nới màu hoặc ngân sách thông thường, một điều kiện mỗi lần; hard budget không nới. Gap tối đa `min(20% × budget, 100000 VND)`. Color alternatives sort SKU; budget alternatives sort giá rồi SKU; tối đa 3 cards, ghi rõ khác điều kiện nào/vượt bao nhiêu. |
| FAQ/small talk | Active unique FAQ đúng key; missing policy trả chưa xác nhận/mời Staff. Policy chung không đòi mã đơn. Category discovery lấy đúng nhóm áo/quần/hợp hai nhóm; greeting/thanks/farewell dùng rule hẹp, không tự đóng conversation. |
| Structured response | Text xác định từ facts/template; v1: `replyKind`, `suggestedProducts`, `quickReplies`/`quickReplyActions`, `resultInfo`. Max3 cards/actions, action tự đủ nghĩa/khóa ngoài BOT_ACTIVE; không expose raw confidence/NER trong public card. |

> [!NOTE]
> Bảng size mang nhãn **SYNTHETIC_DEMO_GUIDELINE**, không phải chart chính thức của hãng và không bảo đảm vừa. Phạm vi tiếp nhận số đo demo 100–220 cm / 20–150 kg không phải giới hạn sinh học; ngoài chart cần hỏi thêm/nhờ nhân viên.

### Human Handoff

```mermaid
stateDiagram-v2
    [*] --> BOT_ACTIVE: Tạo phiên tư vấn
    BOT_ACTIVE --> WAITING_AGENT: Yêu cầu người thật / handoff an toàn
    WAITING_AGENT --> AGENT_ACTIVE: STAFF Claim thành công
    note right of WAITING_AGENT
        Chờ phân công; không chạy BOT tự do
    end note
    note right of AGENT_ACTIVE
        Staff được phân công trả lời
        BOT reply bị chặn
    end note
```

Schema còn **CLOSED** và message guard tương ứng. Sơ đồ chỉ vẽ transitions do flow demo cung cấp; chưa có API tự đóng 24 giờ, Staff xóa/đóng hay chuyển lại BOT trong luồng này. Handoff lặp không tạo yêu cầu trùng; Claim khóa dữ liệu, một Staff thắng. Notification sau commit, history là nguồn messages bền vững.

## Công nghệ

| Layer | Technology | Trách nhiệm / provenance |
|---|---|---|
| Frontend | React 18.3.1, TypeScript 5.6.3, Vite 5.4.10, Lucide | Storefront/auth/Staff/Admin; [manifest](frontend/package.json), [lockfile](frontend/package-lock.json). Không có Tailwind dependency. |
| Backend | Java **21 target**, Spring Boot **3.5.16**, MVC/Security/Data JPA/JdbcClient | API/worker/business/persistence; [pom.xml](backend/pom.xml). Local acceptance có JDK 25, không suy mọi JDK đã test. |
| AI/NLP | Python **3.11** trong demo, PyTorch/Transformers/FastAPI/Pydantic/Uvicorn | [requirements.txt](ai/requirements.txt) chưa pin version; notebook có dependency training/evaluation riêng. |
| Database | PostgreSQL **17.9** trong nghiệm thu; Flyway **V1–V4** | Schema/JSONB/constraints; runtime version không phải minimum cho mọi môi trường. |
| Realtime | Spring simple broker, STOMP **1.2**, stompjs **7.0.0** | Notification xác thực, REST polling/backfill. |
| Build/test | Maven Wrapper 3.3.4 / Maven 3.9.12, npm, JUnit/Mockito, Vitest 2.1.8, Testing Library/jsdom, Python unittest, Git | [Wrapper config](backend/.mvn/wrapper/maven-wrapper.properties), manifests và tests. |

## Database và bảo đảm kỹ thuật

[V1–V4 migrations](backend/src/main/resources/db/migration/) định nghĩa schema thật; không có bảng orders/cart hoặc product_variants riêng.

| Bảng / trường | Vai trò và ràng buộc |
|---|---|
| `customer_sessions` | Guest credential hash/expiry; V3 thêm binding nullable đến Customer/đúng account session. |
| `customers`, `customer_login_sessions` | Username/email unique chuẩn hóa, password hash, token hash/expiry/revocation. Conversation liên kết Customer qua Guest Session, không nhận customerId tùy ý. |
| `staff_users` | STAFF/ADMIN active, email unique không phân biệt hoa/thường, password hash. |
| `conversations` | FK session/assigned Staff, state và sequence; AGENT_ACTIVE cần assignee. |
| `messages` | Unique `(conversation_id,sequence_no)`/`(conversation_id,client_message_id)`; payload hash chống replay khác nội dung; FK reply cùng conversation. |
| `messages.response_metadata` | JSONB nullable chỉ BOT, tối đa 32KiB; text+metadata cùng insert/transaction, `updatable=false`. V4 chỉ GRANT INSERT cột mới cho runtime, không UPDATE snapshot; history cũ hợp lệ. |
| `products` | SKU unique, giá/tồn nullable, JSONB source/canonical variants, active catalog. |
| `faqs` | Partial unique `(intent_code,subtopic)` khi active; có thể giữ nhiều bản inactive. |
| `model_versions`, `intent_predictions` | Registry, tối đa một prediction/message, FK model, confidence/decision; V2 giữ nhãn legacy/thêm PhoBERT. |
| `handoff_events`, `training_examples` | Audit handoff; training schema có split/consent guard. Notebook đọc JSON `ai/data/`, không tự học mọi cuộc chat. |

Nguồn: [V1](backend/src/main/resources/db/migration/V1__init_ai_chatbot.sql), [V2](backend/src/main/resources/db/migration/V2__expand_prediction_intent_labels.sql), [V3](backend/src/main/resources/db/migration/V3__customer_accounts_and_conversation_identity.sql), [V4](backend/src/main/resources/db/migration/V4__structured_bot_response.sql), [snapshot persistence](backend/src/main/java/io/github/ltacode/aichatbot/message/BotReplyPersistence.java).

Cơ chế đã triển khai:

- Guest: `Authorization: Guest <token>`, hash DB, TTL local 2 giờ.
- Customer: HttpOnly/SameSite=Strict cookie `atelier_customer`, Secure khi HTTPS; BCrypt cost 12, SHA-256 token/revocation, Origin/fetch-site/header mutation guard, login/register throttle.
- Staff/Admin: Bearer/Argon2id, kiểm role/active Backend. Session trong bộ nhớ process, TTL 2 giờ; restart phải login nội bộ lại.
- Attach cần đúng cookie/Guest credential; logout/account switching bảo vệ ownership.
- STOMP CONNECT có host/version 1.2/credential; subscription/delivery kiểm ownership/assignment; Origin allowlist tường minh.
- Conversation locks, sequence/idempotency, transaction và AFTER_COMMIT events; BOT kiểm lại BOT_ACTIVE để chống race Claim.
- ML timeout/bounded retry/response validation, error contract/request ID; runtime/migrator ACL tách biệt, không dùng superuser chạy app.

Không tuyên bố chứng nhận production security. Chi tiết: [Customer Auth](docs/customer-auth-acceptance.md), [ACL/consistency](docs/backend/BE-35-acl-knowledge-consistency-report.md), [STOMP authorization](backend/src/main/java/io/github/ltacode/aichatbot/realtime/ChatSubscriptionAuthorization.java).

## Cấu trúc repository

```text
ai-team4-project/
├── README.md
├── ai/                       # FastAPI, inference, notebook, JSON train/val/test
├── backend/
│   ├── src/main/             # Java modules, profiles, Flyway V1–V4
│   ├── src/test/             # Unit/controller/PostgreSQL IT
│   └── scripts/              # QA harness, seed/import, model registration
├── frontend/src/
│   ├── apps/                 # Storefront, InternalPortal, Admin, StaffWorkspace
│   ├── customer/             # Auth context, Login/Register, routing
│   ├── components/           # Chat/catalog/modal/cart/Staff/Admin
│   ├── services/             # Real/Mock clients, STOMP, metadata validation
│   └── hooks/                # Catalog/cart/queue/synchronization
├── docs/                     # Contracts, UI, handover, feature parity, acceptance
├── demo/                     # Kịch bản TV3 lịch sử
├── reports/                  # UI/use-case reports
├── AI_Usage_Log/              # Nhật ký AI/checklist
└── sp/                       # Dữ liệu sản phẩm nguồn
```

Model là artifact ngoài Git tại `ai/artifacts/…`. Baseline không có thư mục tracked `TaiLieu/`; không coi PDF được README cũ nhắc tới là file clone được.

## Cài đặt và chạy local

### 1. Điều kiện và clone

Hướng dẫn theo **Windows PowerShell**, môi trường có evidence nghiệm thu; Linux/macOS chưa xác minh bằng runbook này.

- Git; JDK 21 phù hợp target Java 21, `JAVA_HOME`/`java` trong PATH.
- PostgreSQL 17/psql, runtime/migrator credentials do operator cấp.
- Python 3.11 với launcher `py`; Node.js 20/npm phù hợp setup mới. Vite lockfile nhận Node `^18.0.0 || >=20.0.0`; constraint dependency không đồng nghĩa mọi version đã test.
- Checkpoint riêng/tài nguyên cho PyTorch; không cần retrain để demo.

```powershell
git clone https://github.com/Lta-code/ai-team4-project.git
Set-Location ai-team4-project
git rev-parse --short HEAD
java -version
py -3.11 --version
node --version
npm --version
psql --version
```

### 2. Dependency, build và model

Tại repository root:

```powershell
py -3.11 -m venv ai/.venv
& ./ai/.venv/Scripts/python.exe -m pip install -r ai/requirements.txt
Push-Location backend
./mvnw.cmd -B -ntp -DskipTests package
Pop-Location
Push-Location frontend
npm ci
Pop-Location
```

Wrapper tự lấy Maven; lần đầu cần package registries. `-o` chỉ khi cache sẵn. Package skipTests không chứng minh tests PASS. Không package đè JAR đang được process sử dụng; dừng đúng ứng dụng đó trước khi cần build lại.

Tải [checkpoint chính thức release ai-v1.0](https://github.com/Lta-code/ai-team4-project/releases/download/ai-v1.0/phobert_intent_ner_8epoch.zip), giải nén file trực tiếp tại:

```text
ai/artifacts/phobert_intent_ner_8epoch/
├── joint_model.pt
├── config.json
├── tokenizer_config.json
├── vocab.txt
├── bpe.codes
└── added_tokens.json
```

Không lồng thêm thư mục ZIP cùng tên; inference dùng tokenizer/config local. Nguồn: [AI README](ai/README.md), [predict.py](ai/predict.py).

### 3. Database mới và môi trường đã khởi tạo

> [!WARNING]
> Database demo đã được cấp: **bỏ qua provisioning/seed**, chỉ cấu hình runtime và chạy dịch vụ. Không reset/truncate hoặc seed đè catalog đã chỉnh.

**Máy mới:** operator tạo `ai_chatbot_dev`, `ai_chatbot_migrator`, `ai_chatbot_app` trước. Migrator cần CONNECT/USAGE/CREATE trên `public`, sở hữu object Flyway. Runtime cần CONNECT/USAGE và DML theo cột/flow; V3/V4 tham chiếu role app có sẵn.

Repo **chưa có script bootstrap hoàn chỉnh** cho roles + toàn bộ ACL + tài khoản nội bộ. Xem [DB preparation](backend/README.md#3-migration-và-seed), [DB decisions](docs/backend/BE-07-database-connection-decisions.md), [bảng ACL](docs/backend/BE-35-acl-knowledge-consistency-report.md#4-postgresql-và-scope-acl). Tên role disposable trong harness không phải tên role áp trực tiếp cho demo. Operator phải cấp quyền tương ứng, không thay bằng GRANT ALL/chạy app bằng postgres.

| Flow runtime | Quyền cần chuẩn bị |
|---|---|
| Guest/messages/handoff | SELECT/INSERT cột nghiệp vụ, UPDATE binding Guest/state/assignment/sequence có giới hạn. |
| Staff auth/locking | Đọc account/hash/role, quyền cột account lock theo contract; không sửa role/password. |
| Admin Product/FAQ | SELECT/INSERT/UPDATE cột API cho phép. |
| Prediction/model | Đọc registry, INSERT prediction; operator đăng ký model. |
| Customer/metadata | GRANT bổ sung V3/V4; response_metadata chỉ INSERT, không UPDATE. |

Sau provisioning, tại `backend/`, nhập secret qua prompt:

```powershell
$env:DB_URL = 'jdbc:postgresql://127.0.0.1:5432/ai_chatbot_dev'
$env:DB_USERNAME = 'ai_chatbot_app'
$env:DB_PASSWORD = [Net.NetworkCredential]::new('', (Read-Host 'Runtime DB password' -AsSecureString)).Password
$env:FLYWAY_USER = 'ai_chatbot_migrator'
$env:FLYWAY_PASSWORD = [Net.NetworkCredential]::new('', (Read-Host 'Migrator password' -AsSecureString)).Password
try {
    java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=local,migration
    if ($LASTEXITCODE -ne 0) { throw 'Migration failed' }
} finally {
    Remove-Item Env:FLYWAY_USER,Env:FLYWAY_PASSWORD -ErrorAction SilentlyContinue
}
```

Chờ Flyway validate/migrate **V1–V4** rồi process kết thúc, không mở HTTP. Runtime không tự migrate. **Spring Boot không tự đọc `.env.local`**: phải export process environment. [Backend env example](backend/.env.example) còn AI-disabled defaults; xem bước 5 cho demo.

**Seed lần đầu** tại `backend/`, bằng operator có quyền ghi:

```powershell
# psql hỏi mật khẩu; chỉ import sản phẩm fashion vào ai_chatbot_dev.
py -3.11 scripts/seed/fashion/fashion_demo.py seed-local --role ai_chatbot_migrator
psql -X -W -h 127.0.0.1 -U ai_chatbot_migrator -d ai_chatbot_dev -f scripts/seed/register-phobert-demo.sql
```

[Importer](backend/scripts/seed/fashion/fashion_demo.py) guard target local, transaction/idempotency khi khớp, rollback khi conflict; `seed-local` không ghi FAQ. Không chạy lại để ghi đè catalog đã chỉnh. [Dataset](backend/scripts/seed/fashion/fashion-demo-v1.0.0.json) có 30 products/180 variants/60 aliases, chart synthetic.

Không bulk seed FAQ điện tử cũ. Có [shipping seed](backend/scripts/seed/seed-phobert-faq.sql), [policy đổi đã duyệt](backend/scripts/seed/stabilize-demo-return-faq.sql): operator xem guard/nội dung trước khi chạy. Shipping giữ key đã có; đổi hàng chỉ xử lý policy cũ đã biết/bản được duyệt và dừng nếu policy khác. FAQ thiếu được Admin bổ sung có chủ đích. STAFF/ADMIN cần operator provision `staff_users` với Argon2id đúng cấu hình; không public API tự đăng ký role nội bộ. Không công khai credential demo.

### 4. Chạy AI — terminal riêng

Từ repository root:

```powershell
Set-Location ai
./.venv/Scripts/python.exe -m uvicorn app:app --host 127.0.0.1 --port 8000
```

Chờ **Application startup complete** sau load/warmup. [FastAPI Swagger UI](http://127.0.0.1:8000/docs) cho thử `POST /v1/analyze` với trường `text`. `app.py` không dedicated health endpoint; `/docs` chỉ xác nhận HTTP, analyze mới kiểm inference.

### 5. Chạy Backend — terminal riêng

Từ repository root, dùng runtime credentials được cấp:

```powershell
Set-Location backend
$env:DB_URL = 'jdbc:postgresql://127.0.0.1:5432/ai_chatbot_dev'
$env:DB_USERNAME = 'ai_chatbot_app'
$env:DB_PASSWORD = [Net.NetworkCredential]::new('', (Read-Host 'Runtime DB password' -AsSecureString)).Password
$env:SERVER_PORT = '8080'
$env:ML_SERVICE_BASE_URL = 'http://127.0.0.1:8000'
$env:AI_PROCESSING_ENABLED = 'true'
$env:CHAT_WS_ALLOWED_ORIGINS = 'http://127.0.0.1:5173,http://localhost:5173,http://127.0.0.1:8080,http://localhost:8080'
java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=local,phobert
```

`local`: PostgreSQL/JPA validate; `phobert`: worker/fashion-only, timeout mặc định 500 ms connect/5 s read. Threshold 0.80. Chỉ chạy một Backend AI worker process trên DB demo.

Terminal khác:

```powershell
Invoke-RestMethod http://127.0.0.1:8080/health
Invoke-RestMethod 'http://127.0.0.1:8080/api/v1/products?page=0&pageSize=50'
```

`/health` trả `status=UP` của HTTP process, không thay kiểm tra DB/model. Đối chiếu startup log đúng DB/role; [profiles](backend/src/main/resources/) là nguồn cấu hình.

### 6. Chạy Frontend — terminal riêng

Từ repository root:

```powershell
Set-Location frontend
$env:VITE_API_MODE = 'real'
$env:VITE_API_BASE_URL = ''
$env:VITE_PROXY_TARGET = 'http://127.0.0.1:8080'
$env:VITE_WS_ENDPOINT = '/ws/chat'
$env:VITE_WS_GUEST_DESTINATION = '/user/queue/conversations/{conversationId}/messages'
$env:VITE_WS_STAFF_DESTINATION = '/user/queue/staff-events'
npm run dev
```

Có thể lưu các biến Frontend trong `.env.local` ignored. **Không chép nguyên destination cũ** `/user/queue/chat`, `/user/queue/staff` từ `.env.example`; chúng không khớp contract hiện tại. Client tự thêm host/negotiate STOMP 1.2. Unified Login dùng `/api/v1/auth/unified-login`; biến Staff login path dành legacy client không thay flow này.

| Trang | URL |
|---|---|
| Storefront | <http://127.0.0.1:5173/client4> |
| Bộ sưu tập | <http://127.0.0.1:5173/client4#collection> |
| Login/Register | <http://127.0.0.1:5173/login> · <http://127.0.0.1:5173/register> |
| Staff/Admin | <http://127.0.0.1:5173/staff4> · <http://127.0.0.1:5173/admin4> |

Giữ hostname nhất quán để cookie/session không tách giữa localhost/127.0.0.1; Origin phải khớp allowlist. Thứ tự: **PostgreSQL → migration/seed lần đầu → PhoBERT → Backend → Vite → browser**. Không migrate/seed mỗi lần start môi trường đã khởi tạo.

### Troubleshooting

| Hiện tượng | Kiểm tra |
|---|---|
| Checkpoint/import lỗi | Đúng venv/dependency/artifact path; không retrain/tải lại khi model đã có. |
| DB auth/schema mismatch | Credential/role đúng target, V1–V4 apply bằng migrator; không bật auto-create schema để bỏ qua. |
| Port conflict/refused | Xác định process dùng 5432/8000/8080/5173; không kill chưa rõ/mở Backend thứ hai. |
| Không BOT | Kiểm state, profiles, worker flag, registry `phobert-joint-v1`, AI startup/log request ID. Chờ/đã Staff thì không BOT là đúng. |
| ML unavailable | Kiểm service 8000/URL/timeout; không tắt validation/hạ threshold. |
| WS403/STOMP ERROR | Kiểm Origin/host/version/credential/destination đúng conversation ID; không nới ACL/wildcard Origin. |
| Catalog giả/proxy sai | Kiểm real mode/target/env; restart đúng Vite sau đổi config. |
| Staff login lại | Session trong bộ nhớ Backend, restart làm mất hiệu lực phiên cũ. |

## Kịch bản demo

Bắt đầu Storefront chưa login; dùng phiên browser riêng cho Customer/Staff.

| Bước | Thao tác / câu hỏi | Quan sát |
|---|---|---|
| 1 | Catalog, chọn màu/size, modal, Hỏi AI | SKU/lựa chọn vào câu hỏi, dữ liệu catalog thật. |
| 2 | `Tìm áo thun đen size L dưới 300k` | Exact search giữ giá/pair. |
| 3 | `FP-001 màu đen size L còn bao nhiêu?` | Tồn pair riêng tổng; unknown khác 0. |
| 4 | `Tôi cao 1m75, nặng 70kg, mặc áo thun size gì?` | Chart/disclaimer; thiếu số đo/category hỏi lại. |
| 5 | `So sánh FP-001 và FP-002` | Hai cards/facts, chênh giá đúng, không winner giả. |
| 6 | `Tìm áo thun dưới 150k`; `Tìm áo thun tuyệt đối không quá 150k` | Alternative ghi gap; hard budget không nới. |
| 7 | `Tôi có thể đổi size không?`; `Shop bán những loại quần áo nào?` | FAQ active/đúng union áo-quần. |
| 8 | Quick Reply, reload; `Tạm biệt và hẹn gặp lại` | Một message/action, giữ snapshot, farewell không tự đóng/handoff. |
| 9 | Login/Register giữa cuộc chat | Guest ownership, giữ history, Staff thấy tên/username. |
| 10 | `Tôi muốn gặp nhân viên`; Staff Claim/chat hai chiều | WAITING_AGENT→AGENT_ACTIVE, không F5/BOT chen vào. |
| 11 | Admin xem/sửa Product/FAQ có chủ đích | RBAC/validation thật, Admin không Claim. |
| 12 | Cart/mua ngay/tra `DH…` | Minh họa Mock Order, không Backend/payment thật. |

Oracle lúc nghiệm thu: FP-001 giá 249.000đ/tổng 80/đen/L 17; FP-002 giá 169.000đ, chênh 80.000đ. Không coi là hằng số sau Admin edit/ở mọi môi trường. [Acceptance](docs/feature-parity/FP_56_ACCEPTANCE_REPORT.md) có ví dụ runtime theo phạm vi.

## API và tài liệu kỹ thuật

| Nhóm | Endpoint tiêu biểu | Nguồn |
|---|---|---|
| Health/catalog | `GET /health`, `GET /api/v1/products?page=0&pageSize=50` | [API](docs/backend/api-contract.md), [controller](backend/src/main/java/io/github/ltacode/aichatbot/product/ProductCatalogController.java) |
| Auth | `POST /api/v1/auth/unified-login`; `/api/v1/customer/auth/register`, `login`, `logout`, `me`, `attach-guest` | [Unified Login](docs/backend/unified-login.md), [Customer](docs/customer-auth-acceptance.md) |
| Guest chat | `POST /api/v1/guest-sessions`; `GET/POST /api/v1/conversations/{id}/messages`; `POST …/handoff` | [Auth/state](docs/backend/auth-state-contract.md), [history](backend/src/main/java/io/github/ltacode/aichatbot/message/MessageHistoryController.java) |
| Staff | `GET /api/v1/staff/queue?page=0&pageSize=50`; `POST /api/v1/staff/conversations/{id}/claim`; `GET/POST /api/v1/staff/conversations/{id}/messages` | [Queue](docs/handoff-queue/HANDOFF_QUEUE_HOTFIX_REPORT.md), [Staff history](backend/src/main/java/io/github/ltacode/aichatbot/message/StaffHistoryController.java) |
| Admin | `GET/POST /api/v1/admin/products`, `PATCH …/products/{id}`; tương tự `faqs` | [OpenAPI](docs/backend/openapi.yaml), [ACL](docs/backend/BE-35-acl-knowledge-consistency-report.md) |
| Realtime | `/ws/chat`; `/user/queue/conversations/{id}/messages` hoặc `/state`; `/user/queue/staff-events` | [Realtime](docs/backend/realtime-contract.md) |
| ML | `POST http://127.0.0.1:8000/v1/analyze` | [ML contract](docs/backend/ml-contract.md), [FastAPI](ai/app.py) |

History dùng `afterSeq`/`pageSize`, không query `limit`; Handoff body rỗng/`{}`, không `reason`. [API clients](frontend/src/services/) xử lý request ID/credential/mapping. OpenAPI/contracts theo giai đoạn: đối chiếu DTO/endpoint mới với source/acceptance ở đây. Backend không cấu hình Swagger UI, FastAPI có `/docs`.

## Kiểm thử và bằng chứng

Java unit/controller, PostgreSQL IT DB cô lập, Python contract, Vitest/component, HTTP/STOMP/browser acceptance là các lớp khác nhau. Không cộng reruns/historical suites thành tổng PASS.

| Mốc/lớp | Kết quả báo cáo | Giới hạn |
|---|---|---|
| FP.3 snapshot/PG | 4/4 persistence IT, 3/3 runtime-role mapping | Tách unit suite, không rerun trong task README. |
| FP.5/6 Backend full | **1096/1096 PASS** tại lượt full | Trước gender correction / 2 test cuối; affected 48/48, 2 ca mới 2/2 riêng. Không full final source/full PG IT. |
| FP.6 targeted | **141/141 TEST_PASS** | Ca mới và regression liên quan, không cộng vào full để quảng cáo tổng. |
| FP.5/6 Frontend | Full **233/240**, 7 lỗi env Mock/Real; affected **9/9 PASS** | Không tuyên bố một lượt full 240/240 sau hotfix. |
| FP.5/6 HTTP | **18/18 RUNTIME_PASS** worker/PhoBERT/PostgreSQL | Fixture sai encoding đầu không tính nghiệp vụ. |
| FP.5/6 WebView | **8/8 nhóm** | Không tự đổi thành manual Chrome PASS; Owner chấp nhận chức năng demo trước micro hotfix. |
| Micro hotfix `01d6293` | **12/12 targeted**, **4/4 HTTP**, package skipTests PASS | Không full suite/Browser lại sau hotfix. |

Nguồn: [FP.3/4](docs/feature-parity/FP_34_ACCEPTANCE_REPORT.md), [FP.5/6 + freeze](docs/feature-parity/FP_56_ACCEPTANCE_REPORT.md). Không rerun để viết README, không coi là setup từ máy trống đã PASS.

Lệnh phát triển khi cần, chạy trong đúng module/môi trường:

```powershell
# backend/: unit/controller, PostgreSQL IT cần DB/cấu hình cô lập riêng.
./mvnw.cmd -B -ntp test

# ai/: contract, ca đọc checkpoint có thể SKIP nếu thiếu artifact.
./.venv/Scripts/python.exe -m unittest test_integration_contract -v

# frontend/: baseline Mock tests, Real boundary tests tự dựng fixture.
$env:VITE_API_MODE = 'mock'
npm test
npm run typecheck
$env:VITE_API_MODE = 'real'
npm run build
```

Maven `postgres-it` chạy IT; harness có bước chuẩn bị riêng: [PG verification](docs/backend/BE-43-postgres-integration-verification.md). Không dùng fault-injection/destructive tests trên DB demo. HTTP harness có thể tạo QA data; đọc scope script trước khi chạy.

## Giới hạn hiện tại

- Domain fashion demo/grammar hữu hạn, không dialogue memory kiểu LLM; paraphrase/context thiếu cần hỏi lại hoặc Staff.
- Size synthetic chỉ advisory áo thun/polo/sơ mi; không bảo đảm fit/dùng chart áo suy size quần.
- COD/payment/contact/free shipping/kiểm hàng chỉ khẳng định khi có active policy. Marketing Home/phí ship Mock checkout không phải policy bot; còn rộng hơn FAQ đã duyệt.
- Chưa Backend orders/payment/shipping engine/tự đổi trả. Mock Order không phải truy vấn đơn cá nhân có phân quyền server.
- Staff recovery reload còn giới hạn; Real Inspector/timeline thiếu DTO; chưa full variant CRUD/auto-close24 giờ/Staff delete.
- Customer history cần Guest credential/đúng account session; chưa danh sách/khôi phục mọi hội thoại cũ sau logout/mất credential.
- Staff session trong bộ nhớ, một Backend process demo; Python chưa pin dependencies. Provisioning DB/ACL/accounts cần operator; chưa kiểm setup máy trống trong task README.
- Docker/deployment/public URL chưa hoàn thành. Feature Freeze là checkpoint demo học thuật, không production release.

## Các checkpoint

Tag/commit đối chiếu Git, không suy ngày release/mức production-ready từ tên tag.

| Tag | Commit đích | Nội dung |
|---|---|---|
| `v0.1.0-minimal-demo` | `149aa24` | PhoBERT integration, business policy/Live Chat theo giai đoạn tích hợp. |
| `v0.2.0-stable-demo` | `5f17781` | Handoff negation/Staff queue synchronization. |
| `v0.3.0-product-intelligence` | `07b2a95` | Canonical identity/facts/inventory/filtering. |
| `v0.4.0-rich-chat-demo` | `067f30d` | Structured persistence/cards/Quick Replies. |
| `v0.5.0-complete-ai-demo` | `01d6293` | Advisory/comparison/alternatives, FAQ/business support, final discovery/farewell hotfix; freeze. |

## Tài liệu học thuật và nhật ký AI

| Chủ đề | Tài liệu hiện có |
|---|---|
| Đặc tả UI/commerce | [Dual web](docs/SPEC-dual-web-split.md), [catalog/orders](docs/SPEC-ecommerce-catalog-orders.md) — không thay trạng thái Real/Mock đã xác minh. |
| Frontend bàn giao | [W1 wireframe](docs/ui/W1_TV3_Wireframe_Va_Scenarios.md), [W6 UI/use cases](reports/W6_TV3_GiaoDien_Va_UseCase.md), [E2E/security checklist](docs/checklists/W5_TV3_E2E_And_Security_Checklist.md) |
| DB/API | [Migrations](backend/src/main/resources/db/migration/), [OpenAPI](docs/backend/openapi.yaml), [API](docs/backend/api-contract.md), [ACL](docs/backend/BE-35-acl-knowledge-consistency-report.md) |
| Auth/realtime | [Customer](docs/customer-auth-acceptance.md), [Unified Login](docs/backend/unified-login.md), [auth/state](docs/backend/auth-state-contract.md), [STOMP](docs/backend/realtime-contract.md) |
| AI/NLP | [Notebook](ai/Finetune%20PHOBERT.ipynb), [AI module](ai/README.md), [AI.1 semantic/handoff](docs/ai-1/AI_1_IMPLEMENTATION_REPORT.md), [ML contract](docs/backend/ml-contract.md) |
| Product intelligence | [FP.1](docs/feature-parity/fp-1/FP_1_IMPLEMENTATION_REPORT.md), [FP.2 inventory](docs/feature-parity/fp-2/FP_2_INVENTORY_POLICY.md), [FP.5](docs/feature-parity/fp-5/FP_5_IMPLEMENTATION_REPORT.md), [FP.6](docs/feature-parity/fp-6/FP_6_IMPLEMENTATION_REPORT.md) |
| Structured/acceptance | [FP.3](docs/feature-parity/fp-3/FP_3_IMPLEMENTATION_REPORT.md), [FP.4](docs/feature-parity/fp-4/FP_4_IMPLEMENTATION_REPORT.md), [FP.3/4 acceptance](docs/feature-parity/FP_34_ACCEPTANCE_REPORT.md), [FP.5/6 + freeze](docs/feature-parity/FP_56_ACCEPTANCE_REPORT.md) |
| Demo/historical QA | [TV3 demo](demo/DEMO_SCRIPT_TV3.md), [queue](docs/handoff-queue/HANDOFF_QUEUE_HOTFIX_REPORT.md), [PhoBERT business QA](docs/backend/phobert-business-qa.md) |
| AI Usage Log | [Mẫu 11 cột](AI_Usage_Log/TEMPLATE.md), [nhật ký đang lưu](AI_Usage_Log/), [checklist TV3](AI_Usage_Log/W6_TV3_Checklist_Nop.md) |

**Tài liệu theo thời điểm:** [Backend README](backend/README.md), [Frontend README](frontend/README.md), một số runbook cũ còn mô tả ML stub/Split View/catalog điện tử/chưa metadata. Chỉ tham khảo phần phù hợp checkpoint của chúng; root README là runbook demo hiện tại, đối chiếu source khi khác biệt. Giữ tài liệu gốc để bảo toàn lịch sử đóng góp/minh chứng học thuật.
