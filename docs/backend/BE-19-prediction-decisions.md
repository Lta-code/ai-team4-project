# BE-19 — Prediction persistence và model registry

Baseline BE-18 `7b6911184a182ebd971d8a1a7c211b1e3adcd58f`. Phạm vi theo roadmap BE-19, FR-05 và BR-09. Nguồn gồm [BE-01](BE-01-requirements-review.md), [BE-09](BE-09-entity-repository-decisions.md), [BE-11](BE-11-database-integrity-report.md), [BE-CR-01](BE-CR-01-change-record.md), [ML contract](ml-contract.md) và [BE-18](BE-18-ml-client-decisions.md).

## Schema đã đối chiếu

| Table | Mapping, constraints và indexes liên quan |
| --- | --- |
| `model_versions` | UUID PK mặc định gen_random_uuid(), version UNIQUE VARCHAR(40) NOT NULL/nonblank. training_dataset_hash VARCHAR(128) nullable, metrics_json JSONB object mặc định {}, active mặc định false, created_at TIMESTAMPTZ mặc định CURRENT_TIMESTAMP. Partial unique index `uq_model_versions_single_active` cho phép 0 hoặc 1 active. `ModelVersion` hiện có dùng UUID, JSONB và Instant. |
| `intent_predictions` | UUID PK mặc định gen_random_uuid(), UNIQUE `message_id` và FK về messages; FK `model_version_id` về registry. Hai FK đều NOT NULL và ON DELETE RESTRICT. `ix_intent_predictions_model` hỗ trợ tra theo model. intent_code VARCHAR(40) bắt buộc, confidence NUMERIC(6,5) bắt buộc trong [0,1]. decision VARCHAR(20) chỉ AUTO_REPLY, HANDOFF, CLARIFY, không có default. created_at TIMESTAMPTZ mặc định CURRENT_TIMESTAMP. `IntentPrediction` hiện có đọc UUID, enum, BigDecimal và Instant. |
| `messages` | UUID PK, FK conversation và optional staff đều RESTRICT. UNIQUE conversation/sequence, conversation/client key và conversation/id. Reply FK cùng conversation và index reply riêng. Sequence dương. Sender nằm trong CUSTOMER/BOT/STAFF/SYSTEM. CUSTOMER có hash, STAFF có staff ID. created_at TIMESTAMPTZ. FK prediction xác minh message tồn tại, còn service BE-19 kiểm riêng sender CUSTOMER. |

V1 giữ 6 nhãn legacy. V2 mở CHECK prediction thành union 16 nhãn. Wire vẫn dùng 11 nhãn trong `MlAnalysis.Intent`. FAQ, training và dữ liệu legacy giữ taxonomy hiện có.

## Policy được Backend Owner duyệt ngày 29/11/2026

- **Model registry.** Tra version chính xác và phân biệt hoa thường. Chấp nhận version đã đăng ký dù inactive để giữ provenance của inference tương ứng. Unknown version trả `UNKNOWN_MODEL_VERSION`. Số model active có thể bằng 0 khi chưa provision. Tích hợp model thật cần ML Owner bàn giao artifact và metadata, Backend Owner quản lý đăng ký/activation riêng.
- **Decision.** Caller chỉ truyền decision đã xác định trong `PredictionDecision`. BE-19 lưu cùng prediction và không cấp giá trị mặc định. NER PRODUCT/COLOR giữ transient.
- **Confidence.** Chỉ lưu giá trị biểu diễn chính xác ở 5 chữ số thập phân, sau khi kiểm miền [0,1]. Số 0 dư được bỏ khi so sánh, giá trị cần rounding trả `CONFIDENCE_PRECISION`. Ví dụ 0.91425000 được lưu thành 0.91425 và 0.914251 bị từ chối. Threshold thuộc Decision Engine.
- **Duplicate.** Trùng message, model ID, intent, confidence số học và decision trả UUID/timestamp cũ với `created=false`. Khác trường nào trả `CONFLICTING_PREDICTION`. Không sửa prediction cũ.

## Transaction và ranh giới

`PredictionPersistenceService` dùng một Spring TransactionTemplate `REQUIRES_NEW`/`READ COMMITTED` có timeout 5 giây. Sender lookup chọn đúng cột trên message. Registry lookup chỉ chọn ID theo version. Giao dịch riêng chỉ thấy CUSTOMER đã commit. Khi transaction kết thúc, lỗi truy cập hoặc commit được trả qua category `DATABASE_FAILURE` đã che chi tiết.

