# MASTER PLAN & KIẾN TRÚC ĐÍCH — FRONTEND LEAD (TV3: LÊ TRÍ ANH)

- **Dự án:** AI Chatbot Hỗ trợ Tư vấn & Chăm sóc Khách hàng trên Website (`ai-team4-project`)
- **Tài liệu chuẩn gốc:** `TaiLieu/Đặc tả Bài Toán.pdf` (v2.0) & nền tảng Tuần 1 (`HuongDan 1.1.1.md`)
- **Nguyên tắc thi công xuyên suốt W2–W6:**
  1. **Hoàn thiện 100% logic & kiểm thử P0 trước, đại tu giao diện (`UI Polish`) sau cùng.**
  2. **Headless Hooks Architecture:** Toàn bộ state, REST, retry idempotent, STOMP và `afterSeq` nằm trong `src/hooks/` và `src/services/`. Các component UI chỉ nhận dữ liệu/callback để render, đảm bảo thay áo giao diện ở bước cuối không đụng vào logic.
  3. **Khóa `data-testid`:** Mọi bộ test Vitest/E2E bám theo `data-testid` cố định, không bám vào tên class CSS.
  4. **Chuyển nóng `mock` / `real`:** Frontend luôn chạy độc lập được bằng `VITE_API_MODE=mock` và chuyển sang Spring Boot của TV2 (Dũng) bằng `VITE_API_MODE=real`.

---

## 1. CÂY THƯ MỤC ĐÍCH CUỐI CÙNG (`frontend/`)

Worker Model ở mọi tuần bắt buộc tuân thủ đúng ranh giới thư mục dưới đây (không tạo file trùng vai trò hoặc đẩy logic gọi API vào component):

```text
frontend/
├── .env.example
├── package.json
├── tsconfig.json
├── vite.config.ts                     # Cấu hình proxy /api và /ws sang Backend local
├── index.html
└── src/
    ├── main.tsx
    ├── App.tsx                        # Điều phối ViewMode + QA Drawer (ẩn khi demo)
    ├── styles/
    │   ├── tokens.css                 # KHÓA DESIGN TOKENS (màu, font, radius, shadow)
    │   └── layout.css                 # Layout tách riêng để bước UI Polish thay gọn
    ├── types/
    │   └── contracts.ts               # Canonical DTO chuẩn Mục 8 + Error Contract
    ├── mocks/
    │   └── seedData.ts                # 20–30 sản phẩm mẫu + FAQ + Staff demo
    ├── services/
    │   ├── httpClient.ts              # Fetch wrapper, Guest/Staff Auth header, parse 8 lỗi
    │   ├── chatApiClient.ts           # Interface IChatApiClient + factory (mock | real)
    │   ├── realChatApiClient.ts       # Triển khai gọi REST API v1 của Spring Boot
    │   ├── mockBackendService.ts      # Kế thừa từ W1, bọc adapter khớp chuẩn Mục 8
    │   ├── staffApiClient.ts          # Staff login, queue, claim, reply, return/close, CRUD
    │   └── stompClient.ts             # Kết nối /ws/chat, reconnect backoff, kích backfill
    ├── hooks/                         # HEADLESS LOGIC (KHÔNG chứa JSX)
    │   ├── useChatSession.ts          # Guest init/restore, optimistic send, retry, afterSeq
    │   ├── useCatalog.ts              # Load & lọc danh mục sản phẩm (GET /api/v1/products)
    │   ├── useStaffQueue.ts           # Queue, claim (409), realtime chat, return/close
    │   └── useAdminCatalog.ts         # CRUD sản phẩm & FAQ (RBAC ADMIN vs STAFF)
    ├── components/                    # PURE PRESENTATION (Dễ thay áo ở bước UI Polish)
    │   ├── storefront/
    │   │   ├── ProductCatalog.tsx     # Danh mục 20–30 sản phẩm demo của shop
    │   │   └── ProductCard.tsx
    │   ├── widget/
    │   │   ├── ChatWidget.tsx         # Khung chat khách (pending/acked/failed, quick replies)
    │   │   ├── MessageBubble.tsx      # Phân biệt 4 loại: CUSTOMER, BOT, STAFF, SYSTEM
    │   │   └── StatusBanner.tsx       # BOT_ACTIVE, WAITING_AGENT, AGENT_ACTIVE, CLOSED, WS
    │   ├── admin/
    │   │   ├── AdminLogin.tsx         # Đăng nhập Staff/Admin riêng biệt
    │   │   ├── AdminDashboard.tsx     # Queue + Staff Chat + AI Inspector + CRUD tabs
    │   │   ├── ProductManager.tsx
    │   │   └── FaqManager.tsx
    │   └── qa/
    │       └── QaSimulatorDrawer.tsx  # Gom toàn bộ nút giả lập WS/ML/401/429/Idempotency
    └── __tests__/                     # Bộ test tự động Vitest + Testing Library
        ├── chatSendAndRetry.test.tsx
        ├── reconnectBackfill.test.tsx
        ├── errorHandling.test.tsx
        └── staffQueueAndRbac.test.tsx