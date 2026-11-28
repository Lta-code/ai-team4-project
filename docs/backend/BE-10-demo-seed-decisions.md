# BE-10 — Controlled Demo Seed Data

## Kết quả cuối ngày 28/11/2026

BE-10 tiếp tục trên `feature/backend` từ `6c69e4c`. User chỉ định dùng nguồn v2.1.0 do Dương cung cấp và chọn FAQ phù hợp với MVP. Backend Owner duyệt `ai_chatbot_app` và cấp hai quyền `INSERT` tạm. Development import, committed rerun, read-back và thu hồi quyền đều đã xác minh. Staff giữ deferred theo D07.

| Kiểm tra | Kết quả |
| --- | --- |
| D01 nguồn | `electronics_retail_v2.1.0.sql`, 26/11/2026, SHA-256 `39ce6b359c690f366de449606984fe487550024c1e8aa356345fd5d0453998bc` |
| D02 products | 28/28 active. 9 điện thoại, 8 laptop, 3 máy tính để bàn, 2 tablet, 2 màn hình và 4 phụ kiện. |
| D02 FAQ | Review 100. Chọn 36 active, hoãn 36 có placeholder, 27 ngoài tập MVP và 1 inactive. |
| Canonical V1 | SHA-256 `f8fe586b46a43aaa65baca41c461e833131c0405c9478e1e0b873184ddbc5951`, Flyway checksum `159877715` |
| CR V2 | SHA-256 `413022d706894202be8768ac2c9d967190682ca76b27c3cf8d081c4f0f7e3979` |
| Test role | `127.0.0.1:5432/ai_chatbot_test`, session/current role `ai_chatbot_test_app`, quyền SELECT và INSERT trên products/faqs. Hai bảng có 0/0 dòng trước và sau regression. |
| Dev role | `127.0.0.1:5432/ai_chatbot_dev`, PostgreSQL 17.9, session/current role `ai_chatbot_app`. Preflight có 0/0 dòng và xác minh `SELECT` cùng `INSERT` tạm trên đúng hai bảng. Sau seed role trở về baseline `SELECT` trên 10 business tables. |

### Mapping catalog

`sku`, `product_name`, `category`, `price_vnd`, `stock_quantity`, `attributes` và `active` lần lượt vào `sku`, `name`, `category`, `price`, `stock_qty`, `attributes_json` và `is_active`. Giữ giá VND nguyên vẹn và 28 `stock_qty` NULL. Giữ attributes gốc, đặt `retailer`, `source_sku`, `source_url`, `price_region`, `price_checked_on` và `source_availability` trong `attributes_json.source` để truy vết snapshot. Trạng thái hiển thị trên web chỉ là provenance. SKU ổn định. PostgreSQL sinh UUID khi INSERT lần đầu.

### Mapping FAQ

| Nhóm nguồn | Quy tắc chọn | Intent lưu | Số dòng |
| --- | --- | --- | --- |
| `catalog_lookup` | `find_model` | `PRODUCT_SEARCH` | 1 |
| `device_selection` | Toàn bộ câu chọn thiết bị theo nhu cầu và ngân sách | `PRODUCT_SEARCH` | 12 |
| `compatibility` | 11 hướng dẫn kiểm tra tương thích không cần số liệu SKU | `PRODUCT_INFO` | 11 |
| `accessories` | 5 hướng dẫn chọn/kiểm tra phụ kiện thông dụng | `PRODUCT_INFO` | 5 |
| `shipping` | `fee`, `delivery_schedule`, `multiple_items_shipping` | `SHIPPING_POLICY` | 3 |
| `after_sales` | `returns`, `inspect_on_delivery`, `missing_accessory`, `exchange_wrong_variant` | `RETURN_POLICY` | 4 |

Giữ nguyên question, answer_template và active của hàng được chọn. Dùng subtopic uppercase. Ánh xạ `fee` → `SHIPPING_FEE`, `delivery_schedule` → `SHIPPING_SCHEDULE`, `multiple_items_shipping` → `SHIPPING_MULTIPLE_ITEMS` và `returns` → `RETURN_CONDITIONS`. FAQ UUID v5 dùng namespace URL và tên `https://github.com/Lta-code/ai-team4-project/demo-data/electronics-retail/faq/{source_intent}/{source_subtopic}`, ổn định khi đổi tên canonical. Cặp intent/subtopic canonical duy nhất trong tập đã chọn.

Các câu giữ lại phục vụ tra mẫu, tư vấn, giao hàng và đổi trả chung. Các câu có placeholder cần fact binding được duyệt. Audit xác nhận 14 loại placeholder, gồm `storage_gb`. Các câu về giao dịch riêng, khuyến mãi, sửa chữa và setup nằm ngoài tập demo. Khi tích hợp FAQ, Backend tiếp tục áp dụng hard rules cho yêu cầu gặp người thật, khiếu nại và đơn hàng riêng. Mười một nhãn PhoBERT dùng cho prediction. BE-10 giữ taxonomy sáu nhãn của FAQ và tập này không seed `HUMAN_SUPPORT` hoặc `OTHER`.

### Verification và delivery

- Dataset canonical nạp payload transaction-local từ file đã chuẩn hóa. PostgreSQL dùng chung core cho test rollback và import riêng trên development. Raw SQL nguồn chỉ được đọc để mapping.
- Default build 17/17 và 128/128 PostgreSQL integration tests PASS, gồm 54 `DemoSeedIT`. Tổng 145 test riêng biệt, 0 failures, 0 errors, 0 skipped. Test history giữ V1 `1:159877715`, `FlywayMigrationIT` báo 0 migration.
- Trên PostgreSQL test, first run insert 28 products và 36 FAQ. Rerun insert 0, skip 28/36. Repository đọc lại business payload, NULL stock và active FAQ đúng cặp. Conflict ở FAQ cuối rollback toàn bộ product và FAQ vừa insert. Entrypoint commit từ chối test target.
- Development first run commit 28 products và 36 FAQ. Committed read-back trong kết nối mới đối chiếu đầy đủ business payload với dataset, xác nhận 28 `NULL` stock. Rerun qua kết nối riêng insert 0, skip 28 products và 36 FAQ. Snapshot SHA-256 của các dòng đầy đủ, gồm UUID và timestamps, giống nhau sau cả hai lần commit.
- D04/D05 đã xác minh. `ai_chatbot_migrator` sở hữu hai bảng và thực hiện `REVOKE INSERT ON TABLE public.products, public.faqs FROM ai_chatbot_app RESTRICT`. Catalog diff chỉ mất đúng hai quyền `INSERT` tạm, giữ nguyên các ACL khác và Flyway history V1. Runtime `SELECT` trên 10 bảng và read-back toàn bộ dataset đều đạt sau thu hồi.
- Logs local tại `backend/target/be10-resume`. `dev-preflight.log` ghi target, grants và Flyway history. `dev-seed-delivery.log` ghi first run, rerun và committed read-back. `dev-permission-restoration.log` ghi thu hồi và xác minh quyền. `dataset-review.json` ghi quyết định cho đủ 100 FAQ.
- Giữ lại kết quả 145/145 test của đợt chuẩn bị. Lượt final chạy đúng seed, committed read-back, rerun, thu hồi quyền và postflight. V1/V2, detached worktree BE-11 và tài liệu người dùng giữ nguyên.

---

## Báo cáo giai đoạn test fixture trước khi resume

Các trạng thái, số liệu kiểm thử và SHA bên dưới ghi nhận thời điểm trước khi nhận nguồn v2.1.0.

## 01. Task và final technical status

BE-10 / Controlled Demo Seed Data / EPIC02 Spring Boot and PostgreSQL Foundation / G2 / P0.
Backend Owner Nguyễn Huy Dũng; Data Owner Lê Bá Tùng Dương. Ngày25/11/2026, Asia/Saigon.

**Final technical status: BLOCKED cho toàn bộ BE-10.**
Phần được duyệt đã IMPLEMENTED và VERIFIED: explicit SQL core/psql rollback verification, source validation, stable identities/conflict handling, actual PostgreSQL integration tests và repository compatibility.
Mandatory official Data/development committed delivery chưa đạt; không báo IMPLEMENTATION_READY_FOR_REVIEW/ACCEPTED hoặc Mark Done.

Evidence phê duyệt: user “BE-10 — PARTIAL APPROVAL AND SAFE EXECUTION CONTINUATION” và follow-up xác nhận tự trao đổi với Dương, chỉ cho test fixtures/rollback; D01/D02/development write còn PENDING; không commit/push trước completion gate.
Không gửi tin nhắn hoặc liên hệ Data Owner. Không development seed, staff account, GRANT hay BE-11.

