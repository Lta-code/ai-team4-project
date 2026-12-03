# GĐ7.AI.1 — Human Handoff và Semantic Resolution

## Checkpoint và phạm vi

Audit được lưu riêng trong commit `6dce1cc`, xuất phát từ `b0c1e44`. Triển khai trên `feature/ai-business-improvement`. Các tệp trong `docs/ai-audit` giữ nguyên sau checkpoint. Evidence AI.1 nằm tại thư mục này. Chỉ triển khai AUD-01..05 và ngân sách ngầm rõ nghĩa.

## Nguyên nhân và thay đổi

| Vị trí source Backend | Thay đổi và tác dụng |
| --- | --- |
| `decision/SafetyOverrideRules.java` | Nhận diện các nhóm động từ liên hệ/trao đổi/chuyển người thật và ngừng trò chuyện Bot. Kiểm tra phủ định, chưa/đừng, lời người khác, câu điều kiện và phạm vi mệnh đề. Khiếu nại/personal case trực tiếp vẫn được ưu tiên |
| `decision/DecisionEngine.java` | Ngăn raw COMPLAINT biến câu phủ định yêu cầu người thật thành Handoff. Nhánh mới CLARIFY/HUMAN_SUPPORT_DECLINED có renderer tương ứng. Các kiểm tra model hợp lệ và failure được giữ ở policy hiện hành |
| `decision/FashionSemanticResolver.java` | Bước chuẩn hóa nghiệp vụ cho fashion demo. Dùng SKU từ câu gốc, tên/alias được xác minh trong DB, lọc entity nhiễu và overlap, phân biệt chi tiết/tìm kiếm/so sánh. Bổ sung nhóm danh mục, giới tính và ngân sách ngầm có điều kiện |
| `decision/BusinessAiDecisionProvider.java` | Gọi semantic resolution sau kiểm tra an toàn và trước lookup. PRODUCT_INFO và PRODUCT_RECOMMENDATION dùng cùng tìm kiếm khi criteria đủ. Query lỗi vẫn được ghi DATABASE_FAILURE. Các tiêu chí chưa hỗ trợ được hỏi rõ, không âm thầm bỏ để tìm kết quả |
| `decision/DecisionResult.java`, `decision/BotReplyRenderer.java` | Giữ `originalIntent` và bổ sung `effectiveIntent`. Renderer dùng intent nghiệp vụ. Thông tin sản phẩm rõ danh tính có thể trả giá/màu/size qua facts hiện có. Tồn kho tổng vẫn thuộc phần còn mở |
| `product/ProductLookupService.java`, `ProductCatalogQuery.java` | Đọc danh sách tên và alias active theo namespace fashion, tận dụng lookup reference hiện có. SQL bổ sung group/category và giới tính với named parameters |
| `slot/FashionCriteria.java`, `product/ProductLookupCriteria.java` | Bổ sung metadata group/gender với constructor tương thích caller cũ. Đồng nghĩa được chuẩn hóa theo danh mục. Giá vẫn dùng PriceExpressions/ProductPriceBounds hiện có |
| `decision/SemanticResolutionTest.java` trong test source | 36 ca component mới, bao gồm 10 danh mục × hai raw intent, phủ định/quote, raw COMPLAINT sai, SKU, alias/name conflict, implicit budget và số tiền incidental |
| `product/AiAuditRuntimeIT.java` trong test source | Thêm effective action và normalized business criteria vào trace mới. Baseline JSON đã commit không bị ghi lại |
| `backend/scripts/ai_1_report.py` | Kiểm tra oracle độc lập, so sánh 175 expected cũ, tạo CSV delta và JSON evidence |

Các đường dẫn Java trong bảng nằm dưới `backend/src/main/java/io/github/ltacode/aichatbot` hoặc `backend/src/test/java/io/github/ltacode/aichatbot` như đã chỉ rõ.

## Quyết định nghiệp vụ tối thiểu

Raw inference vẫn gồm intent, confidence, entities và modelVersion như audit. So sánh 175 raw model trace với checkpoint không có khác biệt. `originalIntent` là raw intent, `effectiveIntent` diễn đạt hành động được thực thi. PRODUCT_RECOMMENDATION tương ứng tìm sản phẩm, PRODUCT_INFO tương ứng xem chi tiết và PRODUCT_COMPARISON tiếp tục đi qua logic so sánh hiện có. Các filters Python vẫn được lưu trong raw HTTP evidence, còn Java criteria được trích riêng.

