# Giai đoạn 3 — PhoBERT Business QA

Baseline `ac1130c`, branch `integration/phobert`, ngày 03/12/2026. Sáu lỗi đã sửa và nghiệm thu HTTP thật; Live Chat có credential do người vận hành chạy, sau đó đối chiếu PostgreSQL độc lập. **Browser NOT_RUN**. Không đổi checkpoint, threshold, phân quyền, WebSocket, UI/CSS hoặc dữ liệu sản phẩm.

## Root cause và trước/sau

| Bug | Phân loại và root cause | Trước → sau |
|---|---|---|
| AI-001 | Policy/renderer: `DecisionEngine.java:77` gộp lookup `NOT_FOUND` của Fashion vào thiếu slot, dù category và giá đã đủ. | “Cung cấp thêm thông tin” → thông báo chưa có kết quả theo tiêu chí, mời điều chỉnh; không nới ngân sách 9999 VND. |
| AI-002 | Extraction: NER thật trả `PRODUCT="Áo thun FP-001"`; term này chồng lên SKU lexical, bị đánh dấu overlapping references. `SlotExtractor.java:36`, `FashionCriteria.java:54`. | Hỏi lại mã → nhận đúng danh mục + SKU, trả FP-001 và giá DB 249000 VND. Chỉ tách cụm danh mục + mã đúng định dạng, không bỏ tên sản phẩm bất kỳ. |
| AI-003 | Policy: `PRODUCT_INFO` bắt buộc một product reference, lookup không cho danh mục + số đo; renderer cũng ép exact identity. `SlotExtractor.java:144`, `BusinessAiDecisionProvider.java:44`, `DecisionEngine.java:167`. | Đã có 170cm/65kg vẫn hỏi lại → tra size chart từng sản phẩm, gợi ý L tham khảo; không cam kết vừa. Số đo thiếu chỉ hỏi phần thiếu; biên chart chồng lấn thì clarify. Giữ nguyên intent model trong prediction, chỉ chọn kiểu truy vấn phù hợp. |
| AI-004 | FAQ extraction: `FaqSubtopic.java:16` chưa nhận từ “mất” giữa “giao hàng” và “bao lâu”. Model intent/score đúng, SHIPPING_TIME active đã có. | Generic clarify → nguyên văn SHIPPING_TIME active (2–4 ngày minh họa). Không lấy nhầm phí ship hoặc tracking đơn. |
| AI-005 | Dữ liệu: RETURN_CONDITIONS active chứa hướng dẫn xử lý một đơn cụ thể. Renderer trả đúng DB nhưng nội dung không phải policy chung. | Hỏi mã đơn → policy ATELIER 4 **do người vận hành duyệt**: đổi trong 7 ngày, nguyên nhãn, chưa sử dụng. Lưu câu cũ inactive, không đụng FAQ khác; script chạy lại UPDATE 0/INSERT 0. Không bổ sung hoàn tiền/phí đổi. Trường hợp đơn cá nhân vẫn HANDOFF. |
| AI-006 | Demo scope + communication: “tai nghe” bị unsupported criteria → HANDOFF; chuyển state không có message nên Customer thấy im lặng. | Profile `phobert` khai báo rõ `fashion-only`; loại hàng nhận diện được ngoài phạm vi trả lời lịch sự. Lỗi DB/không có stock không bị quy thành ngoài danh mục. Handoff và lỗi AI tạo một notice **SYSTEM**, cùng transaction/sequence với chuyển WAITING_AGENT; replay không thêm notice, AGENT_ACTIVE/CLOSED không ghi thêm. BOT guard không sửa. |

Bằng chứng [trước sửa](evidence/phobert-business/before.json), [sau sửa qua HTTP](evidence/phobert-business/e2e.json), [toàn bộ trace](evidence/phobert-business/runtime.json). Raw confidence, PRODUCT/COLOR, Python filters, Java slots, business criteria, lookup facts, decision/reason và renderer đều có trong trace; state và message persistence nằm ở HTTP/DB snapshots. Không thêm log chứa nội dung khách vào production.