## 02. Repository và technology baseline

| Kiểm tra | Actual |
| --- | --- |
| Workspace / remote | D:/Uet/Third_Year/AI/Project/ai-team4-project / https://github.com/Lta-code/ai-team4-project.git |
| Branch | feature/backend |
| Starting/final HEAD, origin/feature/backend sau fetch | `97afcbd1daee714fc408c8aad90a89ec0a57ed5d` |
| BE-08/BE-09 ancestry | merge-base --is-ancestor exit0 cho cả25c867f/97afcbd |
| main / origin/main | `09007f81b562deae0fd9414e383c6bed9855c355`, không merge |
| Initial tracked/index | Trống; report preflight và2 user DOCX đã untracked |
| Java/Maven | Temurin25+36-LTS; compiler release21, actual class major65; wrapper Maven3.9.12 |
| Baseline giữ nguyên | Boot3.5.16, PG17.9/JDBC42.7.11, Hibernate6.6.53.Final, Flyway11.7.2; POM/wrapper không đổi |
| Java21 direct runtime | NOT RUN; không cài JDK/thay system JAVA_HOME |

## 03. Source inventory và provenance

| Nguồn đã đọc/đối chiếu | Vai trò / version / giới hạn |
| --- | --- |
| `../Đặc tả Bài Toán.docx` | SRS/SDD v2.0, 30/10/2026; §1.4/1.7/3.2–3.4/5.5/7.3–7.6/9.4–9.7 liên quan seed, facts, data và evaluation |
| `Đặc tả Bài Toán.docx` tại repo root | WBS, nội dung khác SRS cùng tên; BE-10 yêu cầu import sản phẩm/FAQ mẫu |
| `AI_Chatbot_Backend_Lo_Trinh_Trien_Khai_Chi_Tiet.docx` tại repo root | Tên thực tế không có suffix (2); BE-08–11 và consumers BE-21/22/23 |
| `../AI_Chatbot_PostgreSQL_Package.zip` | Đọc toàn bộ optional seed, design notes; so V1 nguồn và repo nguyên bytes |
| `docs/backend/BE-01-requirements-review.md` | Phạm vi và các quyết định Data/FAQ chưa xác nhận |
| `docs/backend/auth-state-contract.md` | Ranh giới auth/staff/credentials, không tự chọn encoder |
| `docs/backend/api-contract.md`, `openapi.yaml` | Product/FAQ active, NULL semantics; không triển khai APIs |
| `docs/backend/ml-contract.md` | Sáu intent; ML không sinh facts; HUMAN_SUPPORT/OTHER không tự auto-reply |
| `docs/backend/BE-07-database-connection-decisions.md` | Credential loader và isolation đã có |
| `docs/backend/BE-08-flyway-migration-decisions.md` | V1 immutable, migration identity/history |
| `docs/backend/BE-09-entity-repository-decisions.md` | 10 entities, 70 columns, test DML approval, rollback baseline |
| `backend/README.md`, POM, profiles, V1, Product/Faq/IntentCode và repositories | Actual implementation và invocation conventions |
| Approved catalog, FAQ, taxonomy/manifest do Dương xác nhận | **MISSING** trong repo hiện tại, origin/main và các nguồn local đã tìm; không có approval evidence |

Các đường dẫn nguồn ngoài repo tính từ repository root. Không có PDF để đối chiếu.
Đã liệt kê thư mục cha (repo + SRS DOCX + ZIP), repo files và origin/main sau fetch.
Không suy ra rằng một deliverable không tồn tại ở mọi máy hoặc remote branch chưa kiểm tra.

| File | SHA-256 |
| --- | --- |
| Parent SRS DOCX | `5d7be5b80c0d427556971980edbe37d6c60308a7d75e820635424b707d81c742` |
| ZIP | `6d1a3a8c06cbb25995dfe826390398b7253c23808ee3b83c6071d0c0386c2ab8` |
| Root WBS DOCX (untracked, preserve) | `a6396346b3de195f1d062bcca0a5dda6adf3b7f6c4468fa8d77017ec715fa36b` |
| Root roadmap DOCX (untracked, preserve) | `88b69dcf0863fc1cf25d13590d2f5efb7c68cb390273770658a6cef12a39d450` |


## 04. Requirement / deliverable mapping

| Nguồn | Deliverable | Consumer | Scope / verification |
| --- | --- | --- | --- |
| Roadmap BE-10.1 | Review optional SQL; nhận catalog/FAQ chuẩn từ Dương | BE-21/22/23 | Review sample xong; approved source còn thiếu |
| Roadmap BE-10.2 | Import riêng, idempotent, giữ dữ liệu cũ | Local/demo operator | Implemented/verified test-only mechanism; official/dev execution pending |
| Roadmap BE-10.3 | Kiểm active, SKU, subtopic, counts, safe reset | Product/FAQ consumers | Mapping §07–09;50 seed-specific cases verified; official Data pending |
| SRS §1.4 | Khoảng 20–30 sản phẩm giả lập | Demo | Count chính xác theo approved Data source, không tự giảm còn 3 |
| SRS BR-04, §7.3; canonical V1 | NULL price/stock là UNKNOWN | BE-22 | Mapping giữ NULL, không ép 0 |
| SRS BR-CT-01, §9.4; roadmap BE-23 | FAQ active đúng subtopic, approved answer | BE-23 | Không chọn FAQ chỉ theo intent; không triển khai matching trong BE-10 |
| SRS BR-CT-08, §9.6–9.7 | Source/version, synthetic disclosure | Data/ML evaluation | Không gọi sample là shop facts hoặc seed tests là AI accuracy |
| WBS + roadmap BE-10 | Products/FAQ; không ghi staff bắt buộc | Demo | Staff conditional theo Master §E.3 D07; đề xuất loại khỏi BE-10, chờ xác nhận |
| Roadmap BE-11 | Integrity suite | Task sau | Out of scope; chỉ chạy regression đã có |
| Roadmap BE-21/22/23 | Slots, query service, matching | Task sau | Chỉ đối chiếu input; không triển khai |


## 05. Optional seed suitability assessment

Artifact: `AI_Chatbot_PostgreSQL_Package.zip::demo_seed_optional.sql`.
Size: **1362 bytes**, SHA-256:
`2942eba026a5f955e4d6e30c7fc98a0a7453eca9777d8f44f9001cc6ca88b926`.

| Nội dung | Actual / đánh giá |
| --- | --- |
| Products | 3: DEMO-HEADPHONE-01, DEMO-HEADPHONE-02, DEMO-CHARGER-01 |
| FAQs | 3: SHIPPING_POLICY/SHIPPING_FEE; SHIPPING_POLICY/SHIPPING_TIME; RETURN_POLICY/RETURN_WINDOW |
| Active | Cả 6 rows dựa default TRUE; script không ghi is_active explicit |
| NULL | Charger stock_qty NULL; cả 3 price có dữ liệu; không có inactive sample |
| Intent | Chỉ SHIPPING_POLICY, RETURN_POLICY, nằm trong sáu stored labels |
| Answer provenance | Text tự nhận demo, chưa có chính sách được phê duyệt; yêu cầu liên hệ nhân viên; chưa là FAQ source được Data Owner duyệt |
| Staff / model / training / chat | Không có |
| DML | Hai INSERT, explicit columns; không UPDATE/UPSERT/DELETE/TRUNCATE/DROP/DDL |
| Identity | Không fixed UUID; dùng database defaults; SKU stable trong sample |
| Rerun | Plain INSERT: vi phạm duplicate SKU/active FAQ index; không idempotent |
| Transaction / target | Không BEGIN/COMMIT, không guard target/role; nếu chạy nguyên file không có atomic boundary được bảo đảm |
| Credentials | Không hard-coded password/hash/token |
| Search path | Dùng tên bảng không schema-qualified; phải điều chỉnh khi tạo artifact kiểm soát |
| Package instructions | Chỉ isolated demo DB; sample không được quảng bá là actual shop facts |

**Reusable sau approval:** field examples, Unicode/JSONB/NULL semantics và cấu trúc explicit INSERT.
**Requires adaptation:** transaction, target/role/schema guards, explicit active flags, validation, comparison, counts và failure propagation.
**Không được dùng nguyên trạng:** thiếu idempotence/conflict detection/atomicity/guards.
**Không phải complete approved catalog:** chỉ 3 products, chưa có source version/approval của Dương.
Không thực thi hướng dẫn cũ dùng postgres trong package; actual BE-08 identities và immutable Flyway lifecycle có precedence về deployment.
Không thêm 17–27 products hoặc chính sách cửa hàng để lấp thiếu nguồn.


