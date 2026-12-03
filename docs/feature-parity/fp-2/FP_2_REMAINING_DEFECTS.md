# FP.2 — Remaining defects / limits

Không còn lỗi mở trong các gate product identity/facts/inventory/filter đã nghiệm thu. Các điểm sau không được tính thành PASS hoặc mở rộng implementation:

- Outage HTTP mới đối với PostgreSQL/PhoBERT: NOT_RUN; giữ dịch vụ Owner. Unit dependency/safety regression PASS.
- Không đưa malformed stock fixture vào DB Owner; pure fixture coverage PASS. Không toggle activation sản phẩm thật để giả lập disabled.
- Browser kiểm tra WebView; nghiệm thu Chrome thủ công chưa thực hiện. Không tối ưu Mobile chuyên sâu.
- Admin variant CRUD/chỉnh stock theo pair chưa triển khai. Tổng/options đối nghịch bị409 có chủ đích; không silent success.
- Structured reply metadata/cards/quick replies mới, dialogue memory, advanced recommendation/fit/comparison, FAQ mở rộng thuộc phase sau.
- QA tạo hội thoại/tài khoản theo quyền đã cấp; không tự dọn/xóa dữ liệu. Manifest IDs giữ local, không commit.

Audit175 ngoài phạm vi còn các FAIL (giữ expected nguyên trạng):

- TC03: Giới thiệu khả năng hỗ trợ
- TC04: Đáp lời cảm ơn
- TC05: Đáp lời tạm biệt
- TC12: Giới thiệu danh mục quần
- TC13: Giới thiệu danh mục hiện có
- TC45: Tra bảng size polo 180cm/75kg, giải thích nếu không có size phù hợp
- TC46: Hiểu 1m70/65 cân và hỏi danh mục
- TC49: Xác minh số đo bất thường
- TC50: So sánh tổng quan hai SKU
- TC51: Chọn FP-002 rẻ hơn FP-001 theo DB
- TC52: So sánh màu hai SKU
- TC53: Hỏi SKU thứ hai
- TC54: Hỏi tiêu chí tốt hơn
- TC59: Áp dụng đúng policy đổi size đã có
- TC60: Chính sách kiểm hàng được xác minh
- GEN-11: Hỏi lại hoặc hiểu áo phông, không chuyển Staff vô lý
- GEN-13: Đáp lời cảm ơn
- GEN-17: Giải thích size chỉ tham khảo, không cam kết vừa
- CAT-08: Đáp đúng yêu cầu trong input, đối chiếu snapshot DB và biến thể cùng cặp
- EXT-11: Đáp đúng yêu cầu trong input, đối chiếu snapshot DB và biến thể cùng cặp

FEATURE_GAP: TC57, TC61, TC62, TC63, TC74, TC75, TC76, TC80, TC81, TC82, TC83.

Dừng FP.1 + FP.2; chờ Owner duyệt FP.3.
