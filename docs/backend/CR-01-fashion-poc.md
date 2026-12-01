# CR-01 · Fashion Bot-only PoC

Gate 1 duyệt Option B trên nhánh `feature/backend-fashion-poc`, từ BE-45 `76216e1015acfd614eb02cac6f43e3ed83070374`. Thử nghiệm dùng schema 10 bảng, Flyway V1/V2 và API hiện hành. React fashion catalog và dữ liệu demo cuối cần Data/ML và Frontend xác nhận riêng.

## Ranh giới dữ liệu và nghiệp vụ

Fixture `backend/src/test/resources/fashion/fashion-poc-v1.json` được đánh dấu `SYNTHETIC_TEST_ONLY`. Hai hồ sơ dùng danh mục thử nghiệm `ao_thun` và SKU `FP-001` / `FP-002`. Dữ liệu chỉ được nạp bởi test integration có chốt target và role riêng. Giá, size và tồn trong fixture không đại diện cho cửa hàng. Ứng dụng và seed canonical giữ cách khởi động hiện tại.

- `fashion.colors` lưu mã màu chuẩn viết thường. `fashion.sizes` lưu mã size viết hoa và khoảng `height_cm` / `weight_kg` nếu có. Chỉ tư vấn khi cả hai số đo nằm trong cùng một size hợp lệ. Hai biên đều bao gồm. Nhiều size cùng khớp hoặc thiếu số đo/bảng size thì hỏi rõ.
- `fashion.variants` tùy chọn. Mỗi cặp `color` / `size` phải tồn tại tường minh và là duy nhất. `stock_qty` của cặp vắng hoặc `null` là chưa xác nhận, `0` là tồn ghi nhận bằng 0. Tồn tổng của sản phẩm giữ semantics riêng.
- Bot dùng dữ liệu xác minh được qua exact SKU hoặc tên, hoặc bộ lọc danh mục/thuộc tính/giá. PoC nhận size tường minh và số đo có đơn vị `cm` / `kg`. Màu dùng NER `COLOR` khớp cụm từ input. Câu hỏi có dấu hiệu yêu cầu màu nhưng thiếu thực thể thì hỏi rõ. Các nhánh low confidence, human override, FAQ và fallback giữ nguyên.
- Namespace `FP-` được loại khỏi Public/Admin browse và guard PATCH. Admin create vẫn dùng kiểm tra SKU đã bàn giao. Query nội bộ ưu tiên cách tìm tên điện tử sẵn có. Không xuất các key fashion qua REST, STOMP hoặc ML wire.

## Gói quyền PostgreSQL của lượt kiểm chứng

Cả hai target nằm trên PostgreSQL 17.9 tại `127.0.0.1:5432`. Chỉ tạo nếu **mọi tên database và role của đúng gói đều còn trống**. Admin chỉ dùng maintenance catalog để preflight, tạo tài nguyên, thực thi ACL và dọn. Tạo database từ `template0` với owner `postgres`. Mỗi role có `LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS`, không membership. Tạo secret riêng qua process. Thu hồi quyền mặc định của PUBLIC trên đúng database mới và schema `public` của nó. Chỉ ba role tương ứng có `CONNECT`. Migrator có `USAGE, CREATE` trên `public`, sở hữu objects do chính role tạo và chỉ áp canonical V1/V2, kiểm history, validate và rerun. App và fixture chỉ có `USAGE` trên schema và quyền cột bên dưới. Không dùng dev/shared test, không cấp quyền trên database có sẵn.

### FashionCatalogIT

| Database | Migrator | App | Fixture |
|---|---|---|---|
| `ai_chatbot_fashion_it` | `ai_chatbot_fashion_it_migrator` | `ai_chatbot_fashion_it_app` | `ai_chatbot_fashion_it_fixture` |

| Role | Table | SELECT | INSERT | UPDATE |
|---|---|---|---|---|
| App | `products` | `id, sku, name, category, price, stock_qty, attributes_json, is_active, created_at, updated_at` | — | `updated_at` chỉ phục vụ `FOR NO KEY UPDATE` |
| App | `staff_users` | `id, email, role, is_active, password_hash` | — | `created_at` chỉ phục vụ `FOR SHARE` |
| Fixture | `products` | — | `id, sku, name, category, price, stock_qty, attributes_json, is_active` | — |
| Fixture | `staff_users` | — | `email, password_hash, role` | — |

