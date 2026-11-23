# AI Chatbot – Hỗ trợ tư vấn và chăm sóc khách hàng trên Website

Dự án học phần **Trí tuệ nhân tạo – Application Track** của nhóm 4, hướng tới xây dựng website bán hàng giả lập có tích hợp chatbot hỗ trợ khách hàng bằng tiếng Việt.

Chatbot dự kiến sử dụng Machine Learning để phân loại ý định của khách hàng. Backend sẽ kết hợp kết quả phân loại với dữ liệu sản phẩm, FAQ và quy tắc nghiệp vụ để tạo phản hồi có kiểm soát; khi chưa đủ thông tin, hệ thống yêu cầu làm rõ hoặc chuyển hội thoại cho nhân viên.

**Repository:** [Lta-code/ai-team4-project](https://github.com/Lta-code/ai-team4-project)

## 1. Trạng thái dự án

Repository hiện ở giai đoạn hoàn thiện tài liệu tổng quan trước khi triển khai Backend. Các chức năng và kiến trúc bên dưới là kế hoạch, chưa phải khả năng đã hoạt động.

| Trạng thái | Nội dung | Bằng chứng / giới hạn |
| --- | --- | --- |
| Đã triển khai | Repository Git và tệp README ban đầu | `main` hiện chỉ có `README.md`; chưa có mã nguồn ứng dụng |
| Đang phát triển | Tài liệu tổng quan dự án trong README này | Đang soạn để review trên nhánh `docs/project-readme` |
| Dự kiến | Backend, Frontend, ML Service, dữ liệu, kiểm thử và tích hợp | Chưa có mã nguồn, cấu hình build/chạy, migration, dataset hoặc mô hình trong nhánh đang kiểm tra |

Chưa có chức năng phần mềm nào được xác nhận đã triển khai hoặc kiểm thử. Trạng thái cần được cập nhật theo bằng chứng thực tế khi các thay đổi được tích hợp.

## 2. Bài toán và mục tiêu

Trong bối cảnh bán hàng trực tuyến, khách hàng thường cần thông tin về sản phẩm và câu trả lời cho các câu hỏi lặp lại. Việc phụ thuộc hoàn toàn vào phản hồi thủ công có thể khiến khách phải chờ và làm tăng khối lượng công việc của nhân viên.

Dự án hướng tới:

- Hỗ trợ khách hàng tra cứu thông tin bằng hội thoại tiếng Việt ngay trên website.
- Tự động xử lý các ý định thuộc phạm vi dữ liệu và quy tắc đã thống nhất.
- Lưu trữ hội thoại để khách hàng và nhân viên theo dõi ngữ cảnh trao đổi.
- Cho phép nhân viên tiếp quản khi chatbot không thể trả lời phù hợp.
- Vận dụng quy trình Software Engineering và đánh giá mô hình ML bằng dữ liệu, kết quả thực nghiệm có thể kiểm chứng.

## 3. Phạm vi hệ thống

### Trong phạm vi dự kiến

- Website bán hàng giả lập và Chat Widget cho khách truy cập.
- Phiên trò chuyện, tin nhắn và lịch sử hội thoại.
- Phân loại ý định bằng ML, tra cứu sản phẩm/FAQ và phản hồi theo quy tắc.
- Yêu cầu làm rõ và chuyển hội thoại cho nhân viên.
- Giao diện nhân viên tiếp quản và trả lời khách hàng.
- Quản trị dữ liệu sản phẩm và FAQ.
- REST API và WebSocket/STOMP phục vụ trao đổi, đồng bộ tin nhắn.

### Ngoài phạm vi

- Thanh toán và xử lý đơn hàng thật.
- Tích hợp Shopee hoặc nền tảng thương mại điện tử bên ngoài.
- Tự động dùng LLM để sinh câu trả lời.

## 4. Chức năng chính dự kiến

| Nhóm người dùng | Chức năng | Trạng thái |
| --- | --- | --- |
| Khách truy cập | Tạo phiên trò chuyện, gửi tin nhắn và xem lịch sử hội thoại | Dự kiến |
| Khách truy cập | Nhận tư vấn từ dữ liệu sản phẩm và FAQ phù hợp với ý định | Dự kiến |
| Khách truy cập | Bổ sung thông tin khi chatbot yêu cầu làm rõ hoặc trao đổi với nhân viên | Dự kiến |
| Nhân viên | Tiếp quản hội thoại và phản hồi khách hàng | Dự kiến |
| Quản trị viên | Quản lý sản phẩm và FAQ | Dự kiến |
| Hệ thống | Lưu trữ hội thoại và đồng bộ tin nhắn qua REST API, WebSocket/STOMP | Dự kiến |

Chi tiết quyền truy cập, vòng đời hội thoại, API và schema cần được đối chiếu với tài liệu đặc tả trước khi triển khai.

## 5. Vai trò AI/ML

ML đảm nhiệm **phân loại ý định của tin nhắn tiếng Việt**, làm đầu vào cho quyết định xử lý của Backend. fastText là phương án dự kiến, còn phụ thuộc quyết định cuối cùng của nhóm và giảng viên.

- **Đầu vào dự kiến:** nội dung tin nhắn khách hàng.
- **Đầu ra dự kiến:** nhãn ý định và thông tin độ tin cậy theo hợp đồng tích hợp được nhóm thống nhất.
- **Trách nhiệm Backend:** kiểm tra kết quả phân loại, tra cứu dữ liệu được phép sử dụng, áp dụng quy tắc phản hồi và xử lý trường hợp cần làm rõ/chuyển nhân viên.
- **Trách nhiệm đánh giá:** chuẩn bị dữ liệu, huấn luyện và đánh giá mô hình bằng quy trình có thể tái lập; chỉ công bố chỉ số khi có kết quả thực nghiệm thực tế.

Danh sách ý định, cách chia dữ liệu, chỉ số đánh giá, ngưỡng độ tin cậy và hợp đồng Backend–ML chưa được xác nhận trong workspace hiện tại. README không đặt ra các giá trị mặc định cho những quyết định này.

## 6. Kiến trúc và luồng xử lý dự kiến

Backend định hướng **Modular Monolith**: một ứng dụng Spring Boot, tổ chức theo các trách nhiệm nghiệp vụ rõ ràng. ML Service chạy riêng để cung cấp khả năng phân loại ý định qua API.

```mermaid
flowchart LR
    Customer[Khách hàng] --> Web[Website / Chat Widget]
    Staff[Nhân viên] --> StaffUI[Giao diện nhân viên]
    Admin[Quản trị viên] --> AdminUI[Giao diện quản trị]
    Web <-->|REST API, WebSocket/STOMP| Backend[Backend Spring Boot]
    StaffUI <-->|REST API, WebSocket/STOMP| Backend
    AdminUI <-->|REST API| Backend
    Backend <-->|Phân loại ý định| ML[ML Service: FastAPI + mô hình ML]
    Backend <-->|Lưu trữ và tra cứu| DB[(PostgreSQL)]
```

Luồng hội thoại dự kiến:

1. Khách truy cập website, tạo phiên trò chuyện và gửi tin nhắn.
2. Backend kiểm tra dữ liệu đầu vào, quyền truy cập phiên và lưu tin nhắn.
3. Với hội thoại do chatbot xử lý, Backend gọi ML Service để phân loại ý định.
4. Backend sử dụng kết quả phân loại để tra cứu sản phẩm/FAQ và lựa chọn phản hồi theo quy tắc đã thống nhất.
5. Nếu thông tin chưa đủ hoặc không thể trả lời phù hợp, chatbot yêu cầu làm rõ hoặc chuyển hội thoại cho nhân viên. Lỗi tích hợp ML cũng cần có cách xử lý được thống nhất trước khi triển khai.
6. Với hội thoại đã được nhân viên tiếp quản, tin nhắn được chuyển tới nhân viên để phản hồi.
7. Backend lưu phản hồi và đồng bộ cho các giao diện liên quan; người dùng có thể xem lại lịch sử.

Sơ đồ thể hiện định hướng trách nhiệm, chưa xác lập endpoint, schema, cơ chế xác thực hoặc hợp đồng WebSocket cụ thể.

## 7. Công nghệ dự kiến

| Thành phần | Công nghệ | Ghi chú |
| --- | --- | --- |
| Backend | Java, Spring Boot | REST API và xử lý nghiệp vụ |
| Database | PostgreSQL | Lưu trữ dữ liệu ứng dụng |
| ORM / migration | Spring Data JPA, Flyway | Ánh xạ dữ liệu và quản lý thay đổi schema |
| Frontend | React | Website, Chat Widget và giao diện nhân viên/quản trị |
| AI/ML | Python, fastText | fastText chưa phải quyết định cuối cùng |
| ML Service | FastAPI | Cung cấp API phân loại ý định |
| Giao tiếp | REST API, WebSocket/STOMP | Trao đổi và đồng bộ tin nhắn |
| Kiểm thử | JUnit, Mockito, kiểm thử tích hợp | Kiểm tra nghiệp vụ và tích hợp Backend |
| Quản lý mã nguồn | Git, GitHub | Branch, review và Pull Request |

**Chưa chốt phiên bản cụ thể.** Phiên bản và tính tương thích cần được kiểm tra, thống nhất trước khi khởi tạo từng module. Repository hiện chưa có tệp khai báo dependency hoặc môi trường chạy.

## 8. Các module và phân công

Các module dưới đây là phân chia trách nhiệm dự kiến, chưa phải các thư mục đã tồn tại.

| Module | Trách nhiệm | Phụ trách |
| --- | --- | --- |
| Backend | API, nghiệp vụ hội thoại, PostgreSQL integration, xác thực/phân quyền, tích hợp ML và điều phối tích hợp hệ thống | Dũng |
| Frontend | Website, Chat Widget và Staff UI; phối hợp giao diện theo hợp đồng Backend | Trí Anh |
| ML | Huấn luyện, đánh giá mô hình phân loại ý định và xây dựng ML Service bằng FastAPI | Bảo |
| Data | Dataset, dữ liệu sản phẩm, FAQ và kiểm tra chất lượng dữ liệu | Dương |

Nhóm cần thống nhất hợp đồng dữ liệu và giao tiếp giữa các module trước khi tích hợp. Phạm vi giao diện quản trị sẽ được phân công chi tiết khi triển khai.

## 9. Cấu trúc repository

### Hiện trạng

Ngoài metadata Git, nhánh tài liệu hiện chỉ có:

```text
ai-team4-project/
└── README.md
```

Chưa có mã nguồn Backend/Frontend/ML, dataset, migration, cấu hình môi trường hoặc bộ kiểm thử trong nhánh đang kiểm tra.

### Định hướng tổ chức

Khi bắt đầu triển khai, repository dự kiến có khu vực riêng cho Backend, Frontend, ML, Data và tài liệu. Tên thư mục và cấu trúc cụ thể sẽ được nhóm thống nhất; chưa tạo các thư mục này trong task README.

Backend có thể tổ chức theo feature/module, tách trách nhiệm controller, service, repository, entity, DTO, security, exception, config, integration và WebSocket khi thực sự cần. Đây là định hướng thiết kế, không phải danh sách lớp hoặc tầng bắt buộc phải tạo.

## 10. Cài đặt, chạy và kiểm thử

**Chưa có ứng dụng để cài đặt hoặc chạy từ repository hiện tại.** Chưa có build script, dependency manifest, cấu hình kết nối PostgreSQL, migration hay lệnh test để xác minh.

README chưa cung cấp lệnh chạy Backend, Frontend hoặc ML Service. Khi từng module có mã nguồn và đã được kiểm tra, hướng dẫn tương ứng cần bổ sung:

- Phiên bản công cụ và điều kiện môi trường đã thống nhất.
- Cách cấu hình biến môi trường bằng giá trị mẫu, không chứa thông tin nhạy cảm.
- Các bước chuẩn bị dữ liệu và database theo thiết kế đã duyệt.
- Lệnh cài dependency, build, chạy ứng dụng và kiểm thử đã thực sự xác minh.

## 11. Tài liệu tham khảo

Nguồn thông tin hiện dùng cho README là yêu cầu tổng quan do nhóm cung cấp và hiện trạng repository. Ba tài liệu sau được xác định là đầu vào triển khai, nhưng **chưa có trong workspace tại thời điểm soạn README và chưa được đọc/đối chiếu**:

| Tài liệu được nhắc đến | Nội dung theo mô tả đầu vào | Tình trạng |
| --- | --- | --- |
| `Đặc tả Bài Toán(4).pdf` | Yêu cầu nghiệp vụ, kiến trúc, database, API và kiểm thử | Chưa có trong workspace |
| `AI_Chatbot_PostgreSQL_Package(1).zip` | Thiết kế PostgreSQL, migration SQL và demo seed | Chưa có trong workspace |
| `AI_Chatbot_Backend_WBS_Dung.docx` | Kế hoạch 47 task Backend, chia thành 8 Epic và 2 task mở rộng | Chưa có trong workspace |

Khi các tài liệu được cung cấp, cần đối chiếu trước khi lập trình. Mâu thuẫn giữa tài liệu, code thực tế và yêu cầu mới phải được báo cáo để người phụ trách quyết định; không tự ý đổi schema hoặc hợp đồng tích hợp.

## 12. Các hạng mục phát triển tiếp theo

Danh sách dưới đây là định hướng, không thay thế WBS hoặc xác nhận công việc đã hoàn thành:

1. Review README và tích hợp vào `main` sau khi được duyệt.
2. Bổ sung, đọc và đối chiếu tài liệu đặc tả, PostgreSQL package và WBS.
3. Thống nhất phiên bản công nghệ, thiết kế dữ liệu, ý định ML và hợp đồng tích hợp giữa các module.
4. Triển khai từng task Backend theo dependency và phạm vi được giao: nền tảng ứng dụng, dữ liệu, phiên/hội thoại, tin nhắn, tích hợp ML, phản hồi có kiểm soát, tiếp quản và quản trị.
5. Phối hợp phát triển Frontend, ML và Data theo phân công; kiểm thử tích hợp, xử lý lỗi và đánh giá mô hình trước khi demo.

## 13. Quy trình phát triển

- `main` là nhánh tích hợp ổn định; mọi thay đổi cần được review qua Pull Request.
- Task README thực hiện trên `docs/project-readme`, tạo từ `main` mới nhất; cần duyệt nội dung trước khi commit, push và tạo Pull Request.
- Chỉ tạo `feature/backend` từ `main` mới nhất sau khi README được duyệt và merge.
- Mỗi task cần phân tích, kế hoạch ngắn gọn, triển khai đúng phạm vi, kiểm thử phù hợp và commit độc lập theo Conventional Commits.
- Không force-push hoặc ghi đè thay đổi của thành viên khác. Push, merge và các thay đổi repository từ xa cần được Dũng cho phép.
- Không commit mật khẩu, API key, `.env` hoặc dữ liệu nhạy cảm.
- Chỉ đánh dấu task hoàn thành khi đáp ứng yêu cầu, có kiểm thử phù hợp, không còn lỗi nghiêm trọng đã biết và có commit cùng minh chứng thay đổi.
