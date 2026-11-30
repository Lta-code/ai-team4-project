# BE-35 — ACL và tính nhất quán của dữ liệu Product/FAQ

**Quality Gate 2: VERIFIED.** BE-35 thêm `AdminKnowledgeConsistencyIT`, chạy qua HTTP, security chain, service và PostgreSQL thật. Fixture chỉ dùng dữ liệu tổng hợp. Baseline là `912d9a4a3b5063e6990f543c0fdfdf85e811deca` trên `feature/backend`.

## 1. Tiêu chí nghiệm thu

| Tiêu chí | Kết quả | Minh chứng |
| --- | --- | --- |
| AC-01 · Public Catalog ACL | PASS | E-01 trả cùng nội dung cho Anonymous, credential Guest hợp lệ, STAFF và ADMIN. Chỉ có sản phẩm active. Mỗi item có đúng `id`, `sku`, `name`, `category`, `price`, `stockQty`, `attributes`. Test kiểm tra phân trang, query trùng, giới hạn trang và ẩn metadata nội bộ. |
| AC-02 · Admin ACL | PASS | Sáu route Product/FAQ đi qua security chain thật. Mỗi route kiểm tra credential thiếu, Guest, Bearer sai, hết hạn, đã logout, tài khoản inactive, STAFF và ADMIN bị hạ role. Các request bị từ chối, kể cả giả mạo ID hoặc role, giữ nguyên dữ liệu đọc từ connection độc lập. Request sai query, UUID, giá, template và field trả lỗi hợp đồng. |
| AC-03 · Product | PASS | Admin tạo, cập nhật, deactivate và reactivate cùng ID. E-01 và BE-22 đọc đúng giá và tồn kho từ `NULL` sang `0`, thuộc tính được cập nhật, metadata nguồn được giữ kín. SKU chuẩn hóa, trùng SKU trả `DUPLICATE_SKU`. Tìm theo tên trên Catalog trả các kết quả duyệt, còn BE-22 ưu tiên nhận diện chính xác và loại bản ghi inactive. |
| AC-04 · FAQ | PASS | Admin tạo, sửa, deactivate và reactivate FAQ `SHIPPING_POLICY` / `SHIPPING_FEE`. BE-23 chọn đúng bản ghi active, BE-24 và renderer giữ nguyên nội dung literal. Pair active trùng, template có placeholder chưa duyệt và routing ngoài allowlist đều có ca kiểm. `SHIPPING_TIME` tiếp tục không có evidence. |
| AC-05 · Concurrency | PASS | Bốn checkpoint, mỗi bảng một commit và một rollback. Reader dùng connection độc lập đọc toàn bộ tuple cũ trong lúc writer giữ tuple mới. Sau commit, giao dịch mới nhận dữ liệu mới. Lỗi PostgreSQL `23514` trong cùng transaction làm cả PATCH rollback và duy trì tuple cũ. |
| AC-06 · Decision Engine | PASS | Fixture xác định trước kiểm tra `AUTO_REPLY`, `HANDOFF`, `CLARIFY` khi câu hỏi trộn phí và thời gian giao, thiếu giá, giá trị zero, confidence thấp, Product/FAQ inactive và routing không hỗ trợ. Default suite tái kiểm evidence mơ hồ và các policy BE-22/23/24 hiện có. |
| AC-07 · PostgreSQL integrity và ACL | PASS | Product SKU unique và partial unique FAQ được thực thi bằng lỗi HTTP `409`. Hai lỗi `CHECK` làm rollback thật. Postflight ghi nhận 9 FK và 37 CHECK đã validate. Effective ACL đúng theo cột, 42 thao tác bị PostgreSQL từ chối với `42501`, sáu giá trị `staff_users.created_at` giữ nguyên. |

## 2. Ma trận HTTP

Các ô dưới ghi mã HTTP kỳ vọng và thực tế trùng nhau. `Guest` dùng credential hợp lệ có hash được lưu trong session fixture. E-01 là route công khai và bỏ qua credential, gồm cả Bearer sai. Kiểm thử E-01 xác minh projection công khai. Ca dùng Guest trên Admin route xác minh Guest không đáp ứng yêu cầu Staff Bearer của các route đó.

| Method và route | Anonymous | Guest | STAFF | ADMIN active | Bearer sai, hết hạn, đã logout hoặc tài khoản inactive | ADMIN bị hạ role |
| --- | --- | --- | --- | --- | --- | --- |
| `GET /api/v1/products` | 200 | 200 | 200 | 200 | 200 với Bearer sai | Không áp dụng |
| `GET /api/v1/admin/products` | 401 | 401 | 403 | 200 | 401 | 403 |
| `POST /api/v1/admin/products` | 401 | 401 | 403 | 201 | 401 | 403 |
| `PATCH /api/v1/admin/products/{productId}` | 401 | 401 | 403 | 200 | 401 | 403 |
| `GET /api/v1/admin/faqs` | 401 | 401 | 403 | 200 | 401 | 403 |
| `POST /api/v1/admin/faqs` | 401 | 401 | 403 | 201 | 401 | 403 |
| `PATCH /api/v1/admin/faqs/{faqId}` | 401 | 401 | 403 | 200 | 401 | 403 |