## 06. Dataset manifest / actual fixture

| Thuộc tính | Fixture đã implement/verify | Official dataset |
| --- | --- | --- |
| Source | Optional SQL sample ở §05, chuyển JSON cho tests; synthetic FAQ UUIDs và explicit flags | PENDING D01 |
| Version / classification | be10-optional-sample-adapted-test-v1 / TEST_FIXTURE | PENDING D01/D02 |
| Fixture file SHA256 | `466f363506ba005e8dbd5f51bfa3ac6110be850bd7edb84821bb0918bc033c16` (2070 bytes) | Chưa có |
| Products total/active/inactive | 3/3/0 | Chưa chốt exact count từ mục tiêu20–30 |
| FAQs total/active/inactive | 3/3/0; ba pairs ở §05 | Chưa chốt count/taxonomy/answers |
| Staff |0, tạm hoãn, quyết định cuối PENDING | D07 PENDING |
| First run transaction-scoped | Insert3 products+3 FAQs, read-back đủ source fields | NOT RUN |
| Exact rerun transaction-scoped | Insert0, skip3+3; IDs/payload/timestamps unchanged | NOT RUN |
| Committed seed records |0; verification kết thúc ROLLBACK | NOT RUN/BLOCKED |
| Final test/dev business rows | Cả10 tables mỗi DB0 | Không official seed |

Test variants rõ là synthetic: NULL/zero/max numeric, nested JSONB/Unicode/quoted SQL-like text, inactive records, duplicate/invalid input và unrelated/conflicting rows.
Không xem fixture adaptation hash là hash nguyên optional SQL. Raw optional source hash ở §05, đã review và không execute nguyên trạng.
Không tự bổ sung products/answers thành dataset chính thức.

## 07. Product source-to-schema mapping (implemented fixture contract)

Source field names là input contract đã IMPLEMENTED/VERIFIED cho TEST_FIXTURE; không coi đây là format chính thức Data Owner đã duyệt.
Products dùng optional id, đầy đủ7 business fields; unknown fields/source-controlled timestamps bị reject.

| Source field | Target / PostgreSQL | Java | Nullable / default | Validation / transformation |
| --- | --- | --- | --- | --- |
| id nếu source quản lý | products.id / UUID | UUID | NOT NULL, gen_random_uuid() | UUID hợp lệ; supplied UUID so identity; omit thì gen_random_uuid(), skip giữ existing ID |
| sku | sku / VARCHAR(80), UNIQUE | String | NOT NULL | BTRIM khác rỗng, tối đa 80 ký tự; unique exact trong source; không tự đổi case/trim source |
| name | name / VARCHAR(255) | String | NOT NULL | BTRIM khác rỗng, tối đa 255 ký tự; giữ Unicode |
| category | category / VARCHAR(120) | String | NULL allowed | NULL khác empty; tối đa 120 ký tự; taxonomy theo Data source |
| price | price / NUMERIC(12,2) | BigDecimal | NULL allowed, không default giá | Exact decimal, 0..9999999999.99 hoặc NULL; reject vượt precision/giá trị cần rounding, không dùng float |
| stock_qty | stock_qty / INTEGER | Integer | NULL allowed | Integer 0..2147483647 hoặc NULL; reject boolean/fraction/overflow |
| attributes_json | attributes_json / JSONB | JsonNode | NOT NULL, default {} | JSON object hợp lệ; giữ nested/Unicode, không serialize object thành JSON string |
| is_active | is_active / BOOLEAN | Boolean | NOT NULL, default TRUE | Phải theo source được duyệt; không coerce string tùy tiện hoặc tự reactivate |
| created_at nếu source quản lý | created_at / TIMESTAMPTZ | Instant | NOT NULL, CURRENT_TIMESTAMP | Omit trong input hiện tại; DB default, skip không đổi; supplied source timestamp chưa hỗ trợ |
| updated_at nếu source quản lý | updated_at / TIMESTAMPTZ | Instant | NOT NULL, CURRENT_TIMESTAMP | >= created_at; DB default, skip không đổi; input source timestamp chưa hỗ trợ |

SRS §5.5 có trim ở admin input; chưa suy ra quyền âm thầm normalize seed identity.
Nếu SKU chứa surrounding spaces, đề xuất report để Data Owner sửa/xác nhận, không đổi khóa hiện có.
Database NUMERIC có thể round khi cast: phải validate precision/scale từ source trước cast; CHECK >=0 một mình không đủ.


## 08. FAQ source-to-schema mapping (implemented fixture contract)

| Source field | Target / PostgreSQL | Java | Nullable / default | Validation / identity |
| --- | --- | --- | --- | --- |
| id bắt buộc trong fixture | faqs.id / UUID | UUID | NOT NULL, gen_random_uuid() | UUID fixture stable bắt buộc; official identity mapping vẫn PENDING; không tự hash-derived IDs |
| intent_code | intent_code / VARCHAR(40) | IntentCode (STRING) | NOT NULL | Một trong sáu labels, exact case; source phải được duyệt |
| subtopic | subtopic / VARCHAR(80) | String | NOT NULL | BTRIM khác rỗng, <=80 ký tự; taxonomy chưa được Data Owner duyệt |
| question | question / TEXT | String | NOT NULL | BTRIM khác rỗng; giữ nguyên Unicode; không tự sinh/correct nội dung |
| answer_template | answer_template / TEXT | String | NOT NULL | BTRIM khác rỗng; có provenance/approval, không PII/credential hoặc unsupported shop claims |
| is_active | is_active / BOOLEAN | Boolean | NOT NULL, default TRUE | Giữ source state; không tự reactivate/deactivate |
| updated_at nếu source quản lý | updated_at / TIMESTAMPTZ | Instant | NOT NULL, CURRENT_TIMESTAMP | Input hiện tại omit timestamp; DB default, skip không touch; source policy official chưa chốt |

Canonical `uq_faqs_active_intent_subtopic` là UNIQUE partial index trên (intent_code,subtopic) WHERE is_active IS TRUE.
**Không phải global FAQ identity.** Nhiều inactive FAQs cùng pair được schema cho phép.
Case-sensitive SQL equality; không tự lowercase subtopic hoặc coi tất cả enum labels là auto-reply whitelist.
SRS §7.3 chưa có physical subtopic; V1 và BE-08/09 đã có physical column được áp dụng.
Đối chiếu schema hiện hành, không sửa SRS/V1; taxonomy và matching policy vẫn là quyết định riêng.

Stored labels xác minh ở V1 + IntentCode + ML contract:
PRODUCT_SEARCH, PRODUCT_INFO, SHIPPING_POLICY, RETURN_POLICY, HUMAN_SUPPORT, OTHER.
HUMAN_SUPPORT/OTHER giữ fallback/handoff semantics; không seed FAQ cho mọi intent theo suy đoán.


## 09. Implemented mechanism, identity và transaction contract

Một SQL core: `backend/scripts/seed/apply-demo-seed.sql`; không CREATE FUNCTION/schema metadata/framework.
JDBC tests đọc và execute nguyên file; psql `verify-demo-seed.sql` dùng `\\ir apply-demo-seed.sql` hai lần.
Không duplicate seed logic, Spring seed profile/service/dependency hoặc startup/Flyway hook.

**Target guard trong actual execution session, trước validation/DML:**
current_database=ai_chatbot_test; current_user=session_user=ai_chatbot_test_app; expected_database/expected_role transaction-local phải khớp;
inet_server_addr127.0.0.1/port5432; current_schema public; SELECT/INSERT products/faqs có sẵn.
Hard allowlist không cho dev/role khác. Không SET ROLE/fallback database hoặc tự cấp quyền.
Chỉ classification TEST_FIXTURE; không có official/production input mode.
Actual alternate-database/wrong-login-role execution NOT RUN; guard expectation mismatches được kiểm trên authorized test session, không thử write vào dev.

**Validation:** root/required/unknown fields, types, nonempty arrays, exact SKU/UUID duplicates, UUID syntax, lengths/nonblank, category nullable,
NUMERIC range/representability trước cast, stock integer range, JSON object, Boolean active, sáu stored labels, nonblank FAQ content/subtopic.
NULL giữ NULL,0 giữ0; không rounding/coercion/normalize; source-controlled timestamps không được silently ignored.
FAQ fixture input one row per pair, cả inactive; physical schema không đổi. Official format/taxonomy cần D01/D02 reconciliation.

