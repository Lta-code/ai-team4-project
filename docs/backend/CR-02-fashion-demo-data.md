# CR-02 · Bộ dữ liệu thời trang demo v1.0.0

**CR-02 VERIFIED trong phạm vi dữ liệu và Bot-only. Dữ liệu tổng hợp cho demo.** Các mốc size, giá, tồn kho và chính sách không xác nhận thông tin bán hàng của nhà cung cấp. Đường dẫn hình ảnh và metadata nguồn được giữ theo dữ liệu đầu vào. Hồ sơ này giữ phạm vi Bot-only trên `feature/backend-fashion-poc`.

## Nguồn và kiểm tra dữ liệu

Bản gốc `products_clothing.json` có SHA-256 `44079ebd47c63c16a7fa8bb8372d08d1669124b0453b62fefe0adbc9881a3192`. Bản versioned giữ nguyên từng trường của 30 sản phẩm, 180 biến thể và 60 alias trong `source`. Không sửa file gốc. Validator kiểm cấu trúc JSON, ID/SKU, quan hệ product, cặp màu–size sau chuẩn hóa, số nguyên giá/tồn và trùng alias theo NFC, chữ thường và khoảng trắng.

| Hạng mục | Kết quả |
|---|---|
| Sản phẩm | 30 trên 10 danh mục, mỗi danh mục 3 sản phẩm. |
| Biến thể | 180 cặp duy nhất. 18 tồn bằng 0, 162 tồn dương, 0 tồn chưa biết. |
| Size | 90 dòng cho 30 bảng size. Chỉ sinh XS, S, M, L, XL hoặc XXL nếu đúng mẫu có size đó. |
| Alias | 60. Không trùng sau chuẩn hóa và không va chạm với tên của sản phẩm khác. |
| Giá | 119.000–749.000 VND. Tất cả biến thể của cùng một sản phẩm có cùng giá. |
| Ảnh | Giữ đầy đủ ảnh và metadata sản phẩm. Có 51 URL ảnh biến thể và 129 giá trị `null`. Chỉ kiểm định dạng HTTPS, không gọi các URL nguồn. |
| FAQ | 24 câu. 6 câu shipping/return dùng subtopic đã được Bot hỗ trợ. 18 câu còn lại được lưu inactive để tham khảo. |

Mỗi bảng size sinh từ mốc tổng hợp theo giới tính, có điều chỉnh theo nhóm sản phẩm và kiểu dáng khi phù hợp. Cả chiều cao tính bằng cm và cân nặng tính bằng kg phải khớp cùng một dòng. Hai biên đều bao gồm. Nếu đầu biên khớp nhiều size hoặc thiếu dữ liệu thì Bot dùng chính sách hỏi rõ hiện tại. Thuộc tính `demo.size_chart_note` và mọi bảng size trong dataset đều ghi rõ đây là hướng dẫn tổng hợp.

## Ánh xạ schema

| Nguồn | Ánh xạ |
|---|---|
| `product_id`, tên | UUID v5 ổn định trong `products.id`. Giữ mã `P001`–`P030` và tên gốc trong metadata. SKU tra cứu cấp sản phẩm là `FP-001`–`FP-030`, giữ sản phẩm ngoài Public/Admin catalog theo guard hiện tại. |
| Danh mục | Lưu đúng 10 giá trị `ao_thun`, `ao_so_mi`, `ao_polo`, `ao_khoac`, `quan_jeans`, `quan_kaki`, `quan_short`, `vay`, `do_the_thao`, `hoodie` trong `products.category`. |
| Giá và tồn | `products.price` lấy giá đồng nhất của các biến thể. `products.stock_qty` để NULL vì nguồn không có tồn tổng. `fashion.variants` giữ nguyên tồn của từng cặp. Trường hợp thiếu cặp vẫn là chưa xác nhận, kể cả khi có màu và size trong hai danh sách riêng. |
| `attributes_json.fashion` | Chỉ chứa `colors`, `sizes`, `variants` theo parser hiện hành. Màu chuẩn hóa NFC và chữ thường. Size viết hoa. SKU biến thể và dữ liệu nguồn giữ trong `attributes_json.source.variants` để không thêm key ngoài contract của variant. |
| Metadata và alias | `attributes_json.source` chứa nguyên dòng product, các variant và alias của đúng sản phẩm. Chất liệu, care, fit, nhãn nguồn, hình ảnh và ghi chú giữ nguyên. |
| FAQ | Lưu đủ 24 dòng trong `faqs`. Thanh toán dùng `OTHER`, trợ giúp dùng `HUMAN_SUPPORT`. Shipping, payment và return ghi rõ chính sách hư cấu. Chỉ bật 6 subtopic shipping/return đã có matcher trong database demo riêng. Nếu cùng một cặp active đã tồn tại với dữ liệu khác, seed dừng để giữ nguyên FAQ hiện có. |