Worker giữ cơ chế precheck Human Handoff trước ML đã có từ baseline. Các câu yêu cầu rõ ràng có thể được chuyển Staff ngay mà không gọi model trong chính request đó. Raw inference cho các câu này được collector gọi độc lập để đối chiếu, không được gắn nhầm thành một ML call đã xảy ra trong worker.

Tên và alias được lấy từ products active, alias tại `attributes_json.source.aliases`. Tên đầy đủ được xác minh có thể thay thế NER bị cắt. SKU chỉ điều hướng tác vụ khi câu hỏi có ý nghĩa sản phẩm. Một SKU và tên thực sự xung đột được giữ thành hai reference để lookup trả Clarify. Nhiều SKU được giữ đầy đủ. Query tên/SKU cùng danh tính, tên/SKU xung đột và alias đã có HTTP thật tại A1-CONTRACT-01..03.

Giới tính dùng đúng `attributes_json.source.product.gender_target` với giá trị Nam, Nữ, Unisex. Filter khớp chính xác, không tự suy ra từ tên và không tự gộp Unisex vào Nam/Nữ. Chữ giới tính nằm trong tên sản phẩm đã được DB xác minh thuộc phần định danh. Giới tính ngoài tên mới thành filter. Tìm đồ thể thao nữ trả zero-result vì dữ liệu hiện có không có sản phẩm thỏa mãn.

Nhóm áo hiện gồm áo thun, sơ mi, polo, áo khoác và hoodie. Nhóm quần gồm jeans, kaki và short. Đây là ánh xạ trên taxonomy hiện tại. Danh mục đồ thể thao được tra cứu riêng vì chứa cả áo và quần. Renderer tiếp tục hiển thị tối đa năm sản phẩm và thông báo nếu chỉ hiện một phần.

Ngân sách ngầm được suy ra từ cách nói chủ thể có một số tiền, gắn với hành động mua/tìm/tư vấn rõ ràng. Chỉ đổi một AMOUNT_ONLY hợp lệ thành LTE và bỏ unresolved price tương ứng. Các số tiền học phí, tiền hoàn, đã mua/thanh toán và nhiều khoảng tiền không được chuyển thành max budget. Parser operator, đơn vị tiền và phép strict/inclusive cũ không đổi. Năm biên p−1/p/p+1/dưới p/dưới p+1 được đối chiếu giá DB FP-001 249000 VND, ở cả hai kiểu diễn đạt đã audit.

## Kết quả trước và sau

| Tập | Trước | Sau |
| --- | --- | --- |
| 175 ca matrix | 81 PASS / 83 FAIL / 11 FEATURE_GAP | 136 PASS / 28 FAIL / 11 FEATURE_GAP |
| 90 ca chính | 37 PASS / 42 FAIL / 11 FEATURE_GAP | 59 PASS / 20 FAIL / 11 FEATURE_GAP |
| SKU giá | 25/30 | 30/30 |
| 10 danh mục chuẩn | Các câu hỏi INFO thường bị chặn | 10/10 query đúng category, đối chiếu DB |
| TC66–70 | 3/5 | 5/5 |
| TC71–72 | Giữ AI | Tiếp tục giữ AI |
| GEN-01..20 đã biết | 7/20 | 15/20 |
| Oracle giá và tiêu chí kết hợp | Các kiểu câu có routing sai | 46/46 đối chiếu DB PASS |
| Backend regression | 946/946 | 982/982 |
| Frontend regression | 146/146 | 146/146 |
| Python contract | 6/6 | 6/6 |

55 ca chuyển từ FAIL sang PASS. Không có ca baseline PASS chuyển thành FAIL trong matrix đã review. Expected được sao chép nguyên văn từ matrix audit. Các cải thiện một phần như TC12/13 chỉ liệt kê sản phẩm và TC14 chưa có tồn tổng vẫn giữ FAIL theo expected đầy đủ. CSV chứa delta từng ca.

Nhóm giao tiếp còn 2/5, danh mục 6/8, thông tin sản phẩm 7/9, ngân sách 9/9, màu/size/tồn 6/7, kết hợp 4/5, size cơ thể 3/6 và so sánh 0/5 theo bộ TC chính. FAQ giữ 3 PASS/2 FAIL/1 FEATURE_GAP. Nhóm TC66–73 đạt 8/8. Các nhóm mở chi tiết nằm trong remaining defects.

## Runtime và độ độc lập

