# GĐ7.2 — Staff Workspace ATELIER 4

## Mục tiêu và baseline

Redesign riêng `/staff4` trên `feature/staff-workspace`, từ GĐ7.1 `0aa656a`. Staff có hai không gian làm việc là Hộp thư tư vấn và Đơn hàng. Role guard cũ của `InternalPortal` xác minh Bearer trước khi mở workspace. Customer và Admin vẫn đi qua các entry và giao diện hiện có.

## Design system và bố cục

| Thành phần | Thiết kế |
| --- | --- |
| Shell | Grid toàn viewport. Rail 68 px, topbar 64 px. Charcoal `#191816` cho điều hướng, champagne `#C8AB7D` cho mục hiện hành |
| Nội dung | Ivory `#F6F4EF`, trắng và `#FAF9F6`. Viền `#E6E2DA`. Segoe UI và system sans cho tiếng Việt |
| Hộp thư | Hàng chờ, một hội thoại đang xử lý của phiên, chat và hồ sơ. Queue, timeline và panel cuộn độc lập. Panel ngữ cảnh có thể thu gọn |
| Chat | Customer trái, Staff phải, AI và System phân loại bằng giao diện và nhãn. Nút Nhận xử lý trước khi mở lịch sử. Composer có Enter, Shift+Enter, bảo vệ IME và giữ draft khi lỗi |
| Đơn mô phỏng | Giỏ hàng của Customer tạo đơn bằng service hiện có. Staff tìm kiếm và lọc bảng, xem drawer và lưu trạng thái từ service trả về |
| Khả năng truy cập | Nút và vùng có nhãn, focus rõ, trạng thái có chữ/icon, `role=log` cho tin nhắn, native dialog giữ focus và nhận Escape. Đối chiếu các tiêu chí bàn phím và tương phản phù hợp, chưa audit WCAG toàn bộ. [WCAG 2.2](https://www.w3.org/TR/WCAG22/) |

## Kiến trúc và các file

- `frontend/src/apps/InternalPortal.tsx` chọn `StaffWorkspace` cho role STAFF đã được xác minh. Auth storage, role guards và logout vẫn dùng GĐ7.1.
- `frontend/src/apps/StaffWorkspace.tsx` cung cấp shell, chuyển trang và trạng thái kết nối. Nút QA Tools nằm trong rail, còn drawer nằm trực tiếp trong Workspace. Giữ hook chat mounted khi chuyển giữa hai trang.
- `frontend/src/components/staff/StaffInbox.tsx`, `StaffContextPanel.tsx`, `StaffUi.tsx` dùng DTO thật cho hàng chờ, Claim, timeline, profile và ngữ cảnh. CSS giới hạn bởi `.staff-workspace` tại `frontend/src/styles/staff-workspace.css`.
- `frontend/src/hooks/useStaffQueue.ts` bổ sung trạng thái lỗi hàng đợi và loading history cho UI. Scope Claim, dedup/sequence, REST polling 3 giây cho hội thoại đang xử lý và STOMP tiếp tục dùng cơ chế cũ.
- `frontend/src/components/staff/StaffOrders.tsx` dùng nguyên `orderApiClient`. Trang mô phỏng chuyển Staff đã xác minh sang actor fixture Staff của Mock Order khi UUID thật không tồn tại trong mock store. Actor này chỉ dùng cho cập nhật order mô phỏng trong trình duyệt.
- Regression nằm ở `StaffWorkspace.test.tsx`, `StaffOrders.test.tsx` và `InternalPortal.test.tsx`. Script `frontend/scripts/staff_workspace_qa.py` chạy HTTP/STOMP localhost và hỏi mật khẩu tại terminal ẩn.

## Kết quả và minh chứng

| Phạm vi | Kết quả |
| --- | --- |
| **IMPLEMENTED** | Shell, sidebar, topbar, inbox, pagination scope hiển thị đúng số hàng đã tải, composer, profile, metadata states và bảng/drawer đơn mô phỏng |
| **TEST_PASS** | Frontend regression 146/146, typecheck và Vite build. Hai lượt ở timeout mặc định 5 giây có timeout khi chạy đồng thời. File Admin chạy riêng đạt 7/7 ở timeout mặc định. Lượt toàn bộ dùng `--minWorkers=1 --maxWorkers=2 --testTimeout=15000` để phù hợp tải máy. Assertion và cấu hình test trong repo giữ nguyên |
| **RUNTIME_PASS** | 7/7 ca HTTP/STOMP trên Backend 8081, PostgreSQL và PhoBERT thật. Staff01 Claim/History và chat; Staff02 bị từ chối History/Reply/Subscribe trái quyền. Hai Staff Claim đồng thời nhận 200 và 409, chỉ người thắng đọc được history. Admin bị từ chối Claim/History/Reply. Customer nhận tin Staff, duplicate trả cùng message ID, BOT không chen vào sau Claim |
| **RUNTIME_PASS — Desktop** | STAFF01 và STAFF02 đăng nhập qua `/login`. Dùng Customer riêng và luồng thật: AI trả lời, handoff, tìm theo username, pre-Claim read-only, Claim, đúng hồ sơ, bốn loại tin nhắn, tin dài xuống dòng, hai chiều không F5. Đo 1366×768, 1920×1080 và 1366×680 sau phần thanh trình duyệt: document không tràn, nút Gửi nằm trong viewport. WebView xác nhận Admin vẫn thấy Product/FAQ và Staff logout/Back không mở lại workspace |
| **RUNTIME_PASS — Mock Order** | Tạo đơn QA COD qua Customer Portal, Staff lọc/tìm theo đơn, mở drawer, lưu trạng thái, Refresh và tra cứu Customer nhận trạng thái. Drawer focus nút Đóng khi mở, đóng bằng Escape. Đơn QA được thử ở cả 1366 và 1920 |
| **RUNTIME_PASS — QA Tools** | Staff02 mở panel trên WebView ở 1366×768 và 1920×1080. Drawer rộng 380 px, dùng `position: fixed` ở x=76 px, rail vẫn rộng 68 px và inbox giữ nguyên kích thước. Mở drawer focus nút Đóng. Escape và nút Đóng trả focus về rail. Reset Mock Data và replay vẫn disabled trong Real Mode. Ở viewport cao 460 px, drawer giữ nút Đóng trong màn hình và vùng nội dung có `overflow: auto` với 83 px nội dung vượt chiều cao khả dụng |
| **NOT_RUN** | Visual của hàng chờ thật hoàn toàn rỗng và lỗi tải/gửi trong WebView. DB đang có hàng chờ, không xóa dữ liệu để dựng cảnh. Empty, lỗi, loading, retry và draft được kiểm tra bằng Vitest |

File evidence HTTP/STOMP nằm ở `backend/target/staff-workspace-runtime.json`. Ảnh chat 1366 và drawer đơn hàng 1920 chỉ hiển thị dữ liệu QA trong kết quả chụp WebView của lượt nghiệm thu. Không có JPEG riêng trong Git. Không lặp 946 test Backend vì cây `backend` và `ai` không có diff.

QA Tools bị cắt vì drawer dùng kiểu `width: calc(100% - 48px)` của bộ công cụ dùng chung trong rail hẹp. Drawer nay đứng ngoài rail trong cây DOM. Kiểu CSS chỉ áp dụng cho Staff, đặt panel `fixed` cạnh rail với `z-index: 20` và giữ tiêu đề cùng nút Đóng ở đầu vùng cuộn.

## Giới hạn và phát hiện tách phạm vi

- Hàng chờ tìm trên trang đã tải. Trong lần handoff Browser, phiên Staff phải dùng **Làm mới hàng đợi** để thấy khách mới. REST polling hiện hữu vẫn cập nhật cuộc trò chuyện đã Claim mà không F5. Hội thoại đang xử lý không phục hồi sau F5 vì API hiện chưa cung cấp danh sách được gán.
- Real Mode chưa có đủ prediction metadata và Handoff Audit. Panel hiển thị trạng thái chưa cung cấp. Trả về AI và Kết thúc hội thoại hiện disabled, có giải thích.
- Mock Order có trường hợp bộ đếm cấp mã trùng đơn seed (quan sát với `DH101`). Drawer chọn bằng **ID**, chỉ cho sửa dòng mà service hiện tại thực sự chọn theo mã, đọc lại danh sách trước khi lưu và cập nhật đúng ID trả về. Dòng trùng mã khác vẫn xem được. Đề xuất xử lý bộ đếm/mã trùng riêng khi thay đổi nghiệp vụ Order.
- Tab kiểm thử Customer và Staff dùng hai host loopback tách cookie (`localhost` và `127.0.0.1`) khi chạy song song. Luồng checkout/Staff Orders dùng cùng origin để cùng dùng kho dữ liệu mô phỏng của trình duyệt.

## Khởi động và nghiệm thu lại

Preview đã kiểm tra: [Staff Workspace](http://127.0.0.1:5176/staff4) → `/login` → `/staff4`. Frontend 5176 proxy sang Backend 8082. Khi restart demo trên port chuẩn, dùng biến DB và FastAPI/PhoBERT đã có:

```powershell
# Terminal backend
$env:SERVER_PORT='8080'
.\mvnw.cmd -o -B -ntp spring-boot:run '-Dspring-boot.run.profiles=local,phobert'
# Terminal frontend
$env:VITE_API_MODE='real'
$env:VITE_PROXY_TARGET='http://127.0.0.1:8080'
npm run dev -- --port 5173 --strictPort
```

Từ workspace root, chạy `ai\.venv\Scripts\python.exe frontend/scripts/staff_workspace_qa.py --base-url http://127.0.0.1:8080` để tạo dữ liệu QA mới và kiểm tra hai Staff/Admin. Thực hiện đăng nhập, nhận hội thoại và gửi hai chiều trên Chrome. Tạo đơn COD demo riêng, thử filter, lưu, Escape và tra cứu lại trên Customer. Khi kiểm tra hai role cùng lúc, dùng Chrome profile riêng hoặc hai loopback origin đã khai báo cho Customer Auth và WebSocket.

## AI Usage Log

Codex hỗ trợ khảo sát contract, thiết kế bố cục, triển khai React/CSS, kiểm thử Vitest và xây script QA. Kết luận runtime lấy từ Spring Boot/PostgreSQL/PhoBERT thật và thao tác Desktop WebView. Các giá trị thiếu contract được hiển thị là chưa có dữ liệu. Mật khẩu chỉ nhập vào prompt QA ẩn hoặc form đăng nhập local.
