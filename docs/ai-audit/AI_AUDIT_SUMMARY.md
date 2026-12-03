# AI Audit ATELIER 4 — 03/12/2026

Hệ thống **chưa đạt gate demo theo bộ yêu cầu mới**. Tập TC01–TC90 có 37 PASS, 42 FAIL và 11 FEATURE_GAP theo mục tiêu được cung cấp. Trong 77 ca P0 được gán trong matrix có 34 PASS, 42 FAIL, 1 FEATURE_GAP. Các nhãn là kết quả review nghiệp vụ, không phải việc request trả HTTP 200.

## Kết quả quan trọng

- 175 câu hỏi độc lập được thực thi qua FastAPI thật và REST Backend, đồng thời 175 trace read-only Spring cho slot/lookup/decision/renderer. Mỗi câu HTTP tạo phiên mới. TC80–83 được chạy thêm nhiều lượt thực sự, không dùng kết quả câu độc lập để tuyên bố hiểu context.
- 30 SKU hỏi giá đạt 25/30. Năm ca thất bại do PRODUCT entity chỉ còn FP. TC14 tổng quan FP-001 bị entity “phẩm” gây conflicting references. TC20 SKU thường bị model phân loại PROMOTION.
- Năm oracle giá từ FP-001 249000 đều PASS với “Tìm áo thun…”. Năm câu cùng giá dạng “Áo thun giá…” đều bị PRODUCT_REQUIRED. Không thể tuyên bố ngân sách đạt 100% theo toàn bộ diễn đạt.
- Biến thể cụ thể kiểm tra đúng tồn 0 và tồn dương. Tồn tổng sai vì product stock_qty NULL. TC39/40 tìm kết hợp thành công nhưng TC42 bị renderer/decision đòi đủ cặp khi chỉ cần lọc còn hàng.
- Yêu cầu người thật TC66–70 đạt 3/5. TC66 đã được tái hiện cả HTTP và Browser, không Handoff. Nhấn nút Gặp nhân viên vẫn chuyển WAITING_AGENT đúng.
- Bộ GEN độc lập đã đóng băng trước sửa đạt 7/20 theo review mục tiêu, 35%, dưới 90%. Chưa sửa code trong audit nên chưa có test leakage do tối ưu theo bộ này.
- Đối chiếu 67 product facts AUTO_REPLY thấy tên/giá khớp DB. Không phát hiện con số giá/tồn bịa ở các ca đã review, nhưng chưa chứng nhận toàn bộ phát biểu tự do là 0 hallucination. Customer Home còn cam kết chính sách chưa có căn cứ đầy đủ trong FAQ.
- 7/7 WORKSPACE và 17/17 AUTH/OWN/GUEST/STAFF/WS checks qua HTTP/STOMP thật PASS, gồm Customer identity, account switching, ownership, ADMIN bị chặn, race Claim, hai chiều, dedup và BOT không chen sau Claim. TC87 vẫn FAIL vì không có staff-events và khách mới ngoài page đầu 50.

## Sáu tầng và cách đọc bằng chứng

`AI_RUNTIME_EVIDENCE.json` lưu rawInference cho Tầng 1, java model/slots cho Tầng 2, snapshot cùng lookup evidence cho Tầng 3, decision/reason cho Tầng 4, renderer cho Tầng 5, HTTP history và QA/Auth/STOMP/Browser observations cho Tầng 6. Tra theo `id` trong JSON. Hai execution model/HTTP và component là riêng biệt. Không có log SQL statement/parameters hay reason worker gắn cùng HTTP request, đây là giới hạn observability đã nêu.

`AI_TEST_MATRIX.csv` có đủ 90 ca chính cùng 85 ca phụ và các cột theo 10 tiêu chí chất lượng. Các cột chưa có phép đo riêng theo từng ca ghi NOT_RUN hoặc mô tả giới hạn, không quy thành PASS. `status` đánh giá mục tiêu mới, `current_contract_status` giữ phân biệt TC61–63 HANDOFF đang đúng contract với mục tiêu nâng cấp FAQ. TC74–76 và context là feature gap, không mặc định regression. Expected ở ca phụ được đối chiếu trace và snapshot, oracle biên có expected/actual tập SKU riêng trong JSON.