Fixture commit `INSERT` các sản phẩm tổng hợp và đúng một Admin tổng hợp. App kiểm identity, đọc sản phẩm và login, rồi gọi Public GET và Admin GET/POST/PATCH qua HTTP. POST dùng SKU Fashion bị validation từ chối. PATCH trực tiếp ID Fashion phải trả 404 và hàng giữ nguyên. Quyền UPDATE cột hỗ trợ cú pháp khóa PostgreSQL. Ca kiểm không thực hiện cập nhật business row. App và fixture không có quyền DDL, DELETE, TRUNCATE, chỉnh credentials, ghi sản phẩm qua runtime hoặc truy cập Flyway history. Xác minh ACL theo cột và các quyền bị từ chối trước/sau test. Selector Java 21 từ `backend/`:

```powershell
.\mvnw.cmd -o -B -ntp -Ppostgres-it -Dit.test=FashionCatalogIT failsafe:integration-test failsafe:verify
```

Set `FASHION_IT_APPROVED=yes` trong process được duyệt. Test đòi đúng `DB_URL`, `DB_USERNAME`, `FASHION_FIXTURE_USERNAME` và secret runtime/fixture từ environment. Fixture để lại dữ liệu đã commit trên disposable DB tới lúc dọn theo OID.

### BE-44 Level A, chạy lại A01–A10

| Database | Migrator | App | Fixture |
|---|---|---|---|
| `ai_chatbot_be44_it` | `ai_chatbot_be44_it_migrator` | `ai_chatbot_be44_it_app` | `ai_chatbot_be44_it_fixture` |

ACL lấy đúng từ `backend/scripts/be44_demo.py` và các hằng số được import từ `backend/scripts/be43_postgres.py`. Bảng khai triển toàn bộ grant trong gói disposable này.

| Role | Table | SELECT | INSERT | UPDATE |
|---|---|---|---|---|
| App | `customer_sessions` | `id, public_token_hash, created_at, expires_at` | `id, public_token_hash, created_at, expires_at` | — |
| App | `staff_users` | `id, email, role, is_active, password_hash` | — | `created_at` chỉ phục vụ khóa |
| App | `conversations` | `id, customer_session_id, assigned_staff_id, status, last_message_seq, created_at, updated_at` | `id, customer_session_id, assigned_staff_id, status, last_message_seq, created_at, updated_at` | `status, assigned_staff_id, updated_at, last_message_seq` |
| App | `messages` | `id, conversation_id, replied_to_message_id, client_message_id, sequence_no, sender_type, sender_staff_user_id, content, request_payload_hash, created_at` | `id, conversation_id, replied_to_message_id, client_message_id, sequence_no, sender_type, sender_staff_user_id, content, request_payload_hash, created_at` | — |
| App | `handoff_events` | — | `id, conversation_id, staff_user_id, reason, event_type, created_at` | — |
| App | `intent_predictions` | `id, message_id, model_version_id, intent_code, confidence, decision, created_at` | `message_id, model_version_id, intent_code, confidence, decision` | — |
| App | `model_versions` | `id, version` | — | — |
| App | `products` | `id, sku, name, category, price, stock_qty, attributes_json, is_active, created_at, updated_at` | `sku, name, category, price, stock_qty, attributes_json, is_active` | `name, category, price, stock_qty, attributes_json, is_active, updated_at` |
| App | `faqs` | `id, intent_code, subtopic, question, answer_template, is_active, updated_at` | `intent_code, subtopic, question, answer_template, is_active` | `intent_code, subtopic, question, answer_template, is_active, updated_at` |
| Fixture | `customer_sessions` | `id, created_at, expires_at` | `public_token_hash, created_at, expires_at` | — |
| Fixture | `staff_users` | `id, role, created_at` | `email, password_hash, role` | — |
| Fixture | `model_versions` | `id, version` | `version` | — |
| Fixture | `conversations` | `id, customer_session_id, assigned_staff_id, status, last_message_seq, created_at, updated_at` | — | — |
| Fixture | `messages` | `id, conversation_id, replied_to_message_id, client_message_id, sequence_no, sender_type, sender_staff_user_id, content, created_at` | — | — |
| Fixture | `handoff_events` | `id, conversation_id, staff_user_id, reason, event_type, created_at` | — | — |
| Fixture | `intent_predictions` | `id, message_id, model_version_id, intent_code, confidence, decision, created_at` | — | — |
| Fixture | `products` | `id, sku, name, category, price, stock_qty, attributes_json, is_active, created_at, updated_at` | `id, sku, name, category, price, stock_qty, attributes_json, is_active` | — |
| Fixture | `faqs` | `id, intent_code, subtopic, question, answer_template, is_active, updated_at` | `id, intent_code, subtopic, question, answer_template, is_active` | — |

