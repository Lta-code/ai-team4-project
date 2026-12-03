# Ask AI — phân tích nguyên nhân trước khi sửa

## Source chain được xác minh

1. 5f17781:frontend/src/services/realChatApiClient.ts:75: normalizer giữ DB sku FP-xxx nhưng gán code từ source.product.product_id=Pxxx.
2. 5f17781:frontend/src/apps/StorefrontApp.tsx:82: câu từ Card dùng product.code; modal gọi cùng handler. 5f17781:frontend/src/components/storefront/ProductDetailModal.tsx:276 không truyền selectedColor/selectedSize.
3. 5f17781:frontend/src/components/ChatWidget.tsx:768: gửi text qua realChatApiClient tới REST, ACK lưu CUSTOMER; không giả BOT thành công.
4. 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/ai/AiProcessingService.java:144: worker precheck explicit human trước ML; prompt sản phẩm không khớp human request. PhoBERT trả model intent/confidence/NER.
5. 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/decision/FashionSemanticResolver.java:47: business resolution xác minh full name/aliases trong DB và xác định effective PRODUCT_INFO. Trên 30 full-name prompt, lookup RESOLVED đúng SKU dù legacy Pxxx không phải canonical SKU token. Pxxx standalone không được tự coi là alias đã hỗ trợ.
6. 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/decision/ProductFactRequest.java:9: cụm “còn hàng” thêm STOCK; “màu gì” thêm FASHION_COLORS. Trong prompt FP-004 đã chạy, requestedFacts thực tế là STOCK, FASHION_COLORS, FASHION_SIZES; không có lỗi thiếu size fact ở ca này. Những paraphrase khác chỉ được xem là hỗ trợ sau khi kiểm thử.
7. 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/decision/DecisionEngine.java:177: STOCK chỉ đạt nếu product.stockQty != null. 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/product/ProductCatalogQuery.java:305 đọc products.stock_qty; không cộng fashion variants.
8. 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/decision/DecisionEngine.java:146: khi thiếu stock => HANDOFF/REQUIRED_STOCK_UNKNOWN. Worker gọi InternalHandoffService với DECISION_REQUIRED_STOCK_UNKNOWN, transaction lưu WAITING_AGENT/audit/SYSTEM notice. Renderer không cố render HANDOFF: collector INVALID_EVIDENCE ở đây là expected terminal representation, không phải một lỗi renderer độc lập.

## Causal evidence

Main8080 Browser Card và modal FP-004 đều tái hiện Handoff, DB có audit đúng reason. Raw PRODUCT_INFO 0.997901201248169 ở prompt P004; counterfactual FP-004 raw PRODUCT_INFO 0.9977280497550964; effective PRODUCT_INFO, lookup RESOLVED/FP-004, requestedFacts STOCK + FASHION_COLORS + FASHION_SIZES trong cả hai execution read-only. Prediction của request Browser cũng PRODUCT_INFO/HANDOFF, audit DECISION_REQUIRED_STOCK_UNKNOWN. Read-only collector cùng source5f17781 với DB/PhoBERT thật chạy 30 prompt gốc và 30 counterfactual canonical. Identity cả hai tập đúng30/30; HANDOFF cả hai tập30/30 vì stock. Đây là evidence phủ nhận giả thuyết “chỉ thay code→sku sẽ hết Handoff”.

Legacy-code mismatch là lỗi hợp đồng định danh/UX và rủi ro route khi thiếu full name; **không phải nhánh Handoff trực tiếp trong 30 ca đã chạy**. Không quy lỗi cho threshold, NER hoặc WebSocket nếu không có trace chứng minh. Raw intent của `Thông tin FP-004` là ORDER_STATUS nhưng effective intent PRODUCT_INFO và trả đúng facts, cho thấy semantic layer đang có tác dụng.

## Oracle 30 sản phẩm

Tổng lấy từ mỗi unique canonical color/size pair đúng một lần. Snapshot source/fashion totals trùng nhau30/30, không cộng hai projection. products.stock_qty NULL cả30.

