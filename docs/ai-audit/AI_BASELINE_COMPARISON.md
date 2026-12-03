# So sánh baseline và checkpoint

Baseline `integration/ai-chatbot` tại `0aa656a`. Checkpoint `feature/staff-workspace` tại `b0c1e44`. HEAD không đổi trong audit.

Đã chạy `git diff --exit-code 0aa656a b0c1e44 -- backend ai frontend/src/services frontend/src/components/ChatWidget.tsx`, exit 0. Vì vậy source PhoBERT, Slot Extraction, lookup, policy, renderer, API client và Guest chat giống nhau ở hai mốc. AUD-01..10 và AUD-13 tồn tại trong source baseline, không có thay đổi GĐ7.2 gây ra các nhánh logic này. AUD-11/12 cũng tồn tại trong publisher/API client của baseline. GĐ7.2 thêm UI Inbox nên backlog và thiếu đồng bộ trở nên dễ quan sát.

Đã thực thi collector Spring từ source hiện tại trên random port và DB thật, đồng thời HTTP trên Backend 8081. Cả hai thu kết quả tương ứng cho các lỗi chính. Backend 8082 dùng jar đóng gói lúc 11:10 ngày 03/12/2026 cho Browser 5176. Các dịch vụ không có endpoint build SHA nên không xác nhận độc lập commit được đóng gói chỉ từ HTTP. Phiên bản artifact/process đã đọc là evidence hỗ trợ, không thay thế build provenance.

Không dựng checkout baseline riêng. **NOT_RUN** đối với runtime A/B của hai build hoàn toàn cô lập và đo visual baseline. Kết luận nguồn gốc dựa vào diff module bằng 0, kèm runtime trace hiện tại. Chưa có bằng chứng regression AI do redesign.

Frontends 5173 và 5176 đang chạy Vite. `.env.local` có VITE_API_MODE=real, proxy file trỏ 8080, còn preview 5176 sử dụng Backend 8082 theo khởi động GĐ7.2. Browser Guest đã hiển thị REAL. Không in env chứa mật khẩu. Tiến trình hiện hành trên 8000,8080,8081,8082,5173,5176 được xác định trước audit và được giữ nguyên.