**Stable identity/comparison:** product exact SKU, optional UUID nếu có phải khớp; new SKU với UUID đã thuộc SKU khác FAIL.
FAQ bắt buộc source UUID trong test format: existing UUID so payload; new UUID gặp1 existing pair→CONFLICT, nhiều existing inactive pair rows→AMBIGUOUS.
Không chọn row đầu, không tạo active row để bypass inactive history.
So tất cả business fields null-safe bằng IS DISTINCT FROM; JSONB semantics và exact numeric values; UUID/timestamps hệ thống không regenerate khi skip.
NEW INSERT, EXACT_MATCH SKIP, CONFLICT/AMBIGUOUS RAISE và rollback. Không overwrite/reactivate/deactivate/delete.

**Transaction owner:** caller. Psql entry BEGIN→core first→core rerun→ROLLBACK; core DO block không chứa transaction-control commands.
JDBC dùng Spring transaction; expected failure dùng savepoint recovery để kiểm existing rows, outer transaction rollback.
PL/pgSQL BEGIN/END chỉ block syntax, không transaction BEGIN. Không chồng --single-transaction vào entry có BEGIN/ROLLBACK.
Input settings qua set_config(...,true), transaction-local; không standalone autocommit invocation được document.
Owner/operator phải giữ rollback policy; SQL core không phải security sandbox ngăn một người đã có INSERT tự viết SQL/COMMIT khác.

**Output:** target/role/source_version/classification/expected/inserted/skipped/verified counts, scope TRANSACTION_ONLY_NOT_COMMITTED.
Psql chỉ in summary, không dump dataset/password/hash, cuối có BE10_VERIFICATION_ROLLED_BACK_NO_COMMITTED_SEED.
Exit0 nghĩa verification+rollback, không committed seed. SQL failure ON_ERROR_STOP exit3, session close rollback.
Single-execution controlled local operation; không concurrent admin/seed writers, không claim fully concurrent-safe. Unique constraints/race failure không được swallow.

## 10. Approved / pending decisions và exact authorization

| Decision | Status / evidence | Implementation impact |
| --- | --- | --- |
| D01 source/version | PENDING; user sẽ nhận từ Dương sau | Không official dataset hoặc nguồn thay thế tự tạo |
| D02 scope/counts/taxonomy | PENDING; sample3+3 không đủ catalog20–30 | Fixture manifest §06 riêng, không claim official count |
| D03 mechanism | CONFIRMED bởi partial approval; IMPLEMENTED/VERIFIED | Explicit SQL/psql, ngoài startup/Flyway |
| D04 identity | PARTIAL APPROVAL: existing authorized test runtime only | Chỉ ai_chatbot_test_app; dev identity chưa duyệt |
| D05 development DML | PENDING, user cấm GRANT/dev seed giai đoạn này | Không thay development permissions |
| D06 conflict policy | CONFIRMED bởi partial approval; IMPLEMENTED/VERIFIED | NEW INSERT/EXACT SKIP/CONFLICT hoặc AMBIGUOUS FAIL, whole failed batch rollback |
| D07 staff | PENDING final scope, implementation tạm hoãn theo user | Không staff account/password encoder; không tự N/A như thể scope đã chốt |
| D08 isolation | CONFIRMED bởi partial approval; VERIFIED | Real ai_chatbot_test, runtime role, rollback; không new grants/DELETE/TRUNCATE |

| Database | Actual seed identity | Tables/columns | Effective privileges sử dụng | New grant |
| --- | --- | --- | --- | --- |
| ai_chatbot_test | ai_chatbot_test_app | public.products/public.faqs, explicit input columns | Existing SELECT+INSERT; không dùng UPDATE | NONE |
| ai_chatbot_dev | Chưa approved seed identity | Không seed tables | Runtime ai_chatbot_app giữ SELECT-only | NONE |
| Dev/test history/schema inspection | Existing respective migrator | Read-only catalog/history | Existing authorized read-only inspection | NONE |

**Permission proposal cũ vẫn PROPOSED, chưa approved/executed:** nếu official Data có sẵn, có thể xin temporary INSERT đúng public.products/public.faqs cho ai_chatbot_app, một maintenance window rồi revoke, không UPDATE/DELETE/TRUNCATE/DDL/history/role mới.
Không coi partial approval là chấp thuận đề xuất này. Chưa thực hiện grant/revoke hoặc provisioning.

## 11. Actual database / invariants

Native PostgreSQL17.9 tại127.0.0.1:5432, service postgresql-x64-17 Running. Current_user=session_user đã xác minh từng runtime.
Dev ai_chatbot_dev/runtime ai_chatbot_app; test ai_chatbot_test/runtime ai_chatbot_test_app.
Schema public owner pg_database_owner; objects thuộc respective migrator. TimeZone Asia/Bangkok existing, Hibernate JDBC UTC, không thay global timezone.
Baseline/postflight cả10 business tables mỗi DB0 rows; test fixtures không tồn tại sau rollback. Không cleanup bằng destructive SQL.

Dev runtime SELECT đúng10 tables, không INSERT/UPDATE/DELETE/TRUNCATE/CREATE/history access.
Test runtime SELECT/INSERT đúng10 tables +existing column UPDATE products(price,attributes_json,updated_at), không table-wide UPDATE hoặc DELETE/TRUNCATE/CREATE/history.
Không memberships/admin flags/peer CONNECT mới; baseline privileges không đổi. Seed chỉ sử dụng SELECT/INSERT2 tables.
History/catalog được query read-only bằng migrators, không dùng owner identity làm seed/repository test.

V1 working/source ZIP/JAR cùng11727 bytes, SHA256
`f8fe586b46a43aaa65baca41c461e833131c0405c9478e1e0b873184ddbc5951`.
Mỗi DB đúng1 successful V1 row, checksum159877715; không V2/history changes.
Canonical tests đối chiếu10 tables/70 columns/10PK/9FK/7UNIQUE/37CHECK/27 business indexes.
Postflight dev/test full snapshots bằng nhau sau normalize owner; schema/history/permissions invariant đạt.
Actual class major65; JAR không chứa scripts/test fixture; không startup seed path.

## 12. Exact changed-file inventory / allowlist

Đã công bố exact allowlist trước implementation; chỉ6 paths sau:

| Exact path | Action | Purpose |
| --- | --- | --- |
| backend/scripts/seed/apply-demo-seed.sql | Create | Shared SQL core, guard/validation/classification/INSERT/postconditions |
| backend/scripts/seed/verify-demo-seed.sql | Create | Explicit psql entrypoint, first/rerun, rollback, failure propagation |
| backend/src/test/resources/database/be10-demo-fixture.json | Create | Classified3+3 fixture, synthetic UUIDs/explicit flags/provenance |
| backend/src/test/java/io/github/ltacode/aichatbot/database/DemoSeedIT.java | Create |50 PostgreSQL/JPA/psql verification cases |
| backend/README.md | Modify | Actual commands/current test counts/input/rollback/reset limitations |
| docs/backend/BE-10-demo-seed-decisions.md | Create/update untracked preflight | Current decisions/actual execution/acceptance/final report |

Không production Java, Entity/Repository, existing tests, POM/wrapper, profiles, .env.example/local secrets, V1, historical reports hoặc Data modules thay đổi.
User2 DOCX giữ nguyên hashes ở §03, vẫn untracked. Generated target logs/XML/JSON ignored, không commit.

## 13. Actual tests / execution evidence

Prerequisites của mọi DemoSeedIT: actual test URL/role guard, existing schema/grants, isolated empty10-table baseline.
@BeforeEach guard identity; @AfterTransaction independent count checks baseline; không reset occupied target.
Synthetic inputs từ §06 hoặc explicit variants. Steps: set transaction-local parameters→execute actual core→query actual database/repositories→compare independent expected values/snapshots→rollback.
Negative assertions yêu cầu exact SQLSTATE +specific category/identity/field; không catch mọi exception rồi PASS.
Snapshot includes full rows/IDs/generated timestamps; JPA clear trước query để không dùng first-level cache làm proof.

