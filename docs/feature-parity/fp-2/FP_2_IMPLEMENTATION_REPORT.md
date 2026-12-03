# FP.2 — Product Search, Facts & Inventory

2026-12-04T04:58:52+07:00. **Đạt các gate sản phẩm FP.1/FP.2** với giới hạn coverage ghi riêng bên dưới. Không phải chứng nhận toàn bộ AI hoặc mọi tình huống outage.

## Root cause

1.30 row stock_qty NULL trong khi180 canonical variants có quantity đầy đủ. AI đọc aggregate legacy nên HANDOFF REQUIRED_STOCK_UNKNOWN; Frontend tự cộng projection source tạo hai đường sự thật.
2.Lookup không mang catalog source vào ProductFacts; fact request/renderer chưa có material/description, NER tách “Mô” thành identity phụ. Color/size stock chỉ hỗ trợ exact pair.
3.Generic overview bỏ stock; prefix giá “thấp hơn/cao hơn” và single “từ” thiếu mapping strict LT/GT/GTE. Không có lỗi DB hay PhoBERT suy luận nào được giả định để thay số liệu.
4.Canonical queries bị threshold chặn dù yêu cầu facts có literal SKU đủ rõ. Đường đọc catalog có guard được bổ sung; raw inference/threshold giữ nguyên. Đây là ngoại lệ định tuyến business hẹp đối với LOW_CONFIDENCE cho literal SKU, không phải tăng confidence hoặc bỏ safety. Open-ended, ambiguous, unsupported và safety requests không được ép AUTO_REPLY.

## Source changes

| File | Thay đổi |
|---|---|
| product/FashionInventory.java | Read-only quantities/status, aggregates, validation projection |
| product/ProductFacts.java | Canonical total; material/description; row stock không chứng minh Fashion |
| product/ProductCatalogQuery.java | Lookup mang catalog_source, fail-closed khi invalid inventory |
| product/ProductCatalogService.java | Public/Admin dùng cùng inventory projection |
| product/AdminProductService.java | Guard trong row lock,409 khi stock/options mâu thuẫn |
| decision/ProductFactRequest.java,DecisionEngine.java,BotReplyRenderer.java | Name/SKU/category/price/material/description/colors/sizes/total/subsets/pair; disclose missing |
| decision/FashionSemanticResolver.java,BusinessAiDecisionProvider.java | Literal canonical facts có kiểm chứng, bỏ structural NER noise, overview đủ stock |
| slot/PriceExpressions.java | LT/GT synonyms và GTE “từ”; giữ range, boundary và ngữ cảnh tiền |
| frontend realChatApiClient.ts,DTO,Modal,Admin adapter | Dùng canonical projection, giữ null; checkout không coi unknown là available |

Giữ nguyên kiến trúc worker/transactions, authentication/authorization/ownership, Staff Workspace, queue pagination/realtime, Claim, idempotency và BOT silence. Không đổi WebSocket, không redesign UI hoặc sửa CSS, không đổi DB schema/ACL, seed, model hay dependencies. Legacy code checkout không bị đổi.

## Evidence và kết quả

- Backend1018/1018 unit tests; compile/package PASS. Frontend218/218 tests; typecheck/build Real PASS.
- Read-only854 traces thật:605 frozen cases +234 baseline/heldout AI.1 +3 identity negatives +12 final regression; không gọi đây là HTTP E2E.
- HTTP worker897 checks:663 business oracle checks +234 component/transport parity. Parity không thay thế business verdict của audit175.
- Product gates: Card30,Modal30,price30,total30,variant180,color60,size90,material30,description30,multi-fact30 và frozen filters46 đều PASS.
- Browser30 Card +30 Modal +5 fact questions; reload giữ130 messages. Modal14 ca ở1366×768,15 ca ở1920×1080,1 ca ở viewport mặc định. Inbox tự cập nhật, Claim và Live Chat hai chiều không F5 cũng đã chạy trên UI.
- Smoke trên JAR cuối: 4/4 BROWSER_PASS (FP-005/016/030 và bộ lọc “từ249000”). Tách riêng lượt này khỏi coverage 30 Card/30 Modal đã thực thi trước đó.
-12 câu mới đóng băng: **lần đầu11/12 (91,7%)**; phát hiện thiếu GTE single “từ”, đã sửa. Sau sửa12/12 là regression, không gọi là untouched held-out.
- PostgreSQL:30 products/180 variants giữ nguyên toàn bộ JSON facts so với oracle trước implementation. Không reset/seed/delete.

## Phạm vi nghiệm thu

Xem từng gate/method trong `FP_2_RUNTIME_EVIDENCE.json`. Malformed/null/duplicate fixtures chỉ pure tests. Không stop PostgreSQL/PhoBERT để tạo outage: dependency fail-closed TEST_PASS, outage runtime mới NOT_RUN. Browser dùng WebView, Chrome manual NOT_RUN. Không claim175/175: audit rộng còn20 FAIL và11 FEATURE_GAP ngoài phạm vi; các PASS cũ không regression.

Checkpoint FP.0 `a97e881`; FP.1 `c3ce1b3`; FP.2 chứa report này trong commit `fix(ai): unify fashion inventory and product fact resolution`. Không push/merge/tag mới. Dừng trước FP.3.