## Kết quả và cách đọc matrix

- **TEST_PASS:** 548 Backend targeted regression; 108 Frontend regression trong Mock Mode; 6 Python contract checks. Typecheck/Vite build, Backend package (skip executable repackage) và diff whitespace PASS. Fixture lời chào cũ được cập nhật theo policy mới; không xóa hoặc làm yếu kiểm tra retry/auth/state guard.
- **RUNTIME_PASS:** 10 HTTP core/baseline, gồm AI-001…006; 10 Live Chat API; 1 AI unavailable. Bản sửa chạy trên 8081, AI thật 8000; lỗi kết nối thử riêng 8082 → port không có AI, giữ service đang dùng. Customer vẫn được lưu, có SYSTEM thông báo và WAITING_AGENT, không prediction/BOT giả.
- **RUNTIME_PASS DB:** [prediction/FAQ/chart](evidence/phobert-business/database.json), [state/duplicate](evidence/phobert-business/state-database.json). Live conversation `10bf492e-5674-470f-8c8f-e69d206fabf3`: AGENT_ACTIVE, 2 CUSTOMER + 1 STAFF + 1 SYSTEM, 0 BOT, 0 prediction, 0 duplicate client IDs. ADMIN Claim 403, STAFF Claim 200, History 403 trước assignment/200 sau assignment. Hai chiều qua REST không cần F5; chưa kiểm UI polling trên browser.
- **Matrix nghiệp vụ:** 115 ca = 28 dùng analysis PhoBERT thật và 87 component dùng analysis synthetic tường minh để cô lập logic deterministic, cùng lookup PostgreSQL thật. Raw inference vẫn được lưu riêng; synthetic không được ghi prediction. Business 114 PASS / **1 FAIL** (`INT-09`, limitation dưới đây). 104 response checks PASS; 11 handoff ở component level ghi NOT_RUN_HANDOFF_NOTICE vì dừng trước state/persistence; thông báo thực tế được kiểm riêng qua E2E. Không đánh dấu cả matrix PASS chỉ vì JUnit không có mandatory failure.
- **Model sample:** 22 matched / **6 mismatched** khi đối chiếu intent + exact entity span của 28 ca. Đây không phải accuracy tổng thể, không phải evaluation dataset và confidence không phải accuracy. 87 synthetic component cases không tính vào chất lượng model.
- **NOT_RUN:** browser rendering/polling, race Claim giữa hai HTTP request đồng thời trên browser. Guard/race deterministic được regression; Claim và chống BOT khi AI bật đã có HTTP + DB evidence. IT fixture dành cho database test riêng không chạy destructive trên database demo.

[Matrix có ID, mục tiêu, precondition, input, expected, actual và status](evidence/phobert-business/matrix.csv). [Manifest](evidence/phobert-business/manifest.json) ghi số liệu và SHA256 của evidence. Các ca cùng input ở component/E2E là kiểm hai tầng, không tính là hai tình huống model độc lập.

Bao phủ equivalence classes, biên giá/confidence/chart, decision table, state transitions và robustness: INT-01…12, NER-01…10, FLT-01…12, SRC-01…10, COD-01…06, PRC-01…10, VAR-01…08, SIZ-01…08, SHP-01…05, RET-01…05, NON-01…05, DOM-01…06, CNF-01…06, HOF-01…06, LIVE-01…10. Tái sử dụng `FaqMatchingServiceTest` cho missing/inactive/unusable/duplicate FAQ và query failure; `FashionProductFactsTest` cho chart thiếu và biên range; `BotReplyPersistenceTest` cho state suppression. Test không tạm sửa stock/FAQ/chart thật để tạo tình huống.

## Model limitations còn giữ lại