| Actual automated group | Count | Objective / method evidence |
| --- | --- | --- |
| firstRunReadBackEveryBusinessFieldAndExactRerunPreserveIdsAndTimestamps |1 | Actual3+3 insert/read-back/replay; unrelated rows giữ nguyên |
| exactDecimalsNullZeroNestedJsonAndVietnameseRoundTripThroughRepositories |1 | NULL/zero/maxNUMERIC/maxINTEGER/JSONB/nested/Unicode/quoted SQL-like literal |
| jsonbSemanticEqualityIgnoresObjectKeyOrderAndNumericScale |1 | JSON key order/numeric trailing zeros không false conflict |
| conflictingProductFailsWithIdentityAndFieldWithoutOverwrite |7 | name/category/price/stock/JSON/active/UUID conflicts |
| conflictingFaqFailsWithoutChangingStoredRow |5 | question/answer/intent/subtopic/active conflicts |
| inactiveRowsSkipExactlyRemainInvisibleAndCannotBeReactivatedOrBypassed |1 | No auto-reactivate/new active pair; active repo queries empty |
| multipleInactiveFaqCandidatesAreAmbiguousInsteadOfChoosingFirst |1 | New UUID gặp2 existing inactive pair rows→AMBIGUOUS |
| lateFaqFailureAfterThreeProductInsertsRollsBackEntireAttemptAndPreservesExistingRows |1 | Valid3 product INSERT đã chạy, FAQ answer conflict RAISE P0001; all attempted rows gone, existing unrelated/FAQ intact |
| fixedProductUuidIsStableAndCannotCollideWithUnrelatedSku |1 | Optional source UUID exact stability và cross-SKU collision |
| sourceDuplicatesFailBeforeInsertingAnyRow |4 | SKU/productUUID/FAQUUID/pair source duplicates,22023 |
| invalidSourceValuesFailWithSpecificCategoryWithoutPartialInsert |23 | Required/length/type/negative/overflow/rounding/JSONshape/label/subtopic/content/unknownfield/officialclassification/arrays,22023 |
| malformedJsonIsRejectedWithSanitizedDiagnostic |1 | Invalid JSON22023, không raw payload trong error |
| targetAndIdentityExpectationMismatchesAbortBeforeDmlOnAuthorizedTestConnection |1 | Both mismatches P0001 trước DML; không kết nối dev/wrong actual role |
| actualPsqlInvocationVerifiesBothRunsThenRollsBackWithExitZero |1 | Actual entrypoint/counters/rollback marker/exit0 |
| actualPsqlPropagatesSqlFailureAsExitThreeAndLeavesNoRows |1 | Actual ON_ERROR_STOP SQL failure exit3, no fixtures |
| **DemoSeedIT total** |**50** | All50 pass,0 failure/error/skipped |

50 JUnit cases không phải mapping1:1 với50 Master TC scenarios; đây là số case thực tế sau parameterization, không quota.
Late failure là actual SQL business conflict sau writes, **không** validation-before-write hoặc injected schema/constraint DDL.
Error chỉ rõ products_inserted_before_failure=3, field=answer_template; counter increment sau actual INSERT.
Recovery rollback-to-savepoint làm failed core không còn rows; outer rollback bỏ cả pre-existing synthetic fixtures. Không claim committed-state behavior.

| Command / working directory backend/ | Actual result |
| --- | --- |
| Baseline trước partial implementation: default clean verify |17 pass/exit0,12.890s (preflight record) |
| Baseline trước partial implementation: -Ppostgres-it clean verify |91 pass/exit0,18.908s (preflight record) |
| Initial seed-specific verify |50 cases,2 failures; setup expected wrong FAQ field +Windows psql Unicode transport; ghi findings §15, không xem là PASS |
| Seed-specific retest sau fix |50/50 seed cases pass,exit0,13.838s gồm17 default tests cùng build |
| Final `.\\mvnw.cmd -B -ntp clean verify` |17 pass,exit0,9.998s, DB/Flyway vars removed in process |
| Final `.\\mvnw.cmd -B -ntp -Ppostgres-it clean verify` |**141 unique tests**=17 Surefire+124 Failsafe,exit0,17.727s,0 failures/errors/skipped |
| Runtime | JAR/local/runtime dev role only,10 repos/EMF/ddl-auto validate/SQL1 initialized, không migration credentials |
| Startup25/11 22:07:04–07 +07 | PID25336, JDK25, PostgreSQL17.9, started3.736s |
| Health22:07:32 +07 | GET http://127.0.0.1:18087/health HTTP200 exact `{"status":"UP"}` |
| Shutdown22:07:35 +07 | Ctrl+C/graceful complete/EMF+Hikari close; PID absent/port released |
| Postflight | All10 tables0 eachDB, unchanged exact privileges/history/schema; service still Running |

Full141=baseline91+new50; **không cộng default17 một lần nữa**.
Failsafe124=50 seed+54 JPA+12 migration+8 connection; Surefire17 retained.
XML: target/surefire-reports/TEST-*.xml và target/failsafe-reports/TEST-*.xml.
Build logs: target/be10-final-default.log và target/be10-final-integration.log.
Psql subprocess logs target/be10-psql-*.log; postflight target/be10-postflight-database.json.
Older target files bị clean xóa; historical preflight conclusions ghi trong report, không claim deleted artifacts còn tồn tại.

Repository compatibility: actual ProductRepository.findBySku/findBySkuAndActiveTrue; FaqRepository.findByIntentCodeAndSubtopicAndActiveTrue +findById.
Full field values so source, not-found/inactive/subtopic correctness, UUID/Instant/BigDecimal/JsonNode read-back sau clear.
No mock/H2; normal default lifecycle không cần database.

## 14. Exact invocation / safe reset

Working directory `D:/Uet/Third_Year/AI/Project/ai-team4-project/backend`.
Actual psql binary `C:/Program Files/PostgreSQL/17/bin/psql.exe`.
**Exact verified command và safe process-env loader nằm backend/README.md §17**, đã chạy nguyên đoạn PowerShell thực tế exit0.
Payload từ fixture file UTF-8→Base64 ASCII env BE10_SEED_DATASET_BASE64→psql decode UTF8; không password CLI/SQL.
Psql flags `-X -w -A -t -v ON_ERROR_STOP=1 -f scripts/seed/verify-demo-seed.sql`; không user psqlrc/prompt/fallback.
First transaction result3+3 inserted, rerun0insert/3+3skip, terminal ROLLBACK marker.
Standalone manual README command sau fix cũng exit0; không coi output transaction-scoped là committed read-back.
No actual official/development seed invocation được tạo hoặc chạy.

Rerun không phải reset. README §17 hướng dẫn preserve shared data, xác minh state sau lỗi, không automatic destructive command.
Approved disposable database/reprovisioning/retention procedure còn PENDING; không create/drop/reset DB trong task.

## 15. Technical self-review / findings

| Finding | Severity / artifact | Evidence / root cause / impact | Resolution / retest / remaining |
| --- | --- | --- | --- |
| SR10-01 | HIGH delivery gate / Data | Missing approved official catalog/FAQ/version/counts/taxonomy (§03/06), sample không complete | User sẽ cung cấp từ Dương; D01/D02 remain PENDING; không tự tạo nguồn |
| SR10-02 | HIGH delivery gate / dev authorization | Runtime dev SELECT-only, partial approval cấm grant/dev seed | No mutation/grant; D04dev/D05 PENDING, không commit/push completion |
| SR10-03 | HIGH inherited sample | Raw optional INSERT không idempotent/guard/atomic | RESOLVED trong permitted mechanism: shared SQL guards/conflicts/postconditions+psql transaction;50 cases/full141 pass |
| SR10-04 | MEDIUM / FAQ identity | Partial unique pair không định danh inactive history | Stable fixture UUID +pair collision/ambiguity refusal; inactive/ambiguity cases pass; official identity mapping pending |
| SR10-05 | MEDIUM / Windows psql input | Initial CLI failed invalid multibyte; getenv locale corrupt raw Unicode | RESOLVED: ASCII Base64 transport→UTF8 decode; actual psql2cases/full suite +manual command pass |
| SR10-06 | LOW / test setup | Late-failure fixture khác question và answer, oracle đòi answer đầu tiên | RESOLVED: existing question giữ source fixture, answer-only conflict; precise field/counter+rollback test pass |
| SR10-07 | MEDIUM / README env cleanup | First manual command exit2 service file empty do SetEnvironmentVariable(null) để lại empty PG service config | RESOLVED: Remove-Item Env:, restore prior variables; exact README command rerun exit0; no DML in failed connection |
| SR10-08 | MEDIUM / transaction coverage | Chỉ rollback tests, không committed/disposable lifecycle approval | Explicit limitation; no commit-behavior claim, official/dev commit tests pending |