Body lỗi dùng `UNAUTHENTICATED` cho `401`, `FORBIDDEN` cho `403`, `VALIDATION_ERROR` cho `400`, và `INTERNAL_ERROR` cho lỗi CHECK bên trong PATCH. Response lỗi CHECK không chứa SQLSTATE hoặc tên constraint. Header giả mạo thiếu quyền bị từ chối dù request tự khai `ADMIN`.

## 3. Transaction và knowledge consistency

- Admin write thực thi ở `READ_COMMITTED`. E-01 và BE-23 dùng read-only với isolation mặc định của database này là `read committed`. BE-22 dùng read-only `REPEATABLE_READ`. Các assertion về dữ liệu mới bắt đầu một lượt đọc mới sau khi `afterCompletion` xác nhận commit.
- `JdbcClient` spy chỉ đăng ký checkpoint trong test, còn SQL thực thi theo đường production. Latch có timeout và được nhả trong `finally`. Test ghi nhận cùng backend PID và transaction ID ở writer và xác nhận reader có backend PID khác. Writer đọc tuple mới của chính nó, reader đọc lại toàn bộ tuple đã commit rồi đối chiếu qua E-01/BE-22 hoặc Admin FAQ/BE-23/BE-24. Fault injection chạy trên chính connection và transaction của writer, sử dụng CHECK giá âm cho Product và answer rỗng cho FAQ.
- Đọc mã `StaffAccountLock` xác nhận query dùng `FOR SHARE`. `UPDATE (created_at)` là quyền SQL thật đã được phê duyệt cho khóa đó. Một probe `UPDATE` không khớp row kiểm quyền. Sau các request, migrator dùng kết nối read-only để so sánh sáu timestamp với giá trị mặc định ghi nhận từ lúc tạo fixture.

## 4. PostgreSQL và scope ACL

PostgreSQL 17.9 tại `127.0.0.1:5432`. Database dùng một lần `ai_chatbot_be35_it`, owner database là `postgres` phục vụ provisioning và cleanup. Ba role được tạo mới đều `LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS`. Cả ba có `CONNECT` và `USAGE` trên `public`. Migrator thêm `CREATE` trên schema để sở hữu các object Flyway tạo. Quyền `PUBLIC` trên database và schema bị thu hồi trong database dùng một lần.

| Role | Bảng | SELECT | INSERT | UPDATE | Mục đích |
| --- | --- | --- | --- | --- | --- |
| `ai_chatbot_be35_it_app` | `staff_users` | `id`, `email`, `role`, `is_active`, `password_hash` | — | `created_at` | Staff login, đọc trạng thái/role hiện hành và thực thi `FOR SHARE`. |
| `ai_chatbot_be35_it_app` | `products` | `id`, `sku`, `name`, `category`, `price`, `stock_qty`, `attributes_json`, `is_active`, `created_at`, `updated_at` | `sku`, `name`, `category`, `price`, `stock_qty`, `attributes_json`, `is_active` | `name`, `category`, `price`, `stock_qty`, `attributes_json`, `is_active`, `updated_at` | E-01, BE-22 và các thao tác Admin đã phê duyệt. |
| `ai_chatbot_be35_it_app` | `faqs` | `id`, `intent_code`, `subtopic`, `question`, `answer_template`, `is_active`, `updated_at` | `intent_code`, `subtopic`, `question`, `answer_template`, `is_active` | `intent_code`, `subtopic`, `question`, `answer_template`, `is_active`, `updated_at` | Admin FAQ, BE-23 và evidence của BE-24. |
| `ai_chatbot_be35_it_fixture` | `staff_users` | `id` | `email`, `password_hash`, `role` | `role`, `is_active` | Tạo synthetic Staff/ADMIN và thay role/trạng thái để kiểm tra thu hồi quyền. |
| `ai_chatbot_be35_it_fixture` | `customer_sessions` | — | `public_token_hash`, `created_at`, `expires_at` | — | Tạo đúng một credential Guest tổng hợp. |
| `ai_chatbot_be35_it_fixture` | `products` | — | `sku`, `name`, `attributes_json` | — | Tạo một Product tổng hợp có metadata nguồn. |
| `ai_chatbot_be35_it_migrator` | Object do Flyway tạo | Quyền owner | Quyền owner | Quyền owner | Áp canonical V1 và kiểm tra hậu trạng bằng transaction read-only. |