Spring Data JPA chạy `INSERT ... ON CONFLICT ON CONSTRAINT intent_predictions_message_id_key DO NOTHING`. UUID và timestamp có nguồn PostgreSQL defaults. Query riêng sau INSERT đọc row thắng trong snapshot statement mới, kể cả khi INSERT đã phải chờ transaction cạnh tranh. Chỉ UNIQUE trên message được xử lý như duplicate. FK/CHECK vẫn có hiệu lực và transaction lỗi phải rollback. Service chỉ ghi prediction. Caller tương lai chịu trách nhiệm cung cấp message, model provenance và decision đúng ngữ nghĩa.

## Môi trường và quyền

Dev `ai_chatbot_dev/ai_chatbot_app` và shared `ai_chatbot_test/ai_chatbot_test_app` đều ở V1, với 0 models/predictions tại preflight. Dev chưa có INSERT prediction. Không chạy smoke ghi trên dev. Shared chỉ chạy rollback regression đã duyệt với quyền hiện có.

Disposable được phê duyệt gồm `ai_chatbot_be19_it` và ba role `ai_chatbot_be19_it_migrator`, `ai_chatbot_be19_it_app`, `ai_chatbot_be19_it_fixture`. Migrator áp V1, fixture role tạo prediction legacy tổng hợp, rồi migrator áp V2. App chỉ đọc `messages(id,sender_type)`, `model_versions(id,version)`, đọc prediction và INSERT `intent_predictions(message_id,model_version_id,intent_code,confidence,decision)`. Fixture role đọc năm bảng fixture và INSERT theo cột trên năm bảng tương ứng. Lệnh và ACL thực tế ghi trong log. Các role app/fixture giữ quyền tối thiểu với 0 UPDATE, DELETE, TRUNCATE hoặc DDL. Cleanup kiểm OID và chỉ xóa tài nguyên đã tạo cho BE-19.

## Kiểm chứng và AI Usage Log

- Unit kiểm validation, exact scale, transaction configuration, rollback khi lỗi DB và lỗi commit đã che chi tiết.
- PostgreSQL 17.9 kiểm nâng V1→V2 giữ nguyên legacy UUID/FK và fingerprint, cả 11 nhãn mới, 0/1 active, partial UNIQUE, hai FK và ba CHECK. Kết nối độc lập đọc UUID, model, confidence, decision và UTC timestamp. Model inactive được lưu đúng ID dù có model active khác.
- Hai application transactions cạnh tranh cho một row thắng và một conflict. Các ca giữ row chưa commit bằng fixture role dùng `pg_blocking_pids` để xác nhận app đang chờ. Sau commit, app trả replay; sau rollback, app insert một lần. Message độc lập vẫn commit. Ca giữ lock đến SQL timeout xác nhận transaction ứng dụng rollback, CUSTOMER/conversation giữ nguyên và retry tạo đúng một prediction. Message chưa commit trả `MESSAGE_NOT_FOUND`.
- Regression giữ public API và hành vi G3. Bỏ hai ca BE-11 cần UPDATE counter, hai suite cần disposable G3 của task trước, và các suite seed/migration/provisioning ngoài regression được chọn. Hậu kiểm giữ ACL, V1, số dòng shared test và fingerprint dev. Live ML và model artifact thực tế chưa được xác minh. Nghiệm thu BE-19 dùng fixture tổng hợp. ML Owner wire signoff và orchestration BE-20 vẫn là dependency riêng.
- Maven 3.9.12 báo BUILD SUCCESS với 393 ca riêng biệt, 525 lượt xác minh cuối gồm 132 lượt lặp. Breakdown gồm 225 Surefire mặc định, 148 Failsafe shared và 20 Failsafe disposable. Shared lặp 111 Surefire và disposable lặp 21 Surefire. Lượt disposable đầu có thêm 40 lượt trước khi bổ sung ca timeout SQL. Tất cả lượt exit 0, với 0 failures, errors hoặc skipped. Temurin JDK 25 dùng compiler release 21. Runtime JDK 21 chưa chạy trực tiếp.

AI dùng prompt BE-19 và ba phê duyệt của Backend Owner ngày 29/11/2026 để audit schema, triển khai, xác minh quyền, chạy tests và review diff. Self-review dựa trên source và bằng chứng thực thi. Log ignored trong `backend/target/be19-final`. [AJBEF v1.0](https://app.notion.com/p/4266743b32188185ba1fce8f7c1d83c4)
