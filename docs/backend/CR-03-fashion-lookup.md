# CR-03 · Tra danh mục và alias Fashion

**CR-03 VERIFIED cho lookup Bot-only.** Baseline `2750c8229710bfb03d58705a3af2900aa4185620` trên `feature/backend-fashion-poc`. Phạm vi kiểm chứng hiện tại là Bot dùng dữ liệu demo và luồng tra cứu production của POC. Baseline dataset và schema 10 bảng được giữ nguyên.

## Hành vi

- Nhận 10 tên tiếng Việt và slug từ dataset. Cụm danh mục nằm trong một tên sản phẩm do NER nhận diện chỉ kích hoạt phạm vi Fashion. Parser chỉ dùng cụm độc lập làm bộ lọc danh mục. Điều này tránh lọc P025 sang `ao_thun` dù tên có “Áo thun”. Nếu hai danh mục độc lập không đồng nhất, giữ phản hồi hỏi rõ.
- Lookup chính xác theo SKU và tên hiện có được ưu tiên. Lookup alias chỉ áp dụng cho hàng Fashion active và đọc đúng `attributes_json.source.aliases`. Chuẩn hóa dùng cùng NFC, chữ thường và khoảng trắng với tên. Tên chính xác active vẫn chặn alias thay thế nếu tên đó bị tiêu chí giá hoặc danh mục loại. Các candidate điện tử trong luồng tên thông thường giữ thứ tự ưu tiên.
- Alias được tra bằng phép so sánh bằng. Exact reference đứng trước kết quả substring sẵn có. Các bộ lọc dùng trong truy vấn chạy trước LIMIT. Nhiều hàng cùng khớp exact reference dẫn đến `AMBIGUOUS_IDENTITY` và Bot hỏi rõ. Không thêm fuzzy matching.
- Public/Admin browse tiếp tục dùng guard SKU `FP-` của baseline. Không thay REST, STOMP, ML wire, schema, migration, seed, auth hoặc luồng hội thoại. NER trong test là input tổng hợp theo contract, chưa kiểm live PhoBERT.

`SlotExtractor.java` có một thay đổi ở call site để truyền các cụm PRODUCT đã thu thập. `CatalogCriteria.java` dùng lại phép đánh dấu đoạn tên vốn có. Logic danh mục và alias đặt trong `FashionCriteria.java` và `ProductCatalogQuery.java`.

## Kiểm chứng offline

Java 21 chạy **209 focused tests** và **871 default tests**, mỗi lượt có 0 failures, errors và skipped. Đối chiếu Surefire XML với baseline giữ nguyên 854 test ID và bổ sung 17 ID. Các file test cũ chỉ được thêm ca. Test offline đọc dataset versioned thật và đưa đủ 60 alias cùng 30 SKU qua parser. SQL mock kiểm exact comparison, ưu tiên tên, active-only, thứ tự lọc và guard Public/Admin. Bản chụp 39 Surefire XML tại `default-xml/` giữ nguyên 871 ID sau lượt PostgreSQL.

Evidence local tại `backend/target/fashion-cr03-final/`, gồm `focused.log`, `default-verify.log`, `review.log` và `fixture-preparation.log`. Fixture được chuẩn bị offline với 82 SKU/ID duy nhất.

## PostgreSQL disposable đã kiểm chứng

Target `ai_chatbot_fashion_lookup_it` tại `127.0.0.1:5432`, PostgreSQL 17.9. Chỉ tạo khi database và cả ba tên role còn trống. Role LOGIN, NOINHERIT, NOSUPERUSER, NOCREATEDB, NOCREATEROLE, NOREPLICATION, NOBYPASSRLS, không membership. Giới hạn CONNECT và schema USAGE trên target. Migrator có CREATE trong schema public để áp V1/V2. Admin chỉ provisioning, grant và dọn. Không cấp quyền trên dev/shared.

| Role | Quyền cột |
|---|---|
| `ai_chatbot_fashion_lookup_it_migrator` | USAGE/CREATE trên schema public, áp V1/V2, kiểm history, validate và rerun. |
| `ai_chatbot_fashion_lookup_it_fixture` | INSERT `products(id, sku, name, category, price, stock_qty, attributes_json, is_active)` và `staff_users(email, password_hash, role)`. |
| `ai_chatbot_fashion_lookup_it_app` | SELECT `products(id, sku, name, category, price, stock_qty, attributes_json, is_active, created_at, updated_at)` và `staff_users(id, email, role, is_active, password_hash)`. Timestamp dùng cho browse. Staff SELECT dùng để login Admin tổng hợp và xác minh GET. |