No unresolved CRITICAL/HIGH defect tìm thấy trong phần SQL/test mechanism đã được duyệt; external HIGH completion gates vẫn mở.
Không bypass bằng owner/superuser/GRANT ALL/disable tests hoặc sửa V1/entities/contracts.
Self-review không phải independent audit; concurrency/platform/committed-state guarantees chưa được kiểm không tự nâng PASS.

## 16. Security / scope / final validation

Không mới GRANT/REVOKE/CREATE ROLE/schema/ownership/global PostgreSQL changes.
Không password/raw token/staff hash trong source/log/report; secret scan dùng known local credential values mà không print contents.
Không local secret/example/profile/config changes; .env loaders chỉ process-scoped.
Chỉ6 allowed paths; no production Java/business services/APIs/auth/Guest Token Service/ML/WS/BE-11.
Test INSERT chỉ2 tables; all fixtures rolled back. Development chỉ runtime/read-only verification.
Canonical/user DOCX hashes giữ nguyên; no source artifacts/target/secret staged.
Final validation ĐÃ ĐẠT: git diff --check và cached --check không whitespace errors; new-file whitespace/EOF/fences kiểm riêng; đủ72AC/50TC/39Q không thiếu/trùng. Known-secret scan18 candidate/log/XML files không có match; generated evidence target/be10-final-validation.json. Staged tree trống, changed paths đúng allowlist, user DOCX/V1 hashes unchanged. Final fetch xác nhận HEAD=origin/feature/backend vẫn97afcbd, main vẫn09007f8.
Health smoke chỉ là HTTP liveness; seed correctness dựa SQL/repository tests, không suy ra full-system/ML readiness.
Không tạo commit/push theo explicit user restriction và Master completion gate.

## 17. Master validation scenarios (TC-01–TC-50)

Shared preconditions/target/input/steps/expected ở §09/13; actual method/count/SQLSTATE evidence ở §13 và DemoSeedIT report.
Scenario PASS bên dưới là **test-fixture/transaction scope** trừ khi ghi rõ source/official/development; không claim official facts/commit.

| TC | Scenario / input | Status | Actual evidence / limitation |
| --- | --- | --- | --- |
| TC-01 | Valid approved source. | BLOCKED | D01/D02 approved source missing, §03/06. |
| TC-02 | Duplicate product SKU. | PASS | sourceDuplicatesFailBeforeInsertingAnyRow: SKU duplicate22023 |
| TC-03 | Missing required product field. | PASS | invalidSourceValues: required/missing/blank |
| TC-04 | Invalid product numeric values. | PASS | invalidSourceValues: negative/overflow/rounding NUMERIC |
| TC-05 | Nullable price/stock. | PASS | exactDecimalsNullZero: actual NULL read-back |
| TC-06 | Zero price/stock. | PASS | exactDecimalsNullZero: actual0 read-back |
| TC-07 | Invalid stock. | PASS | invalidSourceValues: negative/fraction/overflow INTEGER |
| TC-08 | Valid JSONB. | PASS | exactDecimalsNullZero: nested JSONB object read-back |
| TC-09 | Malformed JSON. | PASS | malformedJsonIsRejectedWithSanitizedDiagnostic +psql exit3 |
| TC-10 | Vietnamese Unicode. | PASS | firstRun/decimal boundary tests: Unicode/quoted literal read-back |
| TC-11 | Unsupported intent. | PASS | invalidSourceValues intent=UNSUPPORTED,22023 |
| TC-12 | Invalid FAQ subtopic. | PASS | invalidSourceValues blank subtopic,22023; official taxonomy pending |
| TC-13 | Duplicate active FAQ pair. | PASS | sourceDuplicates FAQ pair,22023 |
| TC-14 | First seed execution. | PASS | firstRun... actual insert3+3 within transaction |
| TC-15 | First-run persisted values. | PASS | assertPersisted clears EM and compares every business field |
| TC-16 | Exact rerun. | PASS | firstRun... rerun0insert/3+3skip |
| TC-17 | Rerun identity stability. | PASS | full snapshot /fixedProductUuid stability |
| TC-18 | Rerun timestamp stability. | PASS | full row snapshots include created_at/updated_at |
| TC-19 | Existing unrelated product preservation. | PASS | firstRun/lateFailure unrelated product snapshot |
| TC-20 | Existing unrelated FAQ preservation. | PASS | firstRun unrelated FAQ snapshot |
| TC-21 | Product conflict. | PASS | 7 product field conflict variants P0001 |
| TC-22 | FAQ conflict. | PASS | 5 FAQ field conflict variants P0001 |
| TC-23 | JSONB semantic equality. | PASS | jsonbSemanticEquality: reordered keys+numeric scale |
| TC-24 | Inactive product. | PASS | inactiveRows: product skip/no-reactivation/active query empty |
| TC-25 | Inactive FAQ. | PASS | inactiveRows: FAQ skip/no-reactivation/no pair bypass |
| TC-26 | Ambiguous FAQ identity. | PASS | multipleInactiveFaqCandidates... AMBIGUOUS, preserve2 rows |
| TC-27 | Late transaction failure. | PASS | lateFaqFailure... actual3 INSERT then SQL conflict/rollback |
| TC-28 | Wrong target guard. | PASS | target expectation mismatch on actual authorized test connection; no alternate-DB connection |
| TC-29 | Wrong identity guard. | PASS | role expectation mismatch on actual authorized test connection; no wrong-login-role connection |
| TC-30 | Insufficient permission. | NOT RUN | No authorized alternative identity for INSERT-denial test; no new grants/roles. Catalog confirms existing required grants. |
| TC-31 | ProductRepository active lookup. | PASS | assertPersisted ProductRepository active lookup |
| TC-32 | ProductRepository not-found. | PASS | assertPersisted findBySku/active not-found |
| TC-33 | FaqRepository intent/subtopic lookup. | PASS | assertPersisted FAQ intent/subtopic lookup |
| TC-34 | FaqRepository inactive exclusion. | PASS | inactiveRows: active FAQ repository empty |
| TC-35 | Conditional staff source validation. | NOT RUN | D07 implementation tạm hoãn, final scope/source/encoder pending; không dùng N/A khi chưa chốt. |
| TC-36 | Conditional staff rerun. | NOT RUN | D07 implementation tạm hoãn, final scope/source/encoder pending; không dùng N/A khi chưa chốt. |
| TC-37 | Test isolation. | PASS | AfterTransaction all10 counts0 +independent postflight |
| TC-38 | Schema preservation. | PASS | canonical regression +V1/JAR/hash/history/schema snapshots |
| TC-39 | Permission preservation. | PASS | postflight exact effective grants unchanged |
| TC-40 | Default build regression. | PASS | default17 pass/exit0; no DB vars |
| TC-41 | Full PostgreSQL regression. | PASS | full141 pass/exit0, baseline91 preserved |
| TC-42 | Normal runtime startup. | PASS | local runtime/JPA/health/graceful shutdown22:07 |
| TC-43 | Approved development first run. | BLOCKED | D01/D02/D04dev/D05 pending, no development seed/rerun. |
| TC-44 | Approved development rerun. | BLOCKED | D01/D02/D04dev/D05 pending, no development seed/rerun. |
| TC-45 | Non-seed table preservation. | PASS | postflight all10 tables0 dev/test, no non-seed DML |
| TC-46 | Secret scan. | PASS | §16 final known-secret scan |
| TC-47 | Git scope verification. | PASS | §12 six allowed paths+preserved DOCX, no staging |
| TC-48 | Seed command failure propagation. | PASS | actualPsql... SQL failure exit3; no rows |
| TC-49 | Safe reset documentation review. | PASS | README§17/§14 non-destructive reset guidance; approved lifecycle pending |
| TC-50 | Decision/approval consistency. | PASS | §10 partial approval honored; no dev/staff/grants/commit |

Scenario summary: {"BLOCKED":3,"PASS":44,"NOT RUN":3}. Đây không phải automated JUnit count.

## 18. Acceptance matrix (AC-01–AC-72)

PASS implementation cases chỉ áp dụng verified test-fixture/rollback scope (§09/13). Official/dev/commit gates vẫn BLOCKED; no ACCEPTED claim.

