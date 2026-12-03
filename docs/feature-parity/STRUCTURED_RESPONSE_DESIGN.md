# Thiết kế structured response — đề xuất FP.3, chưa triển khai

## Contract hiện tại

- `5f17781:frontend/src/types/contracts.ts:448` đã có optional suggestedProducts, quickReplies, replyKind, decision; SuggestedProductDto hỗ trợ null price/stock nhưng chưa variants/image/detail metadata.
- `5f17781:frontend/src/types/contracts.ts:477` extends RestMessageDto, nhưng Send ACK là CUSTOMER message chứ không phải một synchronous BOT response. Không đính sản phẩm của tương lai vào CUSTOMER ACK để tạo thành công giả.
- `5f17781:backend/src/main/java/io/github/ltacode/aichatbot/message/CustomerMessageResponse.java:6` là DTO chung Guest và Staff history, chỉ có message identity/sequence/sender/content/repliedTo/time. `5f17781:backend/src/main/java/io/github/ltacode/aichatbot/message/MessageHistoryService.java:63` map mọi row qua DTO này.
- `5f17781:backend/src/main/java/io/github/ltacode/aichatbot/message/BotReplyPersistence.java:35` nhận String content và lưu content + sequence dưới khóa conversation; messages schema thực không có metadata. `5f17781:backend/src/main/java/io/github/ltacode/aichatbot/message/Message.java:48` không có mapped JSON field.
- `5f17781:backend/src/main/java/io/github/ltacode/aichatbot/decision/DecisionResult.java:38` đã có verified lookup, requestedFacts/missingFacts/slots. ProductFacts lookup có fashion normalized facts nhưng catalogSource không được load trên lookup path; không đủ material/description/images chỉ nhờ record có trường. `5f17781:backend/src/main/java/io/github/ltacode/aichatbot/product/ProductCatalogQuery.java:312` cần projection validated bổ sung ở FP.2.
- `5f17781:backend/src/main/java/io/github/ltacode/aichatbot/realtime/MessageCreatedPublisher.java:90` gửi notification id/sequence; REST backfill là đường đọc authority. Giữ protocol này.

## Nguồn và trách nhiệm

```mermaid
flowchart LR
  A[PhoBERT intent và NER] --> B[Spring semantic + decision]
  C[PostgreSQL verified facts] --> B
  B --> D[RenderedBotResponse text + metadata]
  D --> E[Atomic BOT persistence]
  E --> F[After-commit notification]
  E --> G[Authorized REST history]
  F --> G
  G --> H[React presentation]
```

Builder dùng DecisionResult/ProductEvidence/FaqEvidence đã qua validation; text và metadata xuất từ cùng fact snapshot. Không regex final text, không rerun product lookup trên Browser để dựng lại câu trả lời cũ, không gọi Mock. Renderer có thể trả `RenderedBotResponse` thay Result(content) hoặc thêm typed sibling trên boundary worker; chọn thay đổi nhỏ nhất khi triển khai, không thay Decision Engine bằng renderer UI.

## Response tối thiểu tương thích

Giữ message fields hiện có. BOT history thêm optional metadataVersion=1 và reuse các optional fields sau; old rows không có metadata vẫn đọc được. Ví dụ **minh họa contract**, không phải endpoint đã triển khai:

```json
{
  "senderType": "BOT",
  "content": "Dạ, shop có thông tin mẫu FP-004 bên dưới ạ.",
  "metadataVersion": 1,
  "replyKind": "PRODUCT",
  "decision": "AUTO_REPLY",
  "suggestedProducts": [{
    "id": "<verified DB product UUID>",
    "sku": "FP-004",
    "name": "Áo sơ mi Oxford Classic Fit Essential",
    "price": 499000,
    "stockQty": 140,
    "stockBasis": "VARIANTS",
    "sizes": ["S", "M", "L"],
    "colors": ["trắng", "xanh nhạt"],
    "material": "Oxford cotton pha",
    "variants": [{"sku": "P004-LBL-M", "color": "xanh nhạt", "size": "M", "stockQty": 29}]
  }],
  "quickReplies": ["FP-004 màu xanh nhạt size M còn bao nhiêu?"],
  "resultInfo": {"displayedCount": 1, "hasMore": false}
}
```

Giá/tồn ví dụ là snapshot audit, không hardcode source. Variant SKU P004-LBL-M giữ đúng source variant đã xác minh; canonical product identity vẫn FP-004/UUID, không tự tạo biến thể FP-004-... chưa có trong DB. Listing không cần gửi mọi variant: chỉ gửi context cần thiết/verified, có giới hạn payload. imageUrl optional chỉ từ catalog source đã được kiểm tra, action mở detail dùng product UUID/sku qua hook UI hiện có.