## Kiểm thử và môi trường

Frontend 146/146, Backend 946/946 và Python integration contract 6/6 PASS. Frontend typecheck/build PASS. Bộ Java collector chỉ xác nhận thu trace hoàn tất, không có nghĩa các ca nghiệp vụ trong trace PASS. Regression Backend phải chạy ngoài sandbox để Mockito attach hoạt động. Lượt đầu thu DB bị credential file cũ ghi đè biến môi trường, đã chạy lại bằng credential có sẵn và thành công. Không báo các lỗi môi trường này là lỗi AI.

Runtime AI-down trên Backend QA riêng 8083 PASS, ACK và SYSTEM Handoff giữ nguyên lịch sử. AI timeout và DB lookup failure mới có unit test, **NOT_RUN** ở runtime fault injection. Test DB tích hợp của repo đòi disposable database nên không áp dụng lên DB demo hiện hành. Không phá kết nối dịch vụ người dùng để dựng lỗi.

FastAPI 8000 chạy python/uvicorn, Backend 8080/8081 là Spring local,phobert, Browser preview 5176 dùng Backend jar 8082. Model artifact local joint_model.pt có epoch 8 được Python contract test kiểm tra, modelVersion HTTP phobert-joint-v1. Dịch vụ hiện hành không cung cấp build SHA endpoint. Xem baseline comparison về mức chắc chắn của nguồn build.

Browser đã kiểm tra Staff đăng nhập, Guest REAL, TC66 và nút handoff, rồi tìm khách mới trên Inbox. Guest và Staff tách host loopback. Guest WebSocket đang connecting trong lần quan sát này, không nhận là STOMP PASS cho Browser. API/STOMP QA riêng CONNECTED và kiểm tra quyền thành công. Browser Customer đăng nhập và Admin CRUD không được chạy lại toàn bộ ở lượt này, được bao phủ HTTP/regression và evidence GĐ7.2 trước đó. Browser không chạy lại toàn bộ 90 câu.

## Các tệp và lệnh tái hiện

Chỉ thêm collector test Java, scripts audit và tài liệu tại docs/ai-audit. Không đổi production, dependency, threshold, migration hoặc policy. Các collector HTTP tạo dữ liệu QA có định danh riêng và giữ nguyên dữ liệu hiện có. Đợt này không tự commit, merge hoặc push. Tệp tải dở có từ trước được giữ nguyên.

Chạy từ root workspace với cấu hình DB/AI local hiện có, không đưa credential vào tham số hoặc Git.

```powershell
ai/.venv/Scripts/python.exe backend/scripts/ai_audit_http.py --inputs docs/ai-audit/AI_AUDIT_INPUTS.json --output backend/target/ai-audit-http.json
ai/.venv/Scripts/python.exe backend/scripts/ai_audit_http.py --contexts --output backend/target/ai-audit-contexts.json
# Trong backend, đã có DB_URL/DB_USERNAME/DB_PASSWORD hợp lệ
$env:RUN_ATELIER_AI_AUDIT='true'
.\mvnw.cmd -o -B -ntp '-Dtest=AiAuditRuntimeIT' test
# Extra collector dùng AI_AUDIT_INPUT=target/ai-audit-extra-input.json
# và AI_AUDIT_OUTPUT=target/ai-audit-extra-layers.json
```

Input JSON phải được chép vào backend/target/ai-audit-cases.json từ bộ inputs đã đóng băng trước khi chạy Java collector. Hai script QA sẵn có được chạy bằng tài khoản demo giữ trong bộ nhớ, kết quả an toàn đã gộp vào evidence. Log không commit nằm trong backend/target/ai-audit-*.log và frontend/test-ai-audit.log. Bộ report assembler đọc các file kết quả target, các verdict là gold labels review tại checkpoint và cần review lại khi contract thay đổi.

Dừng ở báo cáo để Owner quyết định phạm vi sửa. Các P0 ưu tiên và nghiệm thu cụ thể nằm trong AI_IMPROVEMENT_PLAN.md.