| AC | Criterion | Applicability | Status | Evidence / limitation |
| --- | --- | --- | --- | --- |
| AC-01 | Actual repository, branch và dependency ancestry hợp lệ. | BE-10; test-fixture scope khi ghi rõ | PASS | §02 branch/ancestry/fetch. |
| AC-02 | Official BE-10 scope được đối chiếu roadmap. | BE-10; test-fixture scope khi ghi rõ | PASS | §04 actual roadmap BE-10. |
| AC-03 | Canonical PostgreSQL package/optional seed đã được review hoặc missing source được ghi nhận trung thực. | BE-10; test-fixture scope khi ghi rõ | PASS | §05 optional sample reviewed. |
| AC-04 | Approved catalog provenance xác định được. | BE-10; test-fixture scope khi ghi rõ | BLOCKED | D01 official catalog provenance pending. |
| AC-05 | Approved FAQ provenance xác định được. | BE-10; test-fixture scope khi ghi rõ | BLOCKED | D01 official FAQ provenance pending. |
| AC-06 | Dataset version và expected counts được ghi nhận. | BE-10; test-fixture scope khi ghi rõ | PARTIAL | §06 verifiedfixture manifest; official version/counts pending. |
| AC-07 | Data owner confirmation được phân biệt với technical proposal. | BE-10; test-fixture scope khi ghi rõ | PASS | §06/10: Data approval vs fixture/technical approval tách rõ. |
| AC-08 | Product source-to-schema mapping đầy đủ. | BE-10; test-fixture scope khi ghi rõ | PARTIAL | §07 implementedfixture mapping; official source reconciliation pending. |
| AC-09 | FAQ source-to-schema mapping đầy đủ. | BE-10; test-fixture scope khi ghi rõ | PARTIAL | §08 implementedfixture mapping; official source/taxonomy pending. |
| AC-10 | Actual intent labels được xác minh. | BE-10; test-fixture scope khi ghi rõ | PASS | §08 V1/enum/ML6labels. |
| AC-11 | Actual subtopic constraints được xác minh. | BE-10; test-fixture scope khi ghi rõ | PASS | §08 actual subtopic/CHECK/partial uniqueness. |
| AC-12 | Seed execution mechanism độc lập với normal startup. | BE-10; test-fixture scope khi ghi rõ | PASS | §09 scripts ngoài startup; runtime không seed. |
| AC-13 | Seed không nằm trong normal Flyway lifecycle. | BE-10; test-fixture scope khi ghi rõ | PASS | §09/11 chỉ canonicalV1, no new migration. |
| AC-14 | Có explicit local/demo command. | BE-10; test-fixture scope khi ghi rõ | PASS | §14 +README§17 exact psql command ran exit0. |
| AC-15 | Exact seed execution identity được xác nhận. | BE-10; test-fixture scope khi ghi rõ | PARTIAL | §10 testidentity confirmed; developmentidentity pending. |
| AC-16 | Development DML authorization có bằng chứng trước development write. | BE-10; test-fixture scope khi ghi rõ | BLOCKED | D04dev/D05 no development write approval; no grant/write. |
| AC-17 | Target guard kiểm tra actual session identity. | BE-10; test-fixture scope khi ghi rõ | PASS | §09 actual database/user/session/endpoint/schema guard. |
| AC-18 | Wrong target không dẫn đến DML. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 safe expected-target mismatch before DML; alternate DB not connected. |
| AC-19 | Source duplicates được phát hiện. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 duplicate SKU/UUID/pair tests. |
| AC-20 | Invalid required values được phát hiện. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 required/unknown/blank cases. |
| AC-21 | Invalid numeric values được phát hiện. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 negative/range/rounding/fraction cases. |
| AC-22 | NULL/zero semantics được bảo toàn. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 actual NULL vs0 read-back. |
| AC-23 | JSONB và Unicode được lưu chính xác. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 actual nested JSONB/Unicode/quoted literal. |
| AC-24 | Stable product identity được xác định. | BE-10; test-fixture scope khi ghi rõ | PASS | §09/13 product SKU/optionalUUID handling. |
| AC-25 | Stable FAQ identity được xác định. | BE-10; test-fixture scope khi ghi rõ | PASS | §09/13 fixture stableFAQ UUID+pair collision/ambiguity; official format pending. |
| AC-26 | First run lưu đúng expected records. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 first run3+3 in transaction, no commit claim. |
| AC-27 | Actual persisted business values khớp nguồn. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 independent source→SQL/JPA field comparisons. |
| AC-28 | Exact rerun không tạo duplicate. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 exact rerun0new/skip3+3. |
| AC-29 | Exact rerun không overwrite existing rows. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 unchanged full row snapshots. |
| AC-30 | Existing IDs được bảo toàn. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 UUID snapshot/fixedUUID case. |
| AC-31 | Existing timestamps không thay đổi trái policy. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 generated timestamp full snapshots. |
| AC-32 | Product payload conflict được phát hiện. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 7 product field conflicts. |
| AC-33 | FAQ payload conflict được phát hiện. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 5 FAQ field conflicts. |
| AC-34 | Inactive-record conflict không bị bypass. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 inactive/ambiguous/no bypass tests. |
| AC-35 | Existing unrelated data được bảo toàn. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 unrelated rows snapshot preservation. |
| AC-36 | Late-failure rollback được kiểm chứng. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 late SQL conflict after3 product INSERT, savepoint+outer rollback. |
| AC-37 | Failed seed trả failure status phù hợp. | BE-10; test-fixture scope khi ghi rõ | PASS | §13/14 actual psql exit3+no rows. |
| AC-38 | ProductRepository đọc được active fixture. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 actual ProductRepository active read-back. |
| AC-39 | FaqRepository đọc được đúng active intent/subtopic fixture. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 actual FaqRepository exactpair active. |
| AC-40 | Not-found behavior đúng actual repository contract. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 actual repository not-found. |
| AC-41 | Inactive data không được active queries trả về. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 actual inactive exclusions. |
| AC-42 | Demo staff scope/policy được xác định. | BE-10; test-fixture scope khi ghi rõ | PARTIAL | §10 D07 deferred; final staffscope pending. |
| AC-43 | Nếu staff seed được duyệt, credential representation an toàn và rerun không reset account. | Conditional; final scope/authorization pending | NOT RUN | D07 tạm hoãn, no staff/credential source; not N/A until scope confirmed. |
| AC-44 | Không seed model/training/conversation data ngoài scope. | BE-10; test-fixture scope khi ghi rõ | PASS | §11/16 only2-table fixture DML, finalall0. |
| AC-45 | Test data isolation được chứng minh. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 AfterTransaction/postflight all10 counts0. |
| AC-46 | Canonical V1 bytes/hash không thay đổi. | BE-10; test-fixture scope khi ghi rõ | PASS | §11 file/source/JAR same V1 bytes/hash. |
| AC-47 | Flyway history/checksum không bị sửa. | BE-10; test-fixture scope khi ghi rõ | PASS | §11 successfulV1/checksum/history unchanged. |
| AC-48 | Không có unauthorized database schema changes. | BE-10; test-fixture scope khi ghi rõ | PASS | §11 full canonical/catalog regression. |
| AC-49 | Database permissions đúng approved state. | BE-10; test-fixture scope khi ghi rõ | PASS | §10/11 actual permissions no new grants. |
| AC-50 | Default build PASS. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 default17/exit0. |
| AC-51 | Full PostgreSQL integration build PASS. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 full141/exit0. |
| AC-52 | Không disable regression tests hoặc che giấu skipped tests. | BE-10; test-fixture scope khi ghi rõ | PASS | §12/13 no existingtest changes,0skipped. |
| AC-53 | Normal local runtime startup PASS. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 normal dev runtime22:07. |
| AC-54 | Hibernate schema validation PASS. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 actual EMF+validate initialized. |
| AC-55 | Health endpoint trả expected HTTP response. | BE-10; test-fixture scope khi ghi rõ | PASS | §13 HTTP200/exactJSON. |
| AC-56 | Approved development seed execution có committed read-back evidence nếu thuộc mandatory deliverable. | Conditional; final scope/authorization pending | BLOCKED | Official/dev mandatory committed run not authorized/run. |
| AC-57 | Approved development rerun có evidence nếu thuộc mandatory deliverable. | Conditional; final scope/authorization pending | BLOCKED | Official/dev rerun not authorized/run. |
| AC-58 | README chứa exact seed invocation và prerequisites. | BE-10; test-fixture scope khi ghi rõ | PASS | README§17 exact verified command/prerequisites. |
| AC-59 | README giải thích idempotence/conflict behavior. | BE-10; test-fixture scope khi ghi rõ | PASS | README§17/§09 actual rerun/conflict policy. |
| AC-60 | Có safe demo reset/reprovisioning guidance. | BE-10; test-fixture scope khi ghi rõ | PASS | §14/README§17 safe guidance; approved disposable lifecycle pending. |
| AC-61 | BE-10 technical report hoàn chỉnh. | BE-10; test-fixture scope khi ghi rõ | PASS | This report covers actual partial execution/decisions/tests/limitations+allQ39. |
| AC-62 | Không có exposed secrets. | BE-10; test-fixture scope khi ghi rõ | PASS | §16 known-secret scan, no credentials/source dumps. |
| AC-63 | Không thay đổi technology baseline. | BE-10; test-fixture scope khi ghi rõ | PASS | §02/12 no technology modifications; classmajor65. |
| AC-64 | Không sửa Frontend, ML, Data ngoài scope. | BE-10; test-fixture scope khi ghi rõ | PASS | §12/16 no otherowner modules. |
| AC-65 | Hai DOCX user files được giữ nguyên. | BE-10; test-fixture scope khi ghi rõ | PASS | §03/12 preserved hashes/untracked DOCX. |
| AC-66 | Final changed-file inventory đúng allowlist. | BE-10; test-fixture scope khi ghi rõ | PASS | §12 exact6-file inventory. |
| AC-67 | Technical review không còn unresolved critical/high blocker ảnh hưởng task. | BE-10; test-fixture scope khi ghi rõ | BLOCKED | §15 external HIGH Data/dev delivery gates remain. |
| AC-68 | Đúng một BE-10 commit khi task đủ điều kiện delivery. | BE-10; test-fixture scope khi ghi rõ | BLOCKED | §19 explicit no commit before completion. |
| AC-69 | Push và remote SHA được xác minh hoặc delivery failure được báo trung thực. | BE-10; test-fixture scope khi ghi rõ | BLOCKED | §19 no BE-10 commit to push or publish. |
| AC-70 | Không merge main. | BE-10; test-fixture scope khi ghi rõ | PASS | §02/19 no main merge. |
| AC-71 | Không triển khai BE-11. | BE-10; test-fixture scope khi ghi rõ | PASS | §16/19 no BE-11 implementation. |
| AC-72 | Final report phân biệt actual evidence, assumptions, pending decisions và limitations. | BE-10; test-fixture scope khi ghi rõ | PASS | §01/20/21 actual/pending/limitations separated. |

