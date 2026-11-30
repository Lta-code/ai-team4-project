# BE-05 — WebSocket/STOMP Real-time Communication Contract

## Reconnect và REST backfill cho Guest ở BE-38

Hướng dẫn tích hợp cho Trí Anh. Reconnect tới `/ws/chat` với `v12.stomp` và native CONNECT header `Authorization: Guest <opaque-token>`. Trong callback `CONNECTED`, gắn handler và gửi SUBSCRIBE `/user/queue/conversations/{conversationId}/messages`. Dùng [payload `MESSAGE_CREATED` năm trường](#message_created-đã-duyệt-ở-be-37) làm tín hiệu để gọi REST History.

`CONNECTED` xác nhận phiên STOMP. Một `MESSAGE` hợp lệ xác nhận broker đã giao từ subscription tại thời điểm đó. Trong lúc stream yên lặng, client chỉ biết đã gửi yêu cầu SUBSCRIBE. Spring Simple Broker không có `RECEIPT` để xác nhận đăng ký. Bắt đầu đọc REST ngay sau khi gửi SUBSCRIBE và vẫn chạy lượt đọc lại tail cho cửa sổ giữa truy vấn và đăng ký broker.

```http
GET /api/v1/conversations/00000001-1111-4111-8111-000000000001/messages?afterSeq=9007199254740993&pageSize=50
Authorization: Guest <opaque-token>
```

History trả `{messages, nextSeq, hasMore}`. Bắt đầu từ `"0"` khi chưa đồng bộ. Mỗi trang đọc `sequenceNo > afterSeq` theo thứ tự tăng dần. Trang rỗng trả nguyên cursor. `hasMore=false` mô tả snapshot của trang vừa đọc. Xem [scope B-02, lỗi và schema](BE-17-history-decisions.md#contract-được-duyệt).

```text
on CONNECTED for the current guest session and conversation:
    subscribe with the hint handler already attached
    set repeatTail = true; schedule one history worker

on a valid hint for the current conversation:
    if BigInt(hint.sequenceNo) > BigInt(cursor): mark dirty and schedule the worker

history worker, one request in flight per conversation:
    while a page is pending, dirty, or repeatTail is set:
        clear dirty before GET; preserve any hint arriving during the request
        GET B-02 afterSeq=cursor
        discard response if guest session or conversation changed
        merge valid rows by messageId and order by BigInt(sequenceNo)
        save nextSeq with the merged history after the merge succeeds
        if hasMore: continue from nextSeq
        if repeatTail: clear it and request one more page
        otherwise continue only if dirty; yield between bounded batches
```

`cursor` đại diện cho lịch sử đã merge, không nhảy tới sequence lớn nhất trong WebSocket hint hoặc REST POST ACK. Giữ `sequenceNo` và `nextSeq` dưới dạng chuỗi, dùng `BigInt` để so sánh và chấp nhận khoảng trống. Notification có thể mất, trùng, đến muộn hoặc sai thứ tự. Một lần REST lỗi giữ nguyên cursor. `401` dừng recovery và yêu cầu xác thực phù hợp. Phiên Guest mới bắt đầu với scope và cursor riêng. `404` dừng scope hiện tại. Lỗi mạng hoặc `503` chờ lượt reconcile có giới hạn. Hủy hoặc bỏ response của session/hội thoại cũ khi người dùng chuyển scope.

Đề xuất Frontend chạy reconciliation khi focus, online trở lại và mỗi **30 giây khi tab hiển thị** để đọc bù kể cả khi không có hint. Tác vụ này chạy phía client. Recovery phụ thuộc vào credential còn hiệu lực, REST khả dụng và client tiếp tục reconciliation. STAFF đúng assignment vẫn nhận được notification theo BE-36/37. Staff History và Conversation State REST chưa có trong phạm vi này nên chưa có backfill nội dung cho STAFF. Kiểm chứng BE-38 dùng Backend harness với STOMP và PostgreSQL thật. React E2E sẽ được xác minh riêng.

`ReconnectBackfillIT` đã kiểm thành công trên PostgreSQL 17.9 V1-only. Trong ca đăng ký trễ, harness đối chiếu subscription registry của broker trước và sau khi nhả latch. Một socket đối chứng nhận hint của tin commit trong khoảng trống. Socket reconnect lấy được tin bằng REST khi chưa có hint mới, rồi nhận được notification thật của lần commit tiếp theo. Xem [lệnh tái hiện](../../backend/README.md#43-be-38--reconnect-và-rest-backfill).

## MESSAGE_CREATED đã duyệt ở BE-37

Backend gửi notification best-effort sau khi tin CUSTOMER, BOT hoặc STAFF đã commit. Đăng ký `/user/queue/conversations/{conversationId}/messages` theo ACL BE-36. REST History cung cấp nội dung và dữ liệu đầy đủ. Reconnect và backfill thuộc BE-38.

```json
{
  "type": "MESSAGE_CREATED",
  "conversationId": "00000001-1111-4111-8111-000000000001",
  "messageId": "00000002-1111-4111-8111-000000000002",
  "sequenceNo": "9007199254740993",
  "senderType": "CUSTOMER"
}
```

Payload có đúng năm trường. `conversationId` và `messageId` là UUID string. `sequenceNo` là chuỗi thập phân dương trong phạm vi PostgreSQL BIGINT. `senderType` là `CUSTOMER`, `BOT` hoặc `STAFF`. Client dùng `messageId` để dedup và `BigInt` nếu cần so sánh sequence. Nội dung tin nằm trong REST History. Payload này không chứa credential hoặc thông tin account. DTO mở rộng ở BE-05 §9 là bản đề xuất lịch sử.

Guest cần là owner. STAFF cần là assignee hiện tại của `AGENT_ACTIVE`. ADMIN chỉ có quyền queue như BE-36. Publisher gửi tới từng routing principal có subscription hợp lệ theo destination. Khi Spring lấy frame khỏi bộ đệm gửi, Backend kiểm subscription ID, destination và credential đã bind, rồi đọc quyền hiện tại trong transaction mới read-only `READ_COMMITTED`. Frame bị bỏ khi quyền hoặc dữ liệu kiểm quyền không còn hợp lệ. Heartbeat và control frames tiếp tục đi qua Spring. Kết quả kiểm quyền áp dụng ngay trước native `sendMessage`, với khoảng thời gian giữa lần kiểm và thao tác ghi mạng. Dữ liệu đã giao xuống transport không thể thu hồi.

Replay, rollback, insert thất bại và BOT bị suppress không tạo notification mới. Lỗi notification được xử lý riêng để giữ kết quả ghi tin đã commit. Client phải chịu được notification mất, trùng hoặc ngoài thứ tự, kể cả cùng socket có nhiều subscription ID trên một destination. State và staff queue publication chưa nằm trong BE-37.

Kiểm chứng BE-37 đạt 765 test mặc định và 18 ca `MessageCreatedIT` trên PostgreSQL 17.9 V1-only. Ca hai frame trên cùng socket giữ frame đầu trong lần rút từ send buffer. Frame sau được Spring đưa vào bộ đệm trong lúc đó, rồi được kiểm quyền lại sau khi expiry đã commit. Xem [lệnh tái hiện trong Backend README](../../backend/README.md#42-be-37--message_created-sau-commit).

## Profile Backend demo đã duyệt ở BE-36

Phần này áp dụng cho transport, authentication và subscription của BE-36. Các mục BE-05 bên dưới lưu thiết kế G1 để truy vết RT-D01–RT-D16. Với BE-36, dùng Staff Bearer của BE-27 và Guest token của BE-12/14. Cookie/CSRF bootstrap của draft G1 không áp dụng cho CONNECT. Mỗi socket dùng một credential trong native STOMP header, và các HTTP security chain giữ nguyên.

| Thành phần | Contract BE-36 |
| --- | --- |
| URL và protocol | Native `/ws/chat`, STOMP 1.2. Client đề xuất `v12.stomp` đầu tiên, thiếu hoặc sai protocol trả HTTP `400`. Local dùng `ws://`; public dùng `wss://` và REST HTTPS. |
| Origin | `CHAT_WS_ALLOWED_ORIGINS` là danh sách origin HTTP(S) chính xác, phân tách bằng dấu phẩy. Mặc định `http://localhost:8080,http://127.0.0.1:8080`. Browser phải gửi một `Origin` đã được cấu hình. Origin thiếu, `null` hoặc sai trả HTTP `403` trước upgrade. Query string trả HTTP `400`. |
| CONNECT | Gửi `accept-version` có `1.2`, `host` và đúng một `Authorization`. Guest dùng `Guest <opaque-token>`, Staff/ADMIN dùng `Bearer <opaque-token>`. Scheme không phân biệt hoa thường. Heartbeat theo negotiation. Chờ `CONNECTED` trước khi subscribe. |
| SUBSCRIBE | Dùng một `id` riêng trong socket và `ack:auto` hoặc bỏ `ack`. Backend đọc lại credential và phạm vi. `{c}` là UUID chuẩn chữ thường. Spring ánh xạ user destination sang từng socket. |
| Broker | Simple Broker một instance, user prefix `/user`, broker prefix nội bộ `/queue`. Client dùng REST để gửi tin. Client `SEND`, client `MESSAGE` và truy cập destination nội bộ hoặc ngoài allowlist đều bị từ chối. |
| Lifecycle | Client có thể unsubscribe ID của chính socket và disconnect. Backend dọn state theo socket. Lỗi policy sau upgrade nhận STOMP `ERROR` và đóng kết nối. STOMP không dùng lại status HTTP của REST. |
| Giới hạn | STOMP inbound 64 KiB tính cả fragment đã ghép, 8 subscription hoạt động mỗi socket, send buffer 1 MiB/socket, 10 giây chờ protocol message đầu và send limit 10 giây. Heartbeat broker 10 giây mỗi chiều theo negotiation của Spring. |

| Destination client | Guest | STAFF | ADMIN |
| --- | --- | --- | --- |
| `/user/queue/conversations/{c}/messages` | Owner, gồm `CLOSED` | Đúng assignee và `AGENT_ACTIVE` | Từ chối |
| `/user/queue/conversations/{c}/state` | Owner, gồm `CLOSED` | Đúng assignee và `AGENT_ACTIVE` | Từ chối |
| `/user/queue/staff-events` | Từ chối | Cho phép | Cho phép |

Một `ERROR` do request bị từ chối có `code`, `message`, `requestId` và `details`. Sai quyền và hội thoại không tồn tại cùng trả `FORBIDDEN`. Guest hết hạn trả `SESSION_EXPIRED`. Staff hết hạn, logout, inactive hoặc role trong socket không còn khớp trả `UNAUTHENTICATED`. Đăng ký quá giới hạn trả `RATE_LIMITED`. Client xử lý terminal `ERROR` và socket close, kể cả khi kết nối chấm dứt trước khi nhận được body. Không đưa token, raw frame hoặc nội dung chat vào log.

**Ranh giới BE-36.** BE-36 kiểm current authorization ở CONNECT và SUBSCRIBE. Socket im lặng có thể còn mở và broker có thể còn giữ subscription cũ đến khi disconnect. Profile BE-37 ở trên bổ sung kiểm quyền trước khi giao frame. Staff History và Conversation State REST vẫn là phụ thuộc riêng của reconnect/backfill.

Ví dụ tối thiểu cho Trí Anh với `@stomp/stompjs`. Nếu dùng Vite, cấu hình Origin trang Frontend `http://localhost:5173` tại Backend. `authorization` là credential đã cấp bởi REST.

```javascript
import { Client, Versions } from '@stomp/stompjs';

const client = new Client({
  brokerURL: 'ws://localhost:8080/ws/chat',
  stompVersions: new Versions(['1.2']),
  connectHeaders: { host: 'localhost', Authorization: authorization },
  heartbeatIncoming: 10_000,
  heartbeatOutgoing: 10_000,
  reconnectDelay: 0,
  onConnect: () => {
    client.subscribe(`/user/queue/conversations/${conversationId}/messages`, onMessage);
  },
});
client.activate();
```

Kiểm chứng BE-36 dùng Java 21, gồm 765 test mặc định và 9 ca STOMP thật trên PostgreSQL 17.9 V1-only. Test đã kiểm `CONNECTED`, STOMP 1.2 và heartbeat negotiation, từ chối SEND, routing tổng hợp theo socket và cập nhật quyền khi SUBSCRIBE. Môi trường dùng một lần đã được dọn. Các lệnh tái hiện nằm trong [Backend README](../../backend/README.md#41-be-36--websocketstomp).

## Bản thiết kế G1 của BE-05

**Task P0 / G1 — DELIVERABLE_READY_FOR_REVIEW.** Đây là thiết kế để Dũng và Trí Anh review, chưa được nhóm nghiệm thu. CONFIRMED chỉ xác nhận baseline có nguồn; PROPOSED là phương án kỹ thuật; PENDING là quyết định còn thiếu bằng chứng. Các profile dưới đây không tự biến Pending của BE-02/03/04 thành quyết định đã duyệt. Toàn bộ test ứng dụng: **NOT RUN**.

## 1. Purpose and Scope

Hợp đồng cho Guest Widget và Staff Dashboard nhận notification qua WebSocket/STOMP, gửi/đọc lại tin bằng REST, bảo toàn quyền truy cập và đồng bộ sau mất kết nối. File này là thay đổi duy nhất của BE-05. Không viết cấu hình/interceptor/client, không thêm dependency, schema, endpoint REST, JSON fixture hoặc task tiếp theo.

CONFIRMED: PostgreSQL là nguồn dữ liệu bền vững; REST nhận mutation và backfill; WS không cam kết persistent queue, at-least-once hoặc exactly-once. Event có thể mất, trùng hoặc lệch thứ tự. Mục tiêu là phục hồi dữ liệu đã commit khi REST hoạt động, người dùng còn quyền và client tiếp tục reconciliation; không hứa phục hồi khi credential đã mất hiệu lực hoặc dịch vụ luôn không sẵn sàng.

P0 gồm notification message, handoff/claim và queue invalidation tối thiểu. FR-13 return/close vẫn P1, không mở API/UI mới; CLOSED vẫn phải được xử lý an toàn nếu tồn tại. Không typing/presence/read receipt/file/group chat, SockJS, Redis, Kafka, RabbitMQ hoặc transactional outbox trong baseline.

## 2. Source Documents and Requirement Traceability

### 2.1. Sources và pre-flight

| Source | Nguồn đã đọc / bằng chứng | Phạm vi và giới hạn |
| --- | --- | --- |
| S1 | `../Đặc tả Bài Toán.docx` tính từ repo root, SRS/SDD v2.0, 30/10/2026 | §3–8, §10–11; đây là SRS ở thư mục cha, không phải WBS trùng tên trong repo; không có PDF để đối chiếu. |
| S2 | [BE-01](BE-01-requirements-review.md), `ba27c15` | FR/BR/priority và các câu hỏi mở. |
| S3 | [BE-02](auth-state-contract.md), `6c24a8e` | §3.5, A-01–A-27, T-01–T-17, I-01–I-13; auth/session/assignment/close Pending được giữ nguyên. |
| S4 | [BE-03](api-contract.md), [OpenAPI](openapi.yaml), `46d4984` | B-01–B-04, C-01–C-04, D-01–D-03; Message/History/Conversation; DTO và supporting routes vẫn Proposed. |
| S5 | [BE-04](ml-contract.md), `8adb822` | §7–8: CUSTOMER commit độc lập ML, state guard/late result/duplicate worker. |
| S6 | `AI_Chatbot_Backend_Lo_Trinh_Trien_Khai_Chi_Tiet.docx` tại root | G1, BE-05/06/15/16/20/25/30/36–39; G1 có bàn giao tài liệu và yêu cầu review owner. |
| S7 | `../AI_Chatbot_PostgreSQL_Package.zip` | Đọc V1 DDL, Design và seed; messages BIGINT/sender/idempotency; không chạy SQL. Không có monotonic state revision. |
| S8 | [README](../../README.md); root `Đặc tả Bài Toán.docx` là WBS | README mô tả dự kiến, không chứng minh implementation; BE-01–BE-45 P0, BE-46/47 P1. |
| S9 | Tree `origin/archive/old-code`, `frontend/src/lib/chatConnection.ts`, hooks/useChatConnection.ts, hooks/useChatWidget.ts, api/types.ts, api/client.ts, api/auth.api.ts, api/staff.api.ts, config/constants.ts, utils/dedup.ts và pages/StaffDashboard.tsx | Chỉ là archive để phân tích compatibility, không phải contract đã duyệt/current implementation. Không sửa Frontend. |

Pre-flight: repo `D:/Uet/Third_Year/AI/Project/ai-team4-project`, remote `https://github.com/Lta-code/ai-team4-project.git`; feature/backend local/remote cùng `8adb822f1354a28b6cf56800bf40b8ec4a84118e` sau fetch, divergence 0/0. Bốn commit S2–S5 là ancestor đã kiểm; main vẫn `09007f8`. Ban đầu không staged/modified tracked file, realtime-contract.md chưa tồn tại; hai DOCX root của người dùng đang untracked được bảo toàn và không stage. Không thấy AGENTS.md áp dụng trong repo/ancestor đã kiểm.

Tham khảo kỹ thuật chính thức, không chọn phiên bản dependency từ trang tài liệu:

- [Spring user destinations](https://docs.spring.io/spring-framework/reference/web/websocket/stomp/user-destination.html): mapping logical destination sang từng session; routing riêng không thay authentication/ACL.
- [Spring simple broker](https://docs.spring.io/spring-framework/reference/web/websocket/stomp/handle-simple-broker.html) và [broker limitations](https://docs.spring.io/spring-framework/reference/web/websocket/stomp/handle-broker-relay.html): subscription memory, heartbeat cần scheduler, không dựa vào ack/receipt hoặc clustering.
- [Spring token authentication](https://docs.spring.io/spring-framework/reference/web/websocket/stomp/authentication-token-based.html), [Spring Security WS](https://docs.spring.io/spring-security/reference/servlet/integrations/websocket.html): browser/header, CONNECT authentication trước authorization, CSRF và outbound guard riêng.
- [STOMP 1.2](https://stomp.github.io/stomp-specification-1.2.html), [transaction-bound events](https://docs.spring.io/spring-framework/reference/data-access/transaction/event.html), [OWASP WS security](https://cheatsheetseries.owasp.org/cheatsheets/WebSocket_Security_Cheat_Sheet.html): frame/heartbeat, after-commit và kiểm soát bảo mật.

### 2.2. Requirement Traceability Matrix

ID và nghĩa lấy trực tiếp từ S1, không đặt ID NFR/FR mới. D = BE-05 trực tiếp thiết kế contract; H = hỗ trợ invariant, implementation ở task khác; B = boundary/out of scope. Các scenario là thiết kế NOT RUN. CONFIRMED ở cột cuối là yêu cầu nguồn; cách thực hiện mới vẫn PROPOSED/PENDING mục 22.

| Requirement ID | Source | Requirement description | BE-05 responsibility | Contract section | Verification scenario | Decision status |
| --- | --- | --- | --- | --- | --- | --- |
| FR-01 | S1 §4/4.1 | Guest session có thời hạn; token không ở URL/log | H: identity CONNECT/lifecycle, BE-12–14 lưu session | §5/7/18 | WS-TC-01/03/05/06 | CONFIRMED; transport PENDING |
| FR-02 | S1 §4/5.2 | Gửi text và nhận ACK đã lưu | D/H: REST-send, WS không thay ACK; BE-15 | §3/11/20 | WS-TC-17/21/24 | CONFIRMED |
| FR-03 | S1 §4/7.4 | Message bền vững, sequence theo conversation | D/H: payload/cursor; BE-15 cấp seq atomic | §9/14/15 | WS-TC-17/25/28 | CONFIRMED; wire PENDING |
| FR-04 | S1 §4/8.3 | Reconnect lấy phần thiếu qua REST | D: initial/reconnect/reconciliation | §12–16 | WS-TC-30/31/32/33/34/39 | CONFIRMED |
| FR-09 | S1 §4/8.3 | Lưu và đẩy BOT đúng conversation | D/H: after-commit/routing; BE-25 ghi Bot | §6/9/11/19 | WS-TC-18/20/43 | CONFIRMED |
| FR-10 | S1 §4/5.4 | Guest yêu cầu nhân viên | D/H: invalidation sau transition, BE-28 | §8/10/11 | WS-TC-40 | CONFIRMED; event PROPOSED |
| FR-11 | S1 §4/5.4 | Staff xem queue, claim WAITING_AGENT | D/H: metadata invalidation/recipient, BE-29/30 | §6/7/10/19 | WS-TC-09/10/41/42 | CONFIRMED; scope PENDING |
| FR-12 | S1 §4/5.4 | Staff gửi vào conversation được giao | D/H: assignment guard/delivery; BE-31 | §5–7/11 | WS-TC-11/19 | CONFIRMED |
| FR-13 | S1 §4/6.8 | Return/close theo policy P1 | B: chỉ terminal guard/compatibility, không bật P1 | §10/19/24 | WS-TC-44/45 | CONFIRMED P1; actor PENDING |
| FR-17 | S1 §4/5.2 | Retry cùng key không tạo tin mới | D/H: dedup ACK/event; BE-16 server idempotency | §9/15/20 | WS-TC-23/24/26/27/29 | CONFIRMED |
| FR-18 | S1 §4/4.1 | Log lỗi ML không lộ dữ liệu nhạy cảm | H: không đưa prediction/secret vào event/log WS | §8/17/18 | WS-TC-50 | CONFIRMED; không thay ML adapter |
| FR-19 | S1 §4/5.3 | ML timeout giữ CUSTOMER, fallback không treo widget | H: ACK/publish/state độc lập ML, BE-18/26 | §3/11/19/20 | WS-TC-21/22/43 | CONFIRMED |
| BR-03 | S1 §3.3 | Ưu tiên handoff khi cần người/thiếu căn cứ | H: chỉ notify transition đã được Decision Engine chấp nhận | §8/10 | WS-TC-40 | CONFIRMED |
| BR-05 | S1 §3.3 | AGENT_ACTIVE không Bot auto-reply | H: không publish Bot chưa lưu/late result | §11/19 | WS-TC-43 | CONFIRMED |
| BR-06 | S1 §3.3 | client_message_id chống nhân đôi khi retry | D/H: dedup nhận, không tạo business effect từ WS | §15 | WS-TC-23/24/29 | CONFIRMED |
| BR-07 | S1 §3.3 | Chủ phiên/Staff trong scope mới xem chat | D: ACL CONNECT/SUBSCRIBE/delivery | §5–7/18 | WS-TC-07/08/09/10/11/12/16 | CONFIRMED |
| BR-08 | S1 §3.3 | CLOSED không tự mở lại | H: disconnect không close/reopen; BE-02 guard | §10/12/19 | WS-TC-44 | CONFIRMED; close P1 |
| BR-10 | S1 §3.3 | Không tự dùng chat để train khi chưa phép/ẩn danh | H: event/log không là training export | §8/18 | WS-TC-50 | CONFIRMED |
| BR-CT-03 | S1 §3.4 | Human/order/complaint hard rule độc lập score | H: notify handoff thật, không phát raw prediction | §8/10 | WS-TC-40/43 | CONFIRMED |
| BR-CT-04 | S1 §3.4 | Recheck BOT_ACTIVE trong transaction trước Bot insert | H: BE-20/25; BE-37 chỉ publish committed row | §11/19 | WS-TC-43 | CONFIRMED |
| BR-CT-05 | S1 §3.4 | Cùng key/payload replay; đổi payload conflict | H: ACK merge/retry giữ key; BE-16 | §15/20 | WS-TC-24/29 | CONFIRMED |
| BR-CT-06 | S1 §3.4 | ML timeout không mất CUSTOMER | H: REST backfill độc lập ML, state guard | §11/14/19 | WS-TC-21/22/43 | CONFIRMED |
| BR-CT-07 | S1 §3.4 | REST/WS kiểm credential đến conversation | D: không tin ID/role; ACL lại từng trang/recipient | §5–7/14/18 | WS-TC-08/10/13/35/36 | CONFIRMED |
| BR-CT-08 | S1 §3.4 | Phân biệt synthetic/data có phép, log tối thiểu | H: examples synthetic, log ID/code | §9/17/18 | WS-TC-50 | CONFIRMED |
| NFR-01 | S1 §10/10.1 | ACK p95 <1,5s ở demo 10 client là mục tiêu đo | H: ACK không chờ ML/WS delivery; không benchmark BE-05 | §11/24 | WS-TC-17/21 | CONFIRMED mục tiêu; runtime NOT RUN |
| NFR-03 | S1 §10 | Không hai message cho cùng conversation/key | H: server idempotency và client dedup riêng | §15 | WS-TC-29 | CONFIRMED |
| NFR-04 | S1 §10 | Reload/reconnect backfill đủ, không hiện trùng | D: cursor an toàn + reconciliation hữu hạn | §13–16 | WS-TC-31/32/33/34/39 | CONFIRMED |
| NFR-05 | S1 §10 | Không lộ chat; WSS/input/rate/Origin | D: security/subscription/delivery contract | §4–7/17/18 | WS-TC-08/11/46/47/48/49 | CONFIRMED; cấu hình PENDING |
| NFR-06 | S1 §10 | Bảo vệ PII, không train tự động, xóa demo theo policy | H: redaction; xóa dữ liệu do task khác | §18/24 | WS-TC-50 | CONFIRMED; retention PENDING |
| NFR-07 | S1 §10 | AI lỗi vẫn giữ tin, fallback/handoff rõ | H: REST/WS không phụ thuộc inference thành công | §10/11/20 | WS-TC-21/43 | CONFIRMED |
| NFR-08 | S1 §10 | Correlation/version/decision/error, hạn chế raw log | H: WS log metadata, không publish audit ML | §17/18 | WS-TC-50 | CONFIRMED |
| NFR-09 | S1 §10 | Phân biệt sending/sent/waiting/disconnected | D: connection state tách conversation/UI state | §12/20 | WS-TC-24/30/35/37/40 | CONFIRMED |

Tổng đối chiếu: **12 FR, 6 BR + 6 BR-CT, 8 NFR**. FR-13 chỉ boundary P1; FR-18/19, NFR-01/06/07/08 hỗ trợ, không nhận làm toàn bộ implementation/benchmark/privacy workflow. FR-05–08/14–16/20 và NFR-02/10 không được mở rộng thành scope WS; matching, ML evaluation, CRUD, setup tiếp tục ở owner/task tương ứng.

### 2.3. Source conflicts phải review

| Nguồn A / B | Mâu thuẫn / tác động | Candidate và owner |
| --- | --- | --- |
| S1 §8.3 / S4 Message | SRS sequenceNo là number trong ví dụ; S4 dùng decimal string Proposed, D03-02 chưa chốt | Giữ candidate string thống nhất REST/WS, BigInt compare; Dũng/Trí Anh duyệt, không sửa S4. |
| S1 payload tối thiểu / S4 Message | SRS thiếu clientMessageId/createdAt/repliedToMessageId; optimistic UI cần correlation/timestamp thật | §9 thêm projection từ Message, PROPOSED; Dũng/Trí Anh xác nhận. |
| S9 / S3/S4 | Public topic, GUEST/AGENT, numeric/max cursor và auth Staff Bearer khác profile draft | Compatibility matrix §20; không lấy archive làm phê duyệt hoặc tự sửa FE. |
| S1 §6.4 / S3 §6 | Close/cancel/return có hình nhưng guard/actor chưa chốt, FR-13 P1 | Không thêm transition/endpoint; notify invalidation nếu một transition hợp lệ tồn tại sau này. |
| S6 “FE review” / hiện trạng repo | Chưa có evidence Trí Anh duyệt destination/recovery, Dũng/Bảo duyệt toàn bộ G1 | Bàn giao draft; không dùng chữ ACCEPTED, không khởi tạo BE-06. |

## 3. Architectural Responsibilities

| Thành phần | Trách nhiệm | Không được làm / failure recovery |
| --- | --- | --- |
| Guest Chat Widget | Giữ credential theo BE-02, POST REST, subscribe 2 stream riêng conversation, dedup/reconcile | Không tự cấp sender/role, không lấy max event seq làm cursor. |
| Staff Dashboard | HTTP login/CSRF, queue metadata, claim REST rồi subscribe conversation được giao | Queue không cấp quyền raw history trước claim; mất assignment dừng nhận/đọc. |
| Spring Boot REST API | Xác thực/validate, ACK sau commit, history cursor và metadata hiện hành | WS lỗi không biến message đã commit thành gửi thất bại. |
| Spring Boot WS/STOMP | CONNECT identity, subscription/delivery ACL, sau commit gửi đúng socket | Không nhận chat SEND, không là storage hoặc nguồn state có thẩm quyền. |
| Conversation Service | Owner/state/assignment, serialize claim/mutation và invalidation scope | Disconnect không close/reassign; quyền close/admin override vẫn Pending. |
| Message Service | Idempotency/seq/insert atomic, tạo dữ liệu publication từ row thật | Không gọi ML hoặc network khi giữ khóa DB; rollback không notification. |
| PostgreSQL | Durable messages, state/assignee, unique/FK/CHECK | Constraint không tự cấp quyền hoặc bảo đảm delivery. |
| ML Service | Trả prediction nội bộ theo BE-04 | Không phát chat WS, không tự ghi Bot/state, không gửi confidence đến UI. |

```mermaid
flowchart LR
    G[Guest Widget] -->|REST send and backfill| R[REST API]
    F[Staff Dashboard] -->|REST queue claim reply| R
    R --> C[Conversation and Message Services]
    C -->|Transaction| D[(PostgreSQL)]
    C -->|After commit only| W[Recipient ACL and STOMP]
    W -->|Private notification| G
    W -->|Private notification| F
    C -->|Committed CUSTOMER context| M[ML Service]
    M -->|Prediction only| C
```

## 4. Transport and Connection Contract

PROPOSED primary profile: native WebSocket endpoint `/ws/chat` (không thêm `/api/v1`), STOMP 1.2, browser subprotocol `v12.stomp`. `ws://localhost:8080/ws/chat` chỉ local dev; public bắt buộc `wss://<approved-host>/ws/chat` và REST HTTPS. Host/port/origins/version stack cần RT-D01/03/12 duyệt. Không SockJS fallback hoặc token trong URL.

Spring built-in simple broker, một Backend instance, là PROPOSED RT-D05: đủ notification demo, subscription trong memory; restart mất socket/subscription, Staff in-memory session có thể mất. Không cluster/durable queue, không ack/receipt. Prefix logical `/user`, broker nội bộ `/queue`, không public `/topic` trong profile; đúng prefix mapping và deny inbound physical destinations là điều kiện triển khai, không code BE-05.

| Frame/layer | Bên gửi → nhận | Mục đích / header cần | Chấp nhận / từ chối | Side effect / lỗi |
| --- | --- | --- | --- | --- |
| HTTP Upgrade | Browser → /ws/chat | GET, Upgrade/Connection, Sec-WebSocket-Key/Version/Protocol, Origin; cookie browser tự quản lý | Origin exact allowlist, giới hạn resource; không nhận credential query. Cookie chưa thay Guest CONNECT identity | 101 chỉ mở transport; trước upgrade có thể 400/403/429, không STOMP body giả. Guest chưa CONNECT không nhận dữ liệu. |
| CONNECT | Client → Backend | accept-version:1.2, host, heart-beat; native Authorization Guest nếu Guest; native X-CSRF-TOKEN theo §5 | Parse/CSRF/auth trước authorization; không SUBSCRIBE trước CONNECTED, không CONNECT lặp/identity switch | Gắn principal server; thất bại ERROR sanitized rồi close, không business write. |
| CONNECTED | Backend → client | version:1.2, heart-beat; session nếu framework phát chỉ opaque transport ID | Chỉ sau identity/security thành công | Sang SUBSCRIBING; không chứng minh subscription sẵn sàng hoặc data đã sync. |
| SUBSCRIBE | Client → Backend | id unique trong connection, destination exact §6, ack:auto; không body | Credential/scope hiện hành, literal UUID, limit; deny pattern/physical/unknown/duplicate id | Đăng ký subscription memory; không business write; deny ERROR + close. Không chờ RECEIPT trong baseline. |
| UNSUBSCRIBE | Client → Backend | id của subscription trên chính socket | Chỉ cleanup subscription của mình; không dùng id người khác; expired cũng được cleanup | Gỡ đăng ký, không đổi conversation. Unknown id: safe protocol rejection/close, không lộ người khác. |
| MESSAGE | Backend → client | destination, subscription matching id, message-id của STOMP, content-type:application/json; content-length nếu serializer phát | Body đúng catalog và recipient guard tại delivery | Client validate/merge; STOMP message-id không là JSON messageId/idempotency key; malformed inbound server-message → reconcile. |
| ERROR | Backend → client | message sanitized, content-type:application/json nếu body §17; receipt-id chỉ nếu actual frame được nhận và hỗ trợ, profile không dựa vào nó | Có thể không gửi kịp khi transport hỏng | Lỗi protocol/security đóng connection; frame không là HTTP 401/403. Client phân loại code, không log raw frame. |
| DISCONNECT | Client → Backend | Không body/destination; không yêu cầu receipt | Cho cleanup kể cả auth hết hạn | Dọn session/subscription/timer; không close chat. Graceful cleanup best effort, không chờ receipt unsupported. |
| Heartbeat | Hai chiều | LF không body/destination theo negotiation | Chỉ báo transport liveness; không gia hạn credential | Timeout kích hoạt một recovery loop §16. |
| Transport close | Hai chiều | WS close code/reason an toàn nếu có | Client/user/network/server có thể đóng không ERROR | Không suy ra commit thất bại hoặc conversation CLOSED. §17 quy định retry. |
| SEND / client MESSAGE | Client → Backend/broker | Bất kỳ chat/app/user/queue/topic destination hoặc senderType tự khai | DENY toàn bộ application SEND trong profile, kể cả socket có role STAFF/ADMIN | ERROR FORBIDDEN + close; không lưu/gọi ML/publish. ACK/NACK/BEGIN/COMMIT/ABORT ngoài profile bị reject; không dùng giao dịch STOMP thay DB. |

Ví dụ frame là ký pháp văn bản: `<NUL>` biểu diễn byte 0 kết thúc frame, không gửi literal chuỗi đó. Header placeholder không phải credential thật; cookie không được tự chèn vào STOMP frame. JSON body ở §9/10/17.

```text
CONNECT
accept-version:1.2
host:chat.demo.invalid
heart-beat:10000,10000
Authorization:Guest example-only-not-a-valid-guest-token
X-CSRF-TOKEN:example-only-csrf-value

<NUL>

CONNECTED
version:1.2
heart-beat:10000,10000

<NUL>

SUBSCRIBE
id:messages-1
destination:/user/queue/conversations/00000001-1111-4111-8111-000000000001/messages
ack:auto

<NUL>

MESSAGE
subscription:messages-1
destination:/user/queue/conversations/00000001-1111-4111-8111-000000000001/messages
message-id:transport-example-1
content-type:application/json

{"type":"MESSAGE_CREATED","messageId":"00000002-1111-4111-8111-000000000002","conversationId":"00000001-1111-4111-8111-000000000001","clientMessageId":"00000003-1111-4111-8111-000000000003","sequenceNo":"1","senderType":"CUSTOMER","content":"Xin chào","repliedToMessageId":null,"createdAt":"2026-11-24T08:00:00Z"}<NUL>

UNSUBSCRIBE
id:messages-1

<NUL>

DISCONNECT

<NUL>
```

STAFF/ADMIN CONNECT cùng protocol/CSRF headers nhưng **không** Authorization Guest; HTTP session cookie đi ở handshake theo browser. ERROR frame ví dụ ở §17. Không tự đặt host thành tenant ID, không gửi login/passcode/password/role/user headers để khai quyền.

## 5. Connection Authentication

### 5.1. Một identity cho một connection

PROPOSED giữ S3 D02-01/04/06/07: nếu CONNECT có Authorization thì chỉ chấp nhận scheme Guest hợp lệ; verify sai/khác scheme/duplicate auth header phải fail, không fallback Staff cookie. Nếu không có header Guest thì bắt buộc Staff/Admin HTTP session hợp lệ. Không hợp nhất quyền hai credential; handshake Staff principal phải được thay bằng Guest đã verify khi Guest header được chọn, trước message authorization. Unauthenticated transport chờ CONNECT bị giới hạn thời gian/resource, không được subscribe/delivery. Browser không tự đặt arbitrary HTTP Authorization header ở handshake; connectHeaders là native STOMP, server phải chủ động xác thực.

| Actor | Credential ở đâu | Backend verify / nguồn principal | Role/resource identity | Expiry/revoke |
| --- | --- | --- | --- | --- |
| Guest | Native CONNECT Authorization: Guest opaque-token; không URL/payload/destination | Hash/lookup customer_sessions, now < expires_at; format/hash theo BE-02 Pending | Role Guest nội bộ, sessionId từ row; owner conversation từ DB, không từ client | So hiệu lực credential đã bind, không chỉ sessionId; hash rotation cũ không lookup được thì invalidate tất cả socket credential cũ, giữ history. |
| STAFF | HTTP cookie session của login BE-03; CSRF native CONNECT | Server session chưa invalid/expired; staff_users hiện tại is_active, role STAFF | staffId/role server; assignment trên từng conversation | Logout/expiry/account change đóng socket và bỏ queued frames chưa được phép; reconnect phải login/verify lại. |
| ADMIN | Cookie/session như STAFF, role ADMIN đọc từ DB | Cùng validation, không role hierarchy tự động | Admin read/queue scope theo S3; conversation stream chỉ scope đã duyệt §7, không mặc định mọi chat | Role/active/session thay đổi phải kiểm lại và invalidate; không tự cấp Staff reply. |

Routing principal name PROPOSED là `ws:<server-generated-connection-uuid>`, duy nhất một socket; authenticated principal chứa riêng identity/session/staffId/credential binding và role server. Nó không là token hay giá trị client chọn, không xuất hiện trong JSON business event. Recipient registry ánh xạ identity → các connection principal hiện hành; reconnect tạo routing name mới. Cách này tránh send theo staffId/sessionId phát nhầm sang tab có credential đã thu hồi; framework mapping vẫn cần test BE-36, không tự bảo mật chỉ nhờ `/user`.

### 5.2. Cookie/CSRF candidate và flow

PROPOSED một flow thống nhất: trước CONNECT, client bootstrap `GET /api/v1/auth/csrf` C-01 theo S4, same-origin/cookie context, không gửi Guest Authorization đến endpoint đó; lấy csrfToken/headerName. Guest dùng CSRF của technical HTTP session chỉ cho CONNECT, identity nghiệp vụ vẫn từ Guest token. STAFF/ADMIN login bằng C-02 và bootstrap lại sau session rotation, C-04 `/auth/me` phục hồi UI. Browser tự gửi cookie trong handshake đúng scope; CONNECT mang X-CSRF-TOKEN gắn đúng HTTP session đã handshake. CSRF không là authentication, không cộng quyền Staff cho Guest.

Uniform CSRF cho CONNECT (kể cả Guest) là PROPOSED RT-D03, giữ mặc định an toàn của Spring Security; không tắt CSRF global, không tự sửa C-01. Tính tương thích pre-auth technical session, interceptor order và Guest override phải được Dũng/Trí Anh kiểm trên stack được duyệt trước BE-36. Nếu deployment/cookie khác profile này phải review, không âm thầm đổi sang JWT/query token. TTL, cookie name/path/SameSite, storage Guest, refresh/renew và provision account giữ PENDING S3; không chọn số mới trong BE-05.

```mermaid
sequenceDiagram
    participant UI as Browser
    participant HTTP as HTTP Auth and CSRF
    participant WS as WS and STOMP
    participant DB as Identity Store
    UI->>HTTP: Bootstrap CSRF, Staff login if needed
    HTTP-->>UI: CSRF and browser cookie context
    UI->>WS: Upgrade /ws/chat, Origin and browser cookie
    WS-->>UI: 101 transport only
    UI->>WS: CONNECT Guest header or cookie profile, CSRF
    WS->>DB: Validate current credential and role
    alt Valid identity and policy
        WS-->>UI: CONNECTED
        UI->>WS: SUBSCRIBE literal allowed destinations
        WS->>DB: Current owner or assignment and session
    else Invalid
        WS-->>UI: Sanitized ERROR then close
    end
```

### 5.3. Active connection lifecycle

PROPOSED: mỗi inbound protected frame và mỗi outbound delivery kiểm current auth; server timer dừng Guest ở expires_at, kiểm HTTP session expiry/account status định kỳ, và invalidation hook ngay khi logout/revoke/assignment đổi qua service. Không chờ heartbeat để thu hồi quyền. Candidate audit sweep 15s chỉ là cleanup dự phòng, **không** cho phép delivery trong 15s sau mất quyền: final delivery guard luôn revalidate, uncertainty/DB unavailable → drop/dừng stream rồi reconcile. Heartbeat không kéo dài Guest TTL hay tự gia hạn Staff session nếu chưa có policy. Điểm hiệu lực/serialization §7 và RT-D07 phải được kiểm thử; không tuyên bố đã có distributed revocation.

## 6. Destination Registry and Routing Matrix

PROPOSED chỉ một strategy: **Spring user destinations, per-conversation logical paths**, server chọn connection principal sau ACL. `c` là canonical UUID literal; không cho wildcard, encoded slash, traversal, suffix, query, broker physical name hay `/user/{other}/...` do client chọn. Server không nhận recipient name từ payload.

| Destination ID | Client SUBSCRIBE path | Direction / producer / consumer | Event types | Auth / authorization / conversation scope | Status |
| --- | --- | --- | --- | --- | --- |
| DST-01 | `/user/queue/conversations/{c}/messages` | Backend → Guest owner / assigned STAFF / approved Admin read scope | MESSAGE_CREATED | Current identity + read(c) §7 và active subscription; chỉ c đúng quyền | PROPOSED RT-D04 |
| DST-02 | `/user/queue/conversations/{c}/state` | Backend → cùng nhóm có read(c) | CONVERSATION_STATE_INVALIDATED | Cùng ACL với DST-01, không dùng state event để lộ c ngoài scope | PROPOSED RT-D04/09 |
| DST-03 | `/user/queue/staff-events` | Backend → active STAFF/ADMIN có queue permission | STAFF_QUEUE_INVALIDATED | Không Guest; notification không chứa message/history/assignee/ID chat; refresh queue theo current scope | PROPOSED RT-D14 |

Server logical send: `/user/{routingPrincipal}/queue/conversations/{c}/messages` hoặc `/state`, và `/user/{routingPrincipal}/queue/staff-events` (khi dùng messaging template, tương ứng user=principal.name, destination bắt đầu `/queue/...`). Framework tạo physical destination session-specific; client không học/subscribe physical name. Direct `/queue/**`, `/topic/**`, `/app/**`, `/user/{name}/**` và mọi path ngoài ba mẫu trên bị DENY inbound. Không endpoint lỗi riêng: protocol/security dùng ERROR + close.

| Trigger / recipient | Guest owner | Assigned STAFF | STAFF chưa claim / Staff khác | ADMIN |
| --- | --- | --- | --- | --- |
| CUSTOMER/BOT/STAFF row mới commit | DST-01 nếu token/live subscription hợp lệ | DST-01 nếu current read(c) | Không message stream | Chỉ scope Admin realtime đã duyệt, chưa duyệt → không stream |
| Handoff/claim/state transition đã commit | DST-02 nếu còn read(c) | DST-02 nếu còn read(c); bên mất assignment không nhận chi tiết | Không state c; queue invalidation nếu có queue permission | Scope read(c) đã duyệt hoặc chỉ queue theo permission |
| Queue membership thay đổi REQUESTED/CLAIMED, hoặc transition hợp lệ làm vào/ra queue | Không | DST-03 nếu có queue permission | DST-03 nếu có queue permission | DST-03 theo S3 A-07/24 và policy hiện hành |
| Revoke/expiry/logout | Dừng mọi delivery socket liên quan | Dừng mọi delivery socket liên quan | Tương tự | Tương tự; không dùng role Admin miễn kiểm |

Claim winner chưa kịp subscribe không mất state/message: REST claim ACK và backfill phục hồi. Staff thua claim chỉ queue invalidation, không message/state/private assignee của winner. Nhiều tab cùng Guest được nhận cùng row nếu từng connection còn credential/read(c)/subscription; mất một tab không đổi state hay tab khác. Thông báo mất quyền không phải lý do gửi thêm một final private payload tới người đã mất quyền.

## 7. Authorization and Subscription ACL

### 7.1. Guards

`authLive`: credential đã bind còn hiệu lực, server role/account hiện hành và socket chưa invalidated. `read(c)`: Guest owner `customer_session_id == sessionId`; STAFF assignee hiện tại theo S3 A-03/04 và CLOSED-history policy; ADMIN chỉ approved explicit read scope, Pending không cấp thêm realtime scope. Không yêu cầu BOT_ACTIVE để đọc Guest: Guest vẫn nhận chat khi waiting/Agent. `queueRead`: active Staff/Admin được S3 A-07/24 và policy queue cho phép. Kiểm DB/service đáng tin, không role/owner client.

Hai loại authorization độc lập: subscribe literal destination đúng resource, và recipient/outbound guard trước phát. Không chỉ lọc ở client. Backend lookup fail/không chứng minh current scope → không phát. Ngoài quyền/missing conversation dùng lỗi generic cùng FORBIDDEN ở WS, không echo tên/ID/private state; HTTP backfill vẫn 401/403/404 theo S4, không đổi mapping S4.

### 7.2. Authorization Matrix

Các cột message/state xét một conversation c, còn queue là phạm vi queue. CONDITIONAL ghi guard; UNSUBSCRIBE/DISCONNECT chỉ cleanup socket mình, không cần credential còn sống. SEND luôn là application SEND nghiệp vụ.

| Actor | CONNECT | SUBSCRIBE | UNSUBSCRIBE | SEND | Receive message | Receive state | Receive queue | DISCONNECT |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Guest chưa xác thực | DENY | DENY | CONDITIONAL: cleanup own socket nếu có | DENY | DENY | DENY | DENY | ALLOW: cleanup |
| Guest owner c | CONDITIONAL: authLive/Origin/CSRF | CONDITIONAL: DST-01/02(c), read(c), limits | CONDITIONAL: own subscription id | DENY | CONDITIONAL: authLive/read(c)/sub | CONDITIONAL: authLive/read(c)/sub | DENY | ALLOW |
| Guest không owner c | CONDITIONAL: identity của mình hợp lệ | DENY đối với c | CONDITIONAL: own subscription id | DENY | DENY đối với c | DENY đối với c | DENY | ALLOW |
| STAFF chưa được giao c | CONDITIONAL: authLive/Origin/CSRF | CONDITIONAL: DST-03 + queueRead; DENY DST-01/02(c) | CONDITIONAL: own id | DENY | DENY đối với c | DENY đối với c | CONDITIONAL: authLive/queueRead/sub | ALLOW |
| STAFF được giao c | CONDITIONAL: authLive/Origin/CSRF | CONDITIONAL: read(c) DST-01/02; DST-03 queueRead | CONDITIONAL: own id | DENY | CONDITIONAL: authLive/current read(c)/sub | CONDITIONAL: authLive/current read(c)/sub | CONDITIONAL: authLive/queueRead/sub | ALLOW |
| STAFF thuộc conversation khác | CONDITIONAL: identity hợp lệ | CONDITIONAL: DST-03 queueRead; DENY stream c | CONDITIONAL: own id | DENY | DENY đối với c | DENY đối với c | CONDITIONAL: queueRead/sub | ALLOW |
| ADMIN | CONDITIONAL: authLive/Origin/CSRF | CONDITIONAL: read scope đã duyệt cho c; queueRead cho DST-03 | CONDITIONAL: own id | DENY | CONDITIONAL: explicit approved read(c)/authLive/sub; Pending→DENY | CONDITIONAL: cùng guard message | CONDITIONAL: authLive/queueRead/sub | ALLOW |
| Credential hết hạn | DENY | DENY | CONDITIONAL: cleanup own id | DENY | DENY | DENY | DENY | ALLOW |
| Credential bị thu hồi | DENY | DENY | CONDITIONAL: cleanup own id | DENY | DENY | DENY | DENY | ALLOW |

Đổi conversation phải UNSUBSCRIBE 2 path c cũ, cancel generation/cursor job cũ rồi authorize/subscribe c mới; không copy scope/cursor. Server vẫn phải chặn nếu client không cleanup. SUBSCRIBE id reused/unknown literal/malformed UUID bị từ chối; pattern support của broker không được mở ra cho client.

### 7.3. Revocation và delivery race

PROPOSED single-instance enforcement cho BE-36/37/39: recipient registry theo connection, binding credential và allowlisted subscriptions; account/session changes invalidate binding; assignment/owner change invalidate scope c. Mỗi send chọn recipients từ **current** dữ liệu sau commit, không snapshot recipients từ lúc nhận REST. Outbound queue entry phải giữ identity/connection/scope context để kiểm lại trước transport handoff, không raw principal fan-out thiếu context.

Điểm hiệu lực candidate là final authorized transport enqueue dưới guard phối hợp với invalidation. Mutation đổi assignment/revoke và delivery phải dùng một cơ chế serialization/generation chung tại instance: trước cho frames mới đi qua phải cập nhật trạng thái authority và vô hiệu queued entries/subscriptions cũ; outbound dispatcher check auth/expiry/scope lần cuối, fail-closed khi không xác định. Không giữ transaction DB qua network write. Không chỉ “query ACL rồi send sau” với khoảng trống không kiểm; không dựa vào Spring inbound Security để bảo vệ outbound.

Generation ở đây là metadata **runtime** để vô hiệu socket/queue, không state revision DB, không field wire/schema mới. Chi tiết lock order/gate/session registry phải được Dũng review và test với latch ngay trước outbound guard; nếu implementation chưa chứng minh chặn stale queued entries, không bật stream nhạy cảm. Update DB trực tiếp ngoài service/invalidation protocol không được xem là có semantics thu hồi tức thì đã chứng minh; cần revalidation và fail-closed, ghi risk RT-D07.

Byte đã handoff khi còn quyền có thể đến browser sau mốc thu hồi; không thể thu hồi byte/history đã gửi. Oracle: frame đang chờ guard hoặc tạo sau effective revocation bị drop; message commit trước claim có thể được delivery muộn khi recipient hiện tại vẫn có read(c). Không hứa atomic transaction giữa DB/session store và mạng. Đây là design requirement chưa có runtime evidence, không công bố “đã giải quyết revocation”.

## 8. Event Catalog

Chỉ 3 business notification types, một type bắt buộc và hai candidate có consumer cụ thể. Không thêm CLAIMED event riêng vì state/queue invalidation đủ; không CONNECTION_READY/SUBSCRIPTION_ACK giả từ simple broker. ERROR là protocol frame, không business event.

| Event ID / type | Trigger / producer | Authorized consumers / payload | Publication timing | Duplicate / ordering | Failure recovery / Requirement | Status |
| --- | --- | --- | --- | --- | --- | --- |
| EVT-01 / MESSAGE_CREATED | New committed CUSTOMER/BOT/STAFF row; Message Service → publisher | DST-01 recipients qua §7; §9 MessageCreated projection | Sau message transaction commit; replay không tạo row/event logic mới | Dedup messageId; sort numeric sequenceNo theo conversation, không total order WS | REST B-02; FR-02/03/04/09/12/17 | CONFIRMED event baseline; extended DTO PROPOSED |
| EVT-02 / CONVERSATION_STATE_INVALIDATED | Committed REQUESTED/CLAIMED transition; Conversation Service → publisher; close/return chỉ nếu P1 được duyệt sau này | DST-02 read(c); chỉ type + conversationId, §10 | Sau state/assignment/audit commit; no-op handoff replay không cần phát lại | Coalesce theo c; không áp state từ event; không dùng message seq làm revision | REST B-03; FR-10/11/12, BR-05/07/08 | PROPOSED RT-D09; P1 không bật |
| EVT-03 / STAFF_QUEUE_INVALIDATED | Committed vào/ra WAITING_AGENT; Conversation Service → publisher | DST-03 current queueRead; chỉ type, §10 | Sau cùng transition commit, không khi rollback/claim loser | Coalesce dirty flag; không hứa thứ tự với EVT-01/02 | Refresh REST D-01, offset list không snapshot; FR-10/11 | PROPOSED RT-D14 |

SYSTEM là enum dữ liệu hiện có nhưng BE-05 không tự tạo notice message; chỉ notify SYSTEM row đã được policy khác cho phép và lưu thành công. Không đưa intent/confidence/modelVersion/decision/audit reason/token/password/staff email vào catalog. Không tạo eventId/version/ack cursor như thể DB có event log. STOMP message-id có thể thay qua retry, không dùng làm business dedup key.

## 9. MESSAGE_CREATED Payload Schema

### 9.1. Candidate projection và Data Dictionary

PROPOSED RT-D08: JSON là **toàn bộ Message DTO của S4 cộng type**, không nested data hoặc wrapper status mới. clientMessageId/repliedToMessageId/createdAt là bổ sung so với S1 ví dụ tối thiểu để giữ correlation và DB timestamp. Không gửi senderStaffId, credential/session owner ID hoặc fields ML. Trường source không lấy từ JSON client ngoài content/clientMessageId đã validate qua REST.

| Field name | Data type | Required | Nullable | Allowed values / validation | Source of value | Description / security |
| --- | --- | --- | --- | --- | --- | --- |
| type | String | Có | Không | Literal MESSAGE_CREATED | Publisher enum server | Không client SEND; unknown type không được thực thi. |
| conversationId | UUID string | Có | Không | Canonical lowercase UUID, bằng row.conversation_id và authorized destination c | messages.conversation_id | Không lấy destination client làm owner proof. |
| messageId | UUID string | Có | Không | Canonical UUID, immutable ID của row đã commit | messages.id do Backend cấp | Business dedup key; khác STOMP message-id và temporary UI ID. |
| clientMessageId | UUID string | Có | Không | UUID đã chấp nhận, cùng S4 Message; BOT/SYSTEM cũng có server-generated key | messages.client_message_id | Reconcile pending của chính người gửi; không bearer credential hoặc quyền truy cập. |
| sequenceNo | Decimal string | Có | Không | Canonical positive integer 1..9223372036854775807; regex + semantic BigInt bound | messages.sequence_no đã commit | Cùng candidate D03-02 S4, vẫn PENDING; không JS number/float hoặc lexical sort. |
| senderType | String enum | Có | Không | CUSTOMER, BOT, STAFF, SYSTEM; case-sensitive | messages.sender_type từ principal/internal flow | Không GUEST/AGENT alias; UI mapping hiển thị không đổi wire enum. |
| content | String | Có | Không | Raw nonblank 1..4000 Unicode scalars candidate D03-03; giữ nguyên không trim/coerce | messages.content | Render text/escape XSS; không raw HTML hoặc log mặc định. |
| repliedToMessageId | UUID string hoặc null | Có | Có | null hoặc UUID, khi có phải cùng conversation theo SQL FK/service | messages.replied_to_message_id | Không suy ra thread/group feature; không target ngoài ACL. |
| createdAt | UTC datetime string | Có | Không | ISO-8601/RFC3339 kết thúc Z, format-check | messages.created_at | Thời gian DB lưu, không timestamp client tự tạo/giờ nhận WS, không state version hoặc dedup key. |

Không optional field trong candidate EVT-01; nullable chỉ repliedToMessageId. Tất cả tên camelCase. Missing/unknown/invalid field là contract anomaly: client không tự bù createdAt bằng giờ hiện tại hoặc sender bằng role mình; reject event và reconcile REST. Khi error/event ID liên quan conversation ngoài quyền thì không log content, không truy REST c do kẻ khác chỉ định.

### 9.2. JSON Schema draft 2020-12 — inline, PROPOSED

Validate từng `$defs`. Không thêm file schema hoặc sửa OpenAPI. Regex sequence chỉ kiểm dạng/độ dài; Backend/client validator phải kiểm BigInt <= BIGINT_MAX nữa; JSON Schema không so string với numeric maximum. JSON parser strict UTF-8, reject duplicate keys/invalid JSON. Các `$defs` Message dùng đúng rules S4; không khóa số/string như quyết định đã duyệt.

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "$id": "urn:ai-team4:realtime-contract:be05:draft-1",
  "description": "PROPOSED BE-05 profile, D03-02/03 và RT-D08 chưa được phê duyệt.",
  "$defs": {
    "Uuid": {"type": "string", "format": "uuid", "pattern": "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$"},
    "UtcTimestamp": {"type": "string", "format": "date-time", "pattern": "Z$"},
    "MessageCreated": {
      "type": "object",
      "properties": {
        "type": {"const": "MESSAGE_CREATED"},
        "messageId": {"$ref": "#/$defs/Uuid"},
        "conversationId": {"$ref": "#/$defs/Uuid"},
        "clientMessageId": {"$ref": "#/$defs/Uuid"},
        "sequenceNo": {"type": "string", "pattern": "^[1-9][0-9]{0,18}$"},
        "senderType": {"type": "string", "enum": ["CUSTOMER", "BOT", "STAFF", "SYSTEM"]},
        "content": {"type": "string", "minLength": 1, "maxLength": 4000, "pattern": "\\S"},
        "repliedToMessageId": {"type": ["string", "null"], "format": "uuid", "pattern": "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$"},
        "createdAt": {"$ref": "#/$defs/UtcTimestamp"}
      },
      "required": ["type", "messageId", "conversationId", "clientMessageId", "sequenceNo", "senderType", "content", "repliedToMessageId", "createdAt"],
      "additionalProperties": false
    },
    "StateInvalidated": {
      "type": "object",
      "properties": {"type": {"const": "CONVERSATION_STATE_INVALIDATED"}, "conversationId": {"$ref": "#/$defs/Uuid"}},
      "required": ["type", "conversationId"],
      "additionalProperties": false
    },
    "QueueInvalidated": {
      "type": "object",
      "properties": {"type": {"const": "STAFF_QUEUE_INVALIDATED"}},
      "required": ["type"],
      "additionalProperties": false
    },
    "ProtocolError": {
      "type": "object",
      "properties": {
        "code": {"type": "string", "enum": ["UNAUTHENTICATED", "SESSION_EXPIRED", "FORBIDDEN", "CSRF_INVALID", "VALIDATION_ERROR", "RATE_LIMITED", "INTERNAL_ERROR"]},
        "message": {"type": "string", "minLength": 1},
        "requestId": {"$ref": "#/$defs/Uuid"},
        "details": {"type": "object", "additionalProperties": {"type": "string"}}
      },
      "required": ["code", "message", "requestId", "details"],
      "additionalProperties": false
    }
  }
}
```

### 9.3. JSON examples — synthetic, không traffic hoặc kết quả chạy

CUSTOMER, BOT và STAFF cùng conversation chỉ để minh họa payload hợp lệ; không mô tả một transition hoặc model test đã chạy. UUID/time/content đều giả lập; version schema vẫn cần FE review.

```json
{
  "type": "MESSAGE_CREATED",
  "messageId": "00000002-1111-4111-8111-000000000002",
  "conversationId": "00000001-1111-4111-8111-000000000001",
  "clientMessageId": "00000003-1111-4111-8111-000000000003",
  "sequenceNo": "11",
  "senderType": "CUSTOMER",
  "content": "Shop cho mình hỏi chính sách giao hàng.",
  "repliedToMessageId": null,
  "createdAt": "2026-11-24T08:00:00Z"
}
```

```json
{
  "type": "MESSAGE_CREATED",
  "messageId": "00000004-1111-4111-8111-000000000004",
  "conversationId": "00000001-1111-4111-8111-000000000001",
  "clientMessageId": "00000005-1111-4111-8111-000000000005",
  "sequenceNo": "12",
  "senderType": "BOT",
  "content": "Đây là nội dung trả lời mẫu để kiểm tra hợp đồng.",
  "repliedToMessageId": "00000002-1111-4111-8111-000000000002",
  "createdAt": "2026-11-24T08:00:01Z"
}
```

```json
{
  "type": "MESSAGE_CREATED",
  "messageId": "00000006-1111-4111-8111-000000000006",
  "conversationId": "00000001-1111-4111-8111-000000000001",
  "clientMessageId": "00000007-1111-4111-8111-000000000007",
  "sequenceNo": "13",
  "senderType": "STAFF",
  "content": "Chào bạn, mình tiếp nhận yêu cầu hỗ trợ.",
  "repliedToMessageId": null,
  "createdAt": "2026-11-24T08:01:00Z"
}
```

## 10. Conversation State Notification

PROPOSED EVT-02 không chứa status, assignedStaffId/email hoặc stateVersion. Payload chỉ báo `c` cần refresh; four-state enum vẫn BOT_ACTIVE/WAITING_AGENT/AGENT_ACTIVE/CLOSED theo S3, không connection state. Không dùng sequenceNo/lastMessageSeq/updatedAt hoặc handoff timestamp như monotonic state revision: state có thể đổi mà không tạo message, timestamp không bảo đảm unique/ordering.

```json
{
  "type": "CONVERSATION_STATE_INVALIDATED",
  "conversationId": "00000001-1111-4111-8111-000000000001"
}
```

```json
{
  "type": "STAFF_QUEUE_INVALIDATED"
}
```

| Trigger có căn cứ | State/action nguồn | Recipient / client xử lý |
| --- | --- | --- |
| Guest request hoặc Decision Engine handoff | T-05 BOT_ACTIVE → WAITING_AGENT, REQUESTED commit; T-06 replay không transition mới | Owner stream → refresh B-03; queueRead → refresh D-01; không cam kết có nhân viên online. |
| Staff claim | T-07 WAITING_AGENT → AGENT_ACTIVE + assignee + CLAIMED commit | Owner và current authorized assignee; queue invalidation tới queue readers; loser không nhận private detail. |
| Close hợp lệ sau khi policy được duyệt | T-12 → CLOSED, P1 chưa bật/actor chưa cấp | Chỉ notify người còn read scope; không thêm endpoint/permission close. |
| Return-to-Bot hợp lệ sau này | T-11 P1, không triển khai P0 | Recipient cũ mất scope không nhận stream mới; chưa giải quyết ABA worker của BE-04 bằng WS. |

Client dùng B-03 **GET `/api/v1/conversations/{conversationId}`** đã tồn tại dạng Proposed support ở S4, response Conversation gồm conversationId/status/lastMessageSeq/assignedToMe/createdAt/updatedAt. Guest assignedToMe=false; không thêm staff email/id hoặc expose assignee cho Guest. B-03 chưa được duyệt là integration dependency RT-D09, không âm thầm thêm route vào S4.

State refresh algorithm: một GET đang chạy cho mỗi c; mọi invalidation/mutation ACK/reconnect tăng **local refresh generation**, đặt dirty. Response chỉ được áp nếu identity/conversation generation vẫn đúng và chưa có invalidation/mutation mới sau lúc bắt đầu; nếu có thì bỏ response cũ và lên lịch một GET mới. Không phát nhiều request song song rồi lấy response về cuối làm “mới nhất”. Duplicate notification chỉ làm dirty; burst được coalesce có trần. Poll reconciliation §16 vẫn refresh state nếu event bị mất. Khi không fetch được, hiện state gần nhất là stale, không tự đặt BOT_ACTIVE hoặc cho reply; server luôn guard action REST.

Không thể tạo snapshot toàn cục/linearizable UI từ GET và WS không revision; response phản ánh DB tại lần đọc, state có thể đổi ngay sau đó. Cách trên tránh regression do response client cũ ghi đè response mới; không hứa loại mọi concurrent transition. 401 → AUTH_REQUIRED; 403/404 → dừng scope/subscriptions/data refresh, không retry cũ; không biến mất quyền thành CLOSED.

Queue EVT-03 không chứa conversationId/count/history: coalesce dirty rồi GET `/api/v1/staff/queue?page=0&pageSize=50` (candidate S4 default50/max100). Load tiếp offset page khi UI cần; claim có thể làm dịch trang nên refresh/reset page, không coi scan toàn queue là snapshot hoặc bảo đảm FIFO. Empty queue không suy ra không có Staff online. Queue notification bị mất khôi phục bằng focus/periodic refresh theo policy §16.

## 11. Transaction and After-Commit Publication

CONFIRMED sequence: REST auth/ACL + input check → transaction → khóa/serialize conversation và recheck current auth/state/assignee/idempotency → cấp seq và INSERT message → cập nhật dữ liệu liên quan → COMMIT → after-commit publication/recipient ACL → STOMP. ACK chỉ sau commit nhưng ACK/network MESSAGE có thể đến ngược nhau. CUSTOMER ACK không chờ ML hoặc subscriber nhận, không giữ DB lock qua publish.

PROPOSED implementation handover: transaction-bound event gắn committed IDs/immutable projection; listener AFTER_COMMIT, không fallbackExecution cho business event ngoài transaction. Không lẫn emit domain event trong transaction với gửi STOMP ra mạng trong transaction. Sau commit nếu cần query thì dùng read context mới hợp lệ, không giả định lazy entity/session cũ còn đọc được. Error trong publisher phải được tách khỏi outcome mutation đã commit; không trả “chưa lưu” chỉ vì listener ném lỗi. Không implement listener tại BE-05.

| Case | Kết quả DB / event | Backend / client oracle | Bằng chứng tương lai |
| --- | --- | --- | --- |
| A: commit + publish thành công | Row/counter/audit thật, notification authorized | Client merge một persisted message; không coi send() return là browser receipt | DB row + REST ACK/history + captured MESSAGE, WS-TC-17–19 |
| B: INSERT lỗi / rollback | Không new row/counter/state/audit; không MESSAGE_CREATED | Trả REST lỗi phù hợp; tuyệt đối không phantom message từ WS | Force rollback + zero business frames, WS-TC-20 |
| C: commit thành công, publish lỗi | Row vẫn bền vững; một/vài recipient có thể không nhận | Log metadata; không rollback; ACK/history vẫn là persisted; reconciliation lấy lại | Drop publish với socket còn mở, WS-TC-21/39 |
| D: process chết sau commit, trước publish | Row vẫn tồn tại; in-memory event/subscription có thể mất | Restart/re-auth/reconnect nếu cần, REST lấy lại; không hứa auto-replay listener | Kill tại latch sau commit, restart + history, WS-TC-22 |

Replay 200 cùng key/payload không tạo event logic mới hoặc ML job mới; listener retry/transport duplicate vẫn có thể xảy ra, client phải dedup. Handoff replay 202 không lặp REQUESTED/notification bắt buộc. Claim loser 409 không publish state claim thành công. BOT chỉ publish khi BE-25 final transaction chấp nhận; ML result sau claim không INSERT BOT/seq/event. BOT đã commit trước claim có thể được nhận sau claim: hợp lệ theo commit order, không được bỏ history chỉ vì state hiện AGENT_ACTIVE.

```mermaid
sequenceDiagram
    participant UI as Frontend
    participant BE as REST and Services
    participant DB as PostgreSQL
    participant PUB as After Commit and Recipient ACL
    UI->>BE: POST message and clientMessageId
    BE->>DB: Lock, recheck, seq, INSERT
    alt Commit succeeds
        DB-->>BE: COMMIT
        BE-->>UI: 201 or replay 200
        BE->>PUB: Committed event only
        PUB->>PUB: Current recipient and outbound guard
        PUB-->>UI: MESSAGE if permitted and delivery works
        opt Publish lost or process interrupted
            UI->>BE: REST messages after safe cursor
            BE->>DB: Authorized ASC read
            BE-->>UI: Durable history
        end
    else Rollback
        DB-->>BE: ROLLBACK
        BE-->>UI: REST error, no business notification
    end
```

Không durable event log/outbox trong baseline; ghi nhận outbox chỉ là hướng nâng cao ngoài BE-05 nếu sau này có yêu cầu. After-commit không bảo đảm guaranteed delivery/exactly-once và không tự crash-replay notification.

## 12. Client Connection State

PROPOSED các enum này chỉ ở client, không thêm DB enum. Một connection generation có một socket/recovery loop; state nghiệp vụ hiển thị độc lập. User stop, auth failure và scope denial khác network retry.

| State / trạng thái ban đầu | Trigger / guard → next | Client action / lỗi / stop condition |
| --- | --- | --- |
| DISCONNECTED (initial) | User mở UI, credential context có thể xác minh → CONNECTING | Giữ history/cursor nếu cache còn nhất quán; không sửa conversation/assignment. User chủ động tắt thì ở đây và cancel timers. |
| CONNECTING | CONNECTED protocol → SUBSCRIBING; transient close → RECONNECTING; auth fail → AUTH_REQUIRED | Timeout hữu hạn §16; không hiện realtime ready chỉ vì HTTP101. |
| SUBSCRIBING | Gửi đủ SUBSCRIBE đã qua local checks → SYNCING | Đây chỉ là intent đăng ký, không receipt proof. ACL ERROR → dừng phạm vi/connection; không tiếp tục nhận private data. |
| SYNCING | REST round hợp lệ merge xong tới observed target/tail → CONNECTED; còn backlog/budget hết → SYNCING | Buffer/merge/reconcile §13/14, badge “đang đồng bộ”; 401→AUTH_REQUIRED, 403/404→stop scope. |
| CONNECTED | Close/heartbeat failure → RECONNECTING; focus/dirty/timer → SYNCING khi cần blocking resync | “Kênh hoạt động, đã sync tới mốc quan sát”, không mọi event guaranteed. Background incremental sync có thể giữ badge connected + sync indicator. |
| RECONNECTING | Timer/budget và credential còn hợp lệ → CONNECTING; budget hết → DISCONNECTED paused | Backoff/jitter, chỉ một timer. User retry/online/focus có điều kiện mới restart budget; không loop tự reset vô hạn. |
| AUTH_REQUIRED | Người dùng xác thực lại/khởi tạo phiên mới chủ động → CONNECTING với generation mới | Dừng credential cũ, bỏ subscription/socket và pending jobs; không gán history cũ sang Guest mới. |

403/404 trên một scope là stop scope, không bắt Staff logout nếu session vẫn hợp lệ và còn queue/chat khác. Profile có thể close socket chung khi subscription bị deny; client dọn stream c không được quyền trước reconnect scope khác. Rest pending send vẫn được xử lý theo actual ACK/unknown outcome, không socket state.

```mermaid
stateDiagram-v2
    [*] --> DISCONNECTED
    DISCONNECTED --> CONNECTING: User open or retry
    CONNECTING --> SUBSCRIBING: CONNECTED frame
    SUBSCRIBING --> SYNCING: Subscription frames sent
    SYNCING --> CONNECTED: REST round reconciled
    CONNECTED --> SYNCING: Resync required
    CONNECTED --> RECONNECTING: Close or heartbeat failure
    CONNECTING --> RECONNECTING: Temporary failure
    RECONNECTING --> CONNECTING: Budget and credential valid
    RECONNECTING --> DISCONNECTED: Pause budget or user stop
    CONNECTING --> AUTH_REQUIRED: Authentication failed
    SUBSCRIBING --> AUTH_REQUIRED: Credential invalid
    SYNCING --> AUTH_REQUIRED: REST 401
    CONNECTED --> AUTH_REQUIRED: Expiry or revocation
    AUTH_REQUIRED --> CONNECTING: Explicit valid authentication
```

## 13. Initial Synchronization

PROPOSED algorithm, không subscription ACK giả. Simple broker không receipt; callback client.subscribe() trả về hoặc SUBSCRIBE frame “sent” không chứng minh server đã đăng ký. Không thêm READY event, polling thay WS hoặc sleep rồi tuyên bố race biến mất. Safety dùng durable REST cursor; liveness phụ thuộc periodic reconciliation cả khi socket connected.

1. Xác minh credential/profile; tạo identity+conversation generation, handlers và buffer trước khi mở connection. Cùng cache chỉ reuse cursor nếu còn **đủ message data** tương ứng; reload chỉ còn một cursor mà không còn history → bắt đầu afterSeq="0" để tái dựng lịch sử, không bỏ phần cũ.
2. CONNECT theo §5; sau CONNECTED, gửi SUBSCRIBE DST-01/02 cho c, DST-03 nếu role/scope cần. Chỉ dùng literal allowlist, unique subscription id. Sang SYNCING sau khi gửi frames; hiệu lực subscription vẫn chưa được xác nhận.
3. Buffer event trong generation hiện hành; validate schema/auth-local scope chỉ như defense in depth. Khởi động serialized REST sync §14 từ cursor an toàn, không từ event max. Nếu B-03 dùng được, lấy lastMessageSeq làm **observed message target H**, không state revision/cursor thay thế history.
4. Read history ASC từng trang, merge persisted data theo messageId; chỉ tăng safe cursor bằng nextSeq của trang REST đã validate/merge thành công. Merge buffered events/ACK nhưng chúng không đẩy cursor. Không suy luận thiếu chỉ từ khoảng cách seq.
5. Nếu buffer thấy seq cao hơn safe cursor hoặc invalidation đến trong round, đánh dấu dirty; thêm bounded reconciliation từ cursor đang an toàn. Nếu budget hết, giữ SYNCING và schedule round tiếp, không while-loop vô hạn.
6. Điều kiện UI CONNECTED: auth/scope còn đúng, round REST đã sync tới H được quan sát hoặc tail hasMore=false, dữ liệu trang đã merge, không integrity error/backlog đã biết chưa xử lý và state refresh không lỗi. Subscription vẫn chỉ là unconfirmed intent; tiếp tục reconciliation định kỳ. Có event/mutation sau mốc đọc thì lên lịch tiếp, không nói đã có snapshot tuyệt đối.

Race history-trước-subscribe: subscribe intent trước REST thu hẹp cửa sổ nhưng không chứng minh đã loại hẳn; row commit sau read và trước subscription thực sự active có thể không có event. Periodic/focus reconciliation từ **REST cursor cuối**, không max WS, sẽ đọc row đó khi còn quyền. Stream yên lặng cũng không chứng minh subscription đã thành công; không yêu cầu event đầu tiên mới sync.

```mermaid
sequenceDiagram
    participant UI as Client
    participant WS as STOMP Service
    participant REST as REST API
    UI->>WS: CONNECT authenticated
    WS-->>UI: CONNECTED
    UI->>UI: Enable event buffer
    UI->>WS: SUBSCRIBE messages and state
    Note over UI,WS: No supported subscription receipt in candidate simple broker
    UI->>REST: GET metadata and history after safe cursor
    par Event arrives while loading
        WS-->>UI: MESSAGE or invalidation
        UI->>UI: Buffer without advancing REST cursor
    and History pages
        REST-->>UI: messages, nextSeq, hasMore
        UI->>UI: Validate merge then advance cursor
    end
    UI->>UI: Merge buffer and bounded extra reconciliation
    Note over UI,REST: Periodic and focus reads recover notifications missed after snapshot
```

## 14. Reconnect and REST Backfill

### 14.1. REST mapping đúng S4

GET `/api/v1/conversations/{conversationId}/messages?afterSeq=N&pageSize=P`, operation getConversationMessages/B-02; OpenAPI server base `/api/v1` + path `/conversations/{conversationId}/messages`, không nhân đôi prefix. Guest header/Staff cookie và current resource ACL kiểm mỗi trang. Không thêm beforeSeq/untilSeq/stateRevision/serverCursor/page/total/hwm vào history request/response.

| Term | Exact semantics / type trong candidate S4 | Cursor consequence |
| --- | --- | --- |
| lastSeenSeq | Client decimal string, an toàn nhất là **REST-confirmed scan cursor**, per identity+conversation+cache generation; không server field mới | Chỉ advance sau validate + merge dữ liệu trang thành công; WS/ACK max là observedMax riêng. |
| afterSeq | Exclusive canonical decimal 0..BIGINT_MAX, default "0" | Query sequence_no > N ASC; không numeric JS rounding. |
| nextSeq | History response decimal string; cuối trang hoặc echo input nếu rỗng | Không reset 0; validate >= input và đúng seq cuối nonempty page; empty/hasMore=true không progress là anomaly. |
| hasMore | Boolean, có dữ liệu nữa tại query/snapshot, không lời hứa snapshot toàn round | true → tiếp trang trong budget; false → tail quan sát được, không dừng reconciliation mãi mãi. |
| pageSize | Request integer 1..100, default50 candidate D03-04 | Không có pageSize trong History response; không tạo field mới. |
| messages / messageId / sequenceNo | Array Message S4; ID stable, seq positive unique trong c | Validate ASC/c/IDs trước merge; dedup/collision §15. Không assume seq contiguous. |

Cursor correctness phụ thuộc BE-15: cấp counter + INSERT và commit serialize trên cùng conversation trong một transaction, không cho lower seq commit muộn sau khi higher seq đã visible, không tự resequence/backdate inserts. UNIQUE một mình chưa bảo đảm invariant đó. Implementation/test BE-15/17/38 phải chứng minh; nếu không, afterSeq có thể bỏ lower commit và không được tuyên bố recovery đúng. Không tăng cursor từ Conversation.lastMessageSeq; đó chỉ mốc target H sau metadata read. Không cần +1 để chứng minh đầy đủ: seq có gap vẫn có thể là kết quả scan hợp lệ.

### 14.2. Bounded reconnect algorithm và pseudocode trung lập

Mất socket: giữ messages/cursor, hiện disconnected; cancel generation socket cũ, một reconnect scheduler §16. Với credential hiện hành, CONNECT/authorize/SUBSCRIBE lại; buffer event; backfill từ safe cursor (hoặc "0" khi cache không đầy đủ). Mỗi round lấy target H qua B-03 nếu được duyệt; đọc đến cursor >= H hoặc quan sát hasMore=false. Không gửi H thành filter REST chưa có. Trang có data mới hơn H vẫn merge cả trang, cursor theo nextSeq thật.

PROPOSED budget mỗi round: tối đa 5 trang và 5s wall budget giữa các request; một REST request in-flight cho history/c. Request timeout candidate 10s riêng, nên round không thể hứa kết thúc trong 5s nếu một request đã chạy. Nếu tới budget trong khi còn hasMore/dirty/H chưa đạt, giữ SYNCING, yield rồi schedule tiếp sau 1–2s jitter; không đánh CONNECTED để che backlog. Target H cố định trong một round; round sau quan sát target mới. Giới hạn làm việc mỗi lượt, không loop vô hạn theo dòng tin liên tục.

```text
onReconnect(identity, conversation, generation):
  cancelOldSocketAndJobs(); authenticate(); enableBuffer(); subscribeAllowedPaths()
  runSyncRound(generation)

runSyncRound(g):                 // one history request in flight per conversation
  if g is obsolete or scope stopped: return
  dirtyEpochAtStart := currentLocalDirtyEpoch
  H := authorized GET conversation.lastMessageSeq   // supporting B-03 candidate
  pages := 0; started := monotonicNow(); input := lastSeenSeq
  while pages < 5 and elapsed(started) < roundBudget:
    page := authorized GET messages(afterSeq=input, pageSize=50)
    if g obsolete: discard completion; return
    validateSchemaASCConversationCursorAndIntegrity(page, input)
    mergeByMessageId(page.messages)   // entire accepted page, atomic local update
    lastSeenSeq := page.nextSeq       // persist WITH cached data, not alone
    input := lastSeenSeq; pages := pages + 1
    if page.hasMore == false or numeric(input) >= numeric(H): break
  mergeValidatedBufferWithoutAdvancingLastSeenSeq()
  refreshStateSerializedWithGenerationGuard()
  dirtyAfterSnapshot := currentLocalDirtyEpoch != dirtyEpochAtStart
  if backlogKnown or observedMax > lastSeenSeq or dirtyAfterSnapshot:
    scheduleBoundedNextRound(); showSyncing()
  else:
    showConnectedWithReconciliationStillEnabled()

onEventOrAck(message):
  validateAndMergePersistedOrBuffer(message)
  observedMax := numericMax(observedMax, message.sequenceNo)
  scheduleCoalescedReconciliation()  // NEVER lastSeenSeq := observedMax
```

Implementation phải bắt lỗi H/history/state riêng: B-03 chưa triển khai/được duyệt không được bịa H; có thể scan tới hasMore=false theo page budget, giữ state stale và ghi integration dependency thay vì tuyên bố UI đã đồng bộ state. Candidate baseline đầy đủ vẫn cần B-03 được owner duyệt. Metadata/state response cũ không được thắng generation mới.

Ví dụ hợp đồng History độc lập: GET afterSeq=10,pageSize=50 trả trang cuối có row 11; body giữ nguyên schema S4, không type WS. Dữ liệu minh họa, không phải kết quả gọi API.

```json
{
  "messages": [
    {
      "messageId": "00000002-1111-4111-8111-000000000002",
      "conversationId": "00000001-1111-4111-8111-000000000001",
      "clientMessageId": "00000003-1111-4111-8111-000000000003",
      "sequenceNo": "11",
      "senderType": "CUSTOMER",
      "content": "Shop cho mình hỏi chính sách giao hàng.",
      "repliedToMessageId": null,
      "createdAt": "2026-11-24T08:00:00Z"
    }
  ],
  "nextSeq": "11",
  "hasMore": false
}
```

Một trang rỗng ở afterSeq=11 phải echo cursor, không bắt client reset:

```json
{
  "messages": [],
  "nextSeq": "11",
  "hasMore": false
}
```

Ví dụ gap: cursor an toàn 10, nhận WS12 thì render/buffer12 và đặt observedMax=12, **cursor vẫn10**. GET afterSeq=10 có thể trả11/12; merge xong nextSeq=12 mới advance12. Nếu scan chỉ trả12 và schema/BE-15 invariant hợp lệ, cursor12 là căn cứ REST, không tự tạo message11; gap không chứng minh mất message. Nếu REST chưa trả12 do request snapshot cũ thì giữ cursor phản ánh trang, schedule tiếp, không lấy max buffer thay vào.

401/SESSION_EXPIRED: dừng credential cũ, AUTH_REQUIRED, không auto chuyển history sang Guest mới. 403/404: ngừng scope, unsubscribe/dọn queued jobs của c, không backfill hoặc hiện dữ liệu mới trái quyền. 429/500/503/network: giữ cursor cuối trang đã hoàn tất, retry có backoff/budget; không advance trên trang chưa merge. Buffer overflow: bỏ buffer WS, giữ persisted cache/cursor, đánh dirty và rescan từ safe cursor; không mất durable history. Không có quyền còn lại thì dừng, không ép reconnect.

## 15. Deduplication and Message Ordering

Server-side idempotency thuộc BE-16: một clientMessageId UUID/lần gửi, cùng conversation/key/content/sender replay200 cùng row/seq; khác payload/sender409, không ghi đè. Client-side dedup thuộc BE-38/Trí Anh: persisted map theo `(conversationId,messageId)`, immutable field equality; display sort bằng BigInt(sequenceNo). Không dùng content/timestamp/STOMP message-id làm key và không số giả +0.5 cho persisted seq.

| Case | Quy tắc merge / cursor / oracle |
| --- | --- |
| ACK trước WS | ACK Message đã persisted; pending gắn clientMessageId được replace bằng row server. WS cùng messageId/content/seq chỉ merge một row; cursor không nhảy theo ACK. |
| WS trước ACK | WS có clientMessageId trong candidate §9, đối chiếu pending của chính actor/conversation; chuyển sang persisted theo server ID. ACK muộn cùng ID không thêm row. Nếu candidate field chưa được FE/BE duyệt thì giữ pending riêng đến ACK/REST, không đoán bằng content. |
| Duplicate WS | Same ID + same immutable payload là no-op display; một messageId không tăng số row UI; không giả delivery exactly-once. |
| 12 trước11 | Sort những row đã biết; trigger REST từ safe cursor, không advance max WS. Không bảo đảm đầy đủ bằng phép +1 vì gaps có thể hợp lệ. |
| REST retry replay | Dùng nguyên key/content; ACK200 cùng ID merge; không dispatch ML hoặc tạo notification logic mới. |
| Backfill trùng buffer | Same persisted ID merge một lần; cursor chỉ nextSeq trang REST đã chấp nhận. |
| Khác ID, content giống nhau | Giữ cả hai theo seq; text/timestamp không là idempotency key. |
| Cùng ID, payload khác | Integrity anomaly: giữ bản đã được REST xác minh hoặc đánh conflict, không chọn “seq cao hơn”; dừng advance trang bị lỗi và re-read nguồn có thẩm quyền. Không âm thầm overwrite; log IDs/code không content. |
| Hai ID cùng seq trong c | Vi phạm invariant SQL: quarantine conflict/refresh từ cursor an toàn hoặc rebuild; không xóa một row tùy ý. Nếu REST cũng conflict, dừng sync, hiện lỗi và báo Backend; không che integrity bug. |

Optimistic UI có pending record riêng `{localKey, clientMessageId, originalContent, status}`, không giả server messageId/seq/createdAt. S4 ACK/history có clientMessageId; BOT/SYSTEM key không dùng để ghép pending người dùng khác. Serialize send-state updates theo generation và local attempt để timeout callback cũ không đổi persisted thành FAILED. Khi REST request timeout, kết quả chưa biết: giữ key/payload, retry đúng key hoặc backfill; không tự tạo key mới và gửi lại như tin mới. Khi WS đã chứng minh row persisted đúng schema/correlation, UI vẫn reconcile REST, không coi mất ACK là mất DB.

Cursor và cache commit cục bộ cùng nhau: nếu không lưu được đầy đủ cache, reset cursor/rebuild khi reload. Không reuse cursor 100 nhưng chỉ còn trang 90–100 để tuyên bố có toàn history. Identity/session mới hoặc permission generation mới không tự thừa hưởng data/cursor của identity khác; dữ liệu đã nhận trước mất quyền có retention/UI cleanup theo policy, không tiếp tục refresh trái quyền.

## 16. Heartbeat and Recovery Policy

PROPOSED RT-D10, không benchmark/SLA, phải điều chỉnh qua BE-39 trên deployment được chọn. STOMP heart-beat client `cx,cy`, server `sx,sy`: client gửi nếu cx và sy khác0, interval=max(cx,sy); server gửi nếu sx và cy khác0, interval=max(sx,cy). Bất kỳ inbound traffic hợp lệ cũng là activity, không chỉ LF. Cần scheduler server và browser/throttling test, không tự có từ WebSocket ping/pong hoặc simple broker config rỗng.

| Parameter / policy | Candidate value / rule | Rationale / stop condition |
| --- | --- | --- |
| STOMP negotiation | Client/server 10000,10000 ms | Liveness demo có overhead nhỏ; nếu một chiều0 thì không assume heartbeat chiều đó. |
| Handshake + CONNECT timeout | 10s client; server unauth CONNECT wait max5s | Chặn socket idle trước auth; không chọn TTL Guest/Staff. |
| Heartbeat timeout | 30s không nhận traffic, có tolerance | Khoảng3 lần interval candidate để giảm false-positive; browser background có thể bị throttle. Không là auth timeout. |
| Reconnect delay | Equal jitter trong [base/2,base], base=min(30s,1s*2^attempt) | Nonzero, tránh storm; một scheduler/socket generation, không nhiều callbacks cùng tạo timer. |
| Retry budget | Tối đa8 attempts hoặc120s mỗi recovery episode, điều kiện nào trước | Budget hết pause DISCONNECTED và nút retry; không tự reset khi chỉ CONNECTED mà chưa sync ổn định. |
| Reset budget | Sau30s ổn định CONNECTED và một round REST thành công, hoặc user retry hợp lệ | Tránh connect-loop giả thành công; auth/permission lỗi không auto reset. |
| REST retry | Cùng backoff bounded cho transient, tôn trọng Retry-After trong budget | Không retry401/403/404 bằng credential/scope cũ; mỗi lượt tối đa3 lần thử, sau đó pause/hiện stale và chờ trigger hợp lệ. |
| Reconciliation | Foreground định kỳ30s ±20% jitter; ngay khi focus/online/seq anomaly/notification dirty/mutation ACK | Phục hồi mất publish khi socket vẫn mở; background có thể trì hoãn, focus sync trước coi dữ liệu mới nhất. Không thay P0 WS bằng polling. |
| Buffer/round | Tối đa500 events hoặc2MiB (điều kiện trước); 5 history pages/5s giữa request; request timeout10s | Bounded memory/work; overflow bỏ buffer và REST rescan; còn backlog giữ SYNCING và yield. |
| User disconnect / logout | Cancel socket, subscriptions, timers, in-flight generation callbacks | Không reconnect tự động, không close/reassign conversation; logout invalidates server credential theo BE-02. |

Mất mạng/offline có thể pause scheduler và chờ online, không spin. 1008 generic policy close không luôn đồng nghĩa401: nếu không có ERROR code, dừng blind retry, dùng REST/profile hiện hành kiểm session/scope; chỉ AUTH_REQUIRED khi chứng minh auth lỗi. 1006 là abnormal close quan sát phía client, không server gửi code đó. Socket connected và heartbeat chạy tốt không chứng minh notification không mất: timer/focus vẫn cần history + state + queue reconciliation trong current scope.

## 17. Error Handling Matrix

Error ID WS-E* là ID bảng review, **không phải error code chính thức mới**. Candidate protocol body dùng subset code đã có trong S4 Error (UNAUTHENTICATED/SESSION_EXPIRED/FORBIDDEN/CSRF_INVALID/VALIDATION_ERROR/RATE_LIMITED/INTERNAL_ERROR); reuse shape/code không làm mapping STOMP được phê duyệt. HTTP handshake trước upgrade có HTTP status; sau upgrade dùng ERROR/close, không giả “STOMP HTTP401”. ERROR best effort, transport chết có thể không có body.

| Error ID / code candidate | Layer / trigger | Server behavior | Client behavior | Retry / close | Recovery / permitted log |
| --- | --- | --- | --- | --- | --- |
| WS-E01 / UNAUTHENTICATED | CONNECT thiếu credential | Không principal/delivery; ERROR +1008 | AUTH_REQUIRED; không auto tạo Guest mới nhận history cũ | Không retry credential thiếu; close | User xác thực/chủ động phiên mới; log requestId/socket ID/category, không raw headers. |
| WS-E02 / UNAUTHENTICATED | CONNECT token/session sai, header duplicate/sai scheme | Fail, không fallback cookie cho Guest sai | AUTH_REQUIRED, dọn subscription intent | Không retry cùng verifier;1008 | Credential mới hợp lệ; log reason category chung, không token/hash. |
| WS-E03 / SESSION_EXPIRED | CONNECT hoặc delivery khi expiry | Ngừng delivery, invalidate registry/queued frames, ERROR nếu có thể | Stop old credential, AUTH_REQUIRED | Không retry cũ;1008 | Login/Guest mới chủ động; log IDs/time/category. |
| WS-E04 / UNAUTHENTICATED | Revoke/logout/deactivate trong khi connected | Invalidate binding/guard §7; không đổi assignment/state | Stop credential/scope; không tiếp tục nhận private data | Close1008; không blind retry | Verify lại authority theo BE-02; log reason/connection ID. |
| WS-E05 / FORBIDDEN | HTTP Origin không allowlist/missing theo browser profile | Trước upgrade HTTP403, không101 hoặc private body | Configuration/access error, không lặp connect | Không retry origin cũ; chưa có STOMP | Sửa approved origin/config; log origin đã sanitize/category, không Cookie. |
| WS-E06 / CSRF_INVALID | CONNECT thiếu/sai CSRF cookie context | ERROR + close, không SUBSCRIBE | Bootstrap đúng HTTP context; không bỏ CSRF | Không tự loop;1008 | Một explicit bootstrap/retry sau khi context thật đổi; log code/requestId. |
| WS-E07 / FORBIDDEN | Unknown/physical/pattern destination | ERROR generic, không echo private target | Stop subscription intent; sửa path theo registry | Không retry same target;1008 | Dũng/Trí Anh review destination; log normalized category + subscription ID, không private body. |
| WS-E08 / FORBIDDEN | Subscribe Guest khác owner/Staff chưa assign/Admin ngoài scope | Không đăng ký/không payload; cùng lỗi nếu missing resource | Stop scope; không client filtering thay server ACL | Close1008, không retry cũ | Claim/quyền hợp lệ qua flow đã duyệt; log IDs được phép phục vụ audit ACL. |
| WS-E09 / FORBIDDEN | SEND/client MESSAGE/giả sender/ACK transaction ngoài profile | Reject trước app/broker, không business write | Không retry bằng SEND; dùng REST đúng quyền | Close1008 | Sửa client; log frame type/category, không content. |
| WS-E10 / VALIDATION_ERROR | Malformed STOMP/invalid UTF-8/header injection/length | Reject parser, không business message, close1002 nếu phù hợp protocol | Hiện protocol/config error, không loop | Close1002; không retry cùng malformed frame | Kiểm serializer; log size/category, không raw frame. |
| WS-E11 / VALIDATION_ERROR | Frame/message tổng vượt configured byte cap | Drop/reject trước parse không bounded; close1009 | Không tự truncate message rồi resend; report size issue | Không retry nguyên frame | Review cap/encoding, log measured size/limit/category. |
| WS-E12 / RATE_LIMITED | Limit connection/subscription/frame exceeded | HTTP429 trước upgrade hoặc ERROR +1008 sau upgrade, no partial business write | Pause; retry chỉ sau valid delay/budget | Hữu hạn §16; cấp quota không lộ principal khác | Log counter/bucket class, không raw IP/token trong payload. |
| WS-E13 / không body bắt buộc | Network/unexpected close/process restart | Cleanup memory khi phát hiện; DB không đổi | RECONNECTING giữ data/cursor, verify current credential | Backoff/jitter/budget; transport đã close | REST backfill sau reconnect; log close category/latency nếu có, không đoán HTTP status. |
| WS-E14 / không body bắt buộc | Heartbeat timeout | Drop stale connection theo policy | Một recovery loop, không nhiều timer | Bounded retry; close transport | Subscribe/reconcile lại; log negotiated interval/elapsed, không benchmark giả. |
| WS-E15 / HTTP lỗi S4 | History/state/queue REST lỗi tạm 429/500/503/network | REST trả error convention hiện có; không sửa cursor client | Giữ safe cursor, state stale, buffer bounded | Retry transient hữu hạn; socket có thể còn mở | Retry từ cursor đã merge; log requestId/page cursor/category. |
| WS-E16 / HTTP401/403/404 S4 hoặc FORBIDDEN WS | Mất credential/resource scope trong backfill/delivery | Current ACL deny, ngừng stream/queued entries | 401 AUTH_REQUIRED;403/404 stop c và unsubscribe; không fetch tiếp cũ | Không retry same auth/scope | Re-auth/quyền hợp lệ; không auto chuyển history; log IDs/code. |
| WS-E17 / internal log only | Commit thành công nhưng publish lỗi/crash window | Không rollback/rewrite REST ACK đã commit; không fake client ERROR chắc nhận | Focus/periodic/gap/reconnect REST recovery | Không retry mutation bằng key mới; socket có thể vẫn open | History/state/queue current reads; log committed messageId/c + publication stage/category. |
| WS-E18 / client integrity category | JSON/schema conflict/seq collision/stale generation | Không có server mutation do event client nhận | Quarantine, không advance lỗi, REST authority; scope/local generation check | Bounded rescan; còn conflict pause/report | Log IDs/type/schema rule, không raw content/stack trace. |

Candidate ERROR body giữ `details:{}` khi không có field error an toàn; requestId do server cấp cho frame/connection operation, không client-controlled principal. Không echo token, path người khác, SQL, stack trace, artifact/model internals. Code cho revoked có thể giữ generic UNAUTHENTICATED; không thêm SESSION_REVOKED chính thức vào S4.

```json
{
  "code": "FORBIDDEN",
  "message": "Không được phép đăng ký kênh này.",
  "requestId": "00000008-1111-4111-8111-000000000008",
  "details": {}
}
```

```text
ERROR
message:Subscription rejected
content-type:application/json

{"code":"FORBIDDEN","message":"Không được phép đăng ký kênh này.","requestId":"00000008-1111-4111-8111-000000000008","details":{}}<NUL>
```

Close code/reason mapping là PROPOSED RT-D11:1000 user/graceful,1002 malformed protocol,1008 policy/auth/rate,1009 oversized; không đặt code1006 lên wire. Client không suy ra chính xác auth cause chỉ từ close code, có fallback REST identity/scope checks. Không phát application error queue và không thêm REST error codes.

## 18. Security Controls

### 18.1. Security Control Matrix

Mục tiêu CONFIRMED theo S1 NFR-05/BR-07/BR-CT-07 và S3; cách triển khai/cấu hình cụ thể PROPOSED, không phần mềm đã chạy. Owner implementation Dũng, FE behavior Trí Anh, QA phối hợp Dương.

| Control ID | Risk / attack or failure | Protected asset | Mitigation | Owner | Expected behavior | Verification scenario | Decision status |
| --- | --- | --- | --- | --- | --- | --- | --- |
| SEC-01 | Cross-site handshake/CSWSH với cookie tự gửi | Staff/Guest private streams | Exact scheme/host/port Origin allowlist trước upgrade, reject null/missing browser Origin; CSRF CONNECT cùng HTTP session | Dũng/Trí Anh | Bad origin không101; CSRF sai không business subscription; Origin không là identity | WS-TC-46/03 | CONFIRMED goal; PROPOSED RT-D03/12 |
| SEC-02 | Sniffing/downgrade public transport | Credential/content | WSS + REST HTTPS, approved proxy upgrade/TLS; ws chỉ local config | Dũng | Không public ws://; không token query | WS-TC-01/46/50 | CONFIRMED public encryption; deploy PENDING |
| SEC-03 | Anonymous/forged role/Guest header + Staff cookie | Identity | §5 verify credential; server role, deny fallback/ambiguous auth; auth interceptor trước authz | Dũng | Không SUBSCRIBE trước authenticated CONNECT; invalid Guest không hưởng Staff | WS-TC-03/04/15 | CONFIRMED; profile PENDING |
| SEC-04 | Guess conversation UUID/cross-user subscribe | Chat data | read(c) server ownership/assignment; same rule REST mỗi trang, UUID không là authorization | Dũng | Guest A/Staff B không nhận nội dung c ngoài scope | WS-TC-08/10/16/36 | CONFIRMED |
| SEC-05 | Wildcard, physical queue hoặc /user/other bypass | Broker routing | Exact literal registry allowlist inbound, deny all else; không public topic | Dũng | Không subscribe physical destination dù đoán đúng; no SEND bypass | WS-TC-12/13/14 | CONFIRMED goal; paths PROPOSED |
| SEC-06 | Old socket/queued data sau expiry/revoke/reassignment | Current access scope | Per-connection binding, final outbound guard + invalidation serialization §7; fail-closed | Dũng | Pending unauthorized frame drop, không indefinite access; byte đã gửi không thu hồi | WS-TC-06/11/35/36 | CONFIRMED goal; RT-D07 PENDING mechanism |
| SEC-07 | Forged BOT/STAFF, broker injection | Integrity/state | Deny client SEND/MESSAGE; REST derives sender/assignee, rejects extra fields | Dũng/Trí Anh | Không message/seq/ML effect từ frame trái phép | WS-TC-14/15 | CONFIRMED |
| SEC-08 | Socket flood, subscription churn, resource exhaustion | Availability/memory | Bounded handshake/CONNECT time, per-IP + identity connection limits, per-connection sub/frame rate, bounded outbound queue/slow-consumer close | Dũng | Reject excess không ảnh hưởng credential/scope khách khác | WS-TC-49 | PROPOSED RT-D13, values Pending |
| SEC-09 | Oversized/fragmented payload, malformed length/UTF-8 | Parser/process memory | Tổng decoded STOMP message cap qua mọi WS fragments, header count/bytes cap, strict parser, no unbounded frame assembly | Dũng | Close1009 hoặc1002 trước business side effects; không truncate | WS-TC-47/48 | PROPOSED RT-D13 |
| SEC-10 | Notification burst/backfill endless loop | Client memory and responsiveness | Bounded buffer, per-round page/time budget, one socket/history job/refresh scheduler per generation, yield | Trí Anh/Dũng | Overflow vẫn phục hồi REST từ safe cursor; không max-event cursor | WS-TC-32/33/39/49 | PROPOSED RT-D10/13 |
| SEC-11 | Token/PII/secret leakage via event/error/log/debug | Credentials/chat privacy | Only §8–10 fields, scrub auth/CSRF/Cookie/raw frames and content; no ML internals; log IDs/code/size | Dũng/Trí Anh | Log/default client console không raw server body/token/content; no training export | WS-TC-50 | CONFIRMED goal; retention PENDING |
| SEC-12 | Stored XSS from CUSTOMER/BOT/STAFF content | Browser/token storage | Render text/escape output; template data vẫn untrusted; không innerHTML từ WS | Trí Anh/Dũng | String hiển thị an toàn, không thực thi HTML/script, không đổi raw persisted content | WS-TC-15/50 | CONFIRMED input/output safety; implementation NOT RUN |

### 18.2. Limits candidate, không giá trị đã phê duyệt

PROPOSED RT-D13: max8 active subscriptions/connection; max4 connections/credential identity (hỗ trợ nhiều tab), max20/IP trong demo (phải review NAT); inbound20 frames/s/connection, burst40, heartbeat LF không tính app frame; connection attempts10/phút/IP + identity nếu đã xác thực. Scope Staff nhiều conversation chỉ trong cap; không tăng cap bằng bỏ ACL. Các số này là starting profile cần đo, không capacity claim hoặc TTL. IP do trusted proxy resolve, không tin forwarded header client tự gửi.

Candidate tổng STOMP frame/message max64KiB, header max8KiB/max32 headers, auth header max2KiB (không ấn định Guest token algorithm/TTL), outbound pending queue cap1MiB/socket hoặc100 events; slow consumer vượt cap close/reconcile, không giữ memory vô hạn. Với cap4000 Unicode scalars candidate BE-03, JSON escape surrogate có thể tới12 byte/scalar (~48KB) cộng metadata/header nên cap64KiB cần kiểm actual serializer bytes và mọi fragment; không đặt cap4KB mâu thuẫn text contract. Khi profile text cap/serializer đổi phải review cap; không âm thầm cắt content hoặc sửa SQL/REST. Historical row ngoài approved content limit là data/contract gap cần Backend review, không truncate WS như dữ liệu thật.

Security checklist để triển khai: không wildcard allowedOrigins/public topic; auth trước subscribe; ownership/assignment/delivery guards; queued revocation tests; no client SEND; bounded parser/queues/rates; WSS public; CSRF + cookie binding; minimal logs/error; negative ACL tests từng actor/tab. Đây là checklist requirement, chưa đánh dấu runtime PASS.

## 19. Race Condition Analysis

Tối thiểu12 race conditions đã phân tích; guards là contract, implementation thuộc task ghi trong mitigation. Không giả concurrent tests đã chạy. “Trước/sau claim” của Bot xét DB commit, không thời gian event đến UI.

| ID | Initial state | Actor A | Actor B | Execution order | Failure nếu thiếu guard / affected invariant | Proposed mitigation / owner task | Expected final state | Test scenario |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| RC-01 | Pending send K, socket subscribed | REST request/ACK | WS publisher | Commit → WS trước ACK, hoặc ACK trước WS | Hai UI row cho một DB row; sai sent status | §9/15 clientMessageId + messageId map, pending riêng; BE-16/38 + FE | Một persisted row UI/DB, cursor chỉ REST page | WS-TC-24 |
| RC-02 | Row đã merge | Publisher retry | Client handler | Cùng body nhận2+ lần | Duplicate display/counter local | Dedup immutable messageId, no content key; BE-38 | Một display row, DB không thêm row do event | WS-TC-23 |
| RC-03 | Safe cursor10 | Publish row12 | Publish row11 | 12 về trước11 | Cursor=max12 bỏ11 trong backfill | ObservedMax riêng; REST after10; numeric sort; BE-17/38 | Cursor chỉ theo REST pages, đủ rows committed | WS-TC-25/31 |
| RC-04 | Initial/restored history, chưa có effective subscription | Initial sync client | Message commit/publish | History read → commit → server subscription active | Mất notification không reconnect | Subscribe intent trước read + buffer + periodic reconcile, không receipt giả; BE-36/38 | Event mất vẫn có REST round sau; không absolute race-free claim | WS-TC-34/39 |
| RC-05 | Backfill page in-flight | REST reader | New message/publisher | Page snapshot → event mới → response merge | Cursor nhảy buffer bỏ trang hoặc overwrite | One reader, merge page then cursor, buffer không advance, bounded next round; BE-38 | Cache union theo ID, cursor REST-confirmed, backlog tiếp tục | WS-TC-32/33 |
| RC-06 | WAITING_AGENT/assigneeNULL | Staff A claim | Staff B claim | Cùng guard ban đầu, concurrent commit | Hai winner/assignment; event cho loser | Serialize conditional update/lock + audit atomic BE-30; publisher current recipients BE-37 | Một assignee/CLAIMED, winner200 loser409; loser no private stream | WS-TC-42 |
| RC-07 | BOT_ACTIVE, ML in-flight | ML completion/worker | Handoff + Staff claim | Claim commit trước Bot final transaction | Bot chen AGENT_ACTIVE, sai BR-05 | BE-20/25 final state guard; BE-37 chỉ committed Bot, không publish raw ML | CUSTOMER còn; không new BOT/seq/event khi state đã đổi | WS-TC-43 |
| RC-08 | Message transaction chưa commit | Event publisher sai | INSERT fails/rollback | Network publish trước rollback | Phantom WS row không có DB | AFTER_COMMIT/no fallback outside tx; BE-15/37 | Không business frame/row/seq increment từ rollback | WS-TC-20 |
| RC-09 | Commit thành công | After-commit publisher | Process/network failure | DBcommit → publish lỗi hoặc crash | Notification mất, client connected tưởng đủ | REST periodic/focus/reconnect, no rollback, no guaranteed listener replay; BE-37/38 | Durable row recoverable nếu còn quyền/dịch vụ trở lại | WS-TC-21/22/39 |
| RC-10 | Staff đang assigned/subscribed, outbound entry chờ | Delivery dispatcher | Authority assignment change | Capture recipient → mất scope → queued entry chạy | Data tới Staff cũ trái quyền | Binding/registry invalidation + final outbound guard serialized §7; BE-30/36/37/39 | Sau effective revoke không pending unauthorized frame qua guard; no data to old assignment | WS-TC-11 |
| RC-11 | Guest socket alive trước expiry | Publisher heartbeat/live stream | Token expires/rotates | CONNECT hợp lệ → expiry/revoke → frame mới | Infinite subscription access, tab cũ giữ quyền | Timer + per-delivery current credential check, invalidate all old bindings; BE-14/36/39 | Old sockets stop, credential mới không kế thừa history, state không đổi | WS-TC-05/06/35 |
| RC-12 | UI có state response in-flight | GET snapshot cũ / event cũ | Claim/handoff + refresh mới | Response/event cũ về sau mutation ACK/current refresh | UI state regression, staff controls sai | Invalidation-only, serialize GET + local generations/dirty, periodic refresh; BE-38 + FE | Không dùng message seq/time làm state version; action REST vẫn guard | WS-TC-40/41/45 |

Additional constraints: callback của socket/generation cũ sau chuyển conversation/logout không được merge; cache cursor không được tồn tại mà data đã xóa; duplicate scheduler không tự reconnect sau user stop; seq scan không chấp nhận late lower commit (§14). Các rủi ro P1 return ABA/fencing đã ở S5, không giải quyết bằng state notification hoặc tự thêm cột. Cơ chế raw revocation commit/network handoff không thể thu hồi dữ liệu đã gửi (§7); test phải dùng latch đúng điểm thay vì yêu cầu thời gian mạng tuyệt đối.

## 20. Frontend Integration Guide

### 20.1. Integration steps cho Trí Anh

1. Dùng Guest token đã nhận từ `/api/v1/guest-sessions`, hoặc Staff/Admin HTTP login/me/CSRF profile S4; không giả JWT. Bootstrap CSRF rồi mở `/ws/chat`, native STOMP CONNECT credential theo §5. Auth/storage/TTL vẫn cần nhóm duyệt.
2. CONNECTED → subscribe literal DST-01/02 của conversation có quyền; Staff/Admin queueRead subscribe DST-03. Claim bằng REST trước khi đọc stream chưa được giao. Chưa có receipt thì dùng initial sync §13, không hiện fully synced ngay ở onConnect.
3. Gửi Guest: POST `/api/v1/conversations/{conversationId}/messages`; Staff: POST `/api/v1/staff/conversations/{conversationId}/messages`. Body đúng S4 chỉ clientMessageId/content; cookie+CSRF cho Staff. Không SEND STOMP, không senderType tự khai.
4. History GET B-02 afterSeq/pageSize; state GET B-03; queue GET D-01. Safe cursor keyed identity+conversation+cache generation; chỉ nextSeq REST sau successful merge. Không reuse saved cursor không còn cache.
5. Render persisted by messageId, order BigInt(seq); pending theo clientMessageId, không content match. ACK/WS/backfill đều có cùng Message projection candidate; timeout giữ key/content, status “chưa xác định” nếu chưa biết outcome.
6. State event chỉ dirty→serialized metadata read; queue event dirty→queue refresh. Logout/expired/mất scope dừng job/subscription, không làm lùi state hoặc tạo phiên tự động mang history cũ.
7. Một recovery scheduler; mọi callback gắn generation. Close/unmount/switch c → unsubscribe paths, cancel timers/in-flight callbacks; re-auth/reconnect phải authorize và REST reconcile lại. Foreground/focus dirty reconciliation kể cả heartbeat tốt.

### 20.2. UI Behavior

| UI state | Trigger / hiển thị | Action / dữ liệu cần giữ |
| --- | --- | --- |
| Sending | REST chưa có definitive ACK, pending local | Giữ clientMessageId/original content; không cần socket đang connected để gửi REST nếu auth/state cho phép. |
| Sent/Persisted | ACK201/200 hoặc persisted row được đối chiếu | Một row server; WS mất không chuyển sang failed; background reconcile vẫn chạy. |
| Send Failed | REST definitive validation/auth/state/idempotency reject | Hiện lỗi đúng lớp, không âm thầm đổi content/key để retry; timeout/network outcome chưa rõ phải ghi “chưa xác định”, không khẳng định DB không lưu. |
| Disconnected | WS close/offline/user stop | Giữ history/cursor, không CLOSED hoặc đổi assignment; REST có thể vẫn hoạt động. |
| Reconnecting | Transient recovery trong budget | Hiện retry status, không duplicate timer; pause sau budget. |
| Syncing | Initial/backfill chưa đạt observed target/tail hoặc known backlog | Merge bounded/buffer; không coi channel sống là data đầy đủ. |
| Waiting Agent | Current authorized REST status WAITING_AGENT | Thông báo chờ trung thực, Guest vẫn gửi theo S3; không hứa có Staff online/ETA. |
| Agent Active | Current metadata AGENT_ACTIVE | Guest thấy đang có người hỗ trợ; Staff reply chỉ khi server assignedToMe và REST auth guard; không suy ra Admin reply. |
| Authentication Required | Invalid/expired/revoked credential đã xác định | Stop old retry/delivery, user re-auth/session mới chủ động; không chuyển history sở hữu sang identity mới. |

### 20.3. Compatibility Matrix với archive, không sửa code

| Existing behavior / evidence S9 | Expected behavior | Mismatch | Impact | Proposed action | Owner |
| --- | --- | --- | --- | --- | --- |
| constants.ts topic `/topic/conversation.` + UUID | Exact user destination §6, server recipient/delivery ACL | Public routing convention khác | Không được dùng client filter như security | Review/migrate adapter khi BE-36; deny old topic | Dũng/Trí Anh |
| api/types.ts SenderType GUEST/BOT/AGENT/SYSTEM | CUSTOMER/BOT/STAFF/SYSTEM từ S4/SQL | Wire enum mismatch | Render/logic sender sai | Map nhãn UI riêng, đổi DTO sau review; không rename DB | Trí Anh |
| Message seq/nextSeq number; dedup.ts subtract/giữ duplicate có seq cao hơn | Decimal string candidate/BigInt + conflict detection | Precision/integrity mismatch D03-02 | BIGINT vượt safe integer, che corrupt payload | Review string profile, numeric compare, quarantine conflicts | Dũng/Trí Anh |
| useChatWidget.ts merge/ACK dùng maxSeq làm lastSeenSeq | REST-confirmed cursor, observedMax riêng | Event12 có thể làm bỏ11 | Missing durable message khi reconnect | §14/15 algorithm; test latch out-of-order | Trí Anh/Dương |
| Saved cursor trong sessionStorage nhưng message list chỉ memory | Cursor/cache consistency hoặc reload from0 | Refresh không có các tin trước cursor | History thiếu sau reload | Rebuild history hoặc atomically cache data+cursor theo policy | Trí Anh |
| useChatConnection.ts connected callback trước subscribe, backfill trigger chỉ disconnected→connected | SUBSCRIBING/SYNCING, no receipt guarantee, periodic sync | Race window/missing reconnect transition | Có thể không backfill sau connecting→connected | State machine/generation §12–16 | Trí Anh |
| chatConnection.ts nhiều error/close callbacks schedule setTimeout riêng, no jitter/budget, ERROR retry chung | One scheduler, error class, jitter/budget, stop auth errors | Storm/infinite invalid-credential retry | Backend/client load, unusable auth UI | §16/17; no blind retry1008 | Trí Anh |
| useChatWidget.ts state event CONVERSATION_STATUS_CHANGED áp event.status trực tiếp | CONVERSATION_STATE_INVALIDATED→GET B-03 | Event naming/ordering mismatch | Old state overwrite Agent state | Candidate invalidation review; no direct status event baseline | Dũng/Trí Anh |
| WS thiếu createdAt/clientMessageId; hook lấy thời gian now, gán key=messageId; pending seq+0.5 | §9 DTO và pending riêng | Correlation/timestamp fabrication | Duplicate optimistic row/wrong time | Extended payload Proposed review; không fake persisted fields | Dũng/Trí Anh |
| auth.api/types/login Bearer token/name; Staff history shared client phân loại Guest | Cookie/me/CSRF Proposed; role-specific request transport | Auth profile mismatch BE-02/03 | Wrong principal/credential leakage | Review existing D02/D03, không tự chọn JWT | Dũng/Trí Anh |
| constants max text2000, candidate S4 raw4000; console logs raw STOMP frame/body | Agreed input cap, safe cap bytes + redacted diagnostics | Validation/privacy mismatch | Inconsistent limit, log PII/credentials | Review D03-03/RT-D13, remove raw logs trong implementation task | Trí Anh/Dũng |
| StaffDashboard.tsx mới là placeholder “sẽ xây dựng ở Bước 3”; api/staff.api.ts có wrappers queue/claim/history nhưng chưa có UI realtime | DST-03 dirty refresh + claim rồi subscribe private c | Dashboard integration chưa hiện thực/đối chiếu live | Chưa có bằng chứng UI queue/Staff stream hoạt động | Implement sau duyệt; không gọi API wrapper là feature đã PASS | Trí Anh/Dũng |

Các mismatch là bằng chứng từ tree archive, không khẳng định working tree FE hiện tại có cùng lỗi. Không chạy React tests hoặc sửa React ở BE-05.

## 21. Contract and Integration Test Scenarios

**50 scenarios, 7 groups, tất cả NOT RUN.** Preconditions “valid profile” là test setup theo candidate đã cấu hình/được duyệt khi triển khai, không nói hiện đã có service hoặc approval. A Authentication, B Authorization, C Persistence/Publication, D Message Consistency, E Reconnect/Synchronization, F State/Concurrency, G Security/Resilience. Test harness phải capture DB count/state/seq, REST request/response, destination+connection và frames đã qua outbound guard; không log credential/content thật. Actor A/B và message text đều synthetic.

Mỗi dòng có đủ oracle server/client/DB; dấu “DB unchanged” là không có business mutation từ WS, không cấm runtime session/log kỹ thuật. Test callback race dùng latch/clock có kiểm soát, không dựa vào sleep ngẫu nhiên. Implement task chỉ là nơi chuyển kịch bản thành test sau này.

| Test ID | Related Requirement ID | Category | Preconditions | Input | Execution steps | Expected server behavior | Expected client behavior | Expected database state | Pass criteria | Implementation task | Execution status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| WS-TC-01 | FR-01, BR-CT-07, NFR-05 | A/Auth Guest | Guest owner valid, CSRF/Origin profile configured | Correct CONNECT/header/cookie context | Bootstrap CSRF; Upgrade; CONNECT; subscribe own c | CONNECTED after verify; authorized subscriptions only | SUBSCRIBING→SYNCING→CONNECTED sau REST round | No business write | Identity=session row thật; no data before auth, own rows only | BE-14/36/39 | NOT RUN |
| WS-TC-02 | FR-11/12, BR-07 | A/Auth STAFF | Active STAFF logged in, assigned c | Session cookie + CSRF CONNECT | Login/bootstrap; connect; subscribe c | Role/account/assignment checked; CONNECTED | Sync state/history, không Guest header | State/assignee unchanged | Staff ID từ server, nhận c mình, không scope khác | BE-27/36/39 | NOT RUN |
| WS-TC-03 | FR-01, BR-CT-07 | A/Missing auth | No Guest verifier/no Staff login | CONNECT without identity | Open allowed-origin transport; CONNECT; try SUBSCRIBE | ERROR UNAUTHENTICATED + close; no private frame | AUTH_REQUIRED, no automatic history migration | Unchanged | No principal business access/no MESSAGE; HTTP101 không là auth success | BE-36/39 | NOT RUN |
| WS-TC-04 | BR-07, BR-CT-07 | A/Invalid auth | Valid Staff cookie may be present | Invalid Guest Authorization, forged role/header | CONNECT invalid Guest + cookie; attempt queue | Fail Guest auth, no Staff fallback/role trust | Stop credential retry | Unchanged | Zero private/queue payload, ERROR generic | BE-14/27/36/39 | NOT RUN |
| WS-TC-05 | FR-01, BR-CT-07 | A/Expired auth | Guest expiry at known test clock | CONNECT at now>=expires_at | Advance clock; connect/subscribe | Reject SESSION_EXPIRED; no private delivery | AUTH_REQUIRED, no old-token loop | History/state retained | Boundary now=expiry rejected, no conversation CLOSED side effect | BE-14/36/39 | NOT RUN |
| WS-TC-06 | BR-07, BR-CT-07, NFR-05 | A/Live revoke | Two valid Guest tabs/socket bindings, frame paused before final guard | Revoke binding using approved test mechanism | Subscribe; hold queued frame; revoke; release; attempt more | Invalidate both old bindings/drop pending unauthorized frames; close | Stop old credential/delivery; re-auth required | Revoke authority updated; history/state unchanged | No post-revoke unauthorized frame passes guard; both tabs stop | BE-14/36/37/39 | NOT RUN |
| WS-TC-07 | BR-07, BR-CT-07 | B/Owner subscribe | Valid Guest owner c | DST-01/02(c) literal | CONNECT; subscribe both; commit allowed message/state trigger | Accept scoped subscriptions/current recipients | Receive own message; state dirty→REST | Only trigger's approved business writes | Payload c matches owner; no other c data | BE-36/37/39 | NOT RUN |
| WS-TC-08 | BR-07, BR-CT-07, NFR-05 | B/Cross Guest | Guest A valid, cB belongs B | DST-01/02(cB) including guessed UUID | Subscribe cB; trigger message B; compare missing c denial | Generic FORBIDDEN close, no cB subscription/payload | Stop scope, không đọc B qua REST | No WS mutation | Zero B bytes to A, denial không leak existence/private fields | BE-36/39 | NOT RUN |
| WS-TC-09 | FR-12, BR-07 | B/Assigned STAFF | Active Staff A assigned c | DST-01/02(c) | Connect/subscribe; send authorized CUSTOMER/STAFF | Current read(c) permits only A and owner | Merge message/state via current contract | Trigger rows only | Assigned stream works; wire sender STAFF/CUSTOMER correct | BE-31/36/37/39 | NOT RUN |
| WS-TC-10 | FR-11/12, BR-07 | B/Unassigned STAFF | Active Staff B not assigned c | Subscribe private c before claim | CONNECT; subscribe c; trigger c activity | Reject stream, queue metadata permission separate | No private history; queue can work on valid new connection | No message/state changes from denied frame | No content/assignee of c leaks to B | BE-36/39 | NOT RUN |
| WS-TC-11 | BR-07, BR-CT-07, NFR-05 | B/Assignment lost | Staff A subscribed c, outbound paused | Authority loses A assignment in controlled fixture, no new reassign API | Hold delivery; change authority/invalidate; release; publish new row | Old scope entry dropped by final guard; no private last notice | Stop c refresh/subscription, giữ queue nếu có quyền | Authority change only; WS không tự reassign | No unauthorized queued/new content to A after effective loss | BE-30/36/37/39 | NOT RUN |
| WS-TC-12 | BR-07, NFR-05 | B/Guest queue | Guest authenticated | DST-03 | Subscribe staff-events; trigger queue change | Deny, no queue invalidation/data | Stop invalid subscription | Unchanged | No queue event to Guest, not even counts | BE-36/39 | NOT RUN |
| WS-TC-13 | BR-CT-07, NFR-05 | B/Destination bypass | Authenticated actor | Unknown, wildcard, /queue physical, /user/other paths | Try each variant including encoded slash/suffix | Exact allowlist reject before broker subscription | Config error, no retry same path | Unchanged | No wildcard/physical bypass or cross-connection payload | BE-36/39 | NOT RUN |
| WS-TC-14 | FR-02, BR-07 | B/Forbidden SEND | Valid connected Guest/Staff | SEND /app/chat, /queue, /topic, /user | Send synthetic chat frame; inspect DB/ML/event capture | FORBIDDEN close before app/broker effect | Use REST instead | Zero new message/seq/ML job | No destination accepts client chat SEND | BE-36/39 | NOT RUN |
| WS-TC-15 | FR-12, BR-CT-07 | B/Sender spoof | Guest valid, c owned | SEND senderType BOT/STAFF; REST body extra senderType/role | Try STOMP; then invalid REST body; inspect attribution | WS deny; REST validation/ACL follows S4, never trusts sender | No fake persisted row | No spoofed message/staff attribution | Zero BOT/STAFF row from Guest-supplied sender; safe error | BE-15/31/36/39 | NOT RUN |
| WS-TC-16 | BR-07, BR-CT-07 | B/Admin boundary | Admin valid; test policy lacks approved realtime scope c | SUBSCRIBE c and arbitrary private paths | CONNECT as Admin; attempt c; separately test allowed queue | Deny ungranted c, no wildcard privilege; queue only if granted | No private c stream or implicit Staff reply | Unchanged | Admin login does not imply all private realtime scope | BE-27/36/39 | NOT RUN |
| WS-TC-17 | FR-02/03, NFR-01 | C/CUSTOMER commit | Owner token valid, live subscription | REST MessageInput K/content | POST; capture commit/ACK/frame; GET history | Row/seq commit then ACK/publication; no wait for inference | One persisted message, REST cursor only after scan | One CUSTOMER, seq increment once | Frame data equals DB/REST; no precommit MESSAGE; no benchmark PASS claim | BE-15/37/39 | NOT RUN |
| WS-TC-18 | FR-09, BR-05 | C/BOT commit | BOT_ACTIVE, eligible Decision Engine result, no duplicate | Controlled valid Bot action | Commit Bot final tx; capture publication/history | Publish BOT only after accepted transaction commit | Correct c/content/replyTo/order | One valid BOT/seq, prediction/action policy S5 | Event projection equals saved row, no raw ML payload | BE-25/37/39 | NOT RUN |
| WS-TC-19 | FR-12, BR-07 | C/STAFF commit | AGENT_ACTIVE assigned active A | Staff REST MessageInput | POST cookie+CSRF; capture DB/ACK/frame | Infer STAFF/A, commit seq then notify authorized recipients | Guest/A merge one persisted row | One STAFF with correct staff FK | No data to unassigned B, saved before publication | BE-31/37/39 | NOT RUN |
| WS-TC-20 | FR-03/09, BR-CT-04 | C/Rollback | Publisher spy/latch, transaction can fail | Forced insert/constraint failure | Stage message event; force rollback; drain aftercommit handlers | No MESSAGE_CREATED/state event for failed write | No phantom message; REST error remains distinct | No new row/counter/state from rolled-back tx | Zero business notification for rollback | BE-15/37/39 | NOT RUN |
| WS-TC-21 | FR-02/04, NFR-04/07 | C/Publish fails | Valid message send, WS delivery fault injector | Fail publish after COMMIT | Commit REST; fail publisher with socket still live; reconcile | Preserve row/ACK, log sanitized publication category | Sent/Persisted; recover via REST, no new-key resend | Committed CUSTOMER retained | History recovers same ID/seq despite no notification | BE-37/38/39 | NOT RUN |
| WS-TC-22 | FR-03/04, NFR-04 | C/Crash window | Controlled latch after DB commit before publish | Process termination/restart | POST; kill after commit; restart; re-auth if needed; history | No pretend durable listener replay; history available with valid auth | Reconnect/sync/re-auth as required | Exactly committed row/counter survives | Same row recovered; no false assertion zero side effects from missing ACK | BE-37/38/39 | NOT RUN |
| WS-TC-23 | FR-17, BR-06 | D/Duplicate event | One persisted row m | Same WS body repeated3 times | Deliver duplicate; merge; inspect UI/cursor | No extra business mutation from notification | One row by messageId | One row unchanged | No duplicate UI, cursor not max-event advanced | BE-38/39 | NOT RUN |
| WS-TC-24 | FR-02/17, BR-CT-05, NFR-09 | D/ACK vs WS | Pending K, same saved row returned both channels | Two orders ACK→WS and WS→ACK | Delay each channel; replay both; retry uncertain ACK with K | Same server ID/key/seq from S4 | Pending replaced once; late callback cannot mark persisted failed | One row/one seq for K | Both orders render once with original content/time/correlation | BE-16/37/38/39 | NOT RUN |
| WS-TC-25 | FR-03/04, NFR-04 | D/Out of order | REST-safe cursor10 | WS12 before WS11 | Deliver12; inspect cursor; run after10; then11 duplicate | History ASC includes committed rows | Sort numeric; cursor stays10 before REST | Existing rows11/12 unchanged | Request after10, not after12; no lost11 | BE-17/38/39 | NOT RUN |
| WS-TC-26 | FR-03/17, BR-06 | D/Same content | Two valid sends distinct keys/IDs | Same text, possibly same timestamp | Commit/deliver both | Two rows allowed | Keep both, dedup by ID only | Two legitimate rows with distinct seq | Neither text nor timestamp collapses rows | BE-15/38/39 | NOT RUN |
| WS-TC-27 | FR-03, NFR-04 | D/ID conflict | Cached/REST-authoritative m | Same ID different content/seq/sender | Inject conflicting event; reread history | REST remains authoritative, no event-driven write | Flag/quarantine conflict, do not pick higher seq blindly | Unchanged valid row | No cursor advance through invalid page, conflict recorded without raw content | BE-38/39 | NOT RUN |
| WS-TC-28 | FR-03, NFR-04 | D/Seq collision | Valid row m in c | Another ID with same c/seq | Inject collision; repeat with faulty REST stub | Real DB unique must reject conflicting insert; faulty response reported | Quarantine, rescan; pause if authority still conflicts | Unique constraint prevents real duplicate seq | Client never silently drops one ID or claims synced corrupt page | BE-15/17/38/39 | NOT RUN |
| WS-TC-29 | FR-17, BR-06, BR-CT-05, NFR-03 | D/REST idempotency | Valid sender and state | Same K/P sequential+concurrent; then K/P2 | Send twice and parallel retry; inspect ACK/DB; send modified content | 201 then replay200 same ID/seq; mismatch409; no extra ML/event logic | Merge one row, keep original K/content on uncertain retry | One row/counter increment for K; original row not overwritten | No duplicate UI/DB/effect, no 5xx from unmanaged unique race | BE-16/20/38/39 | NOT RUN |
| WS-TC-30 | FR-04, NFR-09 | E/Disconnect midstream | Connected with cache+safe cursor | Drop socket during MESSAGE | Close/drop; keep REST accessible; inspect UI then reconnect | Cleanup socket only, no state mutation | Disconnected/Reconnecting, data/cursor retained, REST send can persist | Conversation/assignee unchanged by disconnect | No CLOSED/failed-send inference from socket close alone | BE-36/38/39 | NOT RUN |
| WS-TC-31 | FR-04, NFR-04 | E/Backfill | Safe cursor10 with complete cache, offline commits11–13 | Reconnect current credential | CONNECT/SUBSCRIBE/buffer; GET after10; merge | ACL each read, ASC rows/nextSeq/hasMore S4 | Recover all missing IDs once, refresh state | Rows retained, no duplicate insert | Cursor only REST progress, data matches DB after recovery | BE-17/38/39 | NOT RUN |
| WS-TC-32 | FR-04, NFR-04 | E/Multiple pages | More rows than pageSize and round budget | History pages and hasMore true | Read successive nextSeq, yield at5pages/time budget, resume | Correct exclusive cursor/no repeated page mutation | SYNCING while backlog known, bounded work, continue next round | Read-only | Complete finite backlog eventually recovered; no skip/infinite tight loop | BE-17/38/39 | NOT RUN |
| WS-TC-33 | FR-04, NFR-04 | E/Event during backfill | Page response paused, buffer enabled | New WS row also returned in next REST page | Hold read; deliver WS; release pages; overflow variant | History still authorized ASC | Union by ID, cursor from page only; overflow rescan safe cursor | Only original committed rows | No duplicate/lost row or buffer cursor jump | BE-38/39 | NOT RUN |
| WS-TC-34 | FR-04, NFR-04 | E/Initial sync race | Subscription processing delayed, no receipt support | Commit between read snapshot/effective sub | Send SUBSCRIBE; delay registry; REST read; commit; activate sub; timer reconciliation | No fake receipt/READY guarantee; row available via REST | Missed event recovered later from REST cursor; initial status limitations honest | Committed row exists | No permanent loss while auth/REST/reconciliation continue; do not claim absolute race elimination | BE-36/38/39 | NOT RUN |
| WS-TC-35 | FR-01/04, BR-CT-07 | E/Expired reconnect | Saved complete cache, credential expired | Reconnect + protected history | Close; advance clock; reconnect/GET | Reject expired, no private delivery | AUTH_REQUIRED; stop retries/old scope, no history transfer | Old conversation remains unchanged | No old-token loop or new-session ownership reassignment | BE-14/36/38/39 | NOT RUN |
| WS-TC-36 | BR-07, BR-CT-07 | E/Lost scope reconnect | Staff previously read c, now lacks assignment | Reconnect subscribe + REST backfill c | Change test authority; reconnect; GET with current session | Deny current scope at sub and each read, generic WS; HTTP per S4 | Stop c, no next-page requests/new data; queue only if still permitted | No unauthorized mutation | Neither cached permission nor cursor grants continued access | BE-36/38/39 | NOT RUN |
| WS-TC-37 | FR-04, NFR-04/09 | E/REST transient | SYNCING with safe cursor10 | Page network/503/429 after prior page succeeded | Fail page; recover; retry within budget | Standard S4 errors, no false page response | Keep completed cursor/data, show stale/syncing, retry bounded | Read-only | No advance for failed page/no data reset; same cursor resumed | BE-17/38/39 | NOT RUN |
| WS-TC-38 | FR-04, NFR-05 | E/Heartbeat timeout | Negotiated candidate heartbeat, controllable clock | No traffic beyond tolerance | Suspend heartbeat/traffic; trigger timeout; run both error+close callbacks | Close stale session/cleanup | Exactly one recovery loop, nonzero jitter/backoff/budget | Unchanged business state | No reconnect storm, no auth TTL extension | BE-36/38/39 | NOT RUN |
| WS-TC-39 | FR-04, NFR-04 | E/Connected missing event | Socket/heartbeat healthy, safe cursor known | Commit message but suppress publish | Drop only notification; keep socket open; wait periodic/focus trigger | Durable row/history/state remain accessible | Reconcile despite CONNECTED, recover missing row once | Row exists unchanged | Recovery does not require disconnect or a later seq event | BE-37/38/39 | NOT RUN |
| WS-TC-40 | FR-10, BR-03, BR-CT-03, NFR-09 | F/Handoff | BOT_ACTIVE owner, authorized queue readers | Guest request or valid Decision Engine handoff | REST/worker handoff; capture commit and both invalidations; refresh | WAITING_AGENT/REQUESTED atomic; notify after commit only | Guest state via B-03, queue via D-01; honest waiting | State waiting, assigneeNULL, one REQUESTED | No score-based bypass/duplicate notice on replay; no uncommitted state | BE-28/37/38/39 | NOT RUN |
| WS-TC-41 | FR-11/12, BR-07 | F/Claim state | WAITING_AGENT, A permitted to claim | Claim REST | POST claim; capture ACK/state+queue invalidation; subscribe after success | Atomic AGENT_ACTIVE/A/CLAIMED; current recipients only | Owner refresh shows Agent, A assignedToMe; B only queue refresh | One assignee/audit transition | No private payload to B before claim or from queue notification | BE-30/36/37/38/39 | NOT RUN |
| WS-TC-42 | FR-11, BR-CT-04 | F/Concurrent claim | WAITING_AGENT, two active STAFF | Simultaneous claim A/B | Synchronize requests at guard; release; inspect DB/events | Exactly one200/winner and one409/loser; no loser successful event | Winner loads c, loser refresh queue only | One assignee/CLAIMED | No double claim, no raw chat delivered to loser | BE-30/37/39 | NOT RUN |
| WS-TC-43 | FR-09/19, BR-05, BR-CT-04/06, NFR-07 | F/Late ML | CUSTOMER committed, predict held | Handoff/claim then ML success or timeout | Start predict; commit claim; release result/failure; inspect DB/frames | Final guard skips Bot and fallback state rollback; no new BOT publication | Refresh current Agent state/history, CUSTOMER still present | No BOT/extra seq after claim, assignment retained | No Bot insert/event or AGENT_ACTIVE→WAITING regression from late worker | BE-20/25/26/37/39 | NOT RUN |
| WS-TC-44 | FR-13, BR-08 | F/CLOSED boundary | CLOSED fixture, owner/Staff history policy explicit | New send/claim/reopen attempt, disconnect | Try permitted-scope invalid action; disconnect/reconnect read | Reject new mutations, no notification for rejected action | Display current CLOSED if authorized, no automatic reopen/new owner | No new message/state/audit for rejection | Terminal invariant holds; no P1 close API implemented by this task | BE-15/30/36/39 | NOT RUN |
| WS-TC-45 | FR-10/11, BR-07 | F/State out of order | Old B-03 request paused, newer transition/ACK occurred | Duplicate/reordered invalidations, stale GET response | Start GET; commit claim; mark generation dirty; release old; do next GET | Return snapshots only, no fake stateRevision | Ignore obsolete response, serialized latest refresh, no event.status apply | Only valid transition changes DB | UI not overwritten by old generation, sequenceNo never treated as state version | BE-38/39 | NOT RUN |
| WS-TC-46 | NFR-05, BR-CT-07 | G/Origin | Valid cookie/token but disallowed Origin | Public cross-origin WS request, missing/null Origin variant | Attempt upgrade; allowed-origin bad-CSRF variant | Reject Origin before101; CSRF failure after upgrade no sub | Configuration/auth recovery classification, no blind retry | No business write | No wildcard/Origin-only authentication; no cookie hijack private frame | BE-36/39 | NOT RUN |
| WS-TC-47 | NFR-05 | G/Malformed frame | Parser limits configured | Bad STOMP length/header/UTF-8/duplicate auth | Deliver malformed and fragmented variants | Bounded reject, safe ERROR/1002 where possible; no app side effects | Pause protocol error, no raw console frame | Unchanged | Parser bounded; no header injection or credential fallback | BE-36/39 | NOT RUN |
| WS-TC-48 | NFR-05, FR-02 | G/Size cap | Approved cap candidate, near-max text data synthetic | Cap-1/cap/cap+1 total bytes, fragments, escaped Unicode | Serialize max text; test boundaries inbound/outbound handler | Under-cap valid allowed; oversized reject1009, no truncate/alloc leak | Safe error/reconcile, no retry changed content under same key | No unauthorized writes | Cap includes assembled frame; valid4000-scalar candidate not blocked by too-small frame limit | BE-36/37/39 | NOT RUN |
| WS-TC-49 | NFR-05/04 | G/Rate/resource limits | Configured candidate identity/IP/sub/frame/queue limits | Limit+1 connections/subscriptions, churn/burst/slow consumer | Exceed each bucket; pause consumer; inspect recovery timers/memory | Bounded reject/close + cleanup, no ACL bypass | Backoff budget, no zero-delay storm, REST rescan after overflow | Business data retained | Limits enforce at intended scope, no unbounded memory or duplicate scheduler | BE-36/38/39 | NOT RUN |
| WS-TC-50 | FR-18, BR-10, BR-CT-08, NFR-06/08 | G/Leakage | Synthetic sentinel credentials/PII/content in test harness only | Auth errors, invalid sub, malformed body, publish fail, text with HTML | Exercise errors/events/logs/default client console and text rendering; scan captures | Only allowlisted fields/IDs/code/size, no credential/hash/SQL/trace/raw content logs | Safe text rendering, no raw frame/token console output | No automatic training_examples insertion/export | No sentinel secret outside required auth boundary; no sensitive event/error/log field; no script execution | BE-36/37/39/41 + FE | NOT RUN |

Các NFR benchmark/resetup/privacy deletion rộng hơn không được coi là đã kiểm bởi bảng này. G1 gate chỉ bàn giao test design; BE-39 phải chạy và lưu actual results/environment khi implementation có thật.

## 22. Decision Log and Open Questions

Current status nói về quyết định, không runtime PASS. RT-C là baseline đã có nguồn; RT-D là lựa chọn mới/thiếu thông tin cần duyệt. PROPOSED vẫn chưa được phê duyệt; PENDING cần thông tin hoặc thống nhất trước integration. Tất cả 16 RT-D cần Dũng/Trí Anh review, không có evidence owner sign-off trong repository hiện tại. Không sao chép Pending ML threshold/FAQ không liên quan thành quyết định WS.

| Decision ID | Decision topic | Source | Current status | Proposed solution | Reason | Alternatives nếu cần | Owner | Affected tasks | Impact if unresolved / blocker | Verification evidence required |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| RT-C01 | REST send / PostgreSQL authority | S1 §5.2/6.3/8.3, S3/S4 | CONFIRMED | WS notification only, no client SEND | Durable/idempotent history | Không thêm flow mới | Dũng/Trí Anh | BE-15/16/17/36–39 | Invariant bắt buộc, không được bypass | DB/ACK/history/frame evidence BE-39 |
| RT-C02 | Commit before publication | S1 §8.3, S3 I-08, S5 | CONFIRMED | Chỉ saved message/state sau commit | Không phantom message | Không publish trước tx | Dũng | BE-25/31/37 | Invariant bắt buộc | Rollback/fail-publish/crash tests |
| RT-C03 | Current credential/resource ACL | S1 BR-07/BR-CT-07, S3 A-20–25/I-13 | CONFIRMED | CONNECT/SUBSCRIBE/delivery guards, deny default | UUID/role client không là quyền | Không public topic/private content | Dũng | BE-14/27/36/39 | Security gate bắt buộc | Guest A/B, Staff assignment, revoke tests |
| RT-C04 | No exactly-once; no P1 activation | S1 §6.3/4, S3/S4/S5 | CONFIRMED | Dedup/backfill; close/return policy giữ P1 | Transport có thể mất/trùng | Outbox/broker ngoài scope | Dũng/nhóm | BE-37/38/46 | Không hạ P0 WS hoặc bật P1 | Contract + integration evidence đúng giới hạn |
| RT-D01 | Endpoint/protocol/stack binding | S1 §8.3, S3 §3.5, S6 | PROPOSED | /ws/chat native STOMP1.2, public WSS, no SockJS | Nhất quán baseline, giảm công nghệ | Không chọn phiên bản từ docs online | Dũng/Trí Anh | BE-06/36 | Không blocker tài liệu; phải duyệt URL/stack trước configuration | G1 tech baseline và handshake test |
| RT-D02 | Credential transport/identity/Admin scope | S3 D02-01/04/06/08, S4 C-* | PENDING | Guest native Authorization; Staff/Admin cookie; one identity; explicit Admin stream grant | Browser constraints, không role hierarchy | JWT/cơ chế khác chỉ sau review ngoài draft | Dũng/Trí Anh | BE-06/12/14/27/36 | Chặn integration auth khi chưa chốt; không bật Admin private stream chưa scope | Approved auth matrix + dual-credential/Admin negative tests |
| RT-D03 | Cookie/CSRF bootstrap | S3 D02-04/07, S4 C-01 | PENDING | Uniform CONNECT CSRF từ existing bootstrap/session context; Guest identity riêng | Giữ CSWSH guard, không global disable | Khác profile phải review, không tự exemption | Dũng/Trí Anh | BE-06/27/36 | Chặn cookie integration/config auth; không blocker draft | Session rotation, Guest+cookie, CSRF/order tests trên chosen stack |
| RT-D04 | User destination naming/routing principal | S3 A-21–24, S9 | PROPOSED | Ba paths §6, per-connection routing name + registry current ACL | Tách scope, tránh stale-tab fanout | Không thêm naming strategy song song | Dũng/Trí Anh | BE-36–39 | FE archive cần đổi adapter sau duyệt | User/physical mapping, multi-tab isolation tests |
| RT-D05 | Broker strategy | S1 architecture, Spring docs | PROPOSED | Simple broker single instance; không ack/receipt/durable queue | Đủ notification demo, ít vận hành | External broker ngoài MVP | Dũng | BE-06/36/37 | Chặn lựa chọn dependency/config nếu chưa duyệt; không blocker thiết kế | Stack/version decision, restart/heartbeat/unsupported-command tests |
| RT-D06 | Subscription acknowledgement | Spring simple broker limits, S6 BE-38 | PENDING | Không receipt/READY; subscription intent + REST periodic reconciliation | Không tạo guarantee broker không có | Custom ack chỉ khi duyệt thay contract sau, không baseline | Dũng/Trí Anh | BE-36/38/39 | Phải thống nhất eventual sync semantics, không gọi race eliminated | Delayed-subscription + missed-publish test WS-TC-34/39 |
| RT-D07 | Expiry/revoke/assignment delivery boundary | S3 §3.5/4.2/RC-07/08 | PENDING | Timer + current guards + per-connection queued invalidation/serialization §7 | Không dữ liệu tới scope đã mất | Không coi periodic sweep là đủ | Dũng, Trí Anh UX | BE-14/27/30/36/37/39 | Implementation security gate; unresolved mechanism không được bật sensitive stream | Latch trước final outbound guard, expiry/multi-tab/revoke tests; documented effective point |
| RT-D08 | Event/Message fields and seq type | S1 sample, S4 Message/D03-02/03, S9 | PENDING | EVT-01 Message+type; clientMessageId/replyTo/time thật, decimal seq string | Optimistic merge và JavaScript precision | Number chỉ nếu nguồn đổi sau review, không tự sửa S4 | Dũng/Trí Anh | BE-06 DTO planning/15/17/37/38 | Chặn DTO/FE integration; không blocker draft | Signed field/type decision, schema/examples/BigInt boundaries |
| RT-D09 | State event and REST support | S3 transitions, S4 B-03 Proposed, S7 no revision | PENDING | EVT-02 invalidation-only→existing B-03; local generations | Không state regression từ event cũ, không fake revision | Revision/schema change ngoài scope | Dũng/Trí Anh | BE-17/28/30/37/38 | State sync cần B-03 được duyệt/implemented; không tự thêm endpoint | Reordered event/GET/mutation tests, role projection review |
| RT-D10 | Connection/recovery/heartbeat/sync budgets | S1 FR-04/NFR-04/09, S9 | PROPOSED | §12–16 values; one scheduler, bounded rounds, focus/periodic reconcile | Recovery kể cả connected nhưng publish mất | Không polling replacement/zero-delay reconnect | Dũng/Trí Anh | BE-36/38/39 | Tuning chưa là benchmark; needs agreed UI states before integration | Browser background/offline/budget/latency/load evidence |
| RT-D11 | ERROR payload/close mapping | S1 §8.4, S3 §9, S4 Error | PROPOSED | Existing error shape/code subset, ERROR+close; no app error queue | Phân biệt HTTP/STOMP/transport | Không code chính thức mới | Dũng/Trí Anh | BE-36/39 | Client cần cùng error classification | Captured safe ERROR/close/no-body network failures |
| RT-D12 | Allowed Origins/public deployment | S1 NFR-05, S3 D02-07 | PENDING | Exact origins, same-origin/proxy preferred, WSS/HTTPS | Browser cookie/CSRF/CSWSH | Không wildcard/null production origins | Dũng/Trí Anh | BE-06 config/36/39 | Chặn public deployment; không blocker tài liệu local draft | Approved origins/TLS/proxy trust + WS-TC-46 |
| RT-D13 | Frame/connection/sub/rate/queue limits | S1 NFR-05, S4 D03-03, S9 | PENDING | Candidate §18.2, cap actual encoded bytes and fragments | Bounded resources, không mâu thuẫn4000 scalars | Tune qua evidence, không thêm broker | Dũng/Trí Anh/Dương QA | BE-36/38/39 | Chặn freeze limits, không capacity claim | Max Unicode serialization/limits/slow-consumer/NAT tests |
| RT-D14 | Staff queue notification scope | S1 FR-11, S3 A-07/24, S4 D-01 | PROPOSED | EVT-03 type-only, current queue permission→REST refresh | Consumer dashboard rõ, không raw chat broadcast | Không queue count/history payload chưa yêu cầu | Dũng/Trí Anh | BE-29/30/37/38 | Cần FE review, claim vẫn dựa REST/current guard | Guest deny, queue offset shift, claim winner/loser tests |
| RT-D15 | Backfill pagination/cursor prerequisites | S4 B-02/D03-04, S7 sequence design | PENDING | nextSeq/hasMore unchanged, page50/max100 candidate, safe cursor + serialized commit invariant | Không skip missing/late lower seq, không loop vô hạn | Không thêm snapshot endpoint/upper-bound query | Dũng/Trí Anh | BE-15/17/38/39 | Backend cursor correctness là gate trước recovery claim | Concurrent seq commit/read, multi-page, empty page/cache reload tests |
| RT-D16 | Log/retention/privacy cleanup | S1 BR-10/BR-CT-08/NFR-06/08, S3 | PENDING | Minimal IDs/code/size, no raw credential/content; retention policy riêng | Correlation không biến chat/log thành training data | Không tạo export/deletion endpoint trong BE-05 | Dũng/Dương/Trí Anh | BE-36/39/41 | Non-blocker tài liệu; policy cần chốt trước thu thập dữ liệu thật | Sentinel redaction/client console scan + agreed retention |

Các RT-D là dependency cho implementation/review, không quyền tự làm BE-06/36–39. Khi owner duyệt khác candidate, cập nhật contract qua task được yêu cầu; không sửa S2–S5 trong BE-05. Chưa có blocker thiếu BE-02/03: nguồn đủ để xây draft an toàn, quyền chưa chốt được fail-closed.

## 23. Acceptance Checklist

### 23.1. AC-01 đến AC-40 — đánh giá deliverable, không runtime nghiệm thu

PASS bên dưới nghĩa có nội dung/bằng chứng tĩnh tương ứng. Không đồng nghĩa owner approved hoặc application tests PASS. AC-40 chỉ được chốt PASS ở **bản commit bàn giao** sau Git gate §23.4; working draft trước commit chưa hoàn tất gate đó. Hash/link thực tế báo trong handover cuối, tránh hash tự tham chiếu trong file.

| Acceptance Criterion | Result | Evidence / giới hạn |
| --- | --- | --- |
| AC-01 | PASS | File docs/backend/realtime-contract.md đúng path. |
| AC-02 | PASS | Git scope gate §23.4: chỉ file này; hai DOCX preserved. |
| AC-03 | PASS | §2.2: RTM lấy ID từ S1, có section/scenario/status. |
| AC-04 | PASS | §3: PostgreSQL authority, REST-send/read, WS notifications. |
| AC-05 | PASS | §4: connection/frame contract và frame examples. |
| AC-06 | PASS | §5: Guest/STAFF/ADMIN, browser header/cookie/CSRF Pending. |
| AC-07 | PASS | §6: ba destination logical/private, server/physical phân biệt. |
| AC-08 | PASS | §7.2:9 actor/credential cases và8 action columns, explicit guards. |
| AC-09 | PASS | §7: server owner/current assignment, không UUID/role client. |
| AC-10 | PASS | §5.3/7.3: invalidate binding/queued entries, final guard, race boundary; implementation Pending. |
| AC-11 | PASS | §8:3 events có consumer/trigger/payload/timing/recovery/source/status. |
| AC-12 | PASS | §9: data dictionary + inline JSON Schema. |
| AC-13 | PASS | §9.3: CUSTOMER/BOT/STAFF valid synthetic JSON. |
| AC-14 | PASS | §10: invalidation-only + current REST state refresh. |
| AC-15 | PASS | §10/14: message seq/time không state revision. |
| AC-16 | PASS | §11: after successful COMMIT only. |
| AC-17 | PASS | §11 caseB/WS-TC-20: rollback no business publication. |
| AC-18 | PASS | §11 caseC/D, §16: commit retained, connected/focus/periodic REST recovery. |
| AC-19 | PASS | §13: subscribe intent/buffer/history/merge/known limitations. |
| AC-20 | PASS | §14: reconnect/backfill/pseudocode, exact S4 fields. |
| AC-21 | PASS | §14/15: REST-confirmed cursor, cache consistency, WS12 không skip11. |
| AC-22 | PASS | §15: messageId dedup, pending correlation riêng. |
| AC-23 | PASS | §14/15: numeric ordering + gap/REST reconciliation, no continuity assumption. |
| AC-24 | PASS | §15 cases ACK↔WS và WS-TC-24. |
| AC-25 | PASS | §16: heartbeat negotiation/timeouts/backoff/jitter/budget/auth stop. |
| AC-26 | PASS | §17:18 failure categories, HTTP/STOMP/transport/REST separated. |
| AC-27 | PASS | §18:12 security controls + bounded resource profile Pending. |
| AC-28 | PASS | §19:12 race rows có actors/order/invariant/mitigation/final oracle. |
| AC-29 | PASS | §20: steps/UI behavior/archive compatibility evidence. |
| AC-30 | PASS | §21:WS-TC-01–50 đủ đúng scenarios yêu cầu. |
| AC-31 | PASS | §21:12 columns gồm preconditions/input/steps/server/client/DB/pass criteria/task. |
| AC-32 | PASS | §21 toàn bộ application scenarios NOT RUN, không gọi bảng thiết kế là executed tests. |
| AC-33 | PASS | §22:CONFIRMED/PROPOSED/PENDING rõ nguồn/owner/impact/evidence. |
| AC-34 | PASS | §2.3/5/10/11: giữ S3/S4/S5 confirmed guards; new profile Proposed, Pending không tự duyệt. |
| AC-35 | PASS | Không schema/migration/REST endpoint mới, B-03/C-01 đã có draft S4; §10/14. |
| AC-36 | PASS | Scope diff chỉ Markdown này; không source/member module/DOCX edits. |
| AC-37 | PASS | §1/10/24: no P1/BE-06/BE-36–39 implementation. |
| AC-38 | PASS | §1/4/11/13: no guaranteed/exactly-once/durable broker or false subscription ACK. |
| AC-39 | PASS | §23.2: actual static checks; Mermaid parser/runtime limitations ghi riêng. |
| AC-40 | PASS at committed delivery | §23.4 Git gate; báo cáo cuối kèm commit/hash/URL/push evidence; draft chưa được coi là đã commit. |

### 23.2. Static verification thực tế

Kết quả được cập nhật sau kiểm tra; không dùng acceptance table để thay thực thi validator.

| Check | Actual result |
| --- | --- |
| 24 sections / source IDs / scenario IDs / race IDs / AC IDs | PASS static:24 đúng headings;32 requirement rows (12FR,6BR,6BR-CT,8NFR) có ID trong SRS;50 unique scenarios đủ12 columns và NOT RUN;12RC,40AC,12SEC,18error cases,16RT-D+4RT-C,7findings không trùng ID. |
| Strict JSON, schema, REST projection, negative/boundary variants | PASS static:9 fenced JSON +2 embedded STOMP JSON bodies; JSON Schema2020-12/format checks; Message projection khớp8 fields/required/nullability của S4 cộng type, History examples khớp S4.35 negative Message variants bị reject (gồm upper BIGINT semantic check),6 positive variants (Unicode/seq1/BIGINT_MAX/SYSTEM) hợp lệ;5 raw invalid/non-finite/duplicate-key JSON cases bị reject. Không phải application tests. |
| Markdown/tables/fences/links/encoding / git diff --check / full diff | PASS static:UTF-8, balanced fences/table widths, relative links tồn tại, no trailing whitespace; git diff --check và new-file whitespace check đạt. Full new-file diff được đối chiếu toàn bộ added lines với Markdown, không deleted lines; review tay nội dung §1–24. |
| Scope/source hashes / protected tracked and DOCX content | PASS:16 tracked files trước task giữ nguyên nội dung so Git HEAD (chuẩn hóa EOL khi đối chiếu);7 baseline SHA-256 cho README/BE-01/02/03/OpenAPI/SRS/ZIP và2 byte hashes DOCX root giữ nguyên. Chỉ realtime-contract.md thuộc thay đổi BE-05; không tạo script/fixture/dependency file. |
| Mermaid |5 blocks được review thủ công về participant/state/flow syntax, branches/end và các luồng nghiệp vụ. Automated parse/render NOT RUN:không có mmdc và node không resolve được mermaid hoặc @mermaid-js/mermaid-cli; không cài dependency mới. Không tuyên bố render PASS. |
| Spring/React/SQL/STOMP/runtime/performance | NOT RUN: không có ứng dụng trong task, không mở live socket, không chạy50 integration scenarios. |

### 23.3. Independent technical review pass

Self-review dưới vai Technical Reviewer, không giả một người khác hoặc owner đã duyệt. Năm góc nhìn functional, security, consistency, compatibility và scope. Findings là hazards đã rà và disposition trong thiết kế, không khẳng định đã sửa application bug. Không commit nếu còn CRITICAL/HIGH làm contract không an toàn/không dùng được.

| Finding ID | Description | Severity | Evidence | Impact | Action | Resolution status |
| --- | --- | --- | --- | --- | --- | --- |
| WS-F01 | Giả định SUBSCRIBE sent/receipt là ready sẽ bỏ cửa sổ initial sync | HIGH | Simple broker limitations; §4/13, RC-04 | Row commit có thể không có notification | Baseline không receipt/READY; buffer + periodic/focus REST, nói rõ eventual condition | RESOLVED IN CONTRACT; runtime test NOT RUN |
| WS-F02 | max WS/ACK cursor hoặc saved cursor không còn cache làm mất history | HIGH | Archive useChatWidget; §14/15, RC-03/05 | Skip lower seq/historical messages | Tách safe REST cursor/observedMax, atomically cache hoặc rebuild0, one page reader | RESOLVED IN CONTRACT; BE-15/17/38 evidence vẫn cần |
| WS-F03 | Principal fanout hoặc ACL chỉ tại SUBSCRIBE giữ quyền stale tab/Staff | HIGH | Spring outbound limitation; §5/7, RC-10/11 | Private data leakage | Per-connection routing/binding, final delivery guard+queue invalidation; fail-closed và implementation security gate | RESOLVED AS DESIGN REQUIREMENT; RT-D07 mechanism/evidence Pending, chưa là runtime fix |
| WS-F04 | State notifications/GET response cũ ghi đè current state | MEDIUM | No DB revision, archive status event; §10, RC-12 | UI regression, controls sai | Invalidation-only, serialized GET/local generation, không seq/time revision | RESOLVED IN CONTRACT |
| WS-F05 | Byte cap quá thấp so với4000 scalars/JSON escapes | MEDIUM | S4 MessageContent, §18.2 | Valid text bị reject hoặc parser alloc không bounded | Candidate64KiB + actual-byte/fragment/header validation, values cần đo | RESOLVED IN CONTRACT; cap review Pending |
| WS-F06 | Auth/CSRF/Admin scope/DTO/B-03 và archive adapter chưa được owner thống nhất | MEDIUM | S3/S4 Pending, §20/22 | Chặn implementation integration nếu coi draft là accepted | Giữ Pending, owner Dũng/Trí Anh, deny ungranted scope, handover explicit gates | OPEN — VALID PENDING DECISIONS, không blocker draft |
| WS-F07 | Chưa có evidence Mermaid renderer/parser và live service test | LOW | §23.2 | Chưa xác nhận rendering/runtime | Kiểm công cụ hiện có, syntax review thủ công; không thêm dependency/project code | OPEN — VALIDATION LIMITATION, runtime NOT RUN |

Disposition:0 CRITICAL;3 HIGH được xử lý ở mức contract, không HIGH unresolved trong thiết kế;3 MEDIUM (2 được xử lý ở contract,1 owner Pending);1 LOW về validation tooling/runtime. Chưa có owner acceptance hoặc chứng minh runtime security. Nếu RT-D07 không được triển khai/test đúng thì stream bị chặn theo gate, không hạ rủi ro thực thi bằng lời khẳng định chung.

### 23.4. Git delivery gate

Chỉ stage `docs/backend/realtime-contract.md`, kiểm staged file list/full diff/whitespace; đúng một commit `docs(backend): define WebSocket and STOMP realtime contract`, push origin feature/backend, không amend/force/rebase/merge main. Commit metadata/hash/link và remote equality kiểm thực tế rồi báo trong final output; nếu push bị từ chối giữ local commit và báo blocker, không sửa lịch sử. Hai DOCX untracked phải còn nguyên ngoài commit. Không tạo thêm báo cáo/script/fixture file riêng để ghi validation.

## 24. Implementation Handover

| Task nhận | Contract input phải dùng | Dependencies / gate | Evidence cần cung cấp sau triển khai |
| --- | --- | --- | --- |
| BE-36 WebSocket/STOMP configuration and security | §4–7/16–18: transport, CONNECT, CSRF, destinations, current ACL/revocation/limits | BE-05 review, BE-14/27 identity implementation; RT-D01–07/11–13 được thống nhất | Actual handshake/CONNECT/subscription/physical bypass/multi-tab/revocation tests, chosen stack/config; không khai receipt unsupported. |
| BE-37 After-commit publication | §8–11/19: committed Message DTO, current recipients, no rollback publication | BE-15/25/31/36; RT-D07/08/09/14 | DB+ACK+frame correlation, rollback/publish failure/crash, late ML skip; bounded dispatch và outbound guard. |
| BE-38 Reconnect and REST backfill | §10/12–16/20: safe cursor/cache, buffer, bounded rounds, dedup/state invalidation | BE-17/37 + Trí Anh; B-03/auth/seq/paging profile reviewed | Initial/subscription race, connected missing event, reload cache, multipage/out-of-order/ACK inversion/state response generation tests. |
| BE-39 Real-time security and integration testing | §17–23:50 scenarios,12 races,12 security controls | BE-36–38, Dương QA/Trí Anh; runtime environment và synthetic fixtures trong test task được phép sau này | Actual pass/fail results/logs/environment, schema/ACL/commit evidence và honest performance measures; no fake PASS. |

G1 readiness từ tài liệu hiện có: BE-01–BE-05 có deliverable thiết kế trên feature/backend; document delivery completion không là technical agreement completion. BE-02 còn auth/TTL/CSRF/Admin/close policy; BE-03 còn seq wire/paging/supporting routes/schema profile; BE-04 còn Bảo review predict/threshold/version/error/timeout; BE-05 còn routing/state/recovery/security review Dũng/Trí Anh. Không có biên bản nhóm duyệt toàn G1 hoặc runtime integration evidence nên **không tuyên bố G1 ACCEPTED hoặc implementation đã ready**.

Trước BE-06, nhóm cần chốt tech baseline Java/Spring/PostgreSQL/tooling và deployment model được nguồn README/lộ trình để mở; cơ chế auth/session/CSRF, single-instance/simple broker và module/dependency tối thiểu; DTO wire conventions và canonical SQL source; owner review REST/ML/WS hoặc cơ chế quản lý các Pending có ảnh hưởng. Các vấn đề matching/threshold do owner nghiệp vụ/ML tiếp tục quyết định trước task phụ thuộc, không tự chốt trong WS. BE-06 phụ thuộc “G1 đã chốt tech baseline” theo S6: việc đủ Markdown chưa tự thỏa gate. Task hiện tại dừng ở bàn giao BE-05, không tạo G1 summary file, không khởi tạo project/implementation và không bắt đầu BE-06.
