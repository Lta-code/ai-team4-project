# FP.3 + FP.4 — Acceptance

## A. Baseline

Branch `feature/ai-structured-response`; baseline `07b2a95`, tag `v0.3.0-product-intelligence`. Baseline ancestor verified. FP.3 checkpoint `53a94e3`; mapping hotfix `a710526`; FP.4 checkpoint là commit chứa báo cáo này (Final HEAD ghi trong bàn giao/Git log). Không merge/push/tag mới.

## B. FP.3

Typed public response v1 từ verified ProductEvidence; max3 cards/3 actions; canonical identity, exact pair riêng total, null khác0. JSONB snapshot nullable, text/metadata/sequence cùng transaction, deterministic dedup, AFTER_COMMIT notification. Shared Guest/Customer/Staff DTO; quickReplies string[] tương thích client cũ, thêm quickReplyActions typed. V4 Owner apply + isolated Flyway4/4; chỉ INSERT cột mới, không UPDATE metadata. Mapping insert-only được Owner duyệt và kiểm chứng riêng. Xem report FP.3 để có file/line và change classification.

## C. FP.4

Reuse Card/grid/Quick Reply trong ChatWidget; chuẩn hóa metadata tại Real/Staff boundaries, render snapshot, không re-query catalog/parse text/Mock fallback. Action tự đủ nghĩa và guard BOT_ACTIVE; Staff read-only summary. Không CSS redesign. Full text giữ đúng facts; không tạo greeting sau reload.

## D. Test results và execution budget

| Kiểm tra mới | Kết quả / phạm vi |
|---|---|
| Backend targeted mới |25 unit cases PASS +4 isolated PostgreSQL cases PASS |
| Mapping runtime-role exception |3/3 PostgreSQL PASS; exact one-line production fix và one targeted run Owner duyệt |
| Backend full suite |1043/1043 PASS, một lượt; trước mapping-only fix, affected behavior retested bằng3 PG cases, không rerun full suite |
| Frontend targeted |22 mới; focused58/58; fix1 focused36/36 +typecheck; fix2 editorial2/2 |
| Frontend full suite |239/240 trước giữ lại shipping chip; đúng một retry240/240 PASS, không sửa/xóa/disable existing assertions |
| Package / typecheck / build |PASS; JAR final SHA256 `ce5b0c1f29e859fe620a15da4fb3be165899bc4248d1268c37322558fe059470`; Vite production Real build PASS |
| Migration |Owner báo validate4/4; isolated Flyway4/4; READ ONLY Owner V4 schema/constraint/privileges verified |
| HTTP real worker |12/12 RUNTIME_PASS; không rerun old663/234/854/175 matrices |
| STOMP runtime |2/2 RUNTIME_PASS sau config repair; Guest/Staff via5173 proxy CONNECTED + subscribed notifications |
| Browser |9/10 groups BROWSER_WEBVIEW_PASS; B09 PARTIAL/remaining step BLOCKED_TOOL; không MANUAL_CHROME_PASS |
| Diff/security scan |diff --check PASS; explicit staging; raw IDs/credentials/logs ignored |

Targeted retries FP.3 vượt budget gốc chỉ trong hai ngoại lệ Owner đã duyệt (fixture listener; insert-only mapping/runtime-role). FP.4 dùng2 vòng sửa có chủ đích và1 full retry do regression thực tế. Không chạy full suite sau từng thay đổi. Việc bổ sung2 STOMP checks là focused protection cho lỗi Origin quan sát trong browser, không mở audit mới.

## E. Representative runtime evidence (sanitized)

Ba ví dụ dưới lấy từ HTTP worker thật, đã bỏ QA IDs. Text/card fields không phải Mock output.

```json
{
  "input": "Tìm áo thun đen size L dưới 300k",
  "content": "Sản phẩm phù hợp với tiêu chí:\n- Áo thun nam Regular Logo (FP-001) | Màu–size phù hợp: đen / L",
  "replyKind": "PRODUCT",
  "sku": "FP-001",
  "price": 249000.0,
  "total": 80,
  "matchedVariant": {
    "color": "đen",
    "size": "L",
    "stockQty": 17
  }
}
```

```json
{
  "input": "FP-030 còn hàng không?",
  "content": "Thông tin sản phẩm:\n- Áo hoodie AA Racing Logo khóa kéo (FP-030) | Số lượng tồn ghi nhận: 0",
  "sku": "FP-030",
  "stockQty": 0,
  "replyKind": "PRODUCT"
}
```

```json
{
  "input": "Xin chào",
  "content": "Xin chào bạn! ATELIER 4 có thể giúp bạn tìm sản phẩm thời trang hoặc hỗ trợ mua sắm ạ.",
  "replyKind": "GENERAL",
  "quickReplyActions": [
    {
      "label": "Xem áo thun",
      "message": "Tìm áo thun"
    },
    {
      "label": "Quần jeans nam",
      "message": "Tìm quần jeans nam"
    },
    {
      "label": "Áo khoác dưới 500k",
      "message": "Tìm áo khoác dưới 500k"
    }
  ]
}
```

## F. Security / baseline preservation