Fixture commit 30 products từ dataset đã kiểm CR-02, 28 products điện tử canonical và 24 hàng tổng hợp cho ca alias trùng, inactive, exact-name priority và lọc trước LIMIT. Không nhập FAQ hoặc dữ liệu cá nhân. Runtime không có quyền ghi. Kiểm ACL và các thao tác bị từ chối trước/sau, đọc lại committed product counts. Mọi secret qua process và dọn đúng target/role theo tên và OID đã ghi.

Từ `backend/`, selector sau chỉ chạy trên target được duyệt với `FASHION_LOOKUP_IT_APPROVED=yes`, DB env runtime và credential Admin tổng hợp qua `FASHION_LOOKUP_ADMIN_EMAIL` / `FASHION_LOOKUP_ADMIN_PASSWORD`.

```powershell
.\mvnw.cmd -o -B -ntp -Ppostgres-it -Dit.test=FashionDemoLookupIT failsafe:integration-test failsafe:verify
```

**FashionDemoLookupIT đạt 5/5**, 0 failures, errors và skipped. V1/V2 áp từ schema rỗng, checksum canonical, validate đạt và rerun áp 0 migration. Schema khớp BE-43 về 10 bảng nghiệp vụ, 63 constraints và 27 indexes. ACL đúng 11 quyền cột INSERT cho fixture và 15 quyền cột SELECT cho app, trước và sau test.

| Nội dung | Kết quả và dòng minh chứng trong `postgres-verification.log` |
|---|---|
| Fixture đã commit | App đọc lại đúng 30 hàng Fashion, 28 điện tử và 24 probe. Dòng 15. |
| Lookup thật | 60/60 alias với NFC, hoa thường và khoảng trắng. 10 danh mục và 30 SKU đạt. Tên P025 tra đúng mẫu dù chứa “Áo thun”. SKU và tên chính xác giữ ưu tiên, tên bị lọc không bị thay bằng alias. Dòng 20–30. |
| Clarification và giới hạn | Alias có nhiều hàng đủ điều kiện làm Bot hỏi rõ. Ca match sau 21 hàng bị lọc vẫn được tìm thấy. Inactive bị bỏ qua và lỗi gõ không tạo fuzzy match. Dòng 23, 28. |
| Điện tử và cách ly HTTP | Lookup chuột Bluetooth đạt. Public GET và Admin GET thật trả 28 mẫu điện tử, 0 Fashion trong danh sách hoặc khi tìm SKU/alias. Admin login dùng tài khoản tổng hợp. Dòng 24, 29. |
| Cleanup | Snapshot sản phẩm và 871 test ID giữ nguyên. Database và ba role đã dọn theo tên/OID. Metadata dev/shared giữ nguyên. Dòng 31–40. |

Lượt tiền kiểm đầu dừng trước kết nối PostgreSQL vì thử đọc phần số trên SKU điện tử. Đã sửa guard SKU trước khi tạo tài nguyên. Dữ liệu sản phẩm, alias và size là dữ liệu demo tổng hợp. Live PhoBERT và React chưa kiểm trong lượt này.

## Phạm vi regression tối thiểu của CR-04

- Pin SHA CR-03, chạy `clean verify` trên Java 21 và đối chiếu 871 ID với `default-xml/`. Xác minh đóng gói JAR.
- Chạy lại BE-44 Level A A01–A10 bằng ML stub trên disposable được duyệt riêng vì CR-03 đổi production lookup. Dùng lại bằng chứng CR-02/CR-03 cho seed, 60 alias, 10 danh mục, 30 SKU và HTTP isolation nếu các file tương ứng giữ nguyên.
- CR-04 chỉ xác minh. Không thêm tính năng, không mở rộng ACL đang dùng và không merge.

**AI Usage Log.** Owner duyệt phạm vi CR-03 và một lượt PostgreSQL với ACL theo cột. Codex đối chiếu source, giữ ưu tiên lookup, chạy tests, xác minh HTTP và dọn tài nguyên theo OID. CR-04 chưa chạy.
