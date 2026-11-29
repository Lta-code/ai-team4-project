# BE-22 — Tra cứu sản phẩm từ catalog

## Căn cứ và phạm vi

SRS FR-07 và BR-CT-02 yêu cầu các tham số SKU/tên, danh mục, giá và thuộc tính được kiểm riêng trước khi tra catalog active. BR-04 giữ giá hoặc tồn kho thiếu dữ liệu ở trạng thái unknown. Roadmap BE-22 yêu cầu kiểm inactive, không có kết quả, nhiều kết quả và thông tin nullable. BE-21 trả ứng viên và issues. BE-22 xác minh với hàng hiện có trong PostgreSQL, rồi trả facts và kết quả phân giải cho BE-24.

| Trường | Căn cứ | Ý nghĩa khi tra |
| --- | --- | --- |
| `sku` | `VARCHAR(80)`, unique, toàn bộ seed theo `RT-(DT\|LT\|PC\|TB\|MH\|PK)-ddd` | Tra chính xác khóa được cung cấp |
| `name` | `VARCHAR(255)`, giữ số model, hậu tố, dung lượng và dấu câu | Phân giải theo policy tên đã duyệt |
| `category` | `VARCHAR(120)`, có thể NULL | Chỉ lọc danh mục đã kiểm. Seed có `dien_thoai`, `laptop`, `may_tinh_de_ban`, `may_tinh_bang`, `man_hinh`, `phu_kien`. |
| `price` | `NUMERIC(12,2)`, CHECK không âm, có thể NULL | Giữ giá chưa biết. Lọc bằng BigDecimal và toán tử BE-21. |
| `stock_qty` | Integer, CHECK không âm, có thể NULL | NULL là unknown, 0 là ghi nhận 0, số dương là số lượng ghi nhận. |
| `attributes_json` | JSONB object | `accessory_type`, `connection` là string. `ram_gb`, `storage_gb` là số nguyên trong dữ liệu seed. |
| `is_active` | Boolean có giá trị bắt buộc | Mọi truy vấn trả hàng áp dụng `is_active IS TRUE`. |

Đã đối chiếu trực tiếp [payload v2.1.0 của BE-10](../../backend/scripts/seed/electronics-retail-v2.1.0.sql). Có 28 hàng active, 28 stock NULL, chuột Bluetooth và không có loại tai nghe hoặc key màu. V1 có unique index theo SKU và partial index `ix_products_active_category_price` trên `(category, price)` cho hàng active. V2 chỉ mở rộng constraint nhãn prediction.

## Chính sách đã duyệt và ranh giới

Backend Owner duyệt identity, criteria, giới hạn, NULL và phạm vi PostgreSQL trong “BE-22 — POLICY APPROVAL & CONTINUATION”. `ProductLookupService.lookup(intent, slots)` nhận output BE-21 cho ba intent sản phẩm. Kết quả immutable gồm outcome, facts, kết quả theo từng tham chiếu, truncation, issues và yêu cầu chưa xử lý.

| Evidence đầu vào | Hành vi |
| --- | --- |
| Invalid, giá trái schema hoặc phạm vi mâu thuẫn | `INVALID_CRITERIA`, chặn truy vấn |
| Category lạ, COLOR, giá/thuộc tính chưa hỗ trợ, phủ định/lựa chọn hoặc unresolved chưa rõ | `UNSUPPORTED_CRITERIA`, chặn truy vấn |
| NER lệch text, entity chồng lấn, nhiều giá trị xung đột hoặc số tiền thiếu toán tử | `AMBIGUOUS_CRITERIA`, chặn truy vấn |
| Thiếu slot bắt buộc | `INCOMPLETE_CRITERIA`. Comparison giữ tham chiếu rõ và chỉ trả `PARTIAL_COMPARISON` nếu thiếu một bên. |
| Một SKU và một tên trong luồng một sản phẩm | Kiểm giao exact của hai tham chiếu trước khi resolve |
| Tiêu chí tùy chọn vắng mặt | Không tạo predicate |

“Tai nghe Bluetooth dưới 300k” giữ `UNKNOWN_CATEGORY` và yêu cầu tai nghe, trả `UNSUPPORTED_CRITERIA` trước khi mở transaction. Màu vẫn là yêu cầu khách chưa có trường xác minh trong catalog. `AMOUNT_ONLY` không thành bộ lọc.

## Identity, thành phần lọc và kết quả

SKU tra exact theo giá trị BE-21 đã chuẩn hóa. Tên giữ dấu, dấu câu và hậu tố, dùng NFC, gộp Unicode whitespace và hạ case theo locale PostgreSQL. Sau chuẩn hóa dùng collation C. Exact active được ưu tiên. Nếu tên exact active tồn tại nhưng bị bộ lọc loại, trả `NOT_FOUND`. Khi thiếu tên exact active mới tìm literal substring với LIKE escape `!` cho `!`, `%` và `_`. Một hit substring trả `CANDIDATE_MATCH`. Nhiều hit cho một identity trả `AMBIGUOUS_IDENTITY`. Search chỉ dùng bộ lọc có hàng phù hợp trả `RECOMMENDATION_RESULTS`.

