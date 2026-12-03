# Các vấn đề còn mở sau AI.1

## Tiêu chí còn thiếu và phạm vi tiếp theo

| Phạm vi | Ca | Trạng thái và bằng chứng |
| --- | --- | --- |
| Tồn kho tổng | TC14,16,38, VAR-03 | OPEN. stock_qty NULL vẫn chưa được tổng hợp từ biến thể. TC14 đã resolve đúng SKU và trả giá/màu/size nhưng chưa đủ expected tồn kho |
| Category summaries | TC12,13 | PARTIAL. Query đúng nhóm/all-fashion và liệt kê sản phẩm, chưa tạo phần giới thiệu các loại danh mục theo expected đầy đủ |
| Lọc còn hàng khác với số tồn một cặp | TC42, GEN-08 | OPEN. Lookup đúng nhưng decision còn đòi đủ màu/size cho requested stock fact |
| Size theo cơ thể và câu hỏi làm rõ | TC45,46,49, EXT-11 | OPEN. Chưa hỗ trợ đầy đủ số đo 1m70/cân và yêu cầu xác minh số đo bất thường, renderer no-fit còn chung chung |
| So sánh đầy đủ | TC50–54 | OPEN. Việc chuẩn hóa SKU đã cải thiện reference nhưng requested facts/renderer so sánh vẫn chưa đủ |
| Giao tiếp/capabilities | TC03–05 | OPEN. Template chào hỏi chưa đáp riêng cảm ơn, tạm biệt và câu hỏi về khả năng hỗ trợ |
| FAQ | TC57,59,60 | OPEN/FEATURE_GAP. Không bổ sung policy mới hoặc thay dữ liệu. Vùng giao chưa có policy xác nhận, câu đổi size/kiểm hàng chưa match đầy đủ |
| Tự trả lời payment/promotion/order | TC61–63 | FEATURE_GAP theo mục tiêu mới, HANDOFF hiện hành tiếp tục đúng contract |
| Không dấu/viết tắt/giá gần đúng | TC74–76, GEN-02/11 | FEATURE_GAP hoặc FAIL theo baseline. Không nới giá và không đoán size để lấy kết quả |
| Hội thoại nhiều lượt | TC80–83 | FEATURE_GAP. Chưa tích lũy slot/context. Ownership/cách ly vẫn PASS |
| Queue tự cập nhật và backlog >50 | TC87 | OPEN. API có phân trang nhưng Inbox chỉ tải trang đầu và chưa có staff-events publication. Browser Claim phiên mới bị giới hạn bởi vấn đề này |
| Diễn đạt ngân sách khác | A1-HOLD-08, A1-V3-10 | OPEN. “mức chi” và “trong khoảng … đến …” chưa được hỗ trợ đầy đủ. Hỏi rõ thay vì bỏ giá |
| Confidence thấp | A1-HOLD-09, A1-V2-19 | Giữ policy hiện hành CLARIFY, chưa đạt toàn bộ expected tìm kiếm. Threshold không thay đổi |
| Câu điều kiện chưa có nhu cầu cụ thể | A1-HOLD-20 | Không Handoff nhưng phản hồi FAQ chưa phù hợp. Cần cải thiện relevance trong lượt sau |
| Nội dung policy trên Home | AUD-14 | OPEN từ audit, cần Owner duyệt và đồng bộ với FAQ |

## Giới hạn kiểm chứng

Chưa chạy full 175 ca qua Browser, fault injection runtime timeout/DB failure và build A/B cô lập. STOMP có evidence CONNECTED/ACL từ client thật, nhưng WebView Guest badge chưa đạt CONNECTED trong lần quan sát. Không quy các giới hạn này thành runtime PASS.

175 ca sau sửa đạt 136 PASS, 28 FAIL, 11 FEATURE_GAP. Bộ P0 tổng thể của audit vẫn còn lỗi. AI.1 đạt các gate riêng về SKU giá, danh mục, Human Handoff, oracle giá và regression đã thực thi. Đây chưa phải kết luận toàn bộ sản phẩm đủ demo theo gate 90 ca.

Các thay đổi AI.2, inventory aggregation, full comparison, size redesign, Staff Queue, FAQ policy, context và lifecycle cần được Owner duyệt riêng. Dừng triển khai sau checkpoint AI.1 để review.