App và fixture không có quyền DDL, TEMP, DELETE/TRUNCATE Product/FAQ, truy cập Flyway history, predictions hoặc bảng ngoài scope. Các probe còn xác minh app không thay role, trạng thái, email, password hash của Staff, SKU/ID/timestamp nguồn Product hoặc ID của FAQ. Fixture không đọc hoặc sửa credential đã lưu, không SELECT hay UPDATE Product, không đọc/ghi FAQ. Toàn bộ 42 probe trả `42501`.

Flyway history chỉ có V1, checksum `159877715`, `success=true`. Trước cleanup có 4 products, 3 FAQs và 1 Guest session tổng hợp. Database OID `37380` và role OID `37377`–`37379` đều được đối chiếu trước khi drop. Hậu kiểm xác nhận các tên và OID này đã vắng mặt.

## 5. Cách tái hiện và kết quả

Chạy từ `backend/` với Java 21. Chuẩn bị lại đúng disposable database và quyền theo bảng trên. Đặt credentials riêng qua environment cho các identity tương ứng với `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `FLYWAY_USER`, `FLYWAY_PASSWORD`, `BE35_FIXTURE_USERNAME` và `BE35_FIXTURE_PASSWORD`. Khi chạy Flyway dùng migrator, chuyển sang app khi chạy Failsafe. Giữ V1-only, `AI_PROCESSING_ENABLED=false` và chỉ dùng fixture tổng hợp.

```powershell
.\mvnw.cmd -o -B -ntp verify
java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=test,migration --spring.flyway.target=1
.\mvnw.cmd -o -B -ntp -Ppostgres-it -Dit.test=AdminKnowledgeConsistencyIT failsafe:integration-test failsafe:verify
```

| Lần chạy dùng cho nghiệm thu | Tests | Failures | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: |
| Default verify với Surefire | 753 | 0 | 0 | 0 |
| Failsafe chọn đúng `AdminKnowledgeConsistencyIT` | 3 | 0 | 0 | 0 |
| Tổng số test phân biệt | 756 | 0 | 0 | 0 |

Hai lệnh nghiệm thu không lặp test của nhau. Baseline Gate 1, lượt thử trước khi sửa assertion/fixture và kết quả PostgreSQL lịch sử BE-34 được giữ riêng, không cộng vào tổng nghiệm thu. Hai lỗi lượt thử thuộc test, gồm credential STAFF hết hạn do clock fixture tiến trước và phép so sánh chuỗi `0.0` với `0.00` của Jackson. Lượt đạt kiểm giá trị số bên trong PostgreSQL, đồng thời vẫn kiểm tra chuỗi `0.00` ở response HTTP.

### Chỉ mục bằng chứng

| Log trong `backend/target/be35-final/` | Dòng | Bằng chứng |
| --- | --- | --- |
| `default-verify.log` | 20, 136, 178, 405, 409, 495–504 | Test compile Java 21, regression BE-22/23/24 và E-01, 753 test và `BUILD SUCCESS`. |
| `disposable-verify.log` | 58–68, 72–77 | Hai nhóm ACL, bốn checkpoint, kết quả Product/FAQ, 3 test và `BUILD SUCCESS`. |
| `disposable-run.log` | 2–30 | Names trống trước provisioning, các identity, V1 checksum, GRANT đúng cột, partial UNIQUE và probe lock capability. |
| `disposable-run.log` | 31–72 | 42 lần PostgreSQL từ chối do thiếu quyền. |
| `disposable-run.log` | 86–92 | Xác nhận báo cáo Failsafe, 6 timestamp, V1/ACL/constraint sau test và cleanup theo OID. |
| `protected-delivery.log` | 1–9 | Tám SHA-256 đúng baseline, detached BE-11 giữ HEAD và dirty paths. |

## 6. Security review, giới hạn và AI Usage Log

- Review trước giao chỉ xét test và báo cáo này. `target/`, tài liệu cá nhân, migrations V1/V2, seed và production code nằm ngoài commit. Hash của hai DOCX và nội dung đang dở tại detached BE-11 khớp baseline. Quyền trên dev/shared database và cấu hình mặc định của AI giữ nguyên.
- Kết quả PostgreSQL áp dụng cho V1 và ACL của môi trường dùng một lần. Live PhoBERT, Frontend E2E, deployment ACL và production readiness chưa được kiểm thử. Các câu trả lời và tài khoản fixture đều là synthetic. Test chỉ đọc snapshot hợp lệ trước commit và mở lượt đọc mới sau commit.
- **AI Usage Log, 2026-11-30.** Project Owner phê duyệt Gate 1, hai file, V1-only, exact ACL, checkpoint/rollback và Git delivery sau Gate 2. Codex đọc mã và hợp đồng, thêm test/report, chạy lệnh kiểm thử, đối chiếu effective ACL và dọn disposable resources. Codex sửa fixture clock và assertion số trong test sau lượt đầu. Quyền đã phê duyệt và hành vi production được giữ nguyên trong lượt chạy lại.