Acceptance summary: {"PASS":58,"BLOCKED":8,"PARTIAL":5,"NOT RUN":1}. Mandatory gates chưa đạt → final BLOCKED, không ready/done.

## 19. Git delivery / BE-11 readiness

Không stage/commit/push theo user và Master completion gate.
HEAD=origin/feature/backend=`97afcbd1daee714fc408c8aad90a89ec0a57ed5d` (BE-09), không BE-10 SHA/commit URL mới.
Tracked diff chỉ backend/README.md;5 other BE-10 files untracked;2 user DOCX untracked nguyên trạng.
Main/origin/main=`09007f81b562deae0fd9414e383c6bed9855c355`; không merge/rebase/reset/force-push.
Chỉ sau approved official Data+permissions+test/dev committed verification mới xét một commit:
`feat(backend): add controlled demo seed data`.
Không tự tạo partial commit hoặc push để lách completion gate.
BE-11 dependency readiness chưa đủ do BE-10 mandatory Data/dev deliverables pending; không viết/thực thi BE-11.

## 20. Limitations / pending owners

- D01/D02: Dương cung cấp approved catalog/FAQ/version/hash/counts/active/taxonomy; user tự trao đổi, Backend không liên hệ.
- D04dev/D05: Backend Owner duyệt identity và exact permission package riêng sau khi nguồn chính thức có sẵn; dev giữ SELECT-only.
- D07: final staffscope/credentials/encoder pending, implementation deferred.
- Actual committed-state behavior, approved source import, development first/rerun/read-back **NOT RUN**.
- Chỉ rollback verification, không xác nhận durability across commit/restart hoặc official answers/AI accuracy.
- Wrong expected target/role tested safely on actual test session; alternate actual DB/login identity, denied INSERT identity injection, interrupted process, concurrent writers **NOT RUN**.
- Không Linux/macOS/CI/performance/remote/security certification; psql IT path hiện theo Windows machine hiện có.
- JSON fixture input intentionally strict (mandatory FAQ UUID, one sourcepair includinginactive, no source timestamps); official source adaptation phải reconcile trước integration.
- Single operator/local demo, không fully concurrent-safe guarantee/distributed locking.
- Java21 runtime verification NOT RUN; JDK25 build/runtime observed, target21/class65.
- Safe reset/disposable target lifecycle chưa được approve; không thực hiện destructive cleanup.
- No task completion/owner acceptance claim. Công việc được duyệt đã thực thi/validate; dừng ở partial execution report.

## 21. Final Output Contract cross-reference

| Field | Actual result / evidence |
| --- | --- |
| Q-01 Task summary | §01 BE-10/EPIC02/G2/P0. |
| Q-02 Technical status | §01 BLOCKED overall; permitted mechanism implemented/verified. |
| Q-03 Repository baseline | §02/19 actual branch/HEAD/ancestry/remote. |
| Q-04 Source inventory | §03 actual version/hash/missing sources. |
| Q-05 Requirement coverage | §04 roadmap/SRS mapping. |
| Q-06 Approved decisions | §10 D03/D06/D08 confirmed,D04 test-only. |
| Q-07 Pending decisions | §10/20 D01/D02/devidentity+D05/D07, owners/impact. |
| Q-08 Optional assessment | §05 plain3+3sample reviewed/adapted for tests only. |
| Q-09 Provenance | §03/05/06 sourcehash vs adaptedfixture. |
| Q-10 Manifest | §06 sample/test3+3active,officialcountspending; finalall0. |
| Q-11 Product mapping | §07/09 exacttypes/NULL/UUID/businessfields. |
| Q-12 FAQ mapping | §08/09 UUID/intent/subtopic/pair/history. |
| Q-13 Staff | §10 D07 pending/deferred; nonecreated. |
| Q-14 Mechanism | §09 oneSQLcore+psqlentry, no Java/service/dependency. |
| Q-15 Invocation | §14/README§17 exactcommand actuallyran exit0. |
| Q-16 Authorization | §10/11 actualtestrole, no grants/devwrite. |
| Q-17 Transaction | §09/13 callertransaction, actualrollback/latefailure, nocommitclaim. |
| Q-18 Conflict | §09/13 new/exact/conflict/ambiguity/nullsafe. |
| Q-19 Test first run | §06/13 insert3+3 scopedtxn+fullreadback. |
| Q-20 Test rerun | §06/13 insert0/skip3+3,stableID/timestamps. |
| Q-21 Conflict/rollback | §13 preciseerrors/late3productwrites/unchangedrows. |
| Q-22 Repositories | §13 actualProduct/Faqmethods/freshcontext/active/notfound. |
| Q-23 Development seed | BLOCKED/NOT RUN §10/20. |
| Q-24 Development rerun | BLOCKED/NOT RUN §10/20. |
| Q-25 Schema/history | §11 canonicalbytes/checksum/fullcatalogunchanged. |
| Q-26 Isolation | §11/13 baseline/postflightall10rows0bothDBs. |
| Q-27 Automated results | §13 default17/full141inclnew50;0fail/error/skip. |
| Q-28 Manual validation | §13/14 actualREADMECLI,static/postflight/runtime separatecount. |
| Q-29 Build/runtime | §13 exactcommands/exits/durations/health/shutdown. |
| Q-30 Acceptance | §18 all72AC,status/evidence/limitations. |
| Q-31 Self-review | §15 findings/fixes/retests/externalHIGHgates. |
| Q-32 Security/data safety | §10/11/16 no secrets/grants/devmutations. |
| Q-33 Changed files | §12 exact6paths/actions/purpose. |
| Q-34 Docs/reset | README§17/report§14 safererun/reprovisioningpending. |
| Q-35 Scope | §16 noBE11/auth/services/APIs/ML/WS. |
| Q-36 Git delivery | §19 noBE10commit/push/URL;mainuntouched;userfilespreserved. |
| Q-37 Limitations | §20 committed/official/actualofftarget/concurrency/JDK21NOTRUN. |
| Q-38 Next-task readiness | §19 dependencyreadinesspartial;noBE11work. |
| Q-39 Conclusion | §01/19/20 technicalpartverified,fulldeliveryblocked,owneracceptancepending. |
