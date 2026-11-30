# BE-43 — PostgreSQL Integration Testing

Baseline `2d64ae9f95508b7c1c1a732bf85466ab12355fa1`. Phạm vi Gate 1 do Project Owner duyệt gồm PostgreSQL 17.9 local, hai database disposable, năm role và bảy integration suite. Roadmap BE-43, BR-05/06/07 và BR-CT-04/05/06/07 dẫn dắt các ca tranh chấp BOT/Staff, idempotency, fallback và authorization.

**Quality Gate 2 · VERIFIED · AC-01 đến AC-09 đạt.** Java 21.0.10, PostgreSQL 17.9. Surefire chạy 822 ca và Failsafe chạy 34 ca, gồm Admin 3, Chat 19 và Prediction 12. Có 856 ca phân biệt theo ID trong XML, tương ứng 300 test method. Không có ca lặp giữa các báo cáo hoàn chỉnh. Failures, errors và skipped đều bằng 0. Lượt default đầu dừng tại Surefire do không tiến triển trong sandbox và không có kết quả hoàn chỉnh. Lượt default tiếp theo hoàn thành bằng Java 21 trong môi trường chạy được phê duyệt. Số liệu lịch sử và probe SQL được tính riêng.

## Tái lập trên Windows

Cần JDK 21, Maven Wrapper và dependencies đã có trong cache offline, PostgreSQL 17.9 ở `127.0.0.1:5432`, và Python 3.11 trở lên. Đặt `JAVA_HOME` cho process hiện tại và cấp credential provisioning qua process environment `DB_PASSWORD`. Chỉ đặt `BE43_RUN_APPROVED=yes` khi Owner đã duyệt tài nguyên cho lượt chạy. Harness kiểm lại tên trước khi tạo và dừng nếu tên đã tồn tại.

```powershell
Push-Location backend
try { .\mvnw.cmd -o -B -ntp verify } finally { Pop-Location }
if ($LASTEXITCODE -ne 0) { throw 'Default verify failed' }
$env:BE43_RUN_APPROVED = 'yes'
try { python backend/scripts/be43_postgres.py } finally { Remove-Item Env:BE43_RUN_APPROVED }
```

Harness in selector đầy đủ vào output và chạy ba Maven process độc lập. Dạng lệnh là `mvnw.cmd -o -B -ntp -Ppostgres-it -Dtest=Be43NoDefaultTests -Dsurefire.failIfNoSpecifiedTests=false "-Dit.test=<selectors>" verify`. Hai tham số Surefire tránh chạy lại default suite. Failsafe XML mới được lưu riêng cho từng nhóm dưới `backend/target/be43-final/run-*/`. `BE43_POSTGRES_IT=true` chỉ truyền vào ba process kiểm thử. Các guard của suite lịch sử vẫn áp dụng trên entry point cũ. [Harness, selector và ma trận quyền](../../backend/scripts/be43_postgres.py)

## Truy vết và kiểm chứng

| AC | Kiểm chứng |
|---|---|
| 01 · Migration | Schema trống nhận V1+V2. Upgrade áp V1, commit bảy row fixture liên quan, rồi áp V2. So ID, FK, dữ liệu, dòng history V1, catalog schema và định nghĩa CHECK. Flyway validate và rerun trên cả hai database. Payload canonical chạy riêng dưới upgrade fixture, đối chiếu từng row qua kết nối mới. |
| 02 · Integrity | `PredictionPersistenceIT` ghi 11 nhãn PhoBERT qua repository và kiểm các constraint FK, unique, confidence/decision/intent. Các ca REST đối chiếu session, conversation, messages, audit, product và FAQ đã commit. |
| 03 · Idempotency | `CustomerMessageIT` giữ row lock đến khi PostgreSQL thấy ít nhất hai waiter. Một HTTP 201, các replay 200 có cùng message ID/seq, payload khác trả 409. Kiểm một row, counter 1 và một sự kiện CUSTOMER sau commit. Lặp tình huống waiter với transaction trước commit và rollback. |
| 04 · Staff claim | `StaffClaimIT` xác nhận hai claimant cùng chờ lock. Một 200, một 409, một assignee và một CLAIMED. Reply của người thua bị 403. Snapshot state, audit và messages giữ nguyên sau reply bị từ chối. |
| 05 · ML đến muộn | `GuestHandoffIT` nhả stub ML sau khi một kết nối độc lập thấy claim đã commit. Worker trả INELIGIBLE. CUSTOMER vẫn tồn tại, state AGENT_ACTIVE và assignee giữ nguyên, counter 1, hai audit, không prediction, BOT hay BotMessageCommitted. Checkpoint BE-25 sau khi prediction đã commit vẫn dùng quy tắc riêng. |
| 06 · Rollback và event | Customer, handoff và Staff reply gây lỗi PostgreSQL thật. Kiểm counter, state, audit và dữ liệu bằng kết nối độc lập. `MessageCreatedIT` kiểm STOMP trước/sau commit, rollback, replay và giao nhận CUSTOMER, BOT, STAFF. |
| 07 · Authorization | Kiểm Guest đúng/sai owner và hết hạn, Staff đúng/sai assignment và Admin bị chặn reply, Admin quản lý Product/FAQ và role không phù hợp bị từ chối. STOMP kiểm không giao liên hội thoại và đánh giá lại quyền khi frame rời buffer. |
| 08 · REST hiện tại | Guest session và CUSTOMER gửi body chunked tại cap và cap+1. Quá cap trả 400 VALIDATION_ERROR và một X-Request-ID khớp body. Kiểm DB và History chỉ chứa dữ liệu đã commit. Xác minh thêm handoff, claim, reply, Product và FAQ qua HTTP. |
| 09 · Regression | Default verify và các process Failsafe tách riêng. Kiểm test ID, report XML và số ca thực thi. Bằng chứng migration, seed và ACL được thống kê riêng. |

