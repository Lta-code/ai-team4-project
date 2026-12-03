# FP.1 — Product Identity & Ask AI

Nghiệm thu 2026-12-04T04:58:52+07:00: **đạt phạm vi FP.1**, phụ thuộc tồn kho/facts FP.2 đã được kiểm chứng. Baseline `5f17781`, FP.0 `a97e881`, checkpoint implementation `c3ce1b3`.

## Root cause và thay đổi

Storefront gửi `product.code` (Pxxx, phục vụ checkout), Modal bỏ context màu/size. Giữ UUID, legacy checkout code và variant SKU; câu hỏi AI dùng canonical `product.sku`. Modal chỉ chuyển variant đã khai báo, helper xác minh lại membership; fallback synthetic không thành context AI.

- `frontend/src/services/productAiPrompt.ts:4`: tạo prompt tự đủ nghĩa, giữ yêu cầu size/màu/tồn kho.
- `frontend/src/apps/StorefrontApp.tsx:84`: dùng helper, không đổi callback báo lỗi ổn định.
- `frontend/src/components/storefront/ProductDetailModal.tsx:277`: truyền exact selected pair.
- `backend/src/main/java/io/github/ltacode/aichatbot/product/LegacyProductIdentity.java`: legacy chỉ được dịch qua mapping active/unique từ PostgreSQL. Không suy mã theo chữ số. Không đoán khi unknown/ambiguous.

## Kiểm thử

Trước sửa 62/62 regression Frontend FAIL; sau sửa 62/62 PASS. Suite cuối Frontend218/218, Backend1018/1018, typecheck và build PASS. Runtime: canonical30/30, legacy30/30, Card30/30, Modal30/30. Browser thực thi đủ30 Card +30 Modal; FP-004 chọn Xanh nhạt/M trả29. Checkout giữ Pxxx. Các giá trị đối chiếu oracle PostgreSQL đã đóng băng.

Ba câu tổng quan có raw confidence0.7896169424/0.4942299128/0.6987938285 ban đầu CLARIFY. FP.2 thêm đường đọc facts theo literal SKU không mơ hồ; giữ raw intent/confidence, không hạ threshold0.80. Safety/ML failure vẫn chặn trước, identity/criteria/facts tiếp tục xác minh trong DB. Câu không đủ dữ kiện không đi đường này.

Không đổi CSS, auth, ownership, protocol, schema, seed hoặc model. Không dialogue memory. Canonical nghiệm thu trên Real Mode; Mock giữ vai trò regression UI, không làm oracle AI.

Chi tiết: `FP_1_IDENTITY_MATRIX.csv`, `FP_1_TEST_EVIDENCE.json`, `../fp-2/FP_2_RUNTIME_EVIDENCE.json`.
