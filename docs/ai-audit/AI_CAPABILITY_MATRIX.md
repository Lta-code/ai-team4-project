# Năng lực AI tại checkpoint b0c1e44

| Nhóm | Mức thực tế | Bằng chứng |
| --- | --- | --- |
| Chào hỏi | Có, cùng template cho chào/cảm ơn/tạm biệt, thiếu capabilities reply | TC01–05 |
| Tìm danh mục | Một phần, RECOMMENDATION hoạt động; INFO thường bị PRODUCT_REQUIRED | TC06–13 và 10 category probes |
| Giá theo SKU | 25/30 đúng trên câu giá, 5 ca NER overlap; SKU thường còn bị nhầm intent | SKU-FP-001..030, TC20 |
| Tổng quan/màu/size | Màu FP-001 đúng; tổng quan/size chưa ổn định | TC14–19 |
| Ngân sách | Operator rõ ràng đúng khi đi được đến query; lỗi routing theo diễn đạt | TC23–31, REPRO-03..08, EXT-03..07 |
| Biến thể | Cặp màu–size được kiểm tra cùng hàng, trả đúng tồn 0/7/10/17 trong các ca đã thử | TC34,35, VAR-01,02 |
| Tồn kho tổng | Sai đường xử lý stock_qty NULL, dù variants đủ dữ liệu | TC16,38, VAR-03 |
| Kết hợp bộ lọc | Một phần, AND category/color/size/price hoạt động TC39/40; lỗi category+color+available TC42 | Trace lookup và HTTP |
| Size theo cơ thể | Có bảng JSON DB, một số câu đúng, biên chồng lấn hỏi lại an toàn; số đo bất thường và diễn đạt 1m70/cân chưa tốt | TC44–49, EXT-09..11, VAR-05,06 |
| So sánh | Lookup hai SKU có thể đúng nhưng requested facts/NER chặn renderer | TC50–54 |
| Shipping/Return | Time, fee, return conditions hoạt động; thiếu vùng giao, đổi size/kiểm hàng chưa match | TC55–60 |
| Payment/Promotion/Order | HANDOFF theo contract hiện hành; tự trả policy là FEATURE_GAP | TC61–65 |
| Human Handoff | 3/5 ca khẳng định TC66–70 đúng; phủ định TC71/72 không Handoff | HTTP và Browser |
| Ngoài phạm vi | Tai nghe được giới thiệu phạm vi; Java bị Handoff sai | TC77–79 |
| Nhiều lượt | FEATURE_GAP, không truyền lịch sử/slot vào quyết định AI | TC80–83 và source AiProcessingService |
| Cách ly/Live Chat | HTTP ownership, Customer identity, Claim race, RBAC và hai chiều PASS trong tập đã chạy | TC84–90, 7 WORKSPACE + 17 AUTH/OWN/GUEST/STAFF/WS checks |
| Inbox tự cập nhật | FAIL, thiếu event và client chỉ tải 50 mục | TC87 |

## Dữ liệu đã kiểm tra

Snapshot PostgreSQL gồm products, faqs, model_versions. Có 30 sản phẩm FP với 180 biến thể và 60 alias nằm trong attributes_json.source.aliases, đủ 10 danh mục `ao_thun`, `ao_so_mi`, `ao_polo`, `ao_khoac`, `quan_jeans`, `quan_kaki`, `quan_short`, `vay`, `do_the_thao`, `hoodie`. Giá FP-001 thực tế 249000 VND, tổng tồn sáu biến thể 80, stock_qty cấp sản phẩm NULL. Các dòng điện tử cũ vẫn tồn tại trong DB. Public Catalog Browser trả 30 sản phẩm fashion. “Quần tây” trong ví dụ không phải category đang lưu, được kiểm tra thêm như diễn đạt ngoài tên chuẩn.

Size chart được lưu trong `attributes_json.fashion.sizes`, không phải bảng SQL riêng. FP-001 có M 161–166cm/54–60kg, L 166–171/60–66, XL 171–176/66–72. Biên 166cm/60kg chồng lấn, hệ thống hỏi lại chung chung và không cam kết một size. 300cm/5kg có category trả no-result, cần hỏi xác minh số đo.

Đã đọc toàn bộ 37 FAQ active trong snapshot. RETURN_CONDITIONS khớp policy Owner đã xác nhận. SHIPPING_TIME nêu rõ policy demo hư cấu 2–4 ngày. SHIPPING_FEE không xác nhận một con số. Nhiều FAQ điện tử cũ vẫn active, ví dụ STUDENT_LAPTOP, GAMING_LAPTOP, PHOTO_PHONE, SSD_UPGRADE, INSPECT_ON_DELIVERY. Không tự tắt hoặc ghi đè FAQ. Danh sách đầy đủ, nội dung và đánh dấu cần review nằm ở phần `databaseSnapshot.faqs` trong evidence.

FastAPI `/v1/analyze` trả modelVersion phobert-joint-v1, intent/confidence/entities và filters. Java MlAnalysis chỉ tiếp nhận intent/confidence/modelVersion/entities. Các filters Python không phải đầu vào trực tiếp của Java SlotExtractor. Vì vậy không thể lấy riêng filters Python đúng để kết luận Backend lọc đúng.

## Tiêu chí chất lượng câu trả lời

Correctness và Groundedness được kiểm tra bằng DB/FAQ, trong đó 67 product facts trả AUTO_REPLY có tên/giá khớp snapshot. Relevance, Completeness và Decision Accuracy thất bại ở các nhóm đã ghi trong defect register. Consistency thất bại khi đổi kiểu diễn đạt cùng nhu cầu. Context Awareness là FEATURE_GAP. Robustness được kiểm tra qua invalid/ambiguous slots, size biên, ngoài phạm vi và regression. Authorization được kiểm tra bằng credential demo thật. Readability được rà trên nội dung HTTP UTF-8 và hai câu Browser, có những template lịch sự nhưng hỏi sai nội dung. Chưa có chấm điểm mù độc lập của người dùng cho từng tiêu chí, không tạo điểm số thẩm mỹ hoặc accuracy giả.
