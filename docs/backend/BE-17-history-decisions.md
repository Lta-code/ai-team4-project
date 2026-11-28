# BE-17 — Message history và cursor pagination

Baseline BE-16 `b8315a6546a8f55593c6493a4ec5bb1f21a3247d`. Nguồn gồm SRS FR-04, NFR-04, roadmap BE-17/G3, [BE-02](auth-state-contract.md), [BE-03](api-contract.md), [OpenAPI](openapi.yaml), [BE-05](realtime-contract.md) và decision record BE-15/16. Các ảnh của người dùng minh họa luồng cursor với 12 tin nhắn và pageSize 5.

## Contract được duyệt

Backend Owner xác nhận D02-11, D03-02 và D03-04 cho Guest B-02 ngày 29/11/2026.

| Nội dung | Hành vi |
| --- | --- |
| Route | GET /api/v1/conversations/{conversationId}/messages |
| Xác thực | BE-14 kiểm Guest token và owner trước handler. Guest đúng owner với token còn hiệu lực đọc được cả CLOSED. Token thiếu hoặc sai trả 401 UNAUTHENTICATED. Hết hạn trả 401 SESSION_EXPIRED. Sai owner hoặc ID không tồn tại cùng trả 404 NOT_FOUND. |
| Query | afterSeq là chuỗi thập phân chuẩn trong 0..9223372036854775807, mặc định 0. pageSize mặc định 50 và hợp lệ từ 1 đến 100. Tham số sai, trùng hoặc thừa trả 400 VALIDATION_ERROR. |
| Pagination | Lấy sequenceNo lớn hơn afterSeq, theo thứ tự tăng dần. nextSeq là sequenceNo cuối đã trả hoặc cursor đầu vào khi trang rỗng. hasMore cho biết có thêm một row tại snapshot đọc. |
| HTTP | 200 cùng X-Request-ID, Cache-Control no-store và History DTO. Lookup/database không khả dụng trả 503 đã che dữ liệu lỗi. |
| DTO | History có messages, nextSeq và hasMore. Mỗi Message có 8 trường trong OpenAPI và giữ nguyên content, thời gian UTC và repliedToMessageId. sequenceNo và nextSeq là chuỗi thập phân. |

Ví dụ fixture với 12 tin nhắn. Dùng `Authorization: Guest <opaque-token>` và thay ID bằng conversation của phiên.

| Query | Sequence trả về | nextSeq | hasMore |
| --- | --- | --- | --- |
| afterSeq=0&pageSize=5 | 1–5 | `"5"` | true |
| afterSeq=5&pageSize=5 | 6–10 | `"10"` | true |
| afterSeq=10&pageSize=5 | 11–12 | `"12"` | false |
| afterSeq=12&pageSize=5 | rỗng | `"12"` | false |
| afterSeq=15&pageSize=5 | rỗng | `"15"` | false |

Client lưu nextSeq sau khi xử lý trang. Nếu tin 13 commit sau trang cuối, GET sau cursor 12 sẽ lấy tin 13. Staff/Admin history qua authentication và ACL tương ứng thuộc phạm vi sau BE-27.

## Transaction và query

- Service dùng transaction read-only `REPEATABLE READ` trong phạm vi một request. Kiểm tra tồn tại theo ID và session ID giúp phân biệt conversation rỗng với sai owner. Query history tự ràng buộc lại hai ID trong cùng snapshot và kiểm exclusive cursor. Mỗi lần đọc sau có snapshot mới nên thấy các message đã commit thêm.
- Native SQL `ORDER BY m.sequence_no ASC LIMIT :rowLimit` đọc tối đa `pageSize + 1`. Dùng row dư để tính hasMore, cursor chỉ theo row đã trả. SQL không khóa hàng, chạy COUNT hoặc dùng OFFSET. Mapping dùng các trường scalar của Message, giữ response DTO chung BE-15 và không serialize entity hay credential.
- EXPLAIN trên disposable PostgreSQL quan sát thấy Limit, Index Scan trên `uq_messages_conversation_seq` theo conversation_id và sequence_no, cùng index conversations_pkey. Đây là plan của fixture thực tế. V1/V2 và index hiện có được bảo toàn.

## Kiểm chứng G3 và AI Usage Log

| Phạm vi | Kiểm chứng thực tế |
| --- | --- |
| TC-01–30 và TC-57–58 | HTTP history với trang rỗng, lookahead, mặc định 50, tối đa 100, BIGINT vượt JS safe integer, sequence có khoảng trống và cùng timestamp. Hibernate SQL có LIMIT và thứ tự ASC. MVC/IT kiểm tham số sai, trùng, thừa và biên. |
| TC-31–47 | Sai owner và ID thiếu cùng 404. Credential thiếu, sai, hết hạn hoặc Staff chưa hỗ trợ trả 401. Direct service sai owner bị chặn. Bốn state trả đúng dữ liệu cho owner, giữ nguyên conversation và expiry. Mapping kiểm đủ CUSTOMER, BOT, STAFF và SYSTEM từ fixture. |
| TC-48–56 và G3 | HTTP thật tạo session, gửi hai tin nhận seq 1 và 2, retry 200 giữ ACK, conflict 409. Hai trang trả đúng hai tin ban đầu. Sau commit tin 3, cursor 2 trả đúng tin 3. Cross-owner trả 404. Test giữ một transaction ghi mở để xác minh history trả về mà không chờ row lock, chỉ thấy tin mới sau commit và bỏ tin rollback. |
| TC-59–64 | Regression BE-11/12/13/14/15/16 và OpenAPI. Đọc lịch sử không thay đổi state hoặc gọi downstream. |

Backend Owner duyệt disposable `ai_chatbot_be17_it`, hai role riêng, quyền tạm shared test và đúng một bộ fixture dev ngày 29/11/2026. Disposable áp dụng V1/V2 và dọn database cùng role sau xác minh. Shared test cấp rồi thu hồi `UPDATE(last_message_seq)` cho `ai_chatbot_test_app` để chạy hai ca rollback BE-11. ACL shared, V1 history và 10 bảng nghiệp vụ rỗng được đối chiếu sau kiểm thử. Dev dùng lại quyền hiện có, giữ một session, một conversation và ba CUSTOMER messages của smoke. Smoke độc lập xác nhận sequence 1–3 và counter 3, dữ liệu cũ cùng ACL/Flyway history khớp baseline.

Hai lượt Maven `verify` cho 377 ca riêng biệt, gồm 128 Surefire, 224 shared Failsafe và 25 disposable Failsafe. Disposable chạy lại 62 Surefire, tổng 439 lần thực thi. Các lượt exit 0, không failure/error/skipped. Dùng Temurin JDK 25 với compiler `release 21`. Evidence local ở `backend/target/be17-final`. G3 đạt nghiệm thu **Guest REST qua automated HTTP và PostgreSQL**. Runtime JDK 21 trực tiếp và browser Frontend E2E chưa chạy. Staff, ML, BOT workflow và WebSocket thuộc milestone sau.

AI dùng prompt `BE-17 — MESSAGE HISTORY API & CURSOR PAGINATION` và phê duyệt của Backend Owner để đọc đặc tả, triển khai, kiểm tra SQL thực tế, chạy regression và rà diff. Self-review dựa trên source và log thực thi. [AJBEF v1.0](https://app.notion.com/p/4266743b32188185ba1fce8f7c1d83c4)
