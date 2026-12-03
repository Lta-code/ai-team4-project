# Roadmap được đề xuất — chỉ FP.0 đã thực hiện

## Thứ tự và dependency

Không tự bắt đầu phase tiếp theo. Không wholesale merge các nhánh reference. Giữ feature branch hiện tại, integration/main không bị sửa.

| Phase | Phạm vi nhỏ nhất cần phê duyệt | Dependency / gate |
| --- | --- | --- |
| FP.0 | Matrix35 capabilities, reuse map, root cause, contract design, measurable gates | Đã audit source/runtime; giao đúng7 tài liệu; chờ Owner |
| FP.1 | Canonical product UUID/SKU, verified legacy identity, Card/detail Ask tự đủ nghĩa, trace đầy đủ | Identity subgate30/30; **Ask complete gate BLOCKED bởi stock/facts FP.2**. Không tuyên bố done bằng thay code→sku |
| FP.2 | Validated fashion detail facts, one inventory authority, total/color/size/pair, null/zero, exact criteria | 30 giá +30 tồn tổng +180 pairs +46 frozen criteria; no fabricated facts. Phần tồn tổng nhỏ nhất cần phối hợp để unblock FP.1 |
| FP.3 | Typed reply metadata từ evidence, nullable JSONB migration mới nếu được duyệt, atomic persistence, Guest/Staff read mapping | Phụ thuộc FP.2 facts đúng. Old rows, rollback, dedup, ownership; không parse response text |
| FP.4 | Dùng lại Widget/Card/Modal presentation; metadata-driven QR và proper greeting; verified detail actions; concise text/cards | FP.3 persisted wire data; self-contained prompts; đủ desktop hiện hành, không redesign storefront |
| FP.5 | Stock-aware size guidance, supported units/missing measurements/ambiguous fits; grounded comparison and explicit alternatives | FP.2 facts + FP.3 structures; provenance size demo, no perfect-fit/popularity claims |
| FP.6 | FAQ paraphrase/topic clarification từ active records; đồng bộ policy sau Owner duyệt nội dung thiếu | Không tự thêm phí/hoàn tiền/COD/khuyến mãi. General policy không bắt mã đơn; specific dispute handoff |
| FP.7 | Full Backend/Frontend/Python regression; actual PostgreSQL/PhoBERT/Chrome; protected P0 paths | Không sửa expected/disable tests; toàn bộ gates PASS đúng scope, không dùng Mock làm oracle |

Đề xuất lần triển khai đầu tiên: Owner duyệt FP.1 cùng dependency tồn tổng/fact tối thiểu của FP.2, hoặc giữ FP.1 ở trạng thái partial cho tới FP.2. Chưa xin hay thực thi migration ở FP.0. Mọi thay đổi nguồn dữ liệu/chính sách ngoài approved demo facts phải trình riêng.

## Giữ nguyên trong mọi phase

PhoBERT + raw intent/confidence/NER; Spring business decisions; PostgreSQL facts; React presentation; authenticated Customer/Guest ownership; Staff assignment ACL; ADMIN không Claim; transaction/sequence/idempotency; STOMP1.2/host/destinations; staff queue pagination/events/polling/coalescing; worker no-BOT-after-Claim.

No-result không được tự nới tiêu chí rồi gắn sản phẩm thay thế thành match. Confidence giả, best-selling/ranking thiếu data, arbitrary fallback, localStorage order ownership hoặc replyKind suy từ quick replies đều không được đưa vào Real.

## Scope boundaries

- Dialogue memory, real order/payments, popularity/statistics, Admin/Staff redesign, lifecycle24h/delete là DEFER ngoài phạm vi này; tiếp tục handoff đúng business contract cho đơn cá nhân/tiền tranh chấp.
- Demo Orders hiện là explicit compatibility exception từ phase trước. Owner cần quyết định giữ nhãn demo/ẩn/chuyển phase riêng để đạt fully Real vision; không tự xây Backend orders hoặc dùng fake tracking trong AI.
- Không retrain, LLM/RAG/vectorDB/microservices, wholesale refactor hay infrastructure mới.
- Chart size hiện SYNTHETIC_DEMO_GUIDELINE. Đủ cho hướng dẫn demo có nhãn phù hợp, chưa phải chart thực của hãng. Không đổi chart/gender semantics để đạt test.

## Checkpoint/rollout giai đoạn sau

Trước mỗi source change: branch/status/diff, regression đỏ phù hợp, smallest fix, targeted tests rồi full gate cuối phase. Migration forward-only cần approval và credential migrator; không sửa checksum applied migration. Tạo checkpoint local theo phase sau nghiệm thu được yêu cầu; không push/merge nếu chưa có Owner cho phép. Nếu tạo QA services, ghi port/PID/build rồi dừng đúng process tự tạo, không dừng main Owner.

175-case audit và AI.1/hotfix evidence giữ nguyên để so sánh. Không gọi lại baseline PASS là run mới. Dữ liệu QA mới định danh riêng, không đưa personal chats/credentials vào Git; không cleanup/xóa database để che pagination hay functionality gap.