Bộ lọc kết hợp AND. Cặp một SKU và một tên resolve khi cùng exact trên một active row thỏa filters. SKU chưa tìm được kết thúc mà không tra tên. Cặp không khớp trả `CONFLICTING_REFERENCES` cùng evidence từng tham chiếu. Comparison phân giải từng tham chiếu. Một bên thiếu, chỉ có candidate hoặc mơ hồ trả `PARTIAL_COMPARISON`. Nếu các tham chiếu đã xác minh trỏ cùng UUID, trả `DUPLICATE_PRODUCT`.

## Biên giá, JSONB và lỗi database

`VndPrice` dùng chung phép kiểm `NUMERIC(12,2)` cho BE-21 và BE-22. Giá giữ đúng hai chữ số thập phân với `UNNECESSARY`. Bộ rút gọn giữ giá trị chặt nhất, ưu tiên biên mở khi bằng nhau, rồi kiểm giao trên bước 0,01 VND. Truy vấn áp LT/LTE/GT/GTE. NULL price bị loại khi có biên giá. NULL price và NULL stock vẫn là unknown trong facts. Zero và số lượng dương chỉ là dữ liệu ghi nhận.

Spring JDBC dùng SQL cố định và mệnh đề từ kiểu đã kiểm. Query bind mọi giá trị và luôn lọc `is_active IS TRUE`. So JSONB bằng giá trị tạo từ tham số text hoặc integer. Thiếu key, JSON null và khác JSON type không thỏa bộ lọc. Projection chỉ cast sau CASE kiểm kiểu JSON number. Fact RAM/storage chỉ nhận số nguyên dương trong miền Integer. Facts không trả metadata JSON ngoài bốn key hỗ trợ.

Transaction read-only, repeatable read, timeout 5 giây và rollback khi lỗi. Lỗi lấy transaction hoặc query trả `DATABASE_FAILURE`, chỉ ghi log outcome cố định. Service không tự retry. Role SELECT-only là lớp bảo vệ độc lập.

## Giới hạn và hiệu năng

Mỗi lookup có tối đa 5 tham chiếu phân biệt và 32 biểu thức giá. Mỗi query đọc 21 và trả tối đa 20 theo SKU collation C rồi UUID. Cặp SKU/tên cần tối đa 3 query, mỗi tham chiếu comparison tối đa 1. Truncated không được coi là unique. Normalized name và substring có thể cần scan. Truy vấn đại diện trên 69 fixture tổng hợp dùng `ix_products_active_category_price` rồi kiểm JSONB và sort. Evidence này giới hạn ở dataset PostgreSQL local.

## PostgreSQL integration và bảo toàn dữ liệu

Tạo `ai_chatbot_be22_it` với ba role hậu tố `_migrator`, `_app`, `_fixture`. Migrator áp riêng V1, checksum `159877715`. App chỉ có `SELECT(id,sku,name,category,price,stock_qty,attributes_json,is_active)` trên products. Fixture chỉ có `INSERT(sku,name,category,price,stock_qty,attributes_json,is_active)`. Test guard kiểm target, địa chỉ và role, dùng hàng tổng hợp riêng cho active/inactive, NULL và JSONB sai kiểu. PostgreSQL từ chối INSERT từ runtime. Fingerprint fixture, history và ACL giữ nguyên qua lookup. Đã dọn và xác minh vắng mặt database cùng ba role. Dev và shared test không được kết nối.

## Traceability và kiểm chứng

| Yêu cầu | Implementation | Test | Kết quả |
| --- | --- | --- | --- |
| FR-07 active-only | `ProductCatalogQuery.find` | Active/inactive SKU, name và combined filters | Chỉ active và đủ điều kiện |
| BR-CT-02, tai nghe và criteria hợp lệ | `ProductLookupService.lookup` | Headphone unit và integration, supported lookup | Tai nghe block, tổ hợp chuột hợp lệ trả đúng fixture |
| Identity | Exact/substring, `resolvePair`, `comparison` | Exact precedence, conflict, comparison, repeat | Phân biệt exact, candidate, ambiguous, conflict và partial |
| Giá, JSONB, NULL | `ProductPriceBounds`, typed predicates, `ProductFacts` | Price boundary, range, NULL, JSONB | Đúng numeric, kiểu JSON và unknown |
| Bảo mật và kết quả hữu hạn | Prepared parameters, LIKE escape, LIMIT | Literal/injection, 20/21, ACL failure | Literal an toàn, truncation đúng, DB failure riêng |

Java 21.0.10 và Maven 3.9.12 chạy default `mvnw.cmd -o -B -ntp verify` và disposable `mvnw.cmd -o -B -ntp -Ppostgres-it -Dtest=ProductLookupServiceTest,ProductPriceBoundsTest -Dit.test=ProductLookupIT verify` từ Backend. Evidence ở thư mục ignored `backend/target/be22-final/`. Shared PostgreSQL regression, live ML và lookup trên catalog demo thật nằm ngoài phạm vi xác minh.

BE-24 cần đọc outcome cùng issues, unresolved và flags theo từng reference trước khi dùng facts. Candidate partial và trường unknown cần xử lý theo policy BE-24. BE-22 giữ nguyên worker BE-20 và phạm vi quyết định nghiệp vụ.

## AI Usage Log

Codex đối chiếu SRS, roadmap, BE-01, BE-09/10, BE-21, schema và seed. Backend Owner duyệt policy và scope database. Codex triển khai truy vấn, chạy regression, PostgreSQL integration và hậu kiểm quyền, dữ liệu, Git. Technical self-review kiểm hợp đồng lookup, precision, JSONB, least privilege và phạm vi diff.
