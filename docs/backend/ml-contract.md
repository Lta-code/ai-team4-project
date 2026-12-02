# BE-04 — Hợp đồng tích hợp Machine Learning Service

**Tích hợp demo PhoBERT:** `POST /v1/analyze` dùng checkpoint epoch 8 thật, version `phobert-joint-v1`. Xem [hướng dẫn chạy demo](phobert-demo.md). Các phần BE-04 bên dưới là contract legacy và bằng chứng lịch sử.

Contract demo thống nhất `modelVersion`; Java tạm chấp nhận `model_version` và `Model_version` để tương thích service cũ, nhưng từ chối các alias mâu thuẫn. Score gốc trong [0,1] dùng cho quyết định; chỉ khi lưu prediction mới làm tròn HALF_UP tới 5 chữ số thập phân. Registry phải có đúng version và database phải áp dụng migration V2 hiện có.

Python vẫn trả `filters` để chẩn đoán. Backend dùng Java SlotExtractor trên nguyên văn CUSTOMER làm nguồn duy nhất cho lookup, không trộn hai bộ điều kiện. Java giữ PRODUCT/COLOR transient, nhận diện cụm danh mục–màu đầy đủ khi NER gộp, yêu cầu làm rõ lựa chọn mơ hồ. Với thời trang, cận giá dùng VND nguyên: “dưới 300k” là `<= 299999`. Giá và số lượng trả lời lấy từ PostgreSQL; recommendation cần biến thể đúng màu/size còn hàng. Các biến thể trong dataset demo hiện có cùng giá cho từng sản phẩm.

## BE-CR-01 — Draft PhoBERT `POST /v1/analyze`

Endpoint nội bộ nhận và trả `application/json`. Request tối thiểu là `{"text":"So sánh iPhone 17 và Galaxy S26 Ultra"}`. Text phải là chuỗi UTF-8 không rỗng. Giữ nguyên text đã chấp nhận, còn giới hạn độ dài và kích thước body cần Dũng/Bảo thống nhất.

| Response field | Yêu cầu |
| --- | --- |
| `intent` | Bắt buộc, đúng một trong 11 nhãn uppercase bên dưới. Legacy-only, unknown, null hoặc thiếu field là lỗi contract. |
| `confidence` | Bắt buộc, JSON number hữu hạn trong [0,1]. Đây là top softmax score theo mô tả model. Kiểm giá trị gốc trước khi ghi NUMERIC(6,5). Ngưỡng auto-reply còn chờ kết quả evaluation. |
| `modelVersion` | Bắt buộc, chuỗi nonblank tối đa 40 ký tự, phân biệt hoa thường. Trả version cụ thể của artifact thực tế, không dùng alias `active`. Backend đối chiếu với version kỳ vọng và registry trước khi ghi prediction. |
| `entities` | Bắt buộc, array có thể rỗng. Mỗi phần tử có `type` là `PRODUCT` hoặc `COLOR` và `text` không rỗng, lấy nguyên cụm từ input. Giữ thứ tự và các cụm lặp lại. Không yêu cầu offsets hoặc quan hệ product–color trong draft này. |

Nhãn wire: `COMPLAINT`, `FALLBACK`, `GREETING`, `ORDER_STATUS`, `PAYMENT_INFO`, `PRODUCT_COMPARISON`, `PRODUCT_INFO`, `PRODUCT_RECOMMENDATION`, `PROMOTION`, `RETURN_REFUND`, `SHIPPING_INFO`.

Backend gắn request đồng bộ với message ID và attempt nội bộ. Echo `messageId`, pin `modelVersionRequested`, telemetry `processingMs`, nội dung lỗi, ML readiness và timeout/retry budget còn chờ Dũng/Bảo thống nhất. Backend dùng URL nội bộ từ cấu hình. Request chỉ gửi thông tin cần cho inference.

- Backend giữ quyền chọn `AUTO_REPLY`, `CLARIFY` hoặc `HANDOFF`. Yêu cầu gặp người thật và khiếu nại được ưu tiên độc lập với nhãn và score. `ORDER_STATUS` chỉ đi hướng dẫn chung đã duyệt hoặc handoff.
- NER chỉ dùng tạm để tra SKU active. Hỏi rõ nếu chưa xác định sản phẩm hoặc màu. Chỉ trả template được duyệt với facts từ catalog/FAQ. Giá và tồn kho chưa biết vẫn là unknown.
- Timeout, HTTP lỗi, JSON sai, version không hợp lệ và nhãn lạ đi nhánh lỗi tích hợp riêng. `FALLBACK` là nhãn hợp lệ của model. Giữ CUSTOMER đã commit, dùng safe fallback và kiểm lại conversation state trước khi ghi BOT.
- Persistence dùng `StoredPredictionIntent` và CHECK union 16 nhãn cho prediction sau V2. Union giữ khả năng đọc legacy, còn response PhoBERT chỉ chấp nhận 11 nhãn ở trên. FAQ và training vẫn dùng taxonomy hiện hành.

Fixtures: [nhiều sản phẩm](examples/ml/analyze-success.json), [array rỗng](examples/ml/analyze-empty-entities.json) và [nhãn ngoài wire dictionary](examples/ml/analyze-invalid-label.json). Xem phạm vi phê duyệt trong [change record](BE-CR-01-change-record.md).

BE-18 triển khai và kiểm thử client Backend theo draft này. Backend Owner duyệt nghiệm thu bằng mock ngày 29/11/2026. Client bỏ qua field bổ sung và kiểm kiểu, giá trị của các field bắt buộc. ML Owner chưa xác nhận wire contract hoặc bàn giao endpoint live. [Quyết định và phạm vi kiểm chứng BE-18](BE-18-ml-client-decisions.md)

BE-19 triển khai persistence độc lập cho CUSTOMER message đã commit và decision tường minh. Lưu chính xác confidence vào NUMERIC(6,5), resolve đúng registered version và tiếp tục giữ NER transient. [Quyết định và kiểm chứng PostgreSQL BE-19](BE-19-prediction-decisions.md)

## 1. Purpose and Scope

Định nghĩa hợp đồng nội bộ **GET /health** và **POST /predict**, ranh giới ML/Backend, validation, model registry, lỗi/fallback và yêu cầu chống duplicate/late prediction. Chỉ tạo tài liệu này cùng 10 fixture ở [examples/ml](examples/ml); không làm BE-05 hoặc BE-18–BE-26, không sửa các contract cũ hoặc migration.

Nguồn đã đọc: [README](../../README.md), [BE-01](BE-01-requirements-review.md), [BE-02](auth-state-contract.md), [BE-03](api-contract.md), [OpenAPI REST](openapi.yaml); SRS/SDD v2.0 `../Đặc tả Bài Toán.docx` tính từ repo root (§3/6/7/8/9); `../AI_Chatbot_PostgreSQL_Package.zip` (DDL/Design/seed); WBS root tên `Đặc tả Bài Toán.docx` và `AI_Chatbot_Backend_Lo_Trinh_Trien_Khai_Chi_Tiet.docx` (BE-04). Hai DOCX trùng tên có nội dung khác, vị trí/hash như BE-01; các nguồn giữ nguyên. Chưa có bản PDF để đối chiếu.

Đã fetch: feature/backend đồng bộ origin/feature/backend tại `46d4984` khi bắt đầu; main vẫn `09007f8`. Không thấy code/tài liệu ML riêng do Bảo cung cấp trong working tree hoặc tree của HEAD/origin/main/origin/archive/old-code. Không khẳng định đã kiểm tra một implementation ML hiện hành. Cần Bảo cung cấp/duyệt contract thực tế trước integration; không liên hệ hoặc sửa việc của thành viên khác.

| Nhãn | Ý nghĩa |
| --- | --- |
| Confirmed | Có căn cứ từ SRS/BE-01/02/03 hoặc yêu cầu BE-04; không đồng nghĩa phần mềm đã hoạt động hoặc mọi thiết kế đã được nhóm duyệt. |
| Proposed | Candidate profile cụ thể để review/viết mock, chưa phải quyết định chính thức. |
| Pending | Thiếu xác nhận hoặc có mâu thuẫn; ghi owner/tác động ở mục 11. Fixture/schema validation không thay phê duyệt của Bảo. |


