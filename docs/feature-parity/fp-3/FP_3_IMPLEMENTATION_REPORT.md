# FP.3 — Structured response

Baseline `07b2a95`, tag `v0.3.0-product-intelligence`; branch `feature/ai-structured-response`. Owner đã cho phép thêm đúng1 targeted run và checkpoint local khi gate đạt; final HTTP/browser/full suites thuộc final gate chung FP.3/FP.4.

## Thiết kế và thay đổi

- **A / Additive:** `message/BotResponseMetadata.java`: typed public snapshot v1, tối đa3 cards/3 actions, bounded fields/32KB, unknown version hoặc malformed fallback text + warning. Không có confidence, routing, SQL hoặc dữ liệu khách hàng.
- **A / Additive:** `decision/BotReplyRenderer.java`: giữ nguyên text độc lập; metadata lấy từ cùng ProductEvidence đã qua validation, đúng thứ tự, không lookup lại/parse text. Chỉ AUTO_REPLY với VERIFIED_PRODUCT_FACTS mới có cards. Tổng kho và exact matched pair tách biệt; color-only/size-only không giả pair. Chỉ tạo3 cards, resultInfo cho biết phần kết quả còn lại; khi lookup truncated không bịa matchedCount.
- **B / Integration:** `ai/AiProcessingService.java`: truyền thêm metadata vào persistence hiện hành, không đổi inference/routing/threshold/lifecycle/retry architecture.
- **B / Integration:** `message/Message.java`, `BotReplyPersistence.java`: JSONB nullable, text và snapshot cùng transaction/sequence/lock; giữ deterministic reply identity, compare metadata theo typed numeric values; notification vẫn AFTER_COMMIT.
- **C / Compatibility:** `message/CustomerMessageResponse.java`: DTO chung Guest/Customer/Staff history, giữ các field cũ; thêm metadataVersion, replyKind, suggestedProducts, resultInfo và quickReplyActions. **quickReplies vẫn là string[]** cho client cũ; quickReplyActions là label/message có kiểu. Không expose internal evidence.

## Migration V4

`V4__structured_bot_response.sql`: chỉ thêm nullable JSONB response_metadata, CHECK chỉ BOT/object/<=32768 bytes và INSERT chính xác cột mới. Không cấp UPDATE/DELETE, không sửa V1–V3, không backfill, không sửa catalog.

Owner apply V4 thành công và báo Flyway4/4 validation. Đối chiếu READ ONLY bằng ai_chatbot_app: JSONB nullable; constraint tồn tại; SELECT=true, INSERT=true, UPDATE=false;7599 message cũ metadata=NULL,0 message có metadata tại thời điểm kiểm tra trước rollout. Runtime connection là DB thật, không phải mock.

## Contract dự kiến (minh họa, chưa gọi là HTTP runtime PASS)

```json
{"senderType":"BOT","content":"Thông tin sản phẩm: ...","metadataVersion":1,"replyKind":"PRODUCT","suggestedProducts":[{"id":"<verified UUID>","sku":"FP-001","name":"Áo thun nam Regular Logo","price":249000,"stockQty":80,"colors":["đen"],"sizes":["L"],"matchedVariant":{"color":"đen","size":"L","stockQty":17}}],"quickReplies":["FP-001 có chất liệu gì?"],"quickReplyActions":[{"label":"Xem chất liệu","message":"FP-001 có chất liệu gì?"}],"resultInfo":{"displayedCount":1,"matchedCount":1,"hasMore":false}}
```

## Targeted tests và checkpoint gate

Lượt đầu93 tests:2 FAIL,4 ERROR. Sửa1: canonicalize scale BigDecimal (không đổi giá), cập nhật mock chữ ký4 arguments và cấu hình kết nối isolated. Lượt sửa1:43 unit tests PASS;4 isolated tests ERROR vì thiếu Guest TTL fixture. Sửa2: thêm TTL fixture và kiểm tra equality typed metadata qua PostgreSQL JSONB, rollback fixture dùng CHECK riêng trên DB cô lập. Lượt sửa2:3/4 PostgreSQL tests PASS; atomic test FAIL ở event count (fixture đăng ký2 listeners). Evidence FAIL được giữ, không relabel là PASS.

Đã bỏ bean listener dư, không sửa production logic hoặc assertions để ép PASS. Owner cho phép đúng1 lượt bổ sung `-Dtest=StructuredPersistenceIT`: **4/4 PASS**,0 failures/errors/skipped, Maven BUILD SUCCESS lúc2026-12-04T06:23:48+07:00. Không chạy full suite ở checkpoint này. Gate targeted FP.3 đạt; cho phép chuyển FP.4.

Các isolated tests đã thực thi bằng PostgreSQL17 thật tại127.0.0.1:55434/fp34_isolated, AI worker tắt. Constraint không cho USER metadata, invalid JSON array bị từ chối, UPDATE metadata của runtime role bị từ chối; rollback INSERT không để lại text/metadata/sequence/event; cross-Guest bị chặn và CLOSED suppress reply đều PASS. Ở lượt bổ sung được duyệt, atomic test đi hết assertions: text+metadata/history/cursor đúng; đổi giá catalog fixture không đổi snapshot249000; retry trả ALREADY_EXISTS, metadata xung đột trả CONFLICT, vẫn2 messages và đúng1 notification. Không lấy lượt FAIL trước đó làm bằng chứng cho các assertions chưa chạy.

Logs ignored local: backend/target/fp34/backend-targeted-1.log, backend-targeted-fix1.log, backend-targeted-fix2.log, backend-targeted-approved.log. Chưa restart Owner Backend; Owner DB chỉ có migration đã được Owner apply.

## Baseline preservation

Không sửa DecisionEngine, provider, confidence, safety, slot/filter/inventory, authentication, authorization, ownership, queue, Claim hoặc WS publisher. Existing test sửa duy nhất AiProcessingServiceTest: thêm metadata argument ở mocks/verify, giữ nguyên greeting và tất cả business assertions. Existing tests removed=0, disabled=0. Không đổi oracle FP.1/FP.2. Full final suites và HTTP/browser hiện NOT_RUN.

## Acceptance gate FP.3

PASS targeted: typed contract; verified evidence/canonical SKU; total-vs-pair/unknown-vs-zero; limit/truncation; forward V4 (Owner + isolated Flyway validate4/4); atomic persistence/rollback; immutable history snapshot; backward-compatible text/legacy quickReplies; retry dedup; shared Guest/Customer/Staff DTO; ownership and state suppression. ACL integration Staff/Customer, actual worker HTTP và browser roundtrip sẽ nghiệm thu trong final focused matrix, không gọi đã runtime PASS tại checkpoint. Không thay đổi quyền truy cập hoặc REST route.