Các field mới thật sự cần: version; nullable stockBasis nếu cần giải thích; optional variants/selection/imageUrl trong SuggestedProductDto; resultInfo khi truncated. Không bắt buộc thêm faqTitle nếu UI có label chung. replyKind=GENERAL + decision=AUTO_REPLY cho greeting dù có quickReplies; CLARIFY chỉ khi quyết định cần làm rõ. Không invent GREETING enum nếu GENERAL đủ.

Không cung cấp matchedTotal chính xác khi query chỉ biết giới hạn/truncated; displayedCount phải đúng số card và hasMore phải xuất từ evidence/query truncation, không lấy số NER hoặc toàn bộ catalog. Giá VND truyền kiểu number có kiểm tra exact integer/safe range như contract hiện tại, Backend vẫn BigDecimal/VndPrice; unknown là null, không 0. Nếu sau này cho giá thập phân/currency khác phải version contract riêng, không ép kiểu mất chính xác.

## Persistence và migration

Đề xuất thêm nullable JSONB `messages.response_metadata`, không default backfill bắt buộc, trong migration mới (hiện maxV3, nên V4 nếu số đó vẫn trống lúc triển khai). JSON có version; chỉ BOT được ghi metadata validated. Có thể flatten fields ra wire DTO để reuse Frontend, storage vẫn một envelope. Không sửa V1/V2/V3 đã applied. Kiểm tra PostgreSQL role có column-specific grants; nếu cần chỉ mở quyền cột metadata chính xác bằng migration được duyệt, không GRANT rộng/đổi ownership/bypass ACL.

`BotReplyPersistence` phải ghi content + metadata + repliedToMessageId + deterministic clientKey + conversation sequence trong cùng transaction hiện hành. Validate trước insert; rollback mọi phần nếu metadata lỗi. AFTER_COMMIT notification giữ nguyên. Không update hoặc backfill chat người dùng trong FP.0.

Idempotency phải pin response snapshot khi chuẩn bị reply; retry dùng cùng text/metadata, không tính lại theo giá/tồn mới và không tạo sequence/BOT/event thứ hai. Existing reply đã commit phải trả/reuse snapshot cũ; metadata comparison canonical versioned, không phụ thuộc JSON key order. Old row null metadata giữ readable, không tự suy metadata hoặc chữa lịch sử bằng catalog hiện tại. Tests cần phân biệt duplicate identical/conflicting payload và race Claim sau inference.

## Đường đi trọn vẹn

1. AiProcessingService giữ raw originalIntent/effectiveIntent validation, precheck/handoff và eligibility BOT_ACTIVE; chỉ chuyển typed renderer output vào persistence.
2. Message entity read column nullable; CustomerMessageResponse mapper đọc optional envelope, Guest/Staff dùng cùng projection; số sequence/cursor semantics giữ nguyên.
3. Real getMessages/ChatWidget normalize giữ metadata, chỉ fallback [] khi absent/old row. Client không invent products/kind thành công khi payload malformed; unknown version vẫn giữ safe text.
4. Staff `restMessageToStaffMessage` hiện xóa products. Bổ sung passthrough typed SuggestedProductDto/optional metadata, không ép nullable facts thành Mock ProductDto bằng stock0/price0 để thỏa type.
5. WS chỉ báo message ID/seq; history retrieval đưa cùng persisted metadata. Refresh/reconnect/page boundaries không cần inference hoặc product query lại.

## Stock authority và snapshot policy

Đề xuất `attributes_json.fashion.variants` đã validated là authority stock fashion; source.variants là provenance/ảnh/variant identifiers, cần mapping duy nhất để liên kết. Không cộng hai mảng, không cộng thêm products.stock_qty vào tổng. Product stock_qty vẫn dùng cho namespace không có canonical variants khi contract cho phép. Unknown/partial/invalid/duplicate phải được đánh dấu unknown hoặc fail closed có lý do; không tự coi absent/null là 0. Một complete empty variant list chưa được mặc định stock0 nếu catalog không bảo đảm completeness.

Color-only và size-only stock là aggregation đúng subset, exact pair phải tồn tại; nonexistent khác zero. Mirror mismatch không silently chọn total có lợi: kiểm tra/chặn/ghi nhận để Owner sửa data có chủ đích. Generic Admin patch stock_qty không tự update variant source; không xây variant management system trong các phase này nếu chưa được duyệt. Historical response metadata là snapshot tư vấn, không phải hứa tồn còn hiệu lực lúc checkout.

## Gates trước khi gọi FP.3 xong

G-METADATA-ROUNDTRIP/G-ATOMIC: text/cards/QR/kind/variant/truncation qua Guest history, Staff history, pagination, F5, reconnect; old null rows; metadata version lạ; payload size; duplicate retries; rollback; Claim race; no BOT after Claim; unauthorized retrieval403/404 theo contract. Full cases và status ở ACCEPTANCE_CRITERIA.md. Tất cả metadata mới hiện **DEFERRED/NOT_RUN**, không có runtime PASS dựa trên ví dụ JSON này.
