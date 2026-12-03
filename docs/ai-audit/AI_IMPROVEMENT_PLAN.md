# Kế hoạch cải thiện sau review

## Ưu tiên P0

1. Chốt các ca kiểm thử đã tái hiện làm regression. Giữ bộ GEN-01..20 riêng, được đóng băng trước sửa và không dùng nội dung của chúng để hardcode rule.
2. Xử lý yêu cầu người thật ở AUD-01, bao gồm phủ định, câu trích dẫn và chỉ muốn AI. Nghiệm thu 5/5 câu khẳng định TC66–70 và ca diễn đạt độc lập.
3. Chuẩn hóa slot/reference ở AUD-02..05. SKU hợp lệ ưu tiên, category search không phụ thuộc nhãn INFO/RECOMMENDATION. Tận dụng alias trong DB, xử lý gender chỉ khi có dữ liệu. Nghiệm thu 30/30 câu giá SKU, SKU thường, SKU không tồn tại, đủ 10 danh mục.
4. Giữ parser số và phép so sánh hiện có. Mở rộng implicit budget sau khi chốt semantics. Chạy lại oracle từ DB thật ở p−1/p/p+1 và dưới p/p+1, cả hai kiểu câu đã thử. Không mở rộng điều kiện khi zero-result.
5. Sửa tồn kho tổng và yêu cầu available theo biến thể ở AUD-06/07. Test 0 ở một cặp, cặp khác còn, hết toàn bộ, stock_qty NULL và variants thiếu. Không tính màu và size độc lập.
6. Bổ sung requested facts/renderer của tổng quan và so sánh. Hỏi đúng thông tin thiếu, xử lý size không khớp/biên chồng lấn, không cam kết vừa.
7. Sửa luồng cập nhật queue và giới hạn 50 mục. Test Guest và Customer sau Handoff, hai Staff race Claim, BOT không chen vào, account switching và ACL.
8. Owner duyệt FAQ còn thiếu/không phù hợp. Chỉ cập nhật dữ liệu được duyệt, giữ bản cũ inactive theo cách có truy vết. Đồng bộ Customer Home với chính sách đã xác nhận.

## P1 và điều kiện nghiệm thu

Thanh toán/COD/khuyến mãi tự động, hội thoại nhiều lượt, không dấu/viết tắt là nâng cấp. TC61–63 HANDOFF đang đúng contract. Context cần state theo conversation và ownership, không dùng bộ nhớ toàn cục chung. Chỉ xem xét retrain NER sau khi đánh giá riêng nhãn model và việc backend dùng nhãn đó. Chưa cần điều chỉnh threshold để xử lý các lỗi deterministic đã có bằng chứng.

Gate trước demo dùng toàn bộ matrix. P0 đạt 100%, 30 SKU giá đạt 100%, ngân sách và cặp biến thể đạt 100%, rõ yêu cầu gặp Staff đạt 100%, không phát hiện bịa dữ liệu/phân quyền sai, các chức năng cam kết đạt ít nhất 95%, GEN độc lập ít nhất 90%. Đóng mọi lỗi P0 trước kết luận đủ demo. Unit, direct component, HTTP và Browser có cột evidence riêng.

Cần bổ sung fault injection timeout và DB lookup failure ở môi trường cô lập. Không dùng script IT của repo vốn yêu cầu disposable DB lên ai_chatbot_dev. Unit test hiện tại đã bao phủ timeout và DATABASE_FAILURE, nhưng chưa đủ chứng nhận runtime các tình huống đó.

Đây là kế hoạch để Owner review. Audit chưa áp dụng bản sửa production, migration, policy hoặc retrain.
