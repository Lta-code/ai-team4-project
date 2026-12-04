# FP.4 — Rich chat experience

## Implementation và reuse

| File / source | Loại | Thay đổi tối thiểu, baseline được giữ |
|---|---|---|
| frontend/src/types/contracts.ts | B — Integration | Optional matchedVariant/resultInfo/version/typed actions. MessageDto chứa SuggestedProductDto thay full mutable ProductDto; quickReplies string[] giữ nguyên. |
| `frontend/src/services/structuredMessage.ts:37` | B/C — Integration/compatibility | Real adapter chỉ nhận versioned snapshots; validate shape/identity/pair/bounds; malformed giữ nguyên text + warning, không Mock fallback. Legacy option chỉ phục vụ shared Mock/test contracts. |
| frontend/src/services/realChatApiClient.ts | B — Integration | Giữ pagination/cursor, normalize metadata tại history boundary. Không lấy catalog mới để dựng lại card lịch sử. |
| frontend/src/services/staffApiClient.ts | B — Integration | Giữ structured context trong Staff history; không ép unknown price/stock thành0 hoặc dựng prediction giả. |
| `frontend/src/components/ChatWidget.tsx:1128` | A — Additive | Reuse renderer/grid/class hiện hữu: canonical SKU, giá vi-VN, category, colors/sizes, total và exact pair tách biệt. Hiển thị partial result note nếu hasMore. |
| `frontend/src/components/ChatWidget.tsx:1117` | B — Integration | Action qua dispatchSend hiện hữu; synchronous lock chống double click; disable khi không BOT_ACTIVE/session expired/pending. Chỉ QR của BOT phù hợp mới nhất actionable. Không thêm effect/dependency để gây loop. |
| `frontend/src/components/staff/StaffInbox.tsx:72` | A — Additive | Read-only summary canonical/price/total/pair cạnh text cũ; không có bot actions và không redesign Staff. |
| frontend/src/services/mockBackendService.ts | C — Compatibility | cloneMessage dùng structuredClone cho snapshot shape mới; không thay Mock business/filter/order logic. |

Không thay CSS/theme/layout Storefront/Login/Admin/Staff, không rewrite Widget/WS. Thay ví dụ điện tử bằng fashion; giữ chip giao hàng baseline đã hoạt động. Greeting persisted do Backend quyết định, không tạo greeting giả sau F5. No-result không có cards giả và không auto-relax; phase này không cung cấp alternative ranking. Text đầy đủ giữ nguyên, không parse/truncate để che facts.

## Verification

-22 new targeted Frontend cases PASS; focused run58/58 (new22 + Widget10 + REST6 + Staff20). Sửa TypeScript ES2020/typed Mock clone/import dư rồi targeted36/36 +typecheck PASS.
- Full run đầu239/240: thay chip giao hàng làm mất action test baseline. Khôi phục action, giữ nguyên test/expected; targeted editorial2/2 PASS. Đúng một full-suite retry: **240/240 PASS**,26 files. Typecheck và production build Real PASS.
- Browser WebView Desktop1366×768 và1920×1080: Card FP-004, Modal Xanh nhạt/M29, query FP-001 price249000/total80/đenL17,3 cards FP-004/005/006 theo thứ tự, Card action gửi một canonical message, QR chất liệu Oxford, F5 giữ12 messages/text/cards/actions, no-result dưới1k không có cards, Customer login giữ14 messages và request mới FP-030 stock0.
- Browser B09 chỉ hoàn thành từng phần: Handoff; Inbox có hội thoại; Claim Customer QA và Staff đọc structured history. Sau giới hạn công cụ, phiên Guest hết TTL; phiên QA mới tự hiện queue không F5, nhưng thao tác chọn/Claim/chat hai chiều còn bị timeout CDP. **Không gọi B09 full Browser PASS**; HTTP12-scenario matrix đã xác minh chat hai chiều/BOT suppression riêng.
- Trước sửa cấu hình runtime, WebView hiển thị WS_DISCONNECTED. Đã xác minh Origin5173 trả403 do startup dùng default8080; nạp exact localhost origins, không đổi source WebSocket. Sau đó Guest/Staff qua Vite proxy5173 CONNECTED và nhận notification; Browser reconnect sau config repair NOT_RUN. Chrome manual chờ Owner.

## Scope / limitations

Unknown inventory, invalid metadata, lifecycle action guards và HTML text escaping có targeted tests. Không test malformed dữ liệu trên Owner DB. Không chạy lại30 cards/180variants/663HTTP/234parity/854traces/175audit. No-result/clarification giữ text khi không có safe supported action. Không triển khai memory, size advice/comparison/alternatives nâng cao, FAQ overhaul, LLM/RAG hoặc FP.5–7. Checkpoint cuối: feat(frontend): render real AI product cards and quick replies.
