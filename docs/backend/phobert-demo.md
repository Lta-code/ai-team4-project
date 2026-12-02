# Chạy demo PhoBERT thật

Kết quả và response policy Giai đoạn 3: [Business QA](phobert-business-qa.md). Handoff hiện có thông báo SYSTEM bền vững, không phải BOT reply sau Claim. Chính sách đổi sản phẩm chung đã được người vận hành duyệt và lưu trong FAQ; không cần chạy lại seed cho task này.

Yêu cầu: PostgreSQL `ai_chatbot_dev`, 30 sản phẩm fashion đã seed, Python `ai/.venv` và checkpoint epoch 8 có sẵn. Không tải model, retrain hoặc đổi Live Chat.

## Chuẩn bị database một lần

Database phải có migration **V2__expand_prediction_intent_labels.sql**. V1 chỉ nhận 6 nhãn legacy, sẽ từ chối `GREETING` và các nhãn PhoBERT. Chạy Flyway bằng role migrator, không bằng runtime role:

```powershell
cd D:\Uet\Third_Year\AI\Project\ai-team4-integration\backend
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/ai_chatbot_dev'
$env:FLYWAY_USER='ai_chatbot_migrator'
$env:FLYWAY_PASSWORD=[System.Net.NetworkCredential]::new('', (Read-Host 'Mật khẩu migrator' -AsSecureString)).Password
.\mvnw.cmd -o -B -ntp spring-boot:run '-Dspring-boot.run.profiles=local,migration'
Remove-Item Env:FLYWAY_PASSWORD
```

Đăng ký artifact version bằng script idempotent, không bịa metrics/hash, không chuyển active model hay thay ACL:

```powershell
& 'C:\Program Files\PostgreSQL\17\bin\psql.exe' -X -W -h 127.0.0.1 -U postgres -d ai_chatbot_dev -f scripts/seed/register-phobert-demo.sql
```

Nếu thiếu FAQ `SHIPPING_TIME`, bổ sung duy nhất template hư cấu đã có trong seed fashion. Script bỏ qua mọi key đã tồn tại (kể cả inactive), không ghi đè chính sách khác:

```powershell
& 'C:\Program Files\PostgreSQL\17\bin\psql.exe' -X -W -h 127.0.0.1 -U ai_chatbot_app -d ai_chatbot_dev -f scripts/seed/seed-phobert-faq.sql
```

## Khởi động

Dừng tiến trình tương ứng bằng Ctrl+C trong terminal của nó trước khi restart. Giữ nguyên credential DB và cấu hình WebSocket/Vite hiện có.

```powershell
# Terminal AI, từ workspace
cd ai
.\.venv\Scripts\python.exe -m uvicorn app:app --host 127.0.0.1 --port 8000
```

Chờ `Application startup complete` (checkpoint đã nạp và warmup xong), sau đó:

```powershell
# Terminal Backend, từ workspace; DB_PASSWORD lấy từ môi trường local hiện có
cd backend
$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/ai_chatbot_dev'
$env:DB_USERNAME='ai_chatbot_app'
$env:SERVER_PORT='8080'
$env:ML_SERVICE_BASE_URL='http://127.0.0.1:8000'
$env:AI_PROCESSING_ENABLED='true'
.\mvnw.cmd -o -B -ntp spring-boot:run '-Dspring-boot.run.profiles=local,phobert'

# Terminal Frontend, từ workspace; giữ .env.local ở Real Mode
cd frontend
npm run dev
```

Profile `phobert` mới bật AI cho demo; defaults chung vẫn disabled. Connect timeout 500ms, read timeout 5s cho local CPU; model loading nằm trong startup, không nằm trong request đầu. Giữ admission budget/retry và guard BOT_ACTIVE có sẵn.

Đo local ngày 03/12/2026: tiến trình Python mới mất 10512 ms cho import + load + first forward (riêng load + forward 5012 ms); 4 forward warm: 45,93 / 32,86 / 32,62 / 22,84 ms. Đây là process cold, không phải disk cache cold.

## Kiểm thử

Từ `backend`, lệnh sau **tạo Guest sessions/messages demo mới**, không xóa dữ liệu, không in token. Có thể chỉ định cổng Backend kiểm thử riêng qua `--base-url`:

```powershell
..\ai\.venv\Scripts\python.exe scripts/phobert_smoke.py
```

Sau khi chủ động dừng AI của phiên kiểm thử, thêm `--ai-down --output target/phobert-ai-failure.json` để kiểm tra CUSTOMER được lưu và HANDOFF; khởi động AI lại sau đó.

Regression tập trung:

```powershell
.\mvnw.cmd -o -B -ntp '-Dtest=MlHttpClientTest,SlotExtractorTest,SlotInputTest,PredictionPersistenceServiceTest,DecisionThresholdTest,DecisionEngineTest,DecisionProviderCompositionTest,ProductLookupServiceTest,FashionProductFactsTest,BotReplyRendererTest,AiProcessingServiceTest,ProductCatalogControllerTest,FaqMatchingServiceTest' test
```

Python: trong `ai`, `.\.venv\Scripts\python.exe -m unittest test_integration_contract -v`. Frontend: trong `frontend`, `$env:VITE_API_MODE='mock'; npm test; npm run build` (chỉ ảnh hưởng terminal test, không đổi `.env.local`). Các test Real API tự cấu hình mock HTTP. Kết quả test không thay thế nghiệm thu trình duyệt.

Trình duyệt: mở chat mới, thử chào hỏi; “Tìm áo thun đen size L dưới 300k”; hỏi giá/tồn kho “Áo thun nam Regular Logo màu đen size L”; “Tìm áo thun cho người cao 175cm nặng 70kg”; hỏi giao hàng/đổi trả; gặp nhân viên rồi Claim và chat hai chiều. BOT phải xuất hiện qua polling không F5; sau Claim không có BOT chen vào. Thử tắt AI trong terminal của nó: CUSTOMER vẫn được lưu, lỗi AI chuyển HANDOFF an toàn.

## Phạm vi

Java SlotExtractor là nguồn lọc duy nhất; Python filters chỉ bổ trợ chẩn đoán. Không ép nhãn NER sai thành facts: thiếu/mơ hồ sẽ CLARIFY. Reply là template của DecisionEngine + PostgreSQL facts, không phải LLM. Màu/size phải đối chiếu cùng biến thể; recommendation cần stock > 0; hỏi tồn kho có thể trả 0. Các biến thể dataset demo có cùng giá trong mỗi sản phẩm.

History hiện trả BOT text thật và trạng thái. Contract history chưa có recommended-product IDs hoặc prediction metadata; không tự dựng cards hoặc AI Inspector từ dữ liệu mock. Prediction thật lưu ở `intent_predictions` cùng version registry. Mock Order tiếp tục độc lập; PAYMENT_INFO/PROMOTION/ORDER_STATUS giữ HANDOFF.

## Bằng chứng kiểm thử local 03/12/2026

- TEST_PASS: Backend ML/decision/slot/catalog/FAQ 478/478; BOT guard và Claim/History 46/46; Python 6/6 (đọc 11 nhãn checkpoint thật); Frontend regression Mock Mode 108/108, typecheck/Vite build, Backend package (skip executable repackage), diff whitespace.
- RUNTIME_PASS: Backend kiểm thử `8081` → PhoBERT mới `8001` → PostgreSQL demo thật. 10 kịch bản smoke PASS, thêm AI mất kết nối PASS. 9 prediction có version thật và quyết định đúng; yêu cầu gặp người thật bỏ qua inference. Nguyên văn FAQ, giá 249000 VND và stock đen/L = 17 đối chiếu trực tiếp PostgreSQL. Ví dụ conversation recommendation: `2010442c-454f-4423-84c2-eead49994d4c`, confidence lưu `0.99755`, bot chọn FP-001 dưới ngân sách.
- Registry/V2 do người vận hành chạy thành công; kiểm lại CHECK union 16 nhãn. Seed FAQ thiếu chạy lần đầu INSERT 1, lần hai INSERT 0. Không thay ACL, không sửa policy cũ. Các phiên Guest tạo bởi smoke được giữ lại, không xóa dữ liệu.
- NOT_RUN: nghiệm thu hiển thị browser, Claim thật với AI đang chạy và chat hai chiều trên browser; guard sau Claim đã có regression PASS. Một số câu NER vẫn có thể thiếu/sai span và đi CLARIFY, không ép thành facts. AI Inspector/card ở Real History chưa có metadata contract.
