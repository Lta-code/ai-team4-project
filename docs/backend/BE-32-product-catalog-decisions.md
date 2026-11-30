# BE-32 — Product Catalog API

## Quyết định đã duyệt

Backend Owner duyệt E-01 (`listPublicProducts`) và ACL kiểm thử dùng một lần. Endpoint `GET /api/v1/products` hỗ trợ FR-07 P0 và BR-04. D03-02, D03-04, D03-06 được xác nhận riêng cho E-01. [Contract REST](api-contract.md#e-01--tra-cứu-catalog-sản-phẩm-active) · [OpenAPI](openapi.yaml) · [Quyết định BE-22](BE-22-product-lookup-decisions.md)

| Hạng mục | Quyết định |
| --- | --- |
| Public | Mọi caller có cùng quyền đọc sản phẩm active. Header Authorization không tham gia xử lý. |
| Tìm kiếm | `q` là chuỗi con literal trong tên hoặc SKU. PostgreSQL dùng bind parameters và `strpos` sau chuẩn hóa NFC, khoảng trắng Unicode và chữ hoa/thường. Giữ dấu tiếng Việt và dấu câu. |
| Danh mục | Chấp nhận đúng `dien_thoai`, `laptop`, `may_tinh_de_ban`, `may_tinh_bang`, `man_hinh`, `phu_kien` sau trim. BE-33 cần giữ tương thích với danh mục demo này. |
| Giá và tồn kho | Giá là chuỗi VND với hai chữ số thập phân. `minPrice` và `maxPrice` inclusive. Giá chưa biết chỉ bị loại khi có cận giá. `null`, `0.00` và stock `0` giữ nguyên ý nghĩa. |
| Phân trang | `page` 0–999, mặc định 0. `pageSize` 1–100, mặc định 50. Một truy vấn đọc tối đa `pageSize + 1` theo `created_at ASC, id ASC`. Trang 999 luôn có `hasMore: false`. |
| Projection | `id`, `sku`, `name`, `category`, `price`, `stockQty`, `attributes`. Bốn key thuộc tính `accessory_type`, `connection`, `ram_gb`, `storage_gb` dùng chung kiểm tra kiểu với BE-22. |
| Bảo mật | `400` cho input sai, `503` cho lỗi truy cập database, `500` cho lỗi bất ngờ. Lỗi dùng envelope chuẩn và request ID. Rate limit riêng của E-01 thuộc BE-41. |

`ProductCatalogQuery` dùng chung projection, row mapping và chuẩn hóa với BE-22. Truy vấn browse riêng áp dụng filter và phân trang tại database. BE-22 giữ tra SKU chính xác, ưu tiên tên chính xác và giới hạn nội bộ. Các kiểm tra source và OpenAPI xác nhận phạm vi thay đổi ở E-01. Offset pagination ổn định trên dữ liệu cố định. Frontend cần tải lại từ trang 0 khi catalog thay đổi.

## Kiểm chứng

| Nghiệm thu | Bằng chứng |
| --- | --- |
| Java 21.0.10 default suite | `mvnw.cmd -o -B -ntp verify` đạt 697/697. `default-verify.log` dòng 449 và 459. |
| HTTP + PostgreSQL 17.9 | `mvnw.cmd -o -B -ntp -Ppostgres-it -DskipTests=false -Dtest=ProductCatalogControllerTest -Dit.test=ProductCatalogIT verify` đạt 19/19 MVC và 4/4 integration. `disposable-verify.log` dòng 48–52 và 112–126. |
| Contract | HTTP thật kiểm active-only, projection 7 trường, thuộc tính sai kiểu, `null` và 0, header Guest được phát hành cho test và credential sai hoặc thiếu. Admin/Staff vẫn trả `401` cho request thiếu credential hoặc dùng Guest. Kiểm `500` và `503` bằng mô phỏng lỗi ở MVC. |
| Search, phân trang và BE-22 | PostgreSQL kiểm chuỗi NFC/NFD, khoảng trắng Unicode, dấu tiếng Việt, ký tự literal, SKU, lọc đồng thời, cận inclusive và UUID tie-break. Lookup nội bộ thật giữ exact SKU, ưu tiên tên chính xác và active/price/stock semantics. |
| Dữ liệu và ACL | `ai_chatbot_be32_it` dùng canonical V1, checksum `159877715`. App có đúng chín cột SELECT. Fixture có đúng bảy cột INSERT. PostgreSQL từ chối 17 phép thử vượt quyền với SQLSTATE `42501`. Tám fixture rows giữ nguyên qua lượt kiểm thử catalog. `disposable-run.log` dòng 11–51 và hai JSON kết quả privilege trong thư mục log. |
| Cleanup | Đã dọn database OID `36305` và role migrator/app/fixture OID `36302`/`36303`/`36304`, xác minh tên và OID không còn. Mọi thao tác database ghi của BE-32 diễn ra trên disposable target. |
| OpenAPI | Parser kiểm tra key trùng, public operation, sáu query param, bốn status và đủ bảy trường. Các path ngoài E-01 khớp với baseline. `openapi.log` dòng 1. |

Tổng lượt nghiệm thu cuối trên hai lệnh Maven là 720, gồm 701 ca riêng và 19 lần lặp MVC. Failures, errors và skipped đều bằng 0. Log ở `backend/target/be32-final/`. Guest header thử trong môi trường disposable được dịch vụ token phát hành theo đúng định dạng. Môi trường này dùng fixture product và không tạo phiên đăng nhập. Kiểm thử endpoint với PostgreSQL disposable, không dùng dữ liệu development.

## AI Usage Log

Codex đối chiếu roadmap, SRS/SDD, BE-03, BE-22, schema và seed thực tế. Backend Owner duyệt wire contract và ACL. Codex triển khai endpoint, chạy default suite, HTTP integration, kiểm tra quyền thực tế, cleanup theo OID và tự rà soát diff. Bằng chứng nghiệm thu lấy từ kết quả thực thi Java, Maven, PostgreSQL và parser OpenAPI.