**Phạm vi Bot hiện tại.** `FashionCriteria.java` chỉ nhận `ao_thun` theo tên danh mục. Chín danh mục còn lại lưu được và có thể tra theo `FP-###`. Với P025, tên có cụm “Áo thun” nhưng danh mục nguồn là `do_the_thao`, nên câu tìm theo tên có thể bị lọc sang `ao_thun`. Có thể dùng `FP-025` thay cho tên chứa cụm kích hoạt danh mục. `ProductCatalogQuery.java` chưa đọc alias, tên chỉ có nhánh exact cho PoC khi không có tín hiệu thời trang rõ ràng. Variant SKU nguồn không phải SKU sản phẩm. Bot chưa trả lời từ material/care metadata hoặc tự trả lời FAQ payment.

Nếu mở rộng Bot sau này, cần duyệt riêng việc cập nhật bộ từ vựng và phân biệt tên với danh mục trong `FashionCriteria.java` / `CatalogCriteria.java`, tra alias và variant SKU trong `ProductCatalogQuery.java` / `ProductLookupCriteria.java`, và bổ sung dữ kiện chất liệu/care vào `ProductFactRequest.java`, `DecisionEngine.java`, `BotReplyRenderer.java`. Giữ nguyên REST, STOMP, ML wire và human override. Admin FAQ hiện quản lý các dòng trong bảng FAQ của target, nên có thể thấy FAQ demo khi đăng nhập đúng quyền trên database đó. Dòng FAQ demo không công bố danh sách sản phẩm. Bot hiện chưa hiển thị nhãn nguồn tổng hợp ngay trong dòng giá/tồn/size, nên chỉ dùng bộ dữ liệu trong ngữ cảnh demo đã được ghi nhãn. Nếu cần nhãn trong từng tin Bot, cần duyệt việc chuyển metadata từ `ProductCatalogQuery.java` qua `ProductFacts.java` đến `BotReplyRenderer.java`.

## Tạo và kiểm tra seed

Từ root worktree. Lệnh `build` và `sql` tạo file mới và từ chối ghi đè. SHA gốc được pin theo phiên bản.

```powershell
$seed = 'backend/scripts/seed/fashion'
python -B "$seed/fashion_demo.py" verify "$seed/fashion-demo-v1.0.0.json" --source $sourcePath
python -B "$seed/fashion_demo.py" build $sourcePath $newDatasetPath
python -B -m unittest discover -s $seed -p 'test_*.py'
python -B "$seed/fashion_demo.py" sql "$seed/fashion-demo-v1.0.0.json" $newSqlPath
```

SQL được render từ data đã kiểm. Guard xác thực PostgreSQL loopback `127.0.0.1:5432`, database `ai_chatbot_fashion_data_it` và role `ai_chatbot_fashion_data_it_seed`. Transaction ghi cả products và FAQs, tái chạy với nội dung khớp sẽ bỏ qua, bất kỳ xung đột nào làm rollback toàn batch. Seed chạy tường minh, độc lập với Flyway và startup. Chỉ chạy lệnh sau trong lượt disposable mới đã được duyệt, sau khi migrator áp V1/V2 và đã cấp đúng ACL. Secret nhập qua prompt riêng của PostgreSQL.

```powershell
psql -X -W -h 127.0.0.1 -p 5432 -U ai_chatbot_fashion_data_it_seed -d ai_chatbot_fashion_data_it -v ON_ERROR_STOP=1 -f $newSqlPath
```

## Minh chứng offline

- 10 Python tests đạt và `verify --source` đối chiếu nguyên dữ liệu đầu vào. Lượt dựng đầu phát hiện 129 ảnh biến thể vắng. Validator đã được sửa để giữ đúng `null`.
- Java 21 đọc đúng payload sẽ gửi vào PostgreSQL bằng `FashionProductFacts.read`. Đã đối chiếu 30 sản phẩm, 10 danh mục, 90 dòng size, 180 cặp và 6 câu có intent/subtopic/phrase tương thích với code hiện tại.
- 187 focused tests Java và 854 default tests đạt, mỗi lượt có 0 failures, errors và skipped. Không thay đổi code ứng dụng, API, migration, seed điện tử hoặc test cũ.
- Log local dưới `backend/target/fashion-cr02-final/`. Đối chiếu XML xác nhận đủ 854 test ID và 39 suite gốc.

## PostgreSQL disposable đã kiểm chứng

Một database disposable `ai_chatbot_fashion_data_it` trên PostgreSQL 17.9 loopback và đúng ba role dưới đây. Chỉ tạo khi cả bốn tên còn trống. Cả ba có LOGIN với secret riêng, NOINHERIT, NOSUPERUSER, NOCREATEDB, NOCREATEROLE, NOREPLICATION, NOBYPASSRLS. Giới hạn CONNECT và schema USAGE trên target này. Không kết nối hoặc cấp quyền trên dev/shared.