## Quyền và cleanup

- `ai_chatbot_be43_it` dùng `ai_chatbot_be43_it_migrator`, `ai_chatbot_be43_it_app`, `ai_chatbot_be43_it_fixture`. `ai_chatbot_be43_upgrade` dùng `ai_chatbot_be43_upgrade_migrator`, `ai_chatbot_be43_upgrade_fixture`.
- Admin chỉ provisioning. Migrator migration/catalog. Runtime và fixture chỉ nhận quyền theo cột trong ma trận harness. App giữ `UPDATE(staff_users.created_at)` trong Admin và Chat để chạy `FOR SHARE`. Harness đối chiếu timestamp từ các probe và snapshot bằng kết nối migrator.
- Harness đọc catalog để xác minh login/role membership, schema ACL, quyền theo cột và CONNECT trong phạm vi hai target disposable cùng dev/shared. Probe từ chối DDL, Flyway history, chỉnh credential, sửa message, DELETE và TRUNCATE. Quyền theo cột về rỗng giữa các phase.
- Cleanup kiểm tên, OID và DB owner trước khi drop. Sau drop phải không tìm thấy tên hay OID. Snapshot quyền dev/shared lấy từ maintenance catalog. Toàn bộ DDL/DML kiểm thử chạy trên hai disposable.

## Bằng chứng thực thi

File log nằm dưới `backend/target/be43-final/`.

| Nội dung | File và dòng |
|---|---|
| 822 default và BUILD SUCCESS | `default-verify.log` dòng 540 và 549 |
| Clean V1+V2 và upgrade V1→V2 | `postgres-first.log` dòng 12–29. Cả hai có 10 bảng, 63 constraint, 27 index, checksum V1 `159877715` và V2 `-1092158851`. Flyway validate đạt, rerun 0. PostgreSQL nhận cả 16 nhãn prediction và từ chối label ngoài tập, giữ CHECK FAQ/Training. |
| Seed canonical và dữ liệu legacy | `postgres-first.log` dòng 30–31. Kết nối mới đọc đủ 28 product có `stock_qty = NULL` và 36 FAQ đúng khóa/payload, thêm một FAQ legacy riêng. Các fixture upgrade giữ nguyên. |
| ML, cap chunked, idempotency và claim | `postgres-first.log` dòng 45, 47–49 và 52 |
| Rollback và STOMP | `run-1796072049805264600/chat-failsafe.log` dòng 86, 215, 495, 566, 599, 643 và 887 |
| ACL và timestamp | `postgres-first.log` dòng 21, 32–43, 57–61 và 66–68. App/fixture theo nhóm có 48/12, 72/60 và 16/39 quyền theo cột. ACL theo cột về 0 khi chuyển nhóm. `staff_users.created_at` giữ nguyên theo probe. |
| Failsafe và XML | `postgres-first.log` dòng 37, 55 và 64. `verified-xml-counts.json` đối chiếu mọi selector với XML mới. |
| Cleanup theo OID | `postgres-first.log` dòng 69–77. Hai database và năm role đã được xóa, xác nhận tên và OID đều vắng. Snapshot catalog quyền dev/shared và deployment role khớp preflight. |

## Giới hạn và AI Usage Log

Tập trung vào backend local trên PostgreSQL, Java và STOMP thật. Worker nhận phản hồi ML tổng hợp ở ranh giới HTTP client. React, live PhoBERT và deployment nằm ngoài phạm vi BE-43. Kiểm seed chạy payload và projection đã duyệt qua harness disposable. Entry point và guard BE-10 giữ nguyên.

Codex đối chiếu source, viết fixture và probe tập trung, tái sử dụng suite và harness Flyway/Failsafe. Số liệu nghiệm thu lấy từ execution log, PostgreSQL catalog, connection độc lập và XML thực tế. Project Owner giữ quyết định về scope, ACL và production changes.