| Case | Raw result và tác động |
|---|---|
| INT-09 | “Có khuyến mãi không?” → PRODUCT_INFO, confidence cao; hệ thống CLARIFY thay vì HANDOFF mong đợi. **FAIL/P2**, không bịa ưu đãi. PROMOTION synthetic đi HANDOFF đúng; không ép nhãn hoặc hạ threshold để che lỗi. |
| INT-10 | Khiếu nại → RETURN_REFUND; safety override vẫn HANDOFF, có notice. |
| INT-11 | Gibberish → PRODUCT_INFO thay vì FALLBACK; không có product reference nên clarify, không bịa sản phẩm. |
| NER-05 | SKU FP-002 không có NER entity; Java lexical SKU vẫn tra đúng. |
| NER-06 | Gộp “Áo khoác đen” thay vì PRODUCT/COLOR tách; rule danh mục–màu xử lý downstream. Ghi mismatch exact span, không quy thành model đã đúng. |
| NER-10 | Không dấu → intent/span chưa đúng; giữ clarify/handoff an toàn. Không transliterate sang một sản phẩm/màu do phỏng đoán. |

Mã biến thể chưa có direct lookup contract: yêu cầu mã sản phẩm, không tự chuyển sang sản phẩm khác. Không có P0/P1 còn mở trong sáu lỗi và các luồng demo bắt buộc đã chạy; các limitation P2 và browser NOT_RUN ở trên được giữ công khai.

## Files và chạy lại

Source: `decision/{BusinessAiDecisionProvider,DecisionEngine,DecisionResult,BotReplyRenderer,DecisionProviderConfiguration}.java`, `slot/{SlotExtractor,FashionCriteria}.java`, `faq/FaqSubtopic.java`, `handoff/InternalHandoffService.java`, `application-phobert.yml`. Không thay staff/auth, `BotReplyPersistence` guard hay Frontend source.

QA: `PhobertBusinessPolicyTest`, `PhobertBusinessRuntimeIT`, `business-qa-cases.json`; cập nhật fixture/regression renderer, AI worker, handoff; `scripts/business_e2e.py`; script chuyển policy có guard `scripts/seed/stabilize-demo-return-faq.sql`. **Policy đã áp dụng theo xác nhận của người vận hành; không cần chạy lại seed.** Các chat tạo bởi E2E được giữ lại.

```powershell
# Từ backend, giữ DB_URL/DB_USERNAME/DB_PASSWORD local hiện có
$env:ML_SERVICE_BASE_URL='http://127.0.0.1:8000'
$env:AI_PROCESSING_ENABLED='true'
# Ctrl+C Backend 8080 cũ trong terminal của nó trước khi restart
$env:SERVER_PORT='8080'
.\mvnw.cmd -o -B -ntp spring-boot:run '-Dspring-boot.run.profiles=local,phobert'
```

AI/Python, frontend và dependencies không đổi, không cần cài hoặc tải lại. QA read-only opt-in: đặt `RUN_PHOBERT_BUSINESS_QA=true`, chạy Maven `-Dtest=PhobertBusinessRuntimeIT test`; bỏ biến này khỏi terminal khi xong. HTTP demo `..\ai\.venv\Scripts\python.exe scripts/business_e2e.py --base-url http://127.0.0.1:8080`. Thêm `--live-chat` để nhập STAFF/ADMIN credential tại terminal, không lưu vào evidence; tạo một chat mới. Lệnh frontend regression: `$env:VITE_API_MODE='mock'; npm test; npm run build` trong terminal test riêng.

## Browser checklist — NOT_RUN

- Mở chat mới, thử 6 input lỗi và câu tìm áo đen size L dưới 300k; xem reply, đúng giá/size và không generic sai ngữ cảnh.
- Gặp nhân viên/AI unavailable: thấy thông báo SYSTEM và trạng thái chờ; replay không trùng thông báo.
- STAFF Claim rồi trao đổi hai chiều, chờ nhiều chu kỳ polling; không BOT chen vào, không trùng message. ADMIN vẫn không được Claim.
- Policy chung không hỏi mã đơn; yêu cầu cho một đơn cụ thể chuyển tiếp phù hợp. Không thể hiện điều kiện hoàn tiền/phí chưa được duyệt.
