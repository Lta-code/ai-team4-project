# BE-39 — Kiểm chứng realtime security và tải demo

**Quality Gate 2 · VERIFIED.** Baseline `6b6050125b1455d1aa8c890b75d53b4f1deb12bf`. Thay đổi thuộc test và tài liệu. Backend tiếp tục dùng REST để ghi và đọc bù, STOMP để thông báo best-effort.

## Nghiệm thu và phạm vi chạy

| AC | Bằng chứng đã chạy | Kết quả |
| --- | --- | --- |
| 01 · Xác thực | `ChatWebSocketIT` · CONNECT hợp lệ của Guest/Staff/Admin, token thiếu/sai/hết hạn/đã logout, inactive, header trùng, role hoặc ID giả mạo. | `CONNECTED` chỉ xuất hiện sau xác thực. Ca từ chối đóng socket theo contract. |
| 02 · ACL và cô lập | `ChatWebSocketIT`, `ReconnectBackfillIT` và workload · Guest đúng owner, STAFF đúng assignment/state, ADMIN queue-only, quyền REST độc lập, deny broker vật lý và client SEND/MESSAGE. | Zero notification lạc hội thoại trong ba lượt tải. |
| 03 · Delivery-time ACL | `MessageCreatedIT` · expiry, logout, inactive, role, assignment, state, unsubscribe, disconnect và lỗi lookup lúc frame chờ. | Guard kiểm sau khi rút frame khỏi send buffer. Socket mất quyền bị chặn, socket đối chứng hợp lệ vẫn nhận. |
| 04 · Giới hạn protocol | `ChatWebSocketIT` và `RealtimeSecurityLoadIT` · Origin, subprotocol, UUID/destination, tám subscription, ACK, ba biên byte. | SEND 65.535 và 65.536 byte trả `FORBIDDEN`. Frame 65.537 byte trả `VALIDATION_ERROR` tại decoder. ACK bị từ chối. `ERROR` có message chung, UUID request, details rỗng và close 1002. Kiểm log/response theo credential mẫu và body sentinel. |
| 05 · Reliability | `ChatWebSocketIT` kiểm DISCONNECT. `ReconnectBackfillIT` kiểm abort, reconnect, đọc bù, hint trùng/muộn, trường hợp subscription chưa đăng ký và hết quyền. | REST đọc lại đúng dữ liệu khi bỏ lỡ notification. Cleanup kiểm trên broker registry và user registry. |
| 06 · Tải demo | Một test chạy ba lượt được mô tả bên dưới. | Mỗi lượt đạt 10 CONNECT, 50 POST, 100 cặp socket–message, 50 row đọc lại và dọn đủ 10 socket. |
| 07 · Regression | `verify`, `ChatStompInterceptorTest`, các suite Failsafe chọn bên dưới và nghiệp vụ mặc định Guest/Staff/Admin. | 765 default và 32 integration pass. Commit, rollback, lỗi CHECK, BOT suppress/replay và lỗi publisher giữ hành vi hiện có. |