Tham khảo kỹ thuật: [fastText text classification](https://fasttext.cc/docs/en/supervised-tutorial.html) cho vai trò classifier/nhãn; [RFC 8259](https://www.rfc-editor.org/rfc/rfc8259) cho JSON/UTF-8 và loại bỏ NaN/Infinity không hợp lệ. Không chọn phiên bản fastText/FastAPI hoặc huấn luyện thay Bảo; lựa chọn fastText vẫn cần nhóm/giảng viên xác nhận.

## 2. Backend and ML Responsibilities

| Trách nhiệm | Backend — Dũng | ML Service — Bảo |
| --- | --- | --- |
| Identity/ACL | Xác thực Guest/Staff/Admin, kiểm owner/state; không gửi credential người dùng sang ML. | Chỉ nhận caller nội bộ được phép; không xác thực Guest conversation bằng DB hoặc role frontend. |
| Input/persistence | Validate và commit CUSTOMER, capture server messageId/text/version; ACK theo BE-03 không đợi ML. | Validate wire DTO, text/Unicode/limit; không ghi messages/conversations/products/faqs. |
| Preprocessing/intent | Giữ nội dung raw đã chấp nhận, không tự lower/strip dấu/NFC/truncate trước ML khi chưa thống nhất. | Áp cùng preprocessing dùng lúc train; dự đoán top-1 intent, map nhãn nội bộ sang đúng dictionary wire. |
| Output/version/health | Validate intent, finite confidence, echo ID, actual version; resolve registry UUID, lưu prediction đúng policy. | Trả score/version thực tế, processingMs nếu hỗ trợ; báo service up khác model ready; không bịa version khi lỗi. |
| Slots/facts/decision | Slot extraction, query product/FAQ active, rule whitelist/threshold/hard safety; chọn AUTO_REPLY/CLARIFY/HANDOFF. | Không chọn FAQ/product, không trả giá/tồn kho, answer_template hoặc decision cuối, không sinh câu trả lời nghiệp vụ. |
| State/concurrency | Final transaction recheck BOT_ACTIVE; guard dedup, assignment, handoff và lưu reply; notify sau commit theo contract khác. | Không callback ghi trực tiếp chat; retry inference không tự tạo prediction DB/Bot message. |
| Data/metrics | Log tối thiểu, không auto-export hội thoại để train; phối hợp schema với Data. | Cùng Dương kiểm nguồn/consent, training/evaluation/threshold evidence, artifact/version/preprocessing; không biến mock thành metrics. |


Đây là contract request-response HTTP, không thêm webhook/callback endpoint. “Callback đến muộn” là completion của HTTP task/worker tại Backend. Health chỉ là quan sát, không bắt buộc gọi trước mọi predict và không chứng minh registry Backend có active model, response đúng hoặc dữ liệu facts đủ.

## 3. Intent Dictionary

**Confirmed:** đúng 6 nhãn từ SRS §3.2, SQL CHECK intent_predictions/faqs/training_examples và BE-01. Case-sensitive, không alias; ML service phải map nội bộ như prefix fastText sang nhãn wire trước response. Backend không tự strip `__label__`, đổi chữ thường hoặc thêm nhãn để hợp thức hóa response. Chưa có tài liệu ML riêng để đối chiếu thực tế; Bảo cần xác nhận mapping/preprocessing.

| Intent code | Ý nghĩa | Ví dụ mô phỏng | Backend xử lý | Điều kiện AUTO_REPLY | CLARIFY/HANDOFF |
| --- | --- | --- | --- | --- | --- |
| PRODUCT_SEARCH | Tìm sản phẩm theo nhu cầu, loại/giá/thuộc tính | Tai nghe Bluetooth dưới 300k có mẫu nào? | Backend extract/validate category, maxPrice, attributes rồi query active. | BOT_ACTIVE, hard rule cho phép, whitelist/threshold hợp lệ, đủ slots/facts đáng tin; chỉ dùng DB. | Thiếu/mơ hồ slot hoặc nhiều match: CLARIFY/HANDOFF; không tự đoán constraint. |
| PRODUCT_INFO | Hỏi giá/thông số/tồn kho của sản phẩm xác định | Mẫu DEMO-HEADPHONE-01 còn hàng không? | Xác định SKU/tên duy nhất, đọc dữ liệu cần cho câu hỏi. | Đủ guard chung và sản phẩm active có fact được hỏi; NULL không thay bằng 0. | Thiếu product: CLARIFY; thiếu giá/stock: fallback/handoff theo BR-04; đơn hàng riêng handoff. |
| SHIPPING_POLICY | Chính sách giao hàng chung, không tracking đơn cá nhân | Phí giao hàng bao nhiêu? | Match FAQ đúng mục phí/thời gian, không chỉ intent. | Guard chung + một FAQ active phù hợp, template được duyệt. | Nhiều/không match: CLARIFY/HANDOFF; hỏi đơn #123: hard-rule HANDOFF dù score cao. |
| RETURN_POLICY | Chính sách đổi trả chung, không quyết định hoàn tiền cá nhân | Điều kiện đổi trả chung của shop là gì? | Match đúng FAQ/template chính sách. | Guard chung + dữ liệu chính sách được duyệt, không cam kết riêng cho khách. | Khiếu nại/hoàn tiền cá nhân: HANDOFF; FAQ thiếu/ambiguous: CLARIFY/HANDOFF. |
| HUMAN_SUPPORT | Yêu cầu người thật/khiếu nại/vấn đề đơn cá nhân | Đơn #123 chưa tới, cho gặp nhân viên. | Áp hard safety rule, chuyển WAITING_AGENT khi còn BOT_ACTIVE. | Không AUTO_REPLY nghiệp vụ, bất kể confidence. | HANDOFF; nếu Agent đã nhận hoặc CLOSED thì không ghi đè state, chỉ xử lý theo luồng hiện hành. |
| OTHER | Không rõ/ngoài miền/đa ý chưa xác định được | ??? | Không xem là dữ liệu đủ để tư vấn; chọn clarify/handoff theo policy. | Không AUTO_REPLY nghiệp vụ. | CLARIFY/HANDOFF theo rule cần duyệt; không ép thành nhãn gần nhất. |


Điều kiện score đạt không chứng minh slot/FAQ/fact đúng. Câu yêu cầu người thật/đơn riêng/khiếu nại phải ưu tiên hard rule độc lập nhãn/score; bảng không tạo chính sách kinh doanh thật. Danh sách whitelist auto-reply, chọn CLARIFY/HANDOFF và threshold theo version/intent vẫn Pending.

## 4. ML Service Endpoints

### 4.1. Common transport — Proposed

Base URL là cấu hình Backend `ML_SERVICE_BASE_URL`, không nhận URL từ Frontend/payload. Candidate service routes là `/health` và `/predict`, không nằm trong REST `/api/v1`. SRS §8.1/§8.2 minh họa `/internal/ml/predict`, trong khi lộ trình BE-04 ghi `/predict`: ML-D01 cần Dũng/Bảo xác nhận origin/path, không tự tạo alias/gateway hoặc sửa OpenAPI BE-03. Chưa có service URL chạy thực tế được kiểm chứng.

HTTP JSON UTF-8, Content-Type/Accept application/json; X-Request-ID UUID để correlation, không là idempotency key. Đề xuất service echo X-Request-ID trên response và trong error body; Backend gắn requestId/attempt context vào job, không chỉ tin ID echo. Nội bộ dùng network allowlist và credential service-to-service riêng (đề xuất header X-Service-Key qua cấu hình môi trường, Pending ML-D03); không forward Guest/Staff cookie/token/password. Khóa thật không xuất hiện trong docs/fixtures/log. HTTPS ngoài loopback/trusted demo boundary cần được nhóm thống nhất; không coi chữ internal trong URL là authentication.

Không tự follow redirect sang host khác hoặc nhận artifact path/user role từ caller. Không thêm auth framework/mTLS/sidecar trong BE-04; scheme, deploy origin, response-size limits và cách quản lý key còn Pending. Fixture stub auth ở mock harness, không chứa header key thật.

### 4.2. GET /health — Proposed payload/readiness semantics

| Thuộc tính | Hợp đồng |
| --- | --- |
| Method/URL | GET ${ML_SERVICE_BASE_URL}/health; không body/query; private caller theo ML-D03. |
| Mục đích | Phân biệt HTTP process trả lời với modelLoaded/modelReady. Probe không load/train/activate model hoặc đổi business DB. |
| 200 | HealthResponse: serviceStatus=UP, modelLoaded=true, modelReady=true, concrete modelVersion. Không chứng minh version đã có trong registry Backend hoặc predict chắc chắn thành công. |
| 503 | HealthResponse: process vẫn UP nhưng modelReady=false; modelLoaded=false thì version=null; loaded=true nhưng chưa ready có thể giữ concrete version. |
| Process chết/mất kết nối | Lỗi transport không có JSON response/status do service trả. Proxy có thể trả HTTP lỗi riêng; không gọi đó là health model body. |
| Auth/malformed/service exception | 401/403 hoặc 500 theo MlError khi thực sự có HTTP response; không trả artifact path/stack trace. |
| Side effects | Không business write; logging/probe kỹ thuật tối thiểu theo retention policy. Không thay quyền/state conversation. |


### 4.3. POST /predict — Proposed wire profile

| Thuộc tính | Hợp đồng |
| --- | --- |
| Method/URL | POST ${ML_SERVICE_BASE_URL}/predict; JSON PredictRequest, response PredictResponse. |
| Precondition Backend | CUSTOMER message đã commit, thuộc conversation đúng quyền khi tiếp nhận; worker chưa finalized và state vẫn phù hợp. Chọn/pin concrete version từ registry trước dispatch. |
| Precondition ML | Caller nội bộ đúng quyền, request hợp lệ, requested version có thể được phục vụ và model ready. ML chỉ kiểm format messageId, không truy DB để chứng minh message tồn tại. |
| 200 | Actual intent/confidence/modelVersion, Proposed echo messageId bắt buộc; processingMs optional. Low confidence vẫn 200 — đây là prediction hợp lệ, không phải HTTP lỗi. |
| 400/404/415 | INVALID_REQUEST/TEXT_TOO_LONG; UNSUPPORTED_MODEL_VERSION cho concrete version không phục vụ được; media type sai 415. Không silently chạy model khác. |
| 503/500 | MODEL_NOT_READY/SERVICE_UNAVAILABLE khi chưa sẵn sàng, INFERENCE_FAILED cho lỗi inference. Error body sanitized, không prediction giả có confidence=0. |
| Retry/side effects | Inference lặp cùng pinned request có thể được retry hữu hạn theo mục 7; service không ghi chat/prediction DB, không tự train hoặc thay active model do request. Backend mới chịu trách nhiệm dedup effects. |


Native FastAPI/Pydantic có thể dùng error shape/status khác nếu Bảo giữ default; hiện chưa có code để xác minh. Candidate này chọn 400 + MlError; 422 từ implementation tương lai phải được review/mapped, không tự coi response đó là prediction hoặc nói FastAPI đang tuân thủ contract.

## 5. Request and Response Schemas

### 5.1. Field dictionary

| Field | Type | Required/optional | Nullable | Validation | Ý nghĩa |
| --- | --- | --- | --- | --- | --- |
| Request.messageId | UUID string | Required | Không | Canonical lower-case UUID, không lấy sessionId/clientMessageId thay thế | ID server của CUSTOMER đã commit; không là bằng chứng quyền tự thân. |
| Request.text | UTF-8 JSON string | Required | Không | Nonblank; max 4000 raw Unicode scalars là candidate kế thừa BE-03 D03-03; reject quá dài, không truncate | Nội dung cần phân loại. Backend không tự đổi dấu/case/NFC; ML preprocessing phải đồng bộ training. |
| Request.modelVersionRequested | String | Optional | Không | Concrete version <=40 nonblank, case-sensitive; alias active/omitted theo profile Proposed | Backend ưu tiên pin version cụ thể; active alias của service không là quyền cập nhật model_versions. |
| Response.messageId | UUID string | Required trong candidate | Không | Phải bằng request/captured job messageId | Proposed bổ sung echo so với ví dụ SRS; Bảo cần duyệt. ID echo không được dùng để đổi target DB. |
| Response.intent | String enum 6 nhãn | Required | Không | Exact dictionary, không prefix/lowercase/nhãn lạ | Chỉ nhãn ý định, không bao gồm slot/answer/decision. |
| Response.confidence | JSON number | Required | Không | Finite [0,1], không bool/string/NaN/Infinity; kiểm trước rounding | Điểm model; không xác suất đúng của phản hồi cuối, threshold chưa chốt. |
| Response.modelVersion | Concrete string | Required | Không | <=40, không alias active; exact version requested/captured và registry hợp lệ | Tên actual artifact/preprocessing version đã phục vụ; Backend resolve registry UUID, không service đưa FK UUID. |
| Response.processingMs | Integer | Optional | Không | >=0, <=signed BIGINT_MAX của candidate; omitted được, null/số âm/string không được | Proposed đo preprocess+inference trong process sau input validation; không network/Backend/DB/E2E và không SLA. Bảo xác nhận ranh giới đo. |
| Health.serviceStatus | String UP | Required | Không | Nếu body service này được trả thì process đang phản hồi | Không dùng fake DOWN JSON cho process chết. |
| Health.modelLoaded / modelReady | Boolean | Required | Không | ready=>loaded; not loaded=>not ready | Loaded chưa chắc ready; HTTP 200/503 gắn modelReady như mục 4.2. |
| Health.modelVersion | Concrete string hoặc null | Required | Có khi chưa load | loaded=>concrete version; not loaded=>null | Chỉ thông tin service, không chứng minh active row Backend. |
| Error.code/message/requestId/details | Enum/string/UUID/object | Required trong candidate | Không | details map string, có thể {}; code/status theo mục 7 | Cùng error shape hướng BE-03, namespace lỗi ML riêng; không expose exception/raw text/key. |


Dữ liệu không thuộc DTO bị từ chối: guestToken/password/staff credentials/history, conversation ownership/sender/role, product facts/FAQ answer và decision. Response unknown field cũng không được tự sử dụng; mở rộng field cần review version contract. Preprocessing/tokenization/model library nội bộ là trách nhiệm Bảo, không hard-code Backend theo fastText implementation chưa được duyệt.

### 5.2. Candidate JSON Schema — validate theo từng $defs

Schema JSON Schema 2020-12 dưới đây dùng cho validation examples, không thêm OpenAPI/endpoint công khai hoặc file schema riêng. messageId echo, reserved alias active, health flags, error payload và length cap là Proposed; chỉ dùng làm draft sau khi ghi rõ Pending. JSON parser phải strict UTF-8, reject duplicate keys/non-finite constants; JSON Schema không thay transport parser hoặc các kiểm tra đối chiếu request/DB.

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "$id": "urn:ai-team4:ml-contract:be04:draft-1",
  "description": "Candidate schemas của BE-04, không phải schema đã được Bảo phê duyệt; validate theo từng $defs.",
  "x-status": "Proposed/Pending ML-D01..ML-D12",
  "$defs": {
    "Uuid": {
      "type": "string",
      "format": "uuid",
      "pattern": "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$"
    },
    "Intent": {
      "type": "string",
      "enum": [
        "PRODUCT_SEARCH",
        "PRODUCT_INFO",
        "SHIPPING_POLICY",
        "RETURN_POLICY",
        "HUMAN_SUPPORT",
        "OTHER"
      ]
    },
    "ConcreteModelVersion": {
      "type": "string",
      "minLength": 1,
      "maxLength": 40,
      "pattern": "^\\S(?:[\\s\\S]*\\S)?$",
      "not": {
        "const": "active"
      }
    },
    "PredictRequest": {
      "type": "object",
      "properties": {
        "messageId": {
          "$ref": "#/$defs/Uuid"
        },
        "text": {
          "type": "string",
          "minLength": 1,
          "maxLength": 4000,
          "pattern": "\\S",
          "description": "Candidate max 4000 Unicode scalars theo BE-03 D03-03; chưa phê duyệt. Không trim/strip dấu ở Backend."
        },
        "modelVersionRequested": {
          "anyOf": [
            {
              "const": "active"
            },
            {
              "$ref": "#/$defs/ConcreteModelVersion"
            }
          ],
          "description": "Optional, omitted tương đương alias active. Backend candidate profile luôn pin concrete version từ registry trước dispatch."
        }
      },
      "required": [
        "messageId",
        "text"
      ],
      "additionalProperties": false
    },
    "PredictResponse": {
      "type": "object",
      "properties": {
        "messageId": {
          "$ref": "#/$defs/Uuid"
        },
        "intent": {
          "$ref": "#/$defs/Intent"
        },
        "confidence": {
          "type": "number",
          "minimum": 0,
          "maximum": 1,
          "description": "Finite JSON number, không bool/string/null. Miền không đồng nghĩa calibration/answer correctness."
        },
        "modelVersion": {
          "$ref": "#/$defs/ConcreteModelVersion"
        },
        "processingMs": {
          "type": "integer",
          "minimum": 0,
          "maximum": 9223372036854775807,
          "description": "Optional, non-null; duration mô phỏng trong fixtures không phải benchmark."
        }
      },
      "required": [
        "messageId",
        "intent",
        "confidence",
        "modelVersion"
      ],
      "additionalProperties": false
    },
    "HealthResponse": {
      "type": "object",
      "properties": {
        "serviceStatus": {
          "const": "UP"
        },
        "modelLoaded": {
          "type": "boolean"
        },
        "modelReady": {
          "type": "boolean"
        },
        "modelVersion": {
          "anyOf": [
            {
              "$ref": "#/$defs/ConcreteModelVersion"
            },
            {
              "type": "null"
            }
          ]
        }
      },
      "required": [
        "serviceStatus",
        "modelLoaded",
        "modelReady",
        "modelVersion"
      ],
      "additionalProperties": false,
      "allOf": [
        {
          "if": {
            "properties": {
              "modelReady": {
                "const": true
              }
            }
          },
          "then": {
            "properties": {
              "modelLoaded": {
                "const": true
              },
              "modelVersion": {
                "$ref": "#/$defs/ConcreteModelVersion"
              }
            }
          }
        },
        {
          "if": {
            "properties": {
              "modelLoaded": {
                "const": false
              }
            }
          },
          "then": {
            "properties": {
              "modelReady": {
                "const": false
              },
              "modelVersion": {
                "type": "null"
              }
            }
          }
        },
        {
          "if": {
            "properties": {
              "modelLoaded": {
                "const": true
              }
            }
          },
          "then": {
            "properties": {
              "modelVersion": {
                "$ref": "#/$defs/ConcreteModelVersion"
              }
            }
          }
        }
      ]
    },
    "MlError": {
      "type": "object",
      "properties": {
        "code": {
          "type": "string",
          "enum": [
            "INVALID_REQUEST",
            "TEXT_TOO_LONG",
            "UNSUPPORTED_MEDIA_TYPE",
            "UNAUTHENTICATED",
            "FORBIDDEN",
            "UNSUPPORTED_MODEL_VERSION",
            "MODEL_NOT_READY",
            "SERVICE_UNAVAILABLE",
            "RATE_LIMITED",
            "INFERENCE_FAILED"
          ]
        },
        "message": {
          "type": "string",
          "minLength": 1
        },
        "requestId": {
          "$ref": "#/$defs/Uuid"
        },
        "details": {
          "type": "object",
          "additionalProperties": {
            "type": "string"
          }
        }
      },
      "required": [
        "code",
        "message",
        "requestId",
        "details"
      ],
      "additionalProperties": false
    }
  }
}
```

### 5.3. Response-to-request binding

Backend capture context từ record server: messageId, conversationId, requested concrete version và attempt/request correlation, không lấy chúng từ Frontend hoặc response để chọn row cần ghi. Response phải echo đúng messageId và actual version phải khớp version đã capture; mismatch là protocol/version violation, không retarget sang ID do service gửi. Hai request song song/response đảo thứ tự vẫn gắn đúng HTTP call context; timeout/cancel đóng attempt, response đến muộn của attempt đó không được thắng một finalization đã hoàn tất.

Không gửi full chat history hoặc credential người dùng sang ML. text có thể do khách tự nhập chứa PII; chỉ xử lý tối thiểu cho mục đích inference, không log raw text hoặc tự đưa vào training. Nếu cần redaction trước inference, Dũng/Bảo/Dương phải thống nhất với training preprocessing, không tự thay text trong Backend làm lệch model.

## 6. Confidence and Model Version

### 6.1. Confidence và threshold

**Confirmed:** confidence finite trong [0,1] theo SRS/DDL; score đúng miền không chứng minh intent/facts đúng hoặc đã calibration. 0 và 1 là giá trị hợp lệ về kiểu/miền, không tự cho phép trả lời. NaN/Infinity không là JSON number hợp lệ theo [RFC 8259](https://www.rfc-editor.org/rfc/rfc8259); string "NaN", boolean hoặc null cũng phải bị reject, không coerce thành số/0.

**Proposed giữ SRS §9.4:** confidence >= threshold cấu hình thì chỉ qua một gate; hard rule HUMAN_SUPPORT/đơn riêng/khiếu nại ưu tiên, whitelist/facts/FAQ/slot và BOT_ACTIVE vẫn bắt buộc. Chưa có threshold được duyệt hoặc config sai thì không AUTO_REPLY. Threshold toàn cục/theo intent/model và cách chọn dựa validation thuộc Bảo phối hợp Dũng, không tune trên test. Fixture thresholdMockOnly=0.8 và confidence/processingMs đều là số giả lập, không quyết định chính thức/không thực nghiệm.

DDL confidence NUMERIC(6,5) có thể làm tròn score wire nhiều chữ số. Đề xuất so sánh gate trên score raw đã validate trước quantization; lưu decision đã tính, không tái suy luận từ score DB làm tròn. Cách round 5 chữ số, giữ raw score/policy version để audit và khả năng tái lập decision chưa được schema hiện tại quyết định; Pending ML-D05, không sửa column/log một cách giả tạo để che khác biệt chính xác.

### 6.2. Version/registry và duplicate policy

| Trường hợp | Hành vi candidate Backend / giới hạn |
| --- | --- |
| Có một active registry row | Capture concrete version <=40 trước call; retries giữ nguyên version. Trả modelVersion khác không được retag hoặc chấp nhận tự động. |
| Không active model | Không gọi inference để đoán version; fail-safe khi còn BOT_ACTIVE, log NO_ACTIVE_MODEL. Unique partial index chỉ bảo đảm tối đa một, không ít nhất một. |
| Model chưa load/ready | Health có thể UP/ready=false; predict 503 MODEL_NOT_READY, không giả intent/confidence/modelVersion để insert. |
| Version requested không phục vụ được | ML 404 UNSUPPORTED_MODEL_VERSION; không tự chạy active version khác hoặc retry vô hạn. |
| Actual modelVersion không có trong DB | Reject kết quả; không tự INSERT model_versions, metrics_json hoặc fake FK. Bảo bàn giao version metadata thật, Backend resolve model_version_id theo version. |
| Alias active hoặc omitted | Wire candidate cho phép theo SRS example; Backend application profile vẫn pin expected concrete version. Không coi response modelVersion=active là actual artifact name. |
| Active model đổi trong lúc inference | Policy rollover/retire in-flight Pending. Đề xuất fail-safe với result đã quan sát không còn hợp lệ, không chuyển version ngầm; activation/fencing cần phối hợp trước hot-swap. Không hứa một read/check rời rạc loại bỏ mọi race. |
| Artifact hoặc preprocessing thay nhưng giữ tên version | Không được mặc định cùng semantics; Bảo cần quy định version immutable và provenance. training_dataset_hash không tự là hash model artifact. |
| Prediction đã finalized cho messageId | UNIQUE(message_id) của MVP: không ghi đè/reprocess version mới hoặc tạo thêm Bot reply. Business effect dedup cần transaction/processing guard, không chỉ HTTP retry. |


### 6.3. Ghi prediction và khoảng trống dữ liệu

**Confirmed schema:** intent_predictions có message_id UNIQUE/FK, model_version_id NOT NULL/FK, confidence NOT NULL/range và decision NOT NULL trong AUTO_REPLY/CLARIFY/HANDOFF. Vì vậy thứ tự prose “lưu prediction rồi mới quyết định” ở SRS/Design không thể hiểu là INSERT hoàn chỉnh với decision chưa biết. Lộ trình BE-19 cũng nói ghi sau khi rule engine quyết định.

**Proposed:** Giữ validated result trong worker context → chạy Decision Engine → transaction cuối kiểm state/dedup/version policy → INSERT prediction với decision thật cùng action được chấp nhận/seq/event. Không dùng AUTO_REPLY/HANDOFF placeholder rồi sửa sau. ML error/invalid response/unknown registry không tạo row prediction với intent=OTHER/confidence=0/modelVersion giả để vượt constraint; chỉ handoff/fallback thật nếu guard cho phép và log metadata lỗi.

Nếu result hợp lệ nhưng state đã WAITING_AGENT/AGENT_ACTIVE/CLOSED, không Bot reply, không fallback mutation và không gán decision sai để lưu một action chưa thực hiện. Candidate tạm ghi metadata thực vào log tối thiểu (ID/version/intent/score nếu policy cho phép), không INSERT row hành động giả. Schema chưa có SKIPPED/FAILED/attempt audit; BR-09 yêu cầu traceability nên policy lưu bền vững mọi kết quả muộn phải được Dũng/Bảo thống nhất (ML-D08). Không khẳng định log đã là durable audit hoặc BR-09 đã được hiện thực đầy đủ; không đổi enum/schema trong BE-04.

## 7. Error Handling and Fallback

### 7.1. Timeout/retry profile — Proposed, chưa phải thông số chính thức

| Thông số candidate | Giá trị đề xuất | Lý do/giới hạn |
| --- | --- | --- |
| Connect timeout | 200 ms | Service nội bộ/demo thường cùng máy/mạng; cần đo thật, không là SLA. |
| Read timeout | 1200 ms | Margin minh họa quanh mục tiêu predict p95 <1s của SRS; không bằng chứng đã đạt. |
| Total job inference budget | 3000 ms | Outer deadline gồm pool wait/connect/serialize/read/backoff; mỗi phase bị clamp theo ngân sách còn lại. |
| Maximum attempts | 2 tổng cộng, tức tối đa 1 retry | Chỉ transient eligible; giữ messageId/text/concrete version; kiểm job/state/remaining budget trước retry. |
| Backoff | 100 ms trước retry, không loop vô hạn | Tổng các phase cần nằm trong deadline; không bắt đầu retry nếu không đủ ngân sách. Tuning/jitter/capacity review thuộc Dũng/Bảo. |


Các số trên là cấu hình candidate ML-D06, không endpoint request fields hoặc timeout chính thức của nhóm. Nếu hết outer budget hoặc state/job không còn hợp lệ: dừng attempt/retry, bỏ completion muộn và dùng safe path; cancellation không chứng minh server đã dừng inference. HTTP POST /predict chỉ làm inference nên có thể retry có kiểm soát, nhưng Backend dedup action vẫn bắt buộc. Không dùng maxAttempts=2 để tự retry mọi 4xx/500/protocol lỗi.

### 7.2. Error/fallback matrix

| ID | Nguyên nhân | HTTP/lỗi kỹ thuật | Backend phát hiện | Retry | Safe handling/log |
| --- | --- | --- | --- | --- | --- |
| ML-E01 | Thiếu field/UUID/sai kiểu/empty text/unknown field | HTTP 400 INVALID_REQUEST | ML validate; Backend coi caller/contract bug | Không retry nguyên request | Giữ CUSTOMER, guarded fallback; log field/code, không body. |
| ML-E02 | Text vượt candidate limit | HTTP 400 TEXT_TOO_LONG | Length check trước inference; không truncate | Không | Fix config/input contract; không cắt rồi coi prediction cho text gốc. |
| ML-E03 | Sai media type | HTTP 415 UNSUPPORTED_MEDIA_TYPE | Content-Type/HTTP status | Không | Sửa integration config, giữ message, safe path. |
| ML-E04 | S2S key thiếu/sai/sai quyền | HTTP 401/403 UNAUTHENTICATED/FORBIDDEN | Boundary auth khi actual response có | Không | Alert cấu hình/secret handling, không forward credential khách. |
| ML-E05 | Concrete version không được phục vụ | HTTP 404 UNSUPPORTED_MODEL_VERSION | Status + error code; không fallback sang model khác | Không tự retry | Giữ version trace/context, phối hợp deploy/version, guarded fallback. |
| ML-E06 | Model chưa load/ready | HTTP 503 MODEL_NOT_READY | Status/error envelope hoặc health readiness | Tối đa 1 nếu budget/state còn hợp lệ | Không tạo prediction giả; fallback/handoff khi hết attempt. |
| ML-E07 | HTTP service/gateway unavailable | HTTP 502/503/504 hoặc connection refused | HTTP/transport; error body có thể không đúng MlError | Transient có giới hạn | Normalize internal error; không log raw gateway body; giữ CUSTOMER. |
| ML-E08 | Connection timeout | Không HTTP response từ service | Client connect deadline | Có giới hạn nếu còn budget | Mock lỗi connect, không tạo JSON prediction/HTTP response giả. |
| ML-E09 | Read timeout | Không HTTP response hoàn chỉnh | Client read/outer deadline | Có giới hạn vì inference-only, đóng attempt cũ | Completion muộn bị bỏ nếu attempt/job đã kết thúc; không double effect. |
| ML-E10 | Inference exception/HTTP 500 | HTTP 500 INFERENCE_FAILED | Actual HTTP status; sanitize body | Candidate không tự retry mặc định | Guarded fallback; error log code/attempt/version, không stack trace cho khách. |
| ML-E11 | Rate limit | HTTP 429 RATE_LIMITED | Status/Retry-After nếu hợp lệ | Chỉ nếu header delay nằm trong remaining budget/attempt cap | Không đợi vô hạn; capacity/config cần review. |
| ML-E12 | 200 nhưng invalid JSON/NaN/Infinity/duplicate key | Protocol/parse failure, không phải prediction hợp lệ | Strict parser/UTF-8/finite check | Không | Không coerce hoặc lưu result; guarded fallback, log loại lỗi. |
| ML-E13 | 200 sai schema/unknown intent/confidence/version/echo ID | Contract violation hoặc version mismatch | Schema + captured context + registry validation | Không | Không guess label/version/score hoặc auto-register model; safe path. |
| ML-E14 | HTTP 4xx khác/422 hoặc redirect | HTTP 4xx/3xx không được coi 200 | Status/Location; không follow host tùy ý | Không, trừ 429 theo policy | Review FastAPI/default mapping và base URL; không lộ secret qua redirect. |
| ML-E15 | Duplicate worker/prediction | Không có HTTP lỗi mới bắt buộc | Existing finalized prediction/processing guard | Không gọi lại khi finalized | No-op effects, không thêm row/seq/BOT/REQUESTED. |
| ML-E16 | Late result/failure sau handoff/claim/close | Internal SKIPPED/NO_OP | Final transaction status khác BOT_ACTIVE | Không | Không Bot, không lùi AGENT_ACTIVE/không reopen CLOSED; audit policy Pending. |
| ML-E17 | Không active registry/actual version không đăng ký | Internal registry/config error, không phải model prediction | DB snapshot/lookup trước call hoặc sau response | Không tự sửa data/đổi model | Không fake model_versions/metrics/confidence/FK; safe path có guard. |


Nếu có error HTTP, candidate MlError dùng code/message/requestId/details như schema; 200 phải là PredictResponse, không “200 + intent=null + error”. Với non-2xx có body lạ từ proxy, không parse thành prediction: phân loại theo status/transport rồi sanitize, không lộ raw body. Internal error codes/metrics này không được tự thêm vào REST Error enum của BE-03.

### 7.3. Safe path, log và client ACK

Sau khi CUSTOMER commit/REST ACK 201: ML down/timeout/invalid result không rollback tin và không đổi response đã gửi thành HTTP 503 ML_UNAVAILABLE. Candidate ML error/low confidence/unsupported result → handoff hoặc fallback đã duyệt; chỉ transaction còn BOT_ACTIVE mới được đổi WAITING_AGENT/ghi REQUESTED hoặc lưu một phản hồi an toàn được phép. WAITING_AGENT không lặp event; AGENT_ACTIVE/CLOSED không bị đẩy lùi hoặc chèn Bot. ML-D07 giữ Pending policy message/CLARIFY/HANDOFF, không invent thời gian nhân viên phản hồi hoặc fact sản phẩm.

Log kỹ thuật tối thiểu: requestId/messageId, attempt identity/index, requested/actual version nếu validate được, intent/score theo policy, service status/error category, elapsed client time, processingMs nếu hợp lệ, final state/action-suppressed reason. Không raw text/history, Guest/Staff credentials, S2S key, password, raw headers/body, stack trace/SQL/artifact path trong phản hồi cho khách. Retention/redaction và durable skipped-attempt audit vẫn Pending; log không phải training dataset hoặc model metrics thật.

## 8. Integration Sequence

| Bước | Hoạt động | Bất biến / đối chiếu |
| --- | --- | --- |
| 1 | Backend nhận request theo BE-03, xác thực/ACL/validate content và clientMessageId. | Không tin sender/owner/role client; ML chưa được gọi. |
| 2 | Transaction lưu CUSTOMER, seq và idempotency semantics. | Commit xong mới ACK 201 hoặc replay200; retry request không dispatch ML thêm. |
| 3 | Sau commit kích hoạt worker/job, capture messageId/conversationId/version/attempt context. | Không giữ lock/transaction DB xuyên network call. Recovery commit-before-dispatch vẫn thuộc BE-20. |
| 4 | Pin registry version rồi POST /predict với đúng text/UUID; timeouts/retry budget theo profile được duyệt. | Không forward Guest/Staff credential/history; không raw JSON client chọn URL/model artifact. |
| 5 | ML validate/preprocess/predict, trả actual result hoặc actual HTTP error. | Service không ghi DB doanh nghiệp hoặc chọn AUTO_REPLY/HANDOFF. |
| 6 | Backend parse strict, validate schema/finite score/label/echo ID/version/registry/attempt. | Kết quả không hợp lệ không được sửa nhãn/score/version cho qua gate. |
| 7 | Ghi nhận validated result vào worker context theo chính sách dữ liệu. | Chưa INSERT intent_predictions khi decision NOT NULL chưa biết; không decision placeholder. |
| 8 | Decision Engine áp hard rules, threshold theo version và slots/facts/FAQ. | Score không tự quyết định answer; threshold chưa duyệt thì không AUTO_REPLY. |
| 9 | Final transaction khóa conversation, kiểm state/duplicate và version/processing policy. | Nếu không BOT_ACTIVE: suppress reply/fallback; không overwrite assignment hoặc mở CLOSED. Policy audit skipped Pending. |
| 10 | Với result/action hợp lệ: ghi prediction có decision thật + BOT/CLARIFY message hoặc handoff cùng transaction, commit rồi notify. | Atomic seq/state/audit, model FK thật; notify theo BE-03/BE-05 tương ứng, không mô tả STOMP payload ở BE-04. |


```mermaid
sequenceDiagram
    participant FE as Frontend
    participant BE as Backend
    participant DB as PostgreSQL
    participant ML as ML Service
    FE->>BE: POST customer message
    BE->>DB: Transaction CUSTOMER + sequence
    DB-->>BE: Commit
    BE-->>FE: 201 ACK (khong doi ML)
    BE->>ML: POST /predict (captured ID + pinned version)
    ML-->>BE: Result hoac loi HTTP/transport
    BE->>BE: Validate, stage result, Decision Engine
    BE->>DB: Final transaction: state, dedup, version policy
    alt BOT_ACTIVE va action hop le
        BE->>DB: Prediction decision that + reply/handoff atomic
        DB-->>BE: Commit
        BE-->>FE: Thong bao sau commit theo contract tuong ung
    else Agent/waiting/closed hoac duplicate
        BE->>BE: Suppress side effects, audit policy Pending
    end