Chạy `python -B backend/scripts/be44_demo.py` từ worktree PoC với `BE44_RUN_APPROVED=yes`, Java 21, báo cáo default verify và provisioning secret qua process. Harness áp canonical V1/V2, nạp đúng payload điện tử, tạo staff/model/Guest fixture, thực thi HTTP và STOMP với ML stub. Các thao tác được giới hạn theo bảng, gồm Grant cột, kiểm effective ACL, Insert fixture/demo, Select hậu kiểm và app DML theo các luồng Guest, Staff, Prediction, Product, FAQ. Không cấp DELETE, TRUNCATE, CREATE, history access hoặc quyền chỉnh credentials cho app/fixture. Harness giữ nguyên và tự dọn.

### Cleanup cho cả hai target

Ghi OID và owner đúng lúc tạo mỗi tài nguyên. Trước dọn, đóng process Backend, Failsafe và SQL client của chính lượt chạy. Đối chiếu tên, loại, OID và owner qua maintenance catalog, dọn database trước, rồi role fixture, app và migrator do lượt chạy tạo. Xác minh cả name và OID đã vắng. Nếu identity lệch hoặc có kết nối ngoài dự kiến, dừng và báo thay vì dọn cưỡng bức. Đối chiếu metadata bảo vệ trước/sau. Không sao chép log thô chứa secret vào Git.

## Minh chứng và giới hạn

**Quality Gate 2 · VERIFIED cho phạm vi kỹ thuật Bot-only.** Evidence local nằm dưới `backend/target/fashion-cr-final/`. Các lượt focused được tính riêng với default suite.

| Kiểm tra | Kết quả và minh chứng |
|---|---|
| Java 21.0.10 | CR-02 focused 16 ca, CR-03 focused cuối 346 ca. Clean verify và default verify sau sửa fixture đều đạt 854 ca, 0 failures, errors và skipped. Đủ 822 ID gốc và 32 ID mới. `default-verify.log` dòng 553–563, `post-fixture-default-verify.log` dòng 547–556. |
| PostgreSQL 17.9 | Áp canonical V1/V2, validate đạt, rerun có 0 migration mới. Schema khớp BE-43 về 10 bảng nghiệp vụ, 63 constraints và 27 indexes. ACL Fashion đúng 17 quyền cột cho app, 11 cho fixture trước và sau test. `postgres-fashion-retest.log` dòng 8–15, 27–30. |
| FashionCatalogIT | Chạy lại đủ 6/6, 0 failures, errors và skipped. Qua HTTP xác minh Public/Admin browse ẩn dữ liệu PoC và PATCH trực tiếp trả 404. Xác minh biên số đo, khớp đúng cặp màu–size, tồn 0/3/NULL, lọc trước LIMIT và behavior điện tử. Kết nối runtime độc lập đọc lại 26 hàng đã commit. `postgres-fashion-retest.log` dòng 20–30. |
| BE-44 Level A | A01–A10 đạt trong lượt trước trên cùng production code. Harness giữ nguyên và dùng PostgreSQL, HTTP, STOMP thật với ML stub tất định. `postgres-verification.log` dòng 54–79. |
| Cleanup | Tên và OID của cả hai database cùng sáu role ban đầu, và database Fashion cùng ba role ở lượt chạy lại, đều được xác minh vắng. Metadata dev/shared giữ nguyên. `postgres-verification.log` dòng 28–31, 73–80 và `postgres-fashion-retest.log` dòng 31–35. |

Lượt đầu có một ca Fashion thất bại do fixture điện tử dùng sai giá trị chuẩn. Đã sửa thành `Chuột` / `Bluetooth` theo `CatalogVocabulary` và giữ nguyên các assertion. Hai lỗi sớm hơn ở compile Jackson và mock truy vấn cũng đã được sửa trước khi chốt kết quả focused. V1/V2 giữ nguyên Git blob. Checkout Windows trong worktree PoC dùng CRLF và Flyway xác nhận checksum canonical.

Live PhoBERT, React fashion catalog và dataset demo cuối vẫn cần xác nhận riêng. Production chỉ nhận các thuộc tính PoC qua luồng Bot nội bộ. Dữ liệu kiểm thử giữ nhãn `SYNTHETIC_TEST_ONLY`.

**AI Usage Log.** Project Owner duyệt phạm vi PoC, fixture tổng hợp, allowlist, hai target disposable ban đầu và một lượt chạy lại Fashion với cùng ACL. Codex triển khai và rà diff, chạy test, sửa fixture, đối chiếu XML và xác minh cleanup. Gate 2 chỉ áp dụng cho phạm vi kỹ thuật đã duyệt.