Biên byte tính cả STOMP command, header, body ASCII và byte NUL. Harness gửi các WebSocket text message tối đa 8.192 byte để Spring ghép thành STOMP frame. Runtime xác nhận giới hạn inbound 65.536 byte, send buffer 1 MiB, time-to-first-message và send time limit 10 giây. CONNECTED xác nhận heartbeat 10 giây. Phép thử tải giữ nguyên các giá trị này, với cấu hình Hikari tối đa ba connection. [Spring 6.2.19 · WebSocket transport limits](https://docs.spring.io/spring-framework/docs/6.2.19/javadoc-api/org/springframework/web/socket/config/annotation/WebSocketTransportRegistration.html)

| Suite Failsafe | Ca | Phạm vi |
| --- | ---: | --- |
| `ChatWebSocketIT` | 9 | Toàn bộ. |
| `MessageCreatedIT` | 14 | `queuedRecipientIsRecheckedAndControlSocketStillReceives`, `rechecksAfterSpringBufferDequeuesTheSecondFrame`, `waitsForCommitAndDropsRollbackOrCheckFailure`, `invalidServerFramesFailClosedWhileControlFramesPass`, `botCommitReplaySuppressionAndRollbackUseExistingWritePath`, `publicationFailurePreservesRestAckAndStoredRow`. |
| `ReconnectBackfillIT` | 4 | Toàn bộ. |
| `RealtimeSecurityLoadIT` | 5 | Ba ca biên byte, một ca ACK và một ca tải gồm ba lượt đo. |

`MessageCreatedIT.notifiesNewCustomerInAllWritableStates` (ba ca) và `MessageCreatedIT.staffNotifiesAuthorizedSocketsWithoutCrossConversationLeak` (một ca) được loại khỏi selector. CUSTOMER hiện được kiểm qua đường ghi thật của BE-39 và hồi quy mặc định. STAFF Reply kiểm bằng default regression, còn [bằng chứng STOMP STAFF Reply của BE-37](https://github.com/Lta-code/ai-team4-project/commit/84a00ea692ad60d7354279ad2023c62616731cab) là lịch sử. `StaffReplyIT` riêng cũng không chạy lại. App role BE-39 không được cấp `UPDATE staff_users.created_at` dùng cho khóa trong đường ghi Staff Reply.

Lượt đầu dừng tại test compilation do matcher AssertJ cho `long[]`. Đã sửa trong `RealtimeSecurityLoadIT` để kiểm giá trị nhỏ nhất của mảng đã sắp xếp. Lượt đầu chưa thực thi test. Lượt nghiệm thu chạy **797 test phân biệt, 797 lượt thực thi, 0 lặp**, gồm 765 default và 32 integration. Failures, errors và skipped đều bằng 0. Ba lượt đo nằm trong một test. [Lệnh chạy](../../backend/README.md#44-be-39--kiểm-chứng-realtime-security-và-tải-demo)

## Kết quả tải cục bộ

Windows 11 Home Single Language, build 26300, Intel Core i7-13620H 10 core/16 logical processor, RAM 16.868.962.304 byte (~15,71 GiB), Java 21.0.10, Spring Boot 3.5.16, Spring WebSocket/Messaging 6.2.19, PostgreSQL 17.9 canonical V1. Dùng một backend chạy loopback và `AI_PROCESSING_ENABLED=false`. Warm-up kết nối và dọn 2/2 socket, với 0 POST đo tải.

| Lượt | CONNECT | POST | Cặp socket–message | REST đọc lại | ACK median / p95 (ms) | Notification median / p95 (ms) | ACK window (ms) | Notification window (ms) | POST/s |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 1 | 10/10 | 50/50 | 100/100 | 50/50 | 19,435 / 61,208 | 57,050 / 86,511 | 273,049 | 292,822 | 183,118 |
| 2 | 10/10 | 50/50 | 100/100 | 50/50 | 12,140 / 17,925 | 24,132 / 40,642 | 136,554 | 161,963 | 366,157 |
| 3 | 10/10 | 50/50 | 100/100 | 50/50 | 11,280 / 15,194 | 26,721 / 34,179 | 123,885 | 138,498 | 403,599 |

Mỗi lượt giữ 10 socket đồng thời, gồm 5 Guest owner và 5 STAFF assignee trên 5 chat. Chỉ năm Guest gửi POST đồng thời, tuần tự 10 POST cho mỗi Guest. Mỗi lượt có 0 lỗi và timeout ngoài dự kiến, 0 notification thiếu, trùng hoặc lạc hội thoại. Tất cả 30 socket của các lượt đo được đóng, broker và user registries đã sạch.

ACK tính từ lúc client bắt đầu POST đến khi nhận đủ HTTP response. Notification dùng cùng mốc POST đến callback nhận đủ STOMP frame tương ứng, ghép theo `messageId`. ACK window từ POST đầu đến ACK cuối, dùng làm mẫu số throughput. Notification window từ POST đầu đến frame khớp cuối. Mỗi lượt tính median và p95 theo phương pháp nearest rank cho p95, với 50 mẫu ACK và 100 mẫu notification. CSV lưu độ trễ theo nanosecond. Đã đối chiếu độc lập các percentile và throughput từ mẫu thô.

ACK p95 đều thấp hơn mốc tham chiếu SRS NFR-01 là 1,5 giây trong ba lượt đo. Workload có 10 socket và chỉ năm HTTP writer, nên kết quả chưa xác minh đầy đủ điều kiện 10 client ghi đồng thời của NFR-01. Notification latency là số đo local cho đường thông báo, độc lập với AI response latency và thời gian phục hồi UI. Các số đo áp dụng cho workload đã chạy.

## Database, bằng chứng và giới hạn

`ai_chatbot_be39_it` chỉ áp Flyway V1, checksum `159877715`. Ma trận hiệu lực khớp phê duyệt theo cột. App SELECT dữ liệu xác thực và ghi tin theo contract, chỉ INSERT 10 cột `messages` và UPDATE `conversations.last_message_seq`. Fixture tạo identity/conversation tổng hợp và UPDATE các cột đã duyệt để kiểm mất quyền. 33 SQL denial trả `42501`, gồm app UPDATE `staff_users.created_at`. Hậu kiểm xác nhận ACL và V1 checksum giữ nguyên, với 179 CUSTOMER và 1 BOT trong toàn bộ các ca được chọn, trong đó 150 CUSTOMER thuộc lượt tải. Dọn database OID `38864` và ba role OID `38861`–`38863`, xác minh vắng mặt qua tên và OID.

| Evidence dưới `backend/target/be39-final/` | Dòng |
| --- | --- |
| `environment.log` · OS, CPU, RAM, Java | 1–6 |
| `default-verify.log` · 765 test và build | 497–506 |
| `disposable-verify.log` · Failsafe, three-round load và biên STOMP | 68, 133, 179–193, 243–252 |
| `disposable-run.log` · V1, quyền hiệu lực, SQL denials, hậu kiểm và cleanup | 11–63, 111–120 |
| `load-samples.csv` và `metrics-check.log` · 450 mẫu và đối chiếu theo lượt | CSV 1–451, log 1–3 |
| `dependency-tree.log` · dependency inventory, Spring WebSocket/Messaging | 50–51, 127 |

Dependency inventory đã chạy bằng Maven. CVE scan chưa chạy vì không có scanner sẵn. Delivery guard kiểm quyền trước native transport write. Quyền có thể đổi giữa bước kiểm và bước ghi, và notification đã giao cho transport không thể thu hồi. React E2E, deployed WSS, Staff History và Conversation State REST là phạm vi riêng. Kết quả này là self-review của task và smoke test trên một instance.

**AI Usage Log.** Project Owner duyệt workload, biên byte, phạm vi test/tài liệu và ACL. Codex tái sử dụng 27 ca từ BE-36–38, thêm năm ca, sửa lỗi biên dịch test, chạy kiểm thử, đối chiếu mẫu thô, kiểm quyền và dọn tài nguyên. Cách làm dựa trên [AJBEF v1.0](https://app.notion.com/p/4266743b32188185ba1fce8f7c1d83c4) và tài liệu Spring theo phiên bản đang dùng.
