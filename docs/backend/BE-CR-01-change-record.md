# BE-CR-01 — PhoBERT contract và lưu prediction

Ngày 28/11/2026, Backend Owner phê duyệt triển khai draft contract và thay đổi prediction-only. Căn cứ là Phase 1 local audit và quyết định CR-D01–D08. Wire signoff của ML Owner, metrics và confidence threshold còn chờ. Dataset `electronics_retail_v2.1.0.sql` là nguồn chuẩn bị BE-10, import/activation có gate riêng.

| Quyết định | Phạm vi |
| --- | --- |
| D01/D02 | [Draft `POST /v1/analyze`](ml-contract.md#be-cr-01--draft-phobert-post-v1analyze) nhận 11 nhãn và trả actual `modelVersion`. Backend giữ quyết định, ưu tiên yêu cầu người thật/khiếu nại và fallback. |
| D03/D05 | V2 chỉ mở rộng `ck_intent_predictions_intent` thành union 16 nhãn. `StoredPredictionIntent` đọc được nhãn legacy, giữ FK model version. FAQ và training giữ sáu nhãn. NER transient, reply dùng template. Orders, accounts, variants, promotion engine và LLM được hoãn. |
| D04/D06 | Chuẩn bị dataset sau khi resume BE-10. CR thực hiện trong original workspace, giữ các thay đổi BE-10 và detached BE-11. |
| D07/D08 | Unit tests không cần PostgreSQL. Migration và quyền DB cần quyết định riêng. Ghi delta tại đây và trong ML contract. |

Trước khi dùng V2, xác minh V1 checksum và history. Dùng PostgreSQL riêng đã được duyệt để chạy V1+V2 từ schema trống và upgrade V1 có fixture legacy. So sánh ID, nhãn, FK và history trước/sau, rồi thử nhãn PhoBERT, nhãn sai và tính bất biến của FAQ/training. Guard của `FlywayMigrationIT` giữ target version 1 cho suite V1. Sau khi verify, đưa reader hiểu union vào trước writer nhãn mới. Nếu rollout có lỗi, dừng writer mới và dùng quy trình forward fix hoặc restore đã được duyệt.