| Role | Quyền đã dùng |
|---|---|
| `ai_chatbot_fashion_data_it_migrator` | USAGE/CREATE trên schema public. Áp V1/V2, kiểm history, validate, rerun. |
| `ai_chatbot_fashion_data_it_seed` | SELECT và INSERT đúng `products(id, sku, name, category, price, stock_qty, attributes_json, is_active)` và `faqs(id, intent_code, subtopic, question, answer_template, is_active)`. |
| `ai_chatbot_fashion_data_it_app` | SELECT đúng `products(id, sku, name, category, price, stock_qty, attributes_json, is_active)` và `faqs(id, intent_code, subtopic, question, answer_template, is_active)` để hậu kiểm bằng kết nối riêng. |

Admin chỉ dùng maintenance catalog để xác minh tên trống, provisioning, cấp quyền và dọn. Seed có đúng 28 quyền cột. App có đúng 14 quyền cột. Cả hai được kiểm trước và sau khi chạy. V1/V2 áp từ schema trống, checksum khớp canonical, validate đạt và rerun không áp migration mới. Schema khớp BE-43 về 10 bảng nghiệp vụ, 63 constraints và 27 indexes.

| Kiểm tra | Kết quả |
|---|---|
| First import và readback | Role seed ghi 30 products và 24 FAQs. Kết nối độc lập bằng app đối chiếu từng trường, 180 cặp, 60 alias, 90 dòng size, 6 FAQ active và 18 inactive. |
| Rerun, guard và conflict | Rerun thêm 0 dòng, snapshot giữ nguyên. Guard từ chối sai role và phép thử tên database không khớp ngay trên target disposable. Thay đổi câu trả lời của một FAQ cùng ID làm seed báo `FASHION_DEMO_CONFLICT` dù INSERT dùng `ON CONFLICT DO NOTHING`. Một product và một FAQ mới trong cùng batch cũng rollback. |
| Bảo toàn điện tử | 28 products và 31 FAQs không xung đột được kiểm tra trước và sau seed ở trạng thái đã commit. Probe transaction riêng dùng đủ 28 products và 36 FAQs canonical. Năm khóa FAQ active trùng làm seed dừng. Sau khi rollback đến savepoint, cả 64 dòng điện tử khớp toàn bộ trường. Transaction probe cuối cùng rollback sạch. |
| Bot và tồn kho | 30/30 SKU tra được qua production Decision Provider và render giá từ database. FP-004 tra được theo tên. Bot phân biệt tồn cấp sản phẩm NULL, tồn cặp FP-025 bằng 0, tồn cặp FP-001 bằng 10 và cặp thiếu cần hỏi rõ. Câu shipping active render nhãn chính sách hư cấu. Dùng kết quả phân loại tổng hợp trong probe. |
| Public/Admin | Chạy chính bộ lọc `browseFilters` dùng chung của production trên dữ liệu đã commit, với cả chế độ Public, Admin và tìm SKU cụ thể. Kết quả giữ 28 mẫu điện tử và 0 Fashion. Bằng chứng HTTP vẫn là CR-01 trên cùng code. ACL CR-02 không có cột timestamp hoặc quyền staff cần cho chạy lại HTTP. |
| Cleanup | Đã dọn database và ba role theo tên/OID. Metadata dev/shared giữ nguyên. Phê duyệt của lượt này đã hết. |

Minh chứng PostgreSQL trong `backend/target/fashion-cr02-final/postgres-verification.log` và các log dưới `postgres/`. Dữ liệu tổng hợp chỉ dùng trong demo. Chưa xác minh live PhoBERT, React, tồn shop thật hoặc bảng size chính thức.

## Tác động tối thiểu cho lần sau

- **10 danh mục.** Mở rộng từ vựng ở `FashionCriteria.java` và đồng bộ nhận diện danh mục ở `CatalogCriteria.java`. Giữ 10 slug hiện có. Phân biệt từ chỉ danh mục với cụm nằm trong một tên sản phẩm đã nhận diện. Kiểm ca P025 để tên “Áo thun …” không vô tình loại mẫu `do_the_thao`. Giữ ưu tiên tra SKU và kết quả điện tử.
- **60 alias.** Thêm nhánh khớp chính xác trên `attributes_json.source.aliases` trong `ProductCatalogQuery.java`, chỉ sau SKU/tên chính xác và chỉ cho hàng Fashion active. Chuẩn hóa NFC, chữ thường và khoảng trắng như validator. Khi alias trùng tên, giữ ưu tiên tên chính xác. Khi có nhiều hàng khớp alias, hỏi rõ. Có thể giữ interface hiện tại bằng cách trả identity qua cùng query result. Test đủ 60 alias, ca mơ hồ và regression điện tử. Thiết kế này không cần migration hay mở rộng API.

**AI Usage Log.** Owner cung cấp file gốc, duyệt dữ liệu tổng hợp và một lượt PostgreSQL với ACL theo cột. Codex đối chiếu nguồn, sinh dataset, kiểm thử offline, xác minh import/readback/Bot/rollback và dọn tài nguyên theo OID. Mở rộng 10 danh mục và tra alias vẫn là đề xuất.