- Raw intent/confidence/NER/routing/safety/threshold, canonical inventory/price filters không đổi source. Auth/RBAC/ownership/queue/Claim/WS protocol không đổi source. Chỉ sửa Message mapping và DTO/persistence cần thiết.
- Guest→Customer attach giữ exact snapshot; anonymous access vào conversation Customer-bound404. ADMIN Claim/Reply403; Staff History trước Claim403; Claim200; same snapshot Staff history; API chat hai chiều, dedup và không BOT sau Claim đều RUNTIME_PASS.
- Existing tests sửa đúng AiProcessingServiceTest để thêm fourth metadata argument cho stubs/verify; greeting và business assertions cũ giữ nguyên. Existing tests removed=0, disabled=0, weakened=0. Không đổi oracle FP.1/FP.2. Shipping action regression đã sửa, không thay test cho PASS.
- INSERT/rollback/snapshot/dedup kiểm chứng PG thật; UPDATE metadata trực tiếp vẫn bị từ chối. UPDATE content hợp lệ kiểm tra bằng isolated owner có sẵn quyền, không cấp UPDATE messages cho runtime role. No PII/internal evidence trong public metadata; React text escaping, không dangerouslySetInnerHTML.
- Không chỉnh giá/tồn/variants Owner để test. HTTP kiểm tra catalog30 nguyên trạng trước/sau; schema V1–V3/V4 đã apply không sửa lại. QA data tạo theo quyền, không xóa accounts/messages/conversations. Không seed/reset/Maven clean.
- Lượt HTTP đầu FAIL BOT_COMMIT_UNKNOWN được giữ evidence: PostgreSQL từ chối Hibernate UPDATE. Sau fix mapping, HTTP12/12 PASS. Chuẩn bị baseline rollback JAR local ignored nhưng không cần đưa vào runtime.

## G. Known limitations

Browser B09 chưa hoàn tất chat hai chiều vì giới hạn công cụ/timeout; Guest session cũ hết hạn trong thời gian chờ, không sửa TTL hoặc gán kết quả cũ cho phiên mới. Browser reconnect sau Origin config repair NOT_RUN. Chrome manual NOT_RUN. Các property update/snapshot fault chỉ chạy cluster cô lập55434. Chưa kiểm thử sâu Mobile. Không chứng nhận toàn hệ thống không regression hoặc các chức năng FP.5/FP.6; không chạy lại audit lịch sử.

## H. Git và runtime

Các commit local theo phase; xem Git log cuối. Không push/merge, không amend/reset/rebase. File tải dở `phobert_intent_ner_8epoch.zip.crdownload` để nguyên untracked. Raw evidence backend/target/fp34 và backup frontend/fp0-evidence.local (ignored); báo cáo chỉ4 tài liệu chính, không mega JSON.

Backend final runtime dùng cùng JAR đã HTTP test, profile local,phobert và DB ai_chatbot_dev. PostgreSQL5432/PhoBERT8000/Frontend5173 giữ nguyên PID. Origin config trước restart thiếu5173 nên handshake403; sau nạp4 exact localhost origins thì WS2/2 PASS, không đổi source/ACL. Không chạy hai Backend process đồng thời.

Khi cần restart, dừng đúng Backend hiện hữu trước; giữ DB credential local, không khởi động worker thứ hai:

```powershell
# Từ workspace; chỉ chạy sau khi Backend cũ đã dừng
$env:CHAT_WS_ALLOWED_ORIGINS='http://localhost:8080,http://127.0.0.1:8080,http://localhost:5173,http://127.0.0.1:5173'
java -jar backend/target/chatbot-backend-0.1.0.jar --spring.profiles.active=local,phobert
# Frontend chỉ khi Vite chưa chạy, .env.local giữ Real Mode
cd frontend
npm.cmd run dev
```

## I. Owner manual Chrome acceptance (NOT_RUN)

1. Chrome Desktop1366×768/1920×1080: mở /client4, kiểm tra Real Mode và layout không tràn ngang.
2. Bấm Hỏi AI Card FP-004: đúng canonical SKU, size/màu, total140 và Card thật.
3. Modal FP-004: chọn Xanh nhạt/M; hỏi AI trả exact29, total140, không nhầm hai số.
4. Tìm áo thun đen size L dưới300k: FP-001,249.000đ,total80,đen/L17.
5. Tìm áo sơ mi: cards FP-004/005/006 theo thứ tự; response nhiều hơn3 phải có partial-result note.
6. Click Hỏi chi tiết FP-001 một lần/nhanh hai lần: chỉ một user message/request đang gửi, canonical FP-001.
7. Click Xem chất liệu: gửi câu có SKU và nhận chất liệu đúng; không gửi chỉ label.
8. F5: giữ text/cards/actions/history, không có greeting/message/card duplicate.
9. Tìm áo thun dưới1k và FP-999: không invent cards/không tự nới ngân sách; FP-030 hiển thị Hết hàng0.
10. Login Customer giữa Guest chat: giữ snapshot; request mới vẫn nhận metadata. Dùng cùng hostname localhost cho frontend/API proxy để kiểm tra cookie/session đúng môi trường.
11. Customer hoặc Guest còn TTL → Handoff; Staff Inbox tự có hội thoại → Claim → Staff đọc Card summary → hai bên chat không F5; Customer AGENT_ACTIVE và action BOT cũ disabled.
12. Không BOT sau Claim; ADMIN không Claim/Reply; kiểm tra Guest/Staff STOMP CONNECTED sau nạp đúng local Origin5173 và thử reconnect/backfill không duplicate.

## J. Final verdict

**READY_FOR_OWNER_ACCEPTANCE**, với Browser B09 còn bước Chrome cần xác nhận và Browser reconnect sau config repair NOT_RUN. Đây không phải MANUAL_CHROME_PASS hoặc nghiệm thu toàn bộ AI. Dừng sau FP.3 + FP.4; không triển khai FP.5.
