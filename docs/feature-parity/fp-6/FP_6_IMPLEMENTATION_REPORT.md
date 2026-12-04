# FP.6 — FAQ & business support

Source: `BusinessSupport.java:18`, `FaqMatchingService.java:39/51`, `ProductLookupService.java:43`, `ProductCatalogQuery.java:25`; provider hook sau safety/valid inference. Không sửa model, raw intent/confidence hoặc threshold0.80.

- Read-only FAQ active là authority. DB thực có RETURN_CONDITIONS đã Owner duyệt: đổi7 ngày, nguyên nhãn, chưa dùng; SHIPPING_TIME có nhãn hư cấu2–4 ngày; SHIPPING_FEE phụ thuộc địa chỉ/phương thức, không phí cố định.
- Paraphrases shipping/fee/exchange được chuẩn hóa sang đúng key existing matcher, revalidate evidence bằng DecisionEngine. Không seed/reset/ghi đè FAQ.
- COD/PAYMENT_METHODS/CONTACT_SUPPORT dùng exact key dưới OTHER; FREE_SHIPPING dưới SHIPPING_POLICY; INSPECTION_PERMISSION dưới RETURN_POLICY. Chỉ active unique row đúng key, template usable mới trả answer nguyên vẹn. Missing/duplicate/invalid → chưa xác nhận, mời gặp nhân viên; DB failure giữ fail-closed handoff. Không nhầm checklist kiểm đồ điện tử INSPECT_ON_DELIVERY thành quyền mở hàng trước khi nhận. Các key mới chưa có policy trong DB Owner; chỉ fixtures kiểm tra nhánh verified, không tự tạo policy thật.
- Capability discovery chỉ liệt kê chức năng đã có; category discovery SELECT DISTINCT từ active canonical fashion products, không lấy3 cards đầu hoặc hardcode sự tồn tại của category.
- Thanks/farewell là câu độc lập exact grammar, không card/ngẫu nhiên/handoff hay tự đóng conversation. Câu thiếu loại áo hoặc chỉ Size L hỏi lại bằng text; không tạo action bỏ known constraints, không dialogue memory.
- Explicit human/personal order/complaint/ML failure và ownership vẫn thắng; product SKU/fact request giữ đường cũ. Negated human không tự handoff. General đổi size không đòi mã đơn; personal case không tự xác nhận điều kiện đổi.
- Structured v1/cards/actions hiện hữu được reuse hoàn toàn; không cần đổi Frontend source/CSS. Unknown policy là kết quả hợp lệ, không success giả.

Targeted141/141 PASS, gồm18 BusinessSupport +2 BusinessPolicy mới,33 FP.5,15 structured và73 FAQ baseline. Full/unit/HTTP/browser final xem acceptance report. Existing tests không sửa/xóa/disable/nới lỏng. Không migration hay DB/ACL change.

Giới hạn: trả lời theo active FAQ không đồng nghĩa triển khai ship calculation, COD backend, đổi trả hay tracking đơn; không làm những chức năng này. Home có marketing copy cũ về freeship/COD/kiểm hàng/hoàn tiền chưa có policy FAQ xác nhận tương ứng; giữ baseline UI theo scope, không coi đó là evidence để bot cam kết.