Đã thu 234 raw PhoBERT + Spring read-only trace và 234 HTTP session độc lập trên bản cuối. Các ca nhiều lượt TC80–83 được chạy riêng theo hội thoại. Snapshot sản phẩm/FAQ/model được đọc trực tiếp từ PostgreSQL. Oracle lấy SKU, giá, giới tính và cặp màu–size còn hàng từ snapshot DB, kiểm tra tập SKU thực sự hiển thị, không dùng extracted criteria làm oracle. Không có sản phẩm vượt ngân sách trong các ca oracle đã chạy.

Hai bộ diễn đạt 20 câu đầu lần lượt phát hiện phủ định “chưa” và raw COMPLAINT gây Handoff sai. Chúng đã trở thành dữ liệu chẩn đoán/regression, giữ cả response ban đầu trong JSON. Bản cuối đạt 17/20 và 19/20 khi replay hai bộ này. Các kết quả replay đó không được gọi là độc lập. Bộ cuối A1-V3-01..12 đóng băng bằng SHA256 trước thực thi, đạt 11/12. A1-V3-10 dùng “trong khoảng … đến …” còn hỏi lại. Đây là độ đúng nghiệp vụ trên tập nhỏ, không phải accuracy tổng thể PhoBERT.

Runtime Auth/Ownership/Staff/WS đạt 17/17, Staff Workspace 7/7 và Live Chat 10/10, tổng 34/34. Đã xác nhận Customer identity, account switching, ADMIN Claim/Reply 403, hai Staff Claim 200/409, quyền history, STOMP subscription ACL, hai chiều, idempotency và BOT không chen sau Claim. Guest TC66 sau Handoff được tìm thấy ở REST queue page 1 với pageSize 100.

Browser WebView tại 5177 xác nhận Guest REAL, category search, SKU thường, implicit budget và Handoff. Lượt cuối xác nhận raw-COMPLAINT phủ định giữ BOT_ACTIVE với phản hồi hỗ trợ AI, câu yêu cầu rõ ràng chuyển WAITING_AGENT. Staff đăng nhập route đúng. Guest WebSocket badge vẫn đang kết nối trong WebView nên chỉ client STOMP riêng có kết luận CONNECTED. Inbox chỉ tải 50 mục, không thấy phiên mới ở trang sau, vì vậy Browser Claim phiên mới chưa nghiệm thu trọn luồng. Điều này đã có từ audit và không được sửa trong AI.1.

## Lệnh và giới hạn

Đã chạy Maven offline `test`, collector opt-in `AiAuditRuntimeIT`, Vitest toàn bộ với `--minWorkers=1 --maxWorkers=2 --testTimeout=15000`, `npm run typecheck`, `npm run build`, Python unittest `test_integration_contract`, các script customer_auth_qa/staff_workspace_qa/business_e2e và `git diff --check`. Các lượt đỏ được giữ tại target/ai-1-*.log. Một test mới đã bắt được suffix “quần nào” trong category label, sau sửa cả suite đạt 982/982, không đổi expected test cũ.

Trace component và HTTP là hai execution riêng. API chưa cung cấp một distributed trace gồm SQL parameters/reason của worker gắn với HTTP request. Full 175-case Browser replay và fault injection runtime timeout/DB failure chưa chạy ở bản cuối. Unit regression tương ứng đã PASS. Backend QA 8084 chạy từ classpath compiled hiện tại, AI 8000, DB ai_chatbot_dev. Các dịch vụ demo cũ được giữ nguyên.

Preview nghiệm thu tại `http://127.0.0.1:5177/client4`. Khởi động lại từ source bằng cấu hình DB/ML local hợp lệ đã có trong terminal Backend.

```powershell
# Tại backend, sau khi dừng instance tương ứng trong terminal của bạn
.\mvnw.cmd -o -B -ntp spring-boot:run '-Dspring-boot.run.profiles=local,phobert'
# Tại frontend, proxy tới Backend đã khởi động
$env:VITE_API_MODE='real'
$env:VITE_PROXY_TARGET='http://127.0.0.1:8080'
npm run dev -- --port 5173 --strictPort
```

Nghiệm thu thủ công nên thử danh mục, SKU thường/hoa, tên và alias, giới tính, p−1/p/p+1, một câu yêu cầu người thật, một câu từ chối người thật và một lời trích dẫn. Dùng profile khác cho Customer và Staff. Tạm dùng API queue có phân trang để đối chiếu khách mới cho tới khi xử lý phần queue riêng.
