# AI Chatbot — Frontend (Website Tư Vấn & CSKH)

Dự án Frontend cho bài tập lớn: **"AI Chatbot hỗ trợ tư vấn và chăm sóc khách hàng trên website"**.

## Công nghệ sử dụng
- **React 19 + TypeScript + Vite 8**
- **Tailwind CSS v4** cho styling
- **React Router v7** cho điều hướng
- **@stomp/stompjs** cho WebSocket / STOMP
- **Vitest + React Testing Library** cho kiểm thử
- **MSW (Mock Service Worker) v3** cho chế độ mock khi backend chưa có

---

## Cài đặt & Chạy

### 1. Cài đặt dependencies
```bash
cd frontend
npm install
```

### 2. Cấu hình môi trường (.env)
Tạo file `.env` từ `.env.example`:
```bash
cp .env.example .env
```
Nội dung cấu hình mặc định (chạy Mock mode khi backend chưa sẵn sàng):
```env
# Base URL API (để trống nếu dùng proxy Vite)
VITE_API_BASE_URL=

# WebSocket STOMP endpoint
VITE_WS_URL=ws://localhost:8080/ws/chat

# Bật mock mode (MSW) khi chưa có backend thật
VITE_USE_MOCK=true
```

### 3. Chạy môi trường phát triển (Dev)
```bash
npm run dev
```
Mở trình duyệt tại `http://localhost:5173`. Khi `VITE_USE_MOCK=true`, MSW sẽ tự động giả lập toàn bộ API và dữ liệu mẫu.

### 4. Chạy kiểm thử (Tests)
```bash
# Chạy toàn bộ test suite
npm run test

# Chạy test ở chế độ watch
npm run test:watch
```

### 5. Build dự án cho Production
```bash
npm run build
```

---

## Kiến trúc thư mục

```
frontend/
├── src/
│   ├── api/                 # ★ LỚP API CÔ LẬP
│   │   ├── client.ts        # Base HTTP client (fetch wrapper, auto auth header, error handling)
│   │   ├── types.ts         # TypeScript API contract (request/response/errors/events)
│   │   ├── guest.api.ts     # Guest sessions, messages, handoff
│   │   ├── staff.api.ts     # Staff queue, claim, messages
│   │   ├── admin.api.ts     # CRUD products, CRUD FAQs
│   │   └── auth.api.ts      # Login, token storage, role
│   ├── components/          # Reusable components
│   │   ├── chat/            # Chat widget & message bubbles
│   │   ├── staff/           # Staff dashboard & queue
│   │   ├── admin/           # Admin product & FAQ tables
│   │   ├── shop/            # Demo store components
│   │   └── shared/          # ProtectedRoute, spinner, error messages
│   ├── config/
│   │   └── constants.ts     # MAX_MESSAGE_LENGTH, topic patterns, timeouts
│   ├── contexts/            # React contexts (AuthContext, ChatContext)
│   ├── hooks/               # Custom hooks (useChat, useStomp, useGuestSession, etc.)
│   ├── mocks/               # Mock Service Worker (MSW)
│   │   ├── data/            # Mock products (25 sp), FAQs (6 câu), conversations
│   │   ├── handlers/        # MSW request handlers (guest, staff, admin, auth)
│   │   └── browser.ts       # setupWorker
│   ├── pages/               # Pages (ShopPage, LoginPage, StaffDashboard, AdminPages)
│   └── utils/               # Helpers (uuid, dedup)
```

---

## Tài khoản Demo (khi bật Mock Mode)
- **Nhân viên hỗ trợ**: `staff@demo.com` / `123456`
- **Quản trị viên**: `admin@demo.com` / `123456`
