# BE-33 — Admin Product Management

## Quyết định đã duyệt

Backend Owner duyệt F-01, F-02, F-03 và ma trận ACL disposable. FR-14 P0, UC-06 và TC-ADM-01 cần ADMIN thêm, sửa và ngừng hiển thị sản phẩm. F-01 hỗ trợ thao tác Admin với hàng inactive bằng danh sách có phân trang. Các operation dùng Staff Bearer BE-27. [REST contract](api-contract.md#f-01--danh-sách-quản-trị-product) · [OpenAPI](openapi.yaml)

| Phạm vi | Quyết định |
| --- | --- |
| F-01 | Dùng chung ngữ nghĩa tìm kiếm với E-01, danh sách mặc định gồm active và inactive, `isActive` tùy chọn. Sắp xếp `created_at ASC, id ASC`, đọc tối đa `pageSize + 1` hàng. |
| F-02 | `sku` và `name` bắt buộc. SKU theo mẫu BE-22 và seed, trim Unicode và chuyển chữ hoa. PostgreSQL sinh ID/timestamps. `ON CONFLICT ON CONSTRAINT products_sku_key DO NOTHING` chỉ xử lý xung đột SKU. Kết quả 201 sau commit có `Location`. |
| F-03 | SKU bất biến. Áp field được gửi, giữ field bỏ qua. Chỉ category, price và stockQty nhận `null`. `isActive` chuyển trạng thái hiển thị hai chiều. `created_at` giữ nguyên. `updated_at` tăng đơn điệu khi có thay đổi thực tế. |
| Projection | DTO Admin 10 trường. Dùng chung cách đọc facts và bốn key thuộc tính với BE-22/E-01. `null` giữ nghĩa chưa biết, `0` giữ nghĩa giá trị đã biết. |
| Provenance | PATCH `attributes` thay nhóm bốn key được quản lý bằng phép toán JSONB trên hàng đã khóa. `{}` xóa nhóm đó. Các key khác, gồm `source`, được giữ nguyên. Projection chỉ đọc bốn key đã duyệt. |
| Concurrent writes | Trong transaction READ COMMITTED, account `FOR SHARE` trước, product `FOR NO KEY UPDATE` sau. Hai PATCH khác field giữ cả hai thay đổi. Cùng field dùng giá trị của lượt lấy khóa sau. No-op không đổi timestamp. |
| Failure handling | Request UTF-8 giới hạn 8.192 byte thực nhận. Lỗi API dùng envelope chuẩn và request ID. Trả 503 khi chưa thể xác nhận commit. Client kiểm lại qua F-01 trước khi quyết định có gửi lại. |

Catalog public và lookup đọc trạng thái mới ở các lượt truy vấn sau commit. Kết quả từ lượt lookup đã bắt đầu trước commit phụ thuộc snapshot của transaction đó. Schema V1/V2, seed, cấu hình AI mặc định và Staff security chain được giữ nguyên.

## Quyền database kiểm thử

Chỉ dùng `ai_chatbot_be33_it` và ba role có hậu tố `_migrator`, `_app`, `_fixture` đã duyệt. Canonical V1 giải quyết schema cần cho kiểm thử. App có quyền đọc `staff_users` theo các cột cần cho login và lấy khóa. PostgreSQL yêu cầu ít nhất một cột UPDATE để `FOR SHARE`, vì vậy app có `UPDATE (created_at)` trên `staff_users`. **SQL grant này cũng cho phép sửa trực tiếp `created_at`**. Mã ứng dụng dùng quyền này để khóa, câu lệnh nghiệp vụ chỉ ghi bảng `products`.

Fixture tạo sản phẩm và tài khoản tổng hợp. Quyền cập nhật `staff_users(role, is_active)` dành riêng cho fixture để điều phối các ca race. Giới hạn UPDATE của app trên product gồm `name`, `category`, `price`, `stock_qty`, `attributes_json`, `is_active`, `updated_at`.

## Kiểm chứng

| Nghiệm thu | Kết quả và log |
| --- | --- |
| Default trên Java 21.0.10 | `mvnw.cmd -o -B -ntp verify` đạt 726/726. `default-verify.log` dòng 475–484. |
| PostgreSQL 17.9 | `mvnw.cmd -o -B -ntp -Ppostgres-it -DskipTests=false -Dtest=AdminProductControllerTest -Dit.test=AdminProductIT verify` đạt 29/29 MVC và 9/9 integration. `disposable-verify.log` dòng 47–51 và 110–130. |
| Quyền và F-01 | Login ADMIN và STAFF thật. Anonymous, Guest, STAFF và phiên hết hạn/thu hồi bị từ chối theo contract. F-01 trả active/inactive, đúng filter, DTO, thứ tự và giới hạn. |
| F-02/F-03 và nhất quán | SKU chuẩn hóa, đúng 10 field, `null` và `0` giữ riêng. Kiểm PATCH invalid, omitted, no-op, provenance, deactivate/reactivate, catalog E-01 và lookup BE-22 sau commit. Chunked 8.192 byte trả 201, 8.193 byte trả 400. |
| Transaction | POST đồng thời cùng SKU cho 201 + 409 và đúng một hàng. PATCH khác field giữ cả hai. Hai thứ tự race với đổi role/inactive đúng theo khóa account. CHECK trả SQLSTATE `23514` sau UPDATE và PostgreSQL rollback toàn bộ. Đọc độc lập xác nhận hàng khớp baseline. |
| V1, ACL và cleanup | Flyway V1 checksum `159877715`. Đối chiếu hai ma trận cột và 29 phép thử bị từ chối với `42501`. Dọn database OID `36517` và role migrator/app/fixture OID `36514`/`36515`/`36516`, xác minh tên và OID không còn. `disposable-run.log` dòng 11–55 và 73–77. |
| OpenAPI | Parser xác nhận đúng F-01–F-03, security, DTO và status. Các path ngoài Admin Product khớp baseline. `openapi.log` dòng 1. |

Hai lượt nghiệm thu cuối có **735 ca riêng, 764 lượt thực thi, 29 lượt MVC lặp**, với 0 failures, 0 errors và 0 skipped. Log nằm trong `backend/target/be33-final/`. Bộ kiểm tra AI đã dùng scope component scan phù hợp để tiếp tục kiểm đúng lookup và decision wiring, với toàn bộ assertion hiện có.

Kiểm thử database chạy trên fixture tổng hợp disposable. `503` được kiểm bằng lỗi truy cập database mô phỏng tại MVC. Không áp ACL hoặc migration lên dev/shared. Kiểm tra BE-22/BE-32 xác nhận các truy vấn mới sau commit, theo snapshot của từng truy vấn.

## AI Usage Log

Codex đối chiếu SRS/SDD, roadmap, BE-03, BE-22, BE-27/30/31/32, V1 và seed. Backend Owner phê duyệt wire contract, chính sách PATCH, phạm vi F-01 và ACL. Codex triển khai, chuẩn bị fixture và test, chạy Maven, kiểm quyền và đọc hậu kiểm catalog theo OID. Báo cáo sử dụng kết quả thực thi, OpenAPI parser và diff Git.
