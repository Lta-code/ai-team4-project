# AI Chatbot Frontend — W1 Mock Prototype (TV3: Lê Trí Anh)

## 1. Tổng quan Tuần 1

Module `frontend/` là ứng dụng React + TypeScript + Vite chạy **Mock Prototype độc lập** cho giao diện Chat Widget (`ChatWidget`) và Bảng điều khiển Nhân viên/Quản trị (`AdminDashboard`), chưa phụ thuộc Backend Spring Boot và ML Service.

Tài liệu thiết kế và kịch bản kiểm thử hành trình đi kèm:
- [docs/W1_TV3_Wireframe_Va_Scenarios.md](../docs/W1_TV3_Wireframe_Va_Scenarios.md): Wireframe Chat Widget, Staff/Admin Console và 8 kịch bản `SC-01` đến `SC-08`.
- [AI_Usage_Log/W1_TV3_LeTriAnh_Log.md](../AI_Usage_Log/W1_TV3_LeTriAnh_Log.md): Nhật ký sử dụng AI Tuần 1.

## 2. Cấu trúc thư mục (`frontend/`)

```text
frontend/
├── .gitignore
├── README.md
├── index.html
├── package.json
├── package-lock.json
├── tsconfig.json
├── vite.config.ts
└── src/
    ├── main.tsx
    ├── App.tsx
    ├── styles.css
    ├── types/
    │   └── contracts.ts              # Hợp đồng dữ liệu, state machine, lỗi & mock config
    ├── mocks/
    │   └── seedData.ts               # Dữ liệu mẫu sản phẩm, FAQ, staff & hội thoại khởi tạo
    ├── services/
    │   └── mockBackendService.ts     # Giả lập state machine, slot/FAQ, handoff, idempotency, backfill
    └── components/
        ├── ChatWidget.tsx            # Giao diện Chat Widget cho khách hàng
        └── AdminDashboard.tsx        # Giao diện Hàng đợi, Chat Staff, AI Inspector & CRUD Sản phẩm/FAQ
```

## 3. Yêu cầu & Chạy thử nhanh

Yêu cầu Node.js >= 18 và npm >= 9.

```powershell
cd frontend
npm install
npm run dev
```

Mở trình duyệt tại `http://127.0.0.1:5173`. Giao diện hỗ trợ chế độ **Split View** (`SPLIT`, `WIDGET_ONLY`, `ADMIN_ONLY`) cùng thanh **Simulator Control Bar** để kiểm thử trực tiếp 8 kịch bản `SC-01` đến `SC-08`:

1. **Lọc sản phẩm theo Slot** (`PRODUCT_SEARCH` / `PRODUCT_INFO`).
2. **Làm rõ FAQ nhiều nhánh phụ** (`CLARIFY` -> `SHIPPING_FEE`, `DELIVERY_TIME`, `COD_POLICY`, `RETURN_TIMEFRAME`, `RETURN_CONDITION`, `REFUND_METHOD`).
3. **Hard Safety Override** (`#DH...`, khiếu nại, gặp nhân viên) và chống race condition giữa Bot và Staff.
4. **Idempotency theo `clientMessageId`** (`200 Replay` vs `409 Conflict`).
5. **Mất kết nối WebSocket `/ws/chat`** và tự động bù tin bằng `afterSeq`, cùng giả lập lỗi ML `503`.
6. **Phân quyền RBAC** giữa `STAFF_01 (STAFF)` và `ADMIN_01 (ADMIN)` (`403 FORBIDDEN`).

## 4. Chuyển chế độ `VITE_API_MODE` (Tuần 2)

- Copy `frontend/.env.example` thành `frontend/.env.local`.
- `VITE_API_MODE=mock` (mặc định): Chat Widget chạy qua `mockBackendService` chuẩn hóa theo REST Mục 8 (`messageId`, `sequenceNo`, `status`, `nextSeq`, `hasMore`), không cần Backend.
- `VITE_API_MODE=real`: Chat Widget gọi trực tiếp `/api/v1/...` (gắn header `Authorization: Guest <token>`) qua Vite proxy tới `VITE_PROXY_TARGET` (mặc định `http://127.0.0.1:8080`).

## 5. Kiểm tra TypeScript, Vitest & Build (Tuần 2)

```powershell
cd frontend
npx tsc --noEmit
npm test
npm run build
```
