# BE-29 — Hàng chờ nhân viên

## Phạm vi và contract đã duyệt

D-01 `listStaffQueue` thực hiện phần xem hàng chờ của FR-11 P0 và bước 2 của UC-05. BR-07, BR-CT-07 và NFR-05 chi phối quyền truy cập. NFR-08 áp dụng cho request ID và log lỗi gọn. Roadmap yêu cầu hội thoại rời queue khi được gán. BE-29 kiểm điều kiện này bằng fixture đổi state, còn thao tác claim và TC-HO-02 thuộc BE-30.

`GET /api/v1/staff/queue` tái sử dụng opaque Staff Bearer của BE-27. Filter kiểm token, account active và role hiện tại từ DB. Matcher cho phép STAFF và ADMIN đúng method và path này. Guard của các route khác và scope hội thoại được giao ở `AGENT_ACTIVE` giữ nguyên.

Response 200 trả `{conversations, page, pageSize, hasMore}`. Mỗi item gồm đúng `conversationId`, `status` và `createdAt` UTC. Query lọc `WAITING_AGENT` với `assigned_staff_id IS NULL`. DTO bỏ `updatedAt` của draft và chỉ có metadata cần cho hàng chờ. D-01 dùng `ApiResponses`, `X-Request-ID` và `Cache-Control: no-store`. Mã lỗi gồm 400 `VALIDATION_ERROR`, 401 `UNAUTHENTICATED` với Staff Bearer challenge, 403 `FORBIDDEN`, 503 `SERVICE_UNAVAILABLE` và 500 `INTERNAL_ERROR`.

## Phân trang và truy vấn

Queue áp `created_at ASC, id ASC`, với UUID xử lý trường hợp cùng timestamp. Thứ tự dựa trên lúc tạo hội thoại. `page` mặc định 0 và hợp lệ 0–999. `pageSize` mặc định 50 và hợp lệ 1–100. Backend từ chối tham số sai, lặp hoặc lạ. Query dùng projection tham số hóa với `LIMIT pageSize+1` và `OFFSET` tính bằng `long`. `hasMore` dựa trên row đọc thêm và luôn là `false` ở trang 999. Query chạy trong transaction chỉ đọc.

Queue có thể thay đổi giữa hai lần đọc. Offset có thể lặp hoặc bỏ qua item. Frontend có thể refresh từ trang 0. BE-30 phải kiểm lại state ở thời điểm claim.

Trên 1.001 hội thoại chờ tổng hợp, `EXPLAIN (ANALYZE, BUFFERS, TIMING OFF)` với limit 51 và offset 50 dùng Bitmap Index Scan trên `ix_conversations_status_updated` cho filter và top-N sort riêng cho `created_at, id`. Kết quả này chỉ mô tả mẫu fixture. BE-29 dùng schema và index V1 hiện có.

## PostgreSQL và kiểm chứng

V1 nguyên bản được áp trên `ai_chatbot_be29_it` với checksum Flyway `159877715`. Migrator có quyền tạo trong schema public. App chỉ SELECT `staff_users(id,email,password_hash,role,is_active)` và `conversations(id,status,created_at,assigned_staff_id)`. Hash chỉ dùng khi login. Fixture có quyền theo cột đã duyệt để tạo dữ liệu tổng hợp và gọi BE-26/28 trong context test riêng. Queue GET chạy bằng app ở context độc lập.

Đã đối chiếu ACL hiệu lực, kiểm denied writes và sensitive reads với SQLSTATE `42501`. Đã dọn database và ba role disposable theo tên và OID. Dev và shared test nằm ngoài môi trường kiểm thử này.

| Lệnh trên Java 21.0.10 | Kết quả |
| --- | --- |
| `mvnw.cmd -o -B -ntp verify` | 648 default tests PASS, gồm 15 ca MockMvc D-01 |
| `mvnw.cmd -o -B -ntp -Ppostgres-it -Dtest=StaffQueueControllerTest -Dit.test=StaffQueueIT verify` | 7 PostgreSQL integration tests PASS và 15 ca MockMvc chạy lại |

655 ca khác nhau, 670 lượt thực thi, 0 failures, errors hoặc skipped. `StaffQueueIT` kiểm HTTP thật, role hiện tại, expiry, revocation, bốn state, ACL chat được giao, hai luồng handoff thật sau commit, fixture rời queue, phân trang, DTO và quyền DB. Lỗi DB ở auth và queue được tạo bằng test probe. Full `StaffAuthIT` cần quyền ghi Guest nên thay bằng regression bảo mật tập trung trong `StaffQueueIT`. Bằng chứng local nằm trong `backend/target/be29-final`.

## AI Usage Log

Codex đối chiếu roadmap, SRS và contract hiện có, viết implementation, kiểm thử và xác minh PostgreSQL. Project Owner phê duyệt contract, phân trang và ACL trước khi triển khai. Kiểm thử fixture assignment không đại diện cho kết quả nghiệm thu BE-30.
