# FP.3 — Structured response

Baseline `07b2a95` / tag `v0.3.0-product-intelligence`; branch `feature/ai-structured-response`. Checkpoint implementation `53a94e3` (`feat(chat): persist structured AI responses`). Targeted gate đạt; runtime blocker được sửa theo ngoại lệ Owner phê duyệt, có checkpoint riêng; xem Git log và báo cáo chung.

## Thiết kế và traceability

| Production file / class | Loại | Lý do, tác động và bảo vệ |
|---|---|---|
| `backend/src/main/java/io/github/ltacode/aichatbot/message/BotResponseMetadata.java:13` | A — Additive | Typed public snapshot v1; tối đa3 cards/3 actions,32KB; không expose evidence/confidence/token/SQL. Invalid/unknown historical metadata giữ text + warning. |
| `backend/src/main/java/io/github/ltacode/aichatbot/decision/BotReplyRenderer.java:50` | A — Additive | Từ cùng ProductEvidence đã validated; không lookup lại/regex text/Mock. Giữ nguyên text và mọi requested fact. Chỉ VERIFIED_PRODUCT_FACTS + AUTO_REPLY có cards; safety/CLARIFY không invent cards. |
| `backend/src/main/java/io/github/ltacode/aichatbot/ai/AiProcessingService.java:234` | B — Integration | Chỉ thêm argument metadata vào flow persistence; không đổi raw inference/routing/threshold/retry/lifecycle. |
| `backend/src/main/java/io/github/ltacode/aichatbot/message/Message.java:25` | B/C — Integration/compatibility | JSONB nullable, immutable sau INSERT; giữ annotation JSONB. Không sửa mapping field message cũ. |
| `backend/src/main/java/io/github/ltacode/aichatbot/message/BotReplyPersistence.java:40` | B — Integration | Text+snapshot+sequence cùng transaction/lock hiện hữu; dedup deterministic; metadata khác trả CONFLICT, không overwrite. Notification AFTER_COMMIT. |
| `backend/src/main/java/io/github/ltacode/aichatbot/message/CustomerMessageResponse.java:20` | C — Compatibility | DTO chung Guest/Customer/Staff; giữ fields/8-argument constructor cũ. Thêm metadataVersion, replyKind, suggestedProducts, resultInfo và quickReplyActions. quickReplies vẫn string[] cho client cũ. |
| V4__structured_bot_response.sql | A — Additive | Nullable JSONB + CHECK chỉ BOT/object/<=32768bytes; cấp INSERT đúng cột mới, không UPDATE/DELETE/backfill. Owner đã apply và xác nhận Flyway4/4. |

Không sửa DecisionEngine, provider, safety, confidence threshold, inventory/filters, authentication, ownership, Staff ACL hoặc WS publisher/protocol.

## Snapshot và contract

Card có canonical SKU/UUID, tên, category, price nullable, total stock nullable, colors/sizes và optional exact matchedVariant. Color-only/size-only không tạo pair giả. Tối đa3 cards theo thứ tự evidence; resultInfo.displayedCount đúng số card, hasMore từ truncation/evidence; matchedCount=null khi không biết tổng chính xác. Text vẫn độc lập; UI không xóa text để né lặp facts.

Quick Replies lưu label/message; wire có quickReplyActions typed và quickReplies string[] tương đương. Câu hỏi tự đủ nghĩa, canonical SKU; greeting chỉ gợi ý supported fashion queries. No-result/clarification dùng text, không tự nới tiêu chí hoặc gắn sản phẩm giả.

## Verification

- Owner DB READ ONLY: V4 JSONB nullable; BOT CHECK; runtime SELECT=true, INSERT=true, UPDATE=false;7599 message cũ metadata=NULL tại thời điểm rollout.
-25 new targeted unit cases (StructuredReplyTest15, StructuredHistoryTest10) PASS; existing renderer27/worker28/history6/persistence-state3 được bảo vệ. Full suite1043/1043 PASS một lượt (trước mapping insert-only cuối); mapping-only change được retest bằng3 real PostgreSQL cases như Owner yêu cầu, không gọi full suite đã chạy lại sau mapping.
- Isolated PostgreSQL17 tại55434:4/4 StructuredPersistenceIT PASS sau đúng lượt fixture bổ sung được duyệt. Atomic text+metadata/history/cursor, snapshot sau đổi giá isolated, dedup, rollback/no-event, constraint/privilege và ownership/state suppression.
- Production runtime role phát hiện Hibernate tự UPDATE JSONB snapshot sau INSERT; PostgreSQL từ chối đúng ACL. Owner duyệt đúng một dòng `updatable=false` và thêm role-equivalent test. StructuredRuntimeRoleIT3/3 PASS: runtime INSERT/dedup/history; UPDATE metadata trực tiếp bị chặn; rollback; UPDATE content hợp lệ bằng isolated owner không có metadata trong SQL và không đổi snapshot. Runtime baseline không có quyền UPDATE message cũ; không cấp thêm quyền đó để test PASS.
- Runtime role fixture chỉ sao chép quyền sẵn có của baseline trên3 bảng sang cluster55434; không thay ACL DB demo, không cấp UPDATE messages. V4 không bị sửa sau apply.
- HTTP thật12/12 PASS; WS proxy5173 Guest/Staff2/2 PASS. Chi tiết/3 ví dụ sanitized trong báo cáo chung; không lấy mock làm runtime evidence.

## Các lần chưa đạt (giữ evidence local)

Ban đầu: BigDecimal scale khi roundtrip; mock chữ ký3→4 args; cấu hình Guest TTL của isolated fixture; double listener trong TestConfiguration. Sửa fixture không đổi assertions/business expected. Sau targeted gate, HTTP phát hiện UPDATE messages bị từ chối; mapping-only fix được Owner duyệt riêng và kiểm chứng bằng runtime role.

Logs tại backend/target/fp34 (ignored); không Maven clean. Full suite/evidence FP.1–2 giữ nguyên, không chạy lại matrix lịch sử. Không reset/seed/xóa dữ liệu Owner. Runtime snapshots là dữ liệu lịch sử tư vấn, không bảo đảm tồn còn hiệu lực lúc checkout.