```

### 8.1. Claim race và duplicate worker

Agent claim khi inference còn chạy: WAITING_AGENT → AGENT_ACTIVE do Backend transaction, ML không có quyền đổi. Khi result/failure về phải khóa/recheck hiện tại, không dùng state snapshot trước inference; không ghi BOT hoặc tạo fallback HANDOFF làm lùi AGENT_ACTIVE. BOT đã commit trước handoff có thể được mạng giao sau; không nhầm thời gian nhận WS với thứ tự commit.

Candidate dedup principle: mọi worker finalization cùng khóa conversation, kiểm existing UNIQUE(message_id)/processing guard, rồi ghi prediction và action trong cùng transaction. Worker còn lại thấy finalized thì no-op, không seq/BOT/REQUESTED thêm; không chỉ dựa vào check-before-insert ngoài transaction. Unique prediction một mình hoặc FK reply không đủ nếu các writer tách action sang transaction khác. Cơ chế job/attempt/fencing cụ thể và xử lý unique/deadlock/cancellation thuộc BE-20/25/43, chưa triển khai ở task này.

Active model switch/worker retry phải giữ requested version của attempt đã capture; không để retry alias active đổi model lặng lẽ. Nếu P1 Return-to-Bot được bật sau này, một job rất cũ có thể thấy BOT_ACTIVE lần nữa (ABA): status check đơn thuần chưa chứng minh job thuộc lượt Bot hiện tại. Cần policy invalidation/epoch fence trước BE-46; schema hiện tại không có processing generation, BE-04 không tự thêm cột hoặc tuyên bố đã giải quyết durability/race này.

## 9. Mock Examples

**10 fixture, toàn bộ synthetic=true.** Envelope gồm request, response/mock transport, backendSetup và expect; request là DTO caller định gửi, không chứng minh ML đã nhận. Chỉ response.body của kind=http mới là HTTP body mô phỏng. Không gửi/serve toàn envelope cho service. Fixture kind=transport không có HTTP status/body; đó là hướng dẫn mock-harness, không JSON service đã trả, responseBodySchemaValid=null nghĩa không áp dụng. Version fixture-only-v1/v2 là identifier giả lập trong test, không model artifact hoặc row registry được tạo. thresholdMockOnly=0.8 chỉ phục vụ đối chứng; không accuracy, latency benchmark hoặc ngưỡng chính thức.

| Fixture ID | File | Request | Response/mock | Schema kỳ vọng | Backend kỳ vọng (chưa chạy) |
| --- | --- | --- | --- | --- | --- |
| ML-FX-01 | [predict-success.json](examples/ml/predict-success.json) | POST /predict | HTTP 200 | Hợp lệ shape | CONTINUE_BACKEND_DECISION_ENGINE |
| ML-FX-02 | [predict-low-confidence.json](examples/ml/predict-low-confidence.json) | POST /predict | HTTP 200 | Hợp lệ shape | HANDOFF_IF_STILL_BOT_ACTIVE; thresholdMockOnly=0.8 không phải ngưỡng chính thức |
| ML-FX-03 | [predict-invalid-intent.json](examples/ml/predict-invalid-intent.json) | POST /predict | HTTP 200 | Cố ý sai schema | REJECT_PREDICTION; guarded fallback, không tự thêm intent |
| ML-FX-04 | [predict-model-not-ready.json](examples/ml/predict-model-not-ready.json) | POST /predict | HTTP 503 | Hợp lệ shape | BOUNDED_RETRY_IF_ELIGIBLE_ELSE_GUARDED_FALLBACK |
| ML-FX-05 | [predict-version-mismatch.json](examples/ml/predict-version-mismatch.json) | POST /predict | HTTP 200 | Hợp lệ shape | REJECT_VERSION_MISMATCH; không tự đăng ký model hoặc thay requested version |
| ML-FX-06 | [predict-invalid-schema.json](examples/ml/predict-invalid-schema.json) | POST /predict | HTTP 200 | Cố ý sai schema | REJECT_SCHEMA; confidence sai kiểu, thiếu modelVersion, guarded fallback |
| ML-FX-07 | [predict-timeout.json](examples/ml/predict-timeout.json) | POST /predict | READ_TIMEOUT — không HTTP body | Không áp dụng — transport | BOUNDED_RETRY_IF_ELIGIBLE_ELSE_GUARDED_FALLBACK; CUSTOMER vẫn tồn tại |
| ML-FX-08 | [predict-connection-failure.json](examples/ml/predict-connection-failure.json) | POST /predict | CONNECTION_REFUSED — không HTTP body | Không áp dụng — transport | BOUNDED_RETRY_IF_ELIGIBLE_ELSE_GUARDED_FALLBACK |
| ML-FX-09 | [health-ready.json](examples/ml/health-ready.json) | GET /health | HTTP 200 | Hợp lệ shape | OBSERVE_READINESS_ONLY; không chứng minh backend registry/ACL/facts hoặc kết quả inference |
| ML-FX-10 | [health-model-not-ready.json](examples/ml/health-model-not-ready.json) | GET /health | HTTP 503 | Hợp lệ shape | SERVICE_UP_MODEL_NOT_READY; không fake prediction |


Ví dụ body request/response thành công dưới đây vẫn là mô phỏng; score cao trong fixture chỉ đi tiếp Decision Engine, không tự cho phép AUTO_REPLY:

```json
{
  "messageId": "10000001-1111-4111-8111-000000000001",
  "text": "Shop có tai nghe Bluetooth dưới 300k không?",
  "modelVersionRequested": "fixture-only-v1"
}
```

```json
{
  "messageId": "10000001-1111-4111-8111-000000000001",
  "intent": "PRODUCT_SEARCH",
  "confidence": 0.94,
  "modelVersion": "fixture-only-v1",
  "processingMs": 12
}
```

Ví dụ error HTTP thật trong mock (không nhầm với timeout không có response):

```json
{
  "code": "MODEL_NOT_READY",
  "message": "Model chưa sẵn sàng dự đoán.",
  "requestId": "10000002-1111-4111-8111-000000000002",
  "details": {}
}
```

Ví dụ chỉ dẫn mock timeout — object này không phải body do ML Service trả:

```json
{
  "kind": "transport",
  "failure": "READ_TIMEOUT",
  "mockAction": "accept request, hold response beyond configured read timeout; do not send any HTTP response"
}
```

Negative fixture invalid-intent/invalid-schema cố ý không đạt PredictResponse; validation đúng phải xác nhận chúng **bị reject**, không sửa dữ liệu để tất cả body đều PASS. Version-mismatch có schema hợp lệ nhưng phải bị semantic check từ captured request/registry từ chối. Runtime mock server chưa được tạo/chạy.

## 10. Contract Test Scenarios

Tất cả kịch bản dưới đây là **NOT RUN** đối với ứng dụng. Expected response/behavior là oracle cho Bảo/Dũng tích hợp sau này; static schema checks không được báo thành test FastAPI/Java đã PASS. Có thể tái dùng 10 fixture và biến thể in-memory, không cần thêm file cho từng trường hợp.

| Test ID | Mục tiêu | Request/điều kiện đầu vào | Expected ML response | Expected Backend behavior | Pass criteria (chưa chạy) |
| --- | --- | --- | --- | --- | --- |
| ML-CT-01 | Request pinned hợp lệ | FX-01, message đã commit, registry assumption chỉ trong mock | 200 đúng schema/echo/version | Validate rồi tiếp Decision Engine, không dựa score đơn lẻ trả lời | ID/version không lệch; chưa auto-reply nếu facts/state chưa kiểm |
| ML-CT-02 | Optional version/alias | Omit modelVersionRequested hoặc active, context vẫn capture expected version | 200 concrete actual version khi service ready | Đối chiếu concrete expected, không coi alias là artifact | Không chấp nhận response modelVersion=active; alias behavior chờ duyệt |
| ML-CT-03 | Thiếu messageId | Request bỏ messageId | 400 INVALID_REQUEST | Không nhận prediction; không retry nguyên lỗi caller | Không side effect prediction hoặc mất CUSTOMER |
| ML-CT-04 | Thiếu text | Request bỏ text | 400 INVALID_REQUEST | Safe path theo guard, fix contract | Không gọi inference với text null giả |
| ML-CT-05 | Empty text | text="" | 400 INVALID_REQUEST | Không chấp nhận request/result | Không fake OTHER/score=0 |
| ML-CT-06 | Whitespace-only | text chỉ space/tab/newline | 400 INVALID_REQUEST | Reject theo validation, không trim thành câu khác | Input nonblank rule nhất quán với BE-03 candidate |
| ML-CT-07 | Unicode tiếng Việt | Text có dấu, emoji, newline escape hợp lệ | 200 hoặc model result hợp lệ sau preprocessing đã duyệt | Giữ đúng text/correlation; không strip dấu ở Backend | UTF-8 không lỗi/mất ký tự; preprocessing train/inference thống nhất |
| ML-CT-08 | Text quá dài | 4001 Unicode scalars theo cap candidate | 400 TEXT_TOO_LONG | Không truncate rồi coi là prediction cho message gốc | Giới hạn vẫn Proposed D03-03/ML-D04 |
| ML-CT-09 | UUID/type sai | messageId không UUID hoặc text number/null | 400 INVALID_REQUEST | Không coerce/cập nhật target ID | Schema reject, không dùng client ID làm FK thật |
| ML-CT-10 | Credential/history không thuộc DTO | Thêm guestToken/password/history/role | 400 INVALID_REQUEST trong candidate | Không gửi trường này từ Backend; không log credential | additionalProperties=false, ranh giới trách nhiệm giữ nguyên |
| ML-CT-11 | Confidence âm | 200 body confidence=-0.01 | Response vi phạm contract | Reject, guarded fallback | Không persist/round thành 0 để qua CHECK |
| ML-CT-12 | Confidence >1 | 200 body confidence=1.01 | Response vi phạm contract | Reject, không auto-reply | Không clamp về 1 |
| ML-CT-13 | Confidence null | 200 body confidence=null | Response vi phạm contract | Reject, không coi low-confidence hợp lệ | Không INSERT NOT NULL bằng giá trị thay thế giả |
| ML-CT-14 | Confidence sai kiểu | 200 body confidence="0.94" hoặc true | Response vi phạm contract | Reject strict type, không coerce | JSON Schema number không chấp nhận bool/string |
| ML-CT-15 | NaN/Infinity/duplicate JSON key | Raw response chứa non-finite constant hoặc key confidence lặp | Invalid JSON/protocol | Strict parser reject; không log body | Không có file JSON fixture không chuẩn; raw fault mô tả/harness riêng |
| ML-CT-16 | Unknown/raw model label | FX-03 hoặc lower-case/__label__PRODUCT_SEARCH | 200 body sai dictionary | Reject, không Backend rename nhãn | Giữ đúng 6 labels, không thêm ORDER_STATUS |
| ML-CT-17 | Requested version unsupported | Concrete version không được service phục vụ | 404 UNSUPPORTED_MODEL_VERSION + MlError | Không auto-switch model; không retry cùng config vô hạn | Không giả model_versions hoặc gắn FK model khác |
| ML-CT-18 | Model chưa ready | FX-04 | 503 MODEL_NOT_READY | Retry chỉ eligible/budget; hết attempt guarded fallback | CUSTOMER vẫn có, không prediction giả |
| ML-CT-19 | Liveness/readiness | FX-10 và FX-09 | 503 UP/not-ready hoặc 200 UP/ready | Chỉ quan sát; không coi health là registry truth | Ready=>loaded/version, unloaded=>null; process chết không DOWN body giả |
| ML-CT-20 | Không active registry | Backend registry không có active row | Không gọi /predict | Safe path/NO_ACTIVE_MODEL theo guard | Không dùng health để tự insert active model |
| ML-CT-21 | Actual version chưa đăng ký | 200 concrete version không resolve registry | Schema có thể hợp lệ | Reject registry result, log tối thiểu | Không auto-register model/metrics |
| ML-CT-22 | Version mismatch | FX-05, requested/context v1 nhưng actual v2 | 200 schema-valid nhưng mismatch | Reject semantic mismatch, no retag | Không ghi v2 cho request pin v1 hoặc đổi request sau response |
| ML-CT-23 | Active switch trong inference | Dispatch capture A, sau đó registry/service chuyển B | Actual A hoặc B phải giữ trace thật | Áp policy rollout được duyệt; candidate không âm thầm accept mismatch | Policy còn Pending; không đánh dấu hot-swap race solved |
| ML-CT-24 | processingMs optional | 200 bỏ processingMs | PredictResponse vẫn hợp lệ | Không từ chối chỉ vì timing vắng mặt | Không biến optional thành required hoặc tự bịa duration |
| ML-CT-25 | processingMs không hợp lệ | processingMs âm/null/string/1.5 | Body vi phạm candidate schema | Reject contract field, log loại lỗi | Không dùng timing service thay client deadline/E2E measurement |
| ML-CT-26 | ML HTTP500 | 500 INFERENCE_FAILED/MlError | Actual HTTP error, không prediction | Không retry mặc định; guarded fallback | ACK CUSTOMER không rollback, không exception đến khách |
| ML-CT-27 | Connection refused | FX-08 | Không HTTP status/body | Retry hữu hạn nếu budget/state phù hợp | Không tạo JSON response giả; không mất tin |
| ML-CT-28 | Connect timeout | Mock không thiết lập kết nối trong deadline | Không HTTP response | Bounded retry/outer deadline; safe path | Attempt count/budget có trần, không lock DB khi chờ |
| ML-CT-29 | Read timeout | FX-07, giữ response quá read/total budget | Không response hoàn chỉnh | Đóng attempt cũ, bounded retry hoặc fallback | Response muộn không thắng finalization mới; không loop vô hạn |
| ML-CT-30 | Malformed JSON/content type | 200 text/html hoặc truncated JSON | Protocol failure | Không parse thành success; guarded fallback | Không raw HTML/body/stack trace trong client error/log |
| ML-CT-31 | Response sai schema | FX-06: confidence string, thiếu modelVersion | 200 nhưng không PredictResponse | Reject, không bù field bằng requested version | Negative fixture bị từ chối như kỳ vọng |
| ML-CT-32 | Duplicate worker/result | Hai worker cùng messageId/result hoặc prediction đã tồn tại | Có thể cùng 200 inference, không business effects từ ML | Final guard/unique/check và action atomic; worker còn lại no-op | Một prediction/effect được chấp nhận, không thêm Bot/seq/event |
| ML-CT-33 | Late result sau Agent claim | Giữ FX-01, Backend claim rồi release response | 200 có thể đúng schema | Final state không BOT_ACTIVE: suppress Bot/fallback mutation | Không BOT sau AGENT_ACTIVE theo thứ tự commit; audit policy rõ |
| ML-CT-34 | Late failure khi Agent/CLOSED | Timeout/error về sau state đổi | Lỗi transport/HTTP tùy fault | Không lùi AGENT_ACTIVE hoặc mở CLOSED | Giữ assignment/history, không tự handoff lại |
| ML-CT-35 | Echo/call correlation | Hai request khác ID trả đảo thứ tự hoặc body echo ID khác | 200 phải echo đúng request của HTTP call | Kiểm captured context; mismatch reject, không retarget row | Không lưu result A vào message B |
| ML-CT-36 | Score thấp hợp lệ | FX-02, thresholdMockOnly=0.8 | 200 confidence=0.2 hợp lệ | Safe low-confidence path nếu còn BOT_ACTIVE | Không gọi low score là schema error; ngưỡng mock không thành ngưỡng chính thức |
| ML-CT-37 | Boundary/hard rule override | Mock score 0,1 hoặc bằng threshold; HUMAN_SUPPORT/đơn riêng score cao | Score 0/1 hợp lệ nếu numeric/finite | Threshold chỉ một gate; hard rule vẫn handoff | Không AUTO_REPLY chỉ nhờ confidence=1 hoặc intent ngẫu nhiên |
| ML-CT-38 | Precision NUMERIC(6,5) | Raw score nhiều decimal gần threshold mock | 200 raw score hợp lệ | So gate raw trước round theo policy được duyệt; decision lưu thật | Không tái quyết định bằng DB rounded score; audit/rounding Pending |
| ML-CT-39 | HTTP non2xx/gateway/auth/redirect | 503 HTML, 422 default FastAPI, 401/403, 429, 302 | Status/error thật có thể khác envelope | Không success; retry class/budget đúng, không follow host/forward secret | Không nói service hiện có đã tương thích; không lộ raw body |
| ML-CT-40 | P1 return ABA / durable audit gap | Job từ lượt Bot cũ, handoff/claim rồi return P1 | 200 valid cũ không chứng minh job mới | Cần fence/invalidation policy trước P1; skipped audit không gán decision giả | Không tuyên bố status-only đủ hoặc schema có SKIPPED khi chưa có |


## 11. Open Questions and Decisions

Không có quyết định Pending từ BE-01/02/03 nào được tự chuyển sang Confirmed. Các mục do ML cần Bảo review với Dũng; source hiện chưa có implementation hoặc biên bản Bảo phê duyệt.

| ID | Quyết định | Candidate/điểm cần xác nhận | Owner | Trạng thái/tác động |
| --- | --- | --- | --- | --- |
| ML-D01 | Route và response echo | /predict vs /internal/ml/predict; candidate thêm required messageId echo so với ví dụ 4 field SRS | Bảo + Dũng | Pending; mismatch route/DTO sẽ chặn integration, không tự thêm alias hoặc sửa REST OpenAPI |
| ML-D02 | Dictionary/model mapping/preprocessing | Exact 6 labels, prefix __label__ chỉ map trong service; pipeline train/inference và reserved alias active | Bảo + Dương + Dũng | Pending mapping implementation; không thêm/đổi/xóa nhãn |
| ML-D03 | Internal auth/deployment/privacy | Origin/base URL, S2S X-Service-Key candidate, HTTPS/allowlist, không forward user credential, response-size/log policy | Dũng + Bảo | Pending; không coi internal path là đủ authorization |
| ML-D04 | Text limits/Unicode/timing/errors | 4000 theo BE-03 còn Proposed; UTF-8/newlines; processingMs optional scope; health 200/503 flags; 400 vs FastAPI422 | Bảo + Dũng + Trí Anh khi đổi input cap | Pending; không truncate hoặc tự sửa FastAPI |
| ML-D05 | Confidence/threshold/precision | Miền [0,1] confirmed; threshold từ validation, theo intent/version hay global, raw vs NUMERIC(6,5), rounding/audit | Bảo + Dũng | Pending; không threshold chính thức hoặc metrics giả |
| ML-D06 | Timeout/retry/capacity | Candidate connect200/read1200/total3000ms, max2attempts/backoff100ms; eligible statuses, cancellation/queue budget | Dũng + Bảo | Pending đo/config; không hard-code như SLA đã duyệt |
| ML-D07 | Fallback/clarify/handoff | ML lỗi/low score/OTHER, notice an toàn và tránh mutation khi Agent/CLOSED | Dũng + Bảo + Trí Anh/Dương | Pending nội dung/policy; giữ state guard và CUSTOMER commit confirmed |
| ML-D08 | Registry/persistence/traceability | Version thật/metadata/provenance, zero-active, actual mismatch, decision NOT NULL, audit valid late/failed attempt | Dũng + Bảo | Pending; không fake row/score/decision hoặc tự thêm enum/table |
| ML-D09 | Active rollout/duplicate/late fence | Pin version retry, model switch in-flight, atomic finalization/duplicate guard, old job sau P1 return | Dũng phối hợp Bảo | Pending cơ chế BE-20/25/46; không triển khai schema/fencing ở BE-04 |
| ML-D10 | Contract compatibility hiện có | Bảo cung cấp code/mock/schema thật; nhận fixture/schema candidate và review negative cases | Bảo + Dũng | Pending; hiện không thấy ML source để xác minh endpoint/service hoạt động |
| ML-D11 | Thuật toán và evaluation evidence | fastText/thư viện được giảng viên duyệt; artifact immutable, dataset hash/split/metrics thật và calibration nếu có | Bảo + Dương + nhóm/giảng viên | Pending; BE-04 không train hoặc tạo model giả |
| ML-D12 | Giới hạn ngoài ML contract | FAQ matching/subtopic/slots, Staff auth/return-close policy, REST decimal wire types tiếp tục BE-01/02/03 | Dũng và owner tương ứng | Pending giữ nguyên; không mở BE-05/BE-18 hoặc sửa tài liệu cũ |


Các mâu thuẫn cần giữ hiển thị: (1) service path SRS/lộ trình khác nhau; (2) response echo là bổ sung Proposed, không nói Bảo đã đồng ý; (3) prose lưu prediction trước decision không phù hợp NOT NULL, cần stage-in-memory rồi persist sau decision; (4) score raw có thể khác NUMERIC(6,5) lưu; (5) partial index chỉ at-most-one active; (6) schema chưa có SKIPPED/FAILED/processing generation/durable attempt audit. Tất cả đều được báo thay vì sửa migration, giấu lỗi bằng placeholder hoặc gọi mock thành implementation.

## 12. Acceptance Checklist

- [x] Kiểm tra Git feature/backend/remote/history và đọc sources/BE-01/02/03/OpenAPI; không thấy ML source hiện hành để xác minh.

- [x] Đối chiếu đúng 6 intent SRS/SQL, không tự rename/add/remove; có nghĩa/ví dụ/Backend action/auto-reply/clarify/handoff conditions.

- [x] Có GET /health và POST /predict với schema/types/required/nullability, correlation, status/errors và ranh giới auth nội bộ Proposed.

- [x] Phân biệt finite score với calibration/answer correctness, threshold Pending, model registry/version/precision/duplicate và zero-active cases.

- [x] Có error/retry/fallback matrix, outer budget hữu hạn, state-safe integration sequence và late/duplicate guards; CUSTOMER không rollback vì ML.

- [x] Tạo đúng 10 JSON mock fixtures có nhãn synthetic; timeout/connection failure là transport instruction không có HTTP body giả.

- [x] Có 40 contract test scenarios với expected ML/Backend/pass criteria; test ứng dụng đều NOT RUN.

- [x] Không sửa BE-01/02/03/README/OpenAPI/source/schema hoặc code ML/Frontend; không viết Java HTTP client/FastAPI/train/model artifact.

- [ ] Bảo/Dũng review và xác nhận các ML-D* Pending, cung cấp implementation/mock thật khi sẵn sàng; chưa có bằng chứng nên không đánh dấu đã phê duyệt.

### 12.1. Verification thực tế

| Kiểm tra | Kết quả đã chạy |
| --- | --- |
| Intent dictionary | PASS: exact 6 labels match SRS §3.2 and CHECK enums for predictions/FAQs/training examples; no renamed/new label. |
| JSON fixtures | PASS: 10 strict UTF-8 JSON files, unique fixture IDs, synthetic markers; 6 schema-valid HTTP bodies, 2 intentional schema-invalid bodies correctly rejected, 2 transport faults without fake HTTP status/body. |
| Documented schemas/examples | PASS: JSON Schema 2020-12 structural validation + format checker, all 5 fenced JSON blocks classified/checked; version-mismatch fixture is shape-valid but semantic-rejected; wrong echo rejected. |
| Boundary checks | PASS: 28 negative schema variants, 8 positive/Unicode/0/1/optional variants and 5 malformed/non-finite/duplicate-key JSON parser checks. NOT application tests. |
| Coverage/consistency | PASS: 12 required sections, 40 unique NOT RUN scenarios, 17 error cases, 12 Pending decisions; UUID/text cap align candidate BE-03; prior contracts and source hashes unchanged. |
| Markdown/Git | PASS: tables/fences/links/UTF-8 and git diff --check plus new-file whitespace checks; only ml-contract.md + 10 JSON fixtures eligible for commit. |
| Java/FastAPI/model/DB runtime | NOT RUN: no real /health or /predict called, no training/model artifact/registry seed, no runtime case PASS, no accuracy/latency measurements. Owner approval Pending. |


Validation tĩnh kiểm JSON/schema/negative expectation và nguồn; không chạy Java/FastAPI/model/DB, không đo accuracy/latency, không xác nhận các scenario runtime PASS. Fixture/version/score trong ví dụ không phải model artifact hoặc row registry được khởi tạo. Theo WBS, việc gọi được live service/review owner vẫn chưa có minh chứng và không được ghi là Done implementation.

Chỉ stage ml-contract.md và các JSON trong examples/ml của BE-04. Tạo đúng một commit `docs(backend): define machine learning integration contract`, push feature/backend theo quyền người dùng; không merge main, không thay Git history và dừng sau BE-04.