| Canonical SKU | Legacy source ID | Giá DB VND | Tổng variants DB | Ask gốc | Ask đổi SKU |
| --- | --- | ---: | ---: | --- | --- |
| FP-001 | P001 | 249000 | 80 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-002 | P002 | 169000 | 129 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-003 | P003 | 329000 | 121 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-004 | P004 | 499000 | 140 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-005 | P005 | 349000 | 137 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-006 | P006 | 499000 | 105 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-007 | P007 | 349000 | 135 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-008 | P008 | 399000 | 103 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-009 | P009 | 239000 | 136 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-010 | P010 | 449000 | 92 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-011 | P011 | 399000 | 72 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-012 | P012 | 749000 | 118 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-013 | P013 | 499000 | 94 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-014 | P014 | 599000 | 154 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-015 | P015 | 699000 | 131 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-016 | P016 | 599000 | 100 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-017 | P017 | 499000 | 156 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-018 | P018 | 599000 | 130 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-019 | P019 | 359000 | 194 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-020 | P020 | 429000 | 131 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-021 | P021 | 429000 | 71 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-022 | P022 | 399000 | 143 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-023 | P023 | 429000 | 128 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-024 | P024 | 149000 | 101 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-025 | P025 | 179000 | 99 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-026 | P026 | 129000 | 112 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-027 | P027 | 599000 | 151 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-028 | P028 | 449000 | 153 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-029 | P029 | 599000 | 114 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |
| FP-030 | P030 | 119000 | 0 | REQUIRED_STOCK_UNKNOWN | REQUIRED_STOCK_UNKNOWN |

PRICE-xxx30/30 AUTO_REPLY đúng giá. TOTAL-xxx30/30 HANDOFF/REQUIRED_STOCK_UNKNOWN, gồm FP-030 tổng0. Exact pair samples FP-001 đen/L17, FP-030 đen/L0 đúng; không suy ra mọi query tồn đều đúng từ hai sample này.

## Phương án nhỏ nhất để trình duyệt

- Dùng canonical sku trong mọi prompt; giữ code chỉ để provenance/legacy compatibility đã xác minh. Không đổi UUID, DB SKU hoặc tự map arbitrary Pxxx/variant SKU bằng regex.
- Modal truyền variant context đang chọn; câu tự đủ nghĩa như `FP-004 màu xanh nhạt size M còn bao nhiêu?`. Nếu không chọn variant, hỏi fact tổng phù hợp.
- Backend có một read-only validated inventory-facts function dùng canonical variants. Dữ liệu không đầy đủ/invalid/duplicate/overflow vẫn unknown; stock0 là xác định. Không lấy frontend totals làm authority, không nới auth hoặc đổi seed để che lỗi.
- Mở rộng asked facts/size paraphrase để câu hỏi thực sự được trả đầy đủ, giữ renderer grounded. Không bỏ STOCK khỏi câu hỏi để né lỗi và gọi đó là PASS.
- Giữ precheck human, complaint, outage safety, unsupported scope và no-BOT-after-Claim.

**Dependency gate:** FP.1 sửa riêng identity chưa thể đạt 30/30 Ask-complete. Owner cần duyệt dependency tồn tổng/fact tối thiểu thuộc FP.2, hoặc để gate FP.1 BLOCKED cho tới khi FP.2 hoàn tất. FP.0 không tự triển khai lựa chọn nào.

## Regression cần chạy ở phase được duyệt

30 Card prompts +30 modal generated variant prompts qua worker thật; current/full-name/canonical/verified legacy/ambiguous aliases; lowercase Unicode names; product disabled/unknown; data malformed; healthy dependencies giữ BOT_ACTIVE và đủ sizes/colors/stock. Exact inventory and price oracle lấy DB. Handoff explicit/negated, personal complaints/outage giữ đúng quyết định. Không sửa expected dựa trên output Mock.
