# G4 — Tổng hợp kiểm chứng Backend

Baseline trước BE-26 là commit `7e21869a1f311b8f8b89938ba693d60b5bc03eb5` với 595 ca default. Lượt nghiệm thu BE-26 chạy mới trên Java 21.0.10 và Maven 3.9.12 đạt 603 ca default và 48 ca PostgreSQL. Có 651 ca riêng biệt, 703 lượt thực thi, 52 lượt lặp và 0 failures/errors/skipped. Xem `backend/target/be26-final/default-verify.log` dòng 314, `disposable-verify.log` dòng 305 và `test-counts.log` dòng 1.

| Task | Implementation và kiểm thử mặc định | PostgreSQL hoặc HTTP composition chạy trong BE-26 | Giới hạn |
| --- | --- | --- | --- |
| BE-18 | HTTP client `POST /v1/analyze`, `MlHttpClientTest` 58 ca | HTTP loopback tổng hợp đã chạy trong default | Contract wire signoff và endpoint PhoBERT live còn chờ ML Owner. |
| BE-19 | Validation, provenance và idempotency, `PredictionPersistenceServiceTest` 27 ca | PostgreSQL qua `AiProcessingIT` và `MlFallbackIT`. Kiểm provenance, replay và từ chối model chưa đăng ký. | Suite độc lập `PredictionPersistenceIT` dùng disposable riêng của BE-19. |
| BE-20 | Worker bounded, retry và ACK độc lập, `AiProcessingServiceTest` 27 ca | 8 ca `AiProcessingIT` chạy với PostgreSQL và ML mock. | Giữ giới hạn best-effort trong một tiến trình. |
| BE-21 | Slot extraction, `SlotExtractorTest` 52 ca | Không cần PostgreSQL cho extractor. Ca tai nghe Bluetooth dưới 300k đã chạy trong default. | Không xác nhận độ chính xác NER live. |
| BE-22 | Product lookup và precision, `ProductLookupServiceTest` 17 ca | PostgreSQL qua composition `BotReplyIT`/`MlFallbackIT`, giữ grounding và NULL semantics. | Catalog kiểm bằng fixture. Suite độc lập `ProductLookupIT` dùng disposable riêng. |
| BE-23 | FAQ matching, `FaqMatchingServiceTest` 71 ca | PostgreSQL qua composition `BotReplyIT`, FAQ nguyên văn. | Default xác minh thiếu SHIPPING_TIME. Suite độc lập `FaqMatchingIT` dùng disposable riêng. |
| BE-24 | Decision Engine, `DecisionEngineTest` 58 ca | Business provider thật qua `BotReplyIT` và `MlFallbackIT`, gồm CLARIFY, HANDOFF và human request. | Ngưỡng demo thuộc quyết định BE-24. Live accuracy nằm ngoài phạm vi test. |
| BE-25 | Controlled replies, 17 ca renderer gốc và 8 ca CLARIFY bổ sung của BE-26. | 17 ca `BotReplyIT` gồm concurrent duplicate BOT, race state và atomic rollback. | Staff claim thật thuộc BE-30. |
| BE-26 | Renderer dùng mẫu duyệt và worker ghi outcome thực thi. Internal handoff dùng một transaction với audit. | 23 ca `MlFallbackIT` qua HTTP loopback/PostgreSQL, có 500, timeout, invalid response, retry thành công, race, rollback và history REST. | Hội thoại status đọc từ PostgreSQL vì REST hiện chưa mở endpoint status. |

Các suite chuyên biệt trên database của task trước không được chạy trong BE-26. Kết quả bàn giao BE-25 trước đó gồm 595 default và 25 PostgreSQL, được giữ riêng trong log của task đó. Live PhoBERT, frontend UX, Staff workflow, WebSocket và crash recovery chưa được kiểm chứng. Nghiệm thu G4 liên nhóm vẫn là mốc riêng. [Chi tiết BE-26](BE-26-ml-fallback-decisions.md)
