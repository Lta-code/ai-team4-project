# CR-04 · Bàn giao Fashion Backend

**VERIFIED cho phạm vi Fashion Backend Bot-only.** Baseline kiểm thử `3662ec8be17734d5ffc17351a38631f1a7c65f72` trên `feature/backend-fashion-poc`. CR-04 chốt kiểm chứng và bàn giao, giữ nguyên schema 10 bảng và code ứng dụng của CR-03.

## Dữ liệu và seed

Bộ [Fashion Demo v1.0.0](../../backend/scripts/seed/fashion/fashion-demo-v1.0.0.json) gồm 30 sản phẩm trên 10 danh mục, 180 cặp màu–size, 60 alias, 90 dòng bảng size và 24 FAQ. Trong 24 FAQ có 6 câu shipping/return active và 18 câu inactive. Tồn tổng của cả 30 sản phẩm là `NULL`. Ở cấp biến thể có 18 cặp tồn bằng 0 và 162 cặp có tồn dương. Mã nguồn `P001`–`P030`, SKU biến thể và metadata gốc được giữ lại. SKU dùng để tra sản phẩm là `FP-001`–`FP-030`.

Từ root worktree, kiểm tra JSON và tạo file SQL mới. Nếu có `products_clothing.json` gốc, truyền thêm `--source $sourcePath` vào lệnh `verify` để đối chiếu với nguồn.

```powershell
$seed = 'backend/scripts/seed/fashion'
$dataset = "$seed/fashion-demo-v1.0.0.json"
$newSqlPath = Join-Path $env:TEMP 'fashion-demo-v1.0.0.sql'
python -B "$seed/fashion_demo.py" verify $dataset
python -B "$seed/fashion_demo.py" sql $dataset $newSqlPath
```

Seed có guard cho PostgreSQL `127.0.0.1:5432`, database `ai_chatbot_fashion_data_it` và role `ai_chatbot_fashion_data_it_seed`. Chỉ chạy trong lượt disposable mới đã được duyệt, sau khi migrator áp V1/V2 và cấp đúng quyền theo quyết định CR-02. Lệnh sẽ hỏi mật khẩu PostgreSQL tại chỗ.

```powershell
psql -X -W -h 127.0.0.1 -p 5432 -U ai_chatbot_fashion_data_it_seed -d ai_chatbot_fashion_data_it -v ON_ERROR_STOP=1 -f $newSqlPath
```

Rerun chỉ bỏ qua bản ghi khớp. Xung đột sẽ rollback cả batch. Một số subtopic FAQ active của Fashion trùng với seed điện tử đầy đủ. CR-02 đã xác minh seed dừng an toàn trong trường hợp này. Khi cần dựng lại dữ liệu Fashion, dùng quy trình disposable và cách đối chiếu xung đột trong CR-02. [Ánh xạ, ACL và kiểm chứng seed CR-02](CR-02-fashion-demo-data.md).

## Tư vấn Fashion đã kiểm chứng

- Bot tra 10 danh mục và sản phẩm active bằng SKU, tên chính xác hoặc 60 alias. SKU và tên chính xác giữ ưu tiên. Alias dùng NFC, chữ thường và chuẩn hóa khoảng trắng. Nhiều kết quả đồng hạng cần hỏi rõ. Bộ lọc được áp trước LIMIT.
- Tư vấn theo giá và cặp màu–size từ dữ liệu đã lưu. Hai số đo cm/kg phải cùng nằm trong khoảng của một size. Khoảng lấy cả hai biên. Thiếu hoặc khớp nhiều size thì Bot hỏi rõ. Tồn 0, tồn chưa xác nhận và cặp màu–size vắng được xử lý riêng.
- Public/Admin product browse giữ catalog điện tử và ẩn SKU Fashion. Thuộc tính Fashion dùng nội bộ trong luồng Bot. Các hợp đồng hiện hành giữ nguyên. [REST](api-contract.md) · [OpenAPI](openapi.yaml) · [Auth và state](auth-state-contract.md) · [STOMP](realtime-contract.md) · [ML](ml-contract.md).

## Quality Gate 2

| Kiểm tra | Kết quả |
|---|---|
| Clean build từ baseline | Snapshot sạch gồm 284 file, kiểm từng Git blob. Java 21.0.10 và Maven 3.9.12 chạy `mvnw.cmd -o -B -ntp clean verify`. 871/871 Surefire test qua 39 suite, 0 failures, errors hoặc skipped. Tập định danh test khớp đủ 871 ID của CR-03. |
| JAR | `chatbot-backend-0.1.0.jar` có Boot launcher, các layer hợp lệ và bytecode ứng dụng Java 21. Kích thước 70.751.175 byte. SHA-256 `f36b51cf2c4a07196577d58b20d6e62eb9dacbd45a39e6877a06fb4e040b416f`. Hai migration trong JAR khớp từng byte với V1/V2 canonical. |
| Level A chạy mới | Harness BE-44 nguyên trạng, A01–A10 PASS trên PostgreSQL, HTTP và STOMP thật với ML stub xác định. Dùng seed điện tử canonical và fixture Level A. PostgreSQL áp V1/V2, validate thành công, rerun thêm 0 migration. Schema khớp BE-43 về 10 bảng nghiệp vụ, 63 constraints và 27 indexes. |
| ACL và cleanup | Harness khớp 18 dòng ACL đã duyệt. Runtime có đúng 114 quyền cột, fixture có 75, trước và sau lượt chạy. Đã xác minh vắng `ai_chatbot_be44_it` (OID 41204) và ba role hậu tố `_migrator` (41201), `_app` (41202), `_fixture` (41203). Metadata dev/shared giữ nguyên. |
| Bằng chứng Fashion dùng lại | Đã đối chiếu Git blob để xác nhận seed/dataset và code lookup liên quan giữ nguyên từ CR-02/03. CR-02 đã kiểm import, rerun, conflict rollback và tồn NULL/0. CR-03 `FashionDemoLookupIT` đạt 5/5 với đủ 60 alias, 10 danh mục, 30 SKU, regression điện tử và cách ly Public/Admin qua HTTP thật. |

Log local ở `backend/target/fashion-cr04-final/`. `default-verify.log` dòng 552 và 562 ghi tổng Surefire và build status. `verification.log` dòng 9 ghi đối chiếu test ID, dòng 13–16 ghi migration/JAR/ACL và dòng 19–23 ghi schema, kết quả Level A và cleanup. `level-a.log` dòng 22–35 ghi A01–A10 và dòng 39–46 ghi hậu kiểm ACL, OID và dev/shared. Bằng chứng Fashion chi tiết nằm trong [CR-02](CR-02-fashion-demo-data.md) và [CR-03](CR-03-fashion-lookup.md).

## Giới hạn và AI Usage Log

Giá, tồn kho, bảng size và chính sách cửa hàng phục vụ demo tổng hợp. URL ảnh được giữ theo nguồn. Chưa xác minh tồn kho thực tế, bảng size chính thức, khả dụng ảnh, live PhoBERT hoặc React E2E. Cấu hình mặc định giữ `AI_PROCESSING_ENABLED=false`. Harness bật AI trong tiến trình test riêng với ML stub. Mức xác minh đạt được là Backend Bot-only.

**AI Usage Log.** Project Owner duyệt baseline CR-03, một lượt disposable và ACL BE-44. Codex đối chiếu Git blob, chạy clean build, kiểm test ID và JAR, chạy harness nguyên trạng, xác minh ACL/schema/cleanup và soạn tài liệu bàn giao.

**FEATURE FREEZE.**
