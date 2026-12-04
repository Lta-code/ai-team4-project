# FP.5 — Product advisory

Baseline `067f30d`, branch `feature/ai-product-intelligence`; integration đã chứa FP.3/4. Không sửa auth, worker lifecycle, persistence, ACL, migration hoặc Frontend renderer.

- `BodyMeasurements`: chỉ đọc đơn vị hoặc nhãn chiều cao/cân nặng; chuẩn hóa cm/kg, giữ decimal, từ chối số mâu thuẫn, âm, bất thường, range/đơn vị chưa hỗ trợ. Phạm vi tiếp nhận demo 100–220 cm /20–150 kg không phải giới hạn sinh học.
- `ProductAdvisory`: tra chart sẵn có của từng mẫu (fashion.sizes), do fashion_demo.py sinh với nhãn SYNTHETIC_DEMO_GUIDELINE. Hỗ trợ áo thun/polo/sơ mi; không extrapolate, không dùng chart áo cho quần. Ranges inclusive: giao nhau trả hai size; đối chiếu tồn theo size hoặc đúng màu-size, unknown khác0. Không đảm bảo vừa tuyệt đối.
- Comparison: resolve đúng hai identity qua resolver/lookup hiện hành; thiếu/unknown/duplicate/>2 hỏi lại. Giá/hiệu số, màu chung/riêng, số size, material/description/tồn từ cùng catalog evidence. Không subjective winner hoặc popularity giả.
- Exact lookup chạy trước. Alternative chỉ khi NOT_FOUND, category rõ, slots hợp lệ, không SKU/tên chưa xác minh. Một lần nới màu (giữ budget) hoặc một lần nới budget thông thường (giữ màu), không đổi category/gender/size. Budget tuyệt đối và must-have không nới. Chênh giá ≤min(20%,100000 VND). Lọc availability đúng scope; giá rồi SKU tie-break, max3. Text ghi rõ alternative và điều kiện khác biệt.
- Structured v1 giữ nguyên: content giải thích, max3 snapshots/actions tự đủ nghĩa. Không metadata song song, không sửa history cũ hoặc insert-only mapping. Renderer tái sử dụng cùng hàm tạo snapshot.

Ví dụ theo oracle baseline: 175cm/70kg áo thun → FP-001/FP-003 XL, disclaimer demo; FP-001 vs FP-002 → FP-002 rẻ hơn80000 VND; áo thun dưới150k → alternative169000 VND, vượt19000, không gọi exact. Giá thực luôn lấy DB.

Targeted: đầu81/82 (fixture Mockito restub gọi answer với null); fix1 sửa fixture bằng doReturn, bổ sung câu hỏi số size;85/85 PASS gồm33 ca FP.5 +52 baseline semantic/structured. Không xóa/nới assertions cũ. Full suite/HTTP/browser chưa thực hiện tại checkpoint này; kết quả final ghi tại FP_56_ACCEPTANCE_REPORT.md. Raw logs ignored tại backend/target/fp56.

Final correction: comparison đọc `source.product.gender_target` thay vì `gender`. Không sửa dữ liệu. Fix2 affected48/48 PASS (33 advisory+15 structured); HTTP gửi thành công, assertion QA phụ ban đầu so sánh sai hoa/thường (DB dùng Nam/Nữ), SELECT đúng reply và WebView seq6 xác nhận Nam/Nữ +chênh80000 +2cards. Không thêm vòng sửa production. Full1096/1096 trước đúng một thay đổi key này; affected48 sau key fix.

Source chính: BodyMeasurements.java:10; ProductAdvisory.java:23/33/77/129; BusinessAiDecisionProvider.java:35; BotReplyRenderer.java:72/89. Nội dung/ảnh/UI giữ baseline; label alternative nằm trong text cùng snapshot. Test policy/renderer không hạ threshold0.80, không sửa raw intent/confidence; nhánh grammar rõ chỉ chạy sau precheck safety và valid inference, không global confidence bypass.

Final coverage: bổ sung2 ca mới kiểm tra >3 candidates/tie stable khi đảo thứ tự và unknown/size0 dù total còn dương. Chỉ chạy2 ca mới,2/2 PASS; tổng35 ca FP.5 đã được thực thi. Không sửa production hoặc lặp class/full suite cho thay đổi test-only này.
