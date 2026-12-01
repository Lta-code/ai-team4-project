# HỒ SƠ THI CÔNG KỸ THUẬT (HANDOFF SPEC) — TUẦN 1 / TV3 (LÊ TRÍ ANH)

- **Dự án:** Hệ thống Web Chat Chăm sóc Khách hàng & Tư vấn Sản phẩm Tích hợp AI (`ai-team4-project`)
- **Phạm vi thực thi:** **Tuần 1 (22/10–28/10/2026)** của **TV3 (Lê Trí Anh — Frontend Lead)** theo tài liệu `TaiLieu/Đặc tả Bài Toán.pdf` (Phiên bản 2.0) và `TaiLieu/AI_Midterm_Project.pdf`.
- **Mục tiêu bàn giao:**
  1. Tài liệu thiết kế Wireframe Chat Widget (`widget-web`), Staff/Admin UI (`admin-web`) và 8 kịch bản hành trình khách hàng/nhân viên được đánh số (`SC-01` đến `SC-08`).
  2. Ứng dụng Frontend React + TypeScript + Vite chạy độc lập hoàn toàn với Mock Backend in-memory + `sessionStorage` + giả lập kênh realtime `/ws/chat`, mô phỏng chuẩn xác state machine, hợp đồng API, race condition guard, idempotency, backfill `afterSeq` và RBAC mà không cần chờ Backend của TV2 (Dũng) hay ML Service của TV1 (Bảo).
  3. Hệ thống mẫu và nhật ký sử dụng AI (`AI_Usage_Log`) theo đúng chuẩn 11 cột bắt buộc.

---

## CHỈ THỊ BẮT BUỘC DÀNH CHO WORKER MODEL

1. Thực hiện tuần tự từng bước trong **PHẦN E** theo đúng thứ tự phụ thuộc.
2. Copy nguyên trạng **100%** các khối code trong **PHẦN C** và **PHẦN D** vào đúng đường dẫn file tương ứng. Không tự ý đổi tên biến, đổi chữ ký hàm, bỏ bớt thuộc tính, hoặc rút gọn bất kỳ mảng/nhánh điều kiện nào.
3. Không sử dụng bất kỳ biến thể đường dẫn tương đối tự suy đoán nào ngoài bảng **Import/Export Map** tại mục **A.3**.

---

## PHÂN TÍCH RỦI RO & CƠ CHẾ PHÒNG VỆ ĐÃ KHÓA CHẶT SẴN

Hồ sơ này đã giải quyết triệt để **8 điểm mù kỹ thuật** có thể gây lỗi runtime hoặc lệch hợp đồng khi tích hợp thật ở các tuần sau:

1. **Chống gửi trùng tin nhắn bằng `clientMessageId` (BR-CT-05 / Idempotency):**
   - Mỗi lần khách hàng bấm gửi, UI sinh một `clientMessageId` mới và lưu bản đồ `idempotencyCache` theo khóa `${conversationId}::${clientMessageId}`.
   - Nếu gửi lại đúng `clientMessageId` với **cùng nội dung** (sau `trim()`): Mock Service trả nguyên kết quả `200 OK` cũ (`isDuplicateReplay: true`), KHÔNG tạo thêm dòng tin nhắn mới và KHÔNG tăng `seq`.
   - Nếu dùng lại `clientMessageId` cũ nhưng **nội dung khác**: Mock Service ném lỗi HTTP `409 CONFLICT` với mã chuẩn `{ code: 'CONFLICT', message, requestId }`.
2. **Chống Race Condition giữa Bot đang gõ và Nhân viên bấm Claim (`BR-CT-04`):**
   - Khi khách hàng gửi tin ở trạng thái `BOT_ACTIVE`, Mock Service lên lịch bất đồng bộ `setTimeout` cho câu trả lời Bot.
   - Đúng thời điểm callback thực thi, hệ thống **kiểm tra lại** `conversation.state === 'BOT_ACTIVE'`. Nếu Staff đã kịp `Claim` (chuyển sang `AGENT_ACTIVE`) hoặc cuộc hội thoại đã `CLOSED` / `WAITING_AGENT` trong lúc chờ, câu trả lời Bot bị hủy bỏ hoàn toàn, không chen ngang lịch sử chat.
3. **Phân biệt nhiều FAQ trong cùng một Intent (`BR-CT-01`):**
   - Tách `FaqSubtopic` rõ ràng cho `SHIPPING_POLICY` (`SHIPPING_FEE`, `DELIVERY_TIME`, `COD_POLICY`) và `RETURN_POLICY` (`RETURN_TIMEFRAME`, `RETURN_CONDITION`, `REFUND_METHOD`).
   - Nếu khách hỏi chung chung (ví dụ `"chính sách giao hàng thế nào"`, `"đổi trả sao vậy shop"`), hệ thống trả quyết định `CLARIFY` kèm danh sách `quickReplies` cụ thể để khách bấm chọn đúng chủ đề phụ.
4. **Tách biệt Slot Extraction khỏi Intent Classification (`BR-CT-02`):**
   - Hàm `extractSlotsFromText` bóc tách độc lập 5 trường: `category`, `maxPriceVnd`, `size`, `color`, `productCode` từ câu tiếng Việt (ví dụ `"áo thun đen size L dưới 300k"` -> lọc đúng sản phẩm thỏa đồng thời các slot).
5. **Hard Safety Override (`BR-CT-03`):**
   - Nhận diện từ khóa cứng như mã đơn hàng cá nhân (`#DH...`, `đơn #...`), khiếu nại nghiêm trọng (`lừa đảo`, `giao sai`, `hàng rách`, `bức xúc`, `khiếu nại`), hoặc yêu cầu gặp người thật (`gặp nhân viên`, `tư vấn viên`, `người thật`) -> ép Intent `HUMAN_SUPPORT`, Decision `HANDOFF`, chuyển ngay sang `WAITING_AGENT` bất kể từ khóa sản phẩm xuất hiện kèm theo.
6. **Xử lý lỗi ML Service `503 ML_UNAVAILABLE` an toàn (`BR-CT-06`):**
   - Khi cờ `simulateMlOutage = true`, Mock Service vẫn **commit** tin nhắn của khách hàng vào lịch sử với `seq` tăng tuần tự, tạo một tin `SYSTEM` thông báo trợ lý AI tạm gián đoạn, chuyển `conversation.state` sang `WAITING_AGENT`, ghi `HandoffEvent('REQUESTED')`, và trả kết quả kèm cảnh báo `mlFallbackError` mã `ML_UNAVAILABLE`.
7. **Đồng bộ `lastSeenSeq` & Bù tin bị lỡ `afterSeq` khi rớt WebSocket (`/ws/chat` / `TC-RT-03`):**
   - UI `ChatWidget` theo dõi `lastSeenSeq` cao nhất đã nhận. Khi `simulateWsDisconnected = true`, Mock Service vẫn lưu tin mới của Staff vào store nhưng chặn phát sự kiện realtime tới Widget. Khi bật lại kết nối, Widget tự động gọi `getMessagesAfterSeq(conversationId, sessionToken, lastSeenSeq)`, gộp danh sách tin nhắn, khử trùng lặp theo `id` và sắp xếp tăng dần theo `seq`.
8. **Bảo mật Guest Token & Phân quyền RBAC Staff/Admin (`BR-CT-07`):**
   - `sessionToken` chỉ lưu trong `sessionStorage` theo key `ai_chat_guest_session_v1`, tuyệt đối không nối vào query string URL.
   - Tài khoản `STAFF_01` (`role: 'STAFF'`) chỉ được xem hàng đợi, nhận xử lý (`Claim`), gửi tin trả lời, trả về Bot, đóng hội thoại. Nếu cố tình gọi `upsertProduct` hoặc `upsertFaq`, hệ thống ném lỗi `403 FORBIDDEN`. Chỉ `ADMIN_01` (`role: 'ADMIN'`) mới có quyền chỉnh sửa Sản phẩm và FAQ.
   - Cuộc hội thoại đã `CLOSED` không bao giờ tự mở lại khi khách gửi tiếp (`409 CONFLICT`); khách phải bấm nút `"Bắt đầu hội thoại mới"` để tạo phiên mới hoàn toàn.

---

## PHẦN A: BẢN ĐỒ TÁC ĐỘNG & MÔI TRƯỜNG (FILE TREE & IMPORTS)

### A.1. Cây thư mục tác động (Tổng cộng 16 files)

```text
ai-team4-project/
├── README.md                                        [MODIFY]
├── docs/
│   └── W1_TV3_Wireframe_Va_Scenarios.md             [NEW]
├── AI_Usage_Log/
│   ├── TEMPLATE.md                                  [NEW]
│   └── W1_TV3_LeTriAnh_Log.md                       [NEW]
└── frontend/
    ├── package.json                                 [NEW]
    ├── tsconfig.json                                [NEW]
    ├── vite.config.ts                               [NEW]
    ├── index.html                                   [NEW]
    └── src/
        ├── types/
        │   └── contracts.ts                         [NEW]
        ├── mocks/
        │   └── seedData.ts                          [NEW]
        ├── services/
        │   └── mockBackendService.ts                [NEW]
        ├── components/
        │   ├── ChatWidget.tsx                       [NEW]
        │   └── AdminDashboard.tsx                   [NEW]
        ├── App.tsx                                  [NEW]
        ├── styles.css                               [NEW]
        └── main.tsx                                 [NEW]
```

### A.2. Thư viện & Lệnh cài đặt (Cố định phiên bản)

Tại thư mục gốc dự án `D:\A_Code\ai-team4-project`, sau khi tạo xong `frontend/package.json` ở Bước 3, Worker Model chạy đúng chuỗi lệnh dưới đây trong PowerShell:

```powershell
Set-Location D:\A_Code\ai-team4-project\frontend
npm install --save-exact react@18.3.1 react-dom@18.3.1 lucide-react@0.454.0
npm install --save-dev --save-exact @types/react@18.3.12 @types/react-dom@18.3.1 @vitejs/plugin-react@4.3.3 typescript@5.6.3 vite@5.4.10
```

### A.3. Bản đồ Import/Export (Import Map)

Worker Model bắt buộc đối chiếu bảng dưới đây cho từng file trong `frontend/src/`:

| File nguồn | Export cung cấp (Chính xác tên & kiểu export) | Import từ file khác |
| :--- | :--- | :--- |
| `frontend/src/types/contracts.ts` | **Named exports:** `IntentLabel`, `FaqSubtopic`, `ConversationState`, `SenderType`, `PredictionDecision`, `HandoffEventType`, `StaffRole`, `ApiErrorCode`, `ProductCategory`, `ApiErrorResponse`, `MockApiException`, `ExtractedSlotsDto`, `ProductDto`, `FaqDto`, `StaffUserDto`, `CustomerSessionDto`, `IntentPredictionDto`, `HandoffEventDto`, `MessageDto`, `ConversationSummaryDto`, `GuestSessionInitResponse`, `SendMessageRequest`, `SendMessageResponse`, `BackfillMessagesResponse`, `HandoffRequestPayload`, `ClaimConversationRequest`, `StaffReplyRequest`, `ReturnToBotRequest`, `CloseConversationRequest`, `ProductUpsertRequest`, `FaqUpsertRequest`, `MockNetworkFaultConfig`, `RealtimeEventEnvelope` | Không import file nội bộ nào |
| `frontend/src/mocks/seedData.ts` | **Named exports:** `INITIAL_PRODUCTS`, `INITIAL_FAQS`, `INITIAL_STAFF_USERS`, `createInitialConversations`, `createInitialMessages`, `createInitialHandoffEvents` | Import từ `'../types/contracts'`: `ProductDto`, `FaqDto`, `StaffUserDto`, `ConversationSummaryDto`, `MessageDto`, `HandoffEventDto` |
| `frontend/src/services/mockBackendService.ts` | **Named exports:** `generateClientMessageId`, `subscribeRealtime`, `getFaultConfig`, `updateFaultConfig`, `resetAllMockData`, `initOrRestoreGuestSession`, `createNewGuestSession`, `getMessagesAfterSeq`, `extractSlotsFromText`, `classifyIntentMock`, `sendCustomerMessage`, `requestHumanHandoff`, `getStaffUsers`, `getStaffConversations`, `getConversationMessagesForStaff`, `claimConversation`, `sendStaffMessage`, `returnConversationToBot`, `closeConversation`, `listProducts`, `upsertProduct`, `listFaqs`, `upsertFaq` | Import từ `'../types/contracts'`: `ApiErrorCode`, `ApiErrorResponse`, `BackfillMessagesResponse`, `ClaimConversationRequest`, `CloseConversationRequest`, `ConversationState`, `ConversationSummaryDto`, `CustomerSessionDto`, `ExtractedSlotsDto`, `FaqDto`, `FaqSubtopic`, `FaqUpsertRequest`, `GuestSessionInitResponse`, `HandoffEventDto`, `HandoffRequestPayload`, `IntentLabel`, `IntentPredictionDto`, `MessageDto`, `MockApiException`, `MockNetworkFaultConfig`, `PredictionDecision`, `ProductCategory`, `ProductDto`, `ProductUpsertRequest`, `RealtimeEventEnvelope`, `ReturnToBotRequest`, `SendMessageRequest`, `SendMessageResponse`, `StaffReplyRequest`, `StaffUserDto`<br>Import từ `'../mocks/seedData'`: `INITIAL_FAQS`, `INITIAL_PRODUCTS`, `INITIAL_STAFF_USERS`, `createInitialConversations`, `createInitialHandoffEvents`, `createInitialMessages` |
| `frontend/src/components/ChatWidget.tsx` | **Named export:** `ChatWidget` | Import `'react'`: `React`, `{ useEffect, useRef, useState }`<br>Import `'lucide-react'`: `{ AlertTriangle, CheckCircle2, Copy, Headset, MessageSquare, PlusCircle, RefreshCw, Send, ShoppingBag, Wifi, WifiOff }`<br>Import `'../types/contracts'`: `ApiErrorResponse`, `ConversationState`, `MessageDto`, `MockApiException`, `MockNetworkFaultConfig`, `ProductDto`<br>Import `'../services/mockBackendService'`: `createNewGuestSession`, `generateClientMessageId`, `getMessagesAfterSeq`, `initOrRestoreGuestSession`, `requestHumanHandoff`, `sendCustomerMessage`, `subscribeRealtime` |
| `frontend/src/components/AdminDashboard.tsx` | **Named export:** `AdminDashboard` | Import `'react'`: `React`, `{ useCallback, useEffect, useState }`<br>Import `'lucide-react'`: `{ Check, Edit3, HelpCircle, Package, Plus, Power, RotateCcw, Send, ShieldAlert, Users, XCircle }`<br>Import `'../types/contracts'`: `ApiErrorResponse`, `ConversationState`, `ConversationSummaryDto`, `FaqDto`, `FaqSubtopic`, `HandoffEventDto`, `IntentLabel`, `MessageDto`, `MockApiException`, `ProductCategory`, `ProductDto`, `StaffUserDto`<br>Import `'../services/mockBackendService'`: `claimConversation`, `closeConversation`, `generateClientMessageId`, `getConversationMessagesForStaff`, `getStaffConversations`, `getStaffUsers`, `listFaqs`, `listProducts`, `returnConversationToBot`, `sendStaffMessage`, `subscribeRealtime`, `upsertFaq`, `upsertProduct` |
| `frontend/src/App.tsx` | **Default export:** `App` | Import `'react'`: `{ useEffect, useState }`<br>Import `'lucide-react'`: `{ Columns, Cpu, Gauge, LayoutDashboard, MessageSquare, RotateCcw, ShieldOff, Wifi, WifiOff }`<br>Import `'./types/contracts'`: `ApiErrorResponse`, `MockNetworkFaultConfig`<br>Import `'./services/mockBackendService'`: `getFaultConfig`, `resetAllMockData`, `updateFaultConfig`<br>Import `'./components/ChatWidget'`: `{ ChatWidget }`<br>Import `'./components/AdminDashboard'`: `{ AdminDashboard }` |
| `frontend/src/main.tsx` | Entry point (không export) | Import `'react'`: `React`<br>Import `'react-dom/client'`: `ReactDOM`<br>Import `'./App'`: `App`<br>Import `'./styles.css'` |

---

## PHẦN B: HỢP ĐỒNG DỮ LIỆU & KHUNG XƯƠNG HÀM (CONTRACTS & SKELETONS)

### B.1. Cấu trúc dữ liệu & State (`frontend/src/types/contracts.ts`)

1. **Enum / Union Types nghiệp vụ (khớp `Đặc tả Bài Toán.pdf` v2.0):**
   - `IntentLabel`: `'PRODUCT_SEARCH' | 'PRODUCT_INFO' | 'SHIPPING_POLICY' | 'RETURN_POLICY' | 'HUMAN_SUPPORT' | 'OTHER'`
   - `FaqSubtopic`: `'SHIPPING_FEE' | 'DELIVERY_TIME' | 'COD_POLICY' | 'RETURN_TIMEFRAME' | 'RETURN_CONDITION' | 'REFUND_METHOD' | 'GENERAL'`
   - `ConversationState`: `'BOT_ACTIVE' | 'WAITING_AGENT' | 'AGENT_ACTIVE' | 'CLOSED'`
   - `SenderType`: `'CUSTOMER' | 'BOT' | 'STAFF' | 'SYSTEM'`
   - `PredictionDecision`: `'AUTO_REPLY' | 'HANDOFF' | 'CLARIFY'`
   - `HandoffEventType`: `'REQUESTED' | 'CLAIMED' | 'RETURNED' | 'CLOSED'`
   - `StaffRole`: `'STAFF' | 'ADMIN'`
   - `ProductCategory`: `'ao_thun' | 'so_mi' | 'quan_jeans' | 'ao_khoac' | 'phu_kien'`
   - `ApiErrorCode`: `'VALIDATION_ERROR' | 'SESSION_EXPIRED' | 'FORBIDDEN' | 'NOT_FOUND' | 'CONFLICT' | 'RATE_LIMITED' | 'ML_UNAVAILABLE' | 'WS_DISCONNECTED'`

2. **Hợp đồng lỗi & Exception (`ApiErrorResponse`, `MockApiException`):**
   - `ApiErrorResponse`: `{ code: ApiErrorCode; message: string; requestId: string; details?: Record<string, string | number | boolean> }`
   - `MockApiException extends Error`: chứa `readonly httpStatus: number` và `readonly payload: ApiErrorResponse`.

3. **Hợp đồng thực thể lõi (`ProductDto`, `FaqDto`, `StaffUserDto`, `CustomerSessionDto`, `IntentPredictionDto`, `HandoffEventDto`, `MessageDto`, `ConversationSummaryDto`):**
   - `ExtractedSlotsDto`: `{ category: ProductCategory | null; maxPriceVnd: number | null; size: string | null; color: string | null; productCode: string | null }`
   - `ProductDto`: `{ id: string; code: string; name: string; category: ProductCategory; priceVnd: number; sizes: string[]; colors: string[]; material: string; stockQty: number; isActive: boolean; description: string }`
   - `FaqDto`: `{ id: string; intent: 'SHIPPING_POLICY' | 'RETURN_POLICY'; subtopic: FaqSubtopic; title: string; answerTemplate: string; keywords: string[]; isActive: boolean; updatedAt: string }`
   - `StaffUserDto`: `{ id: string; fullName: string; email: string; role: StaffRole }`
   - `CustomerSessionDto`: `{ sessionId: string; sessionToken: string; conversationId: string; guestDisplayName: string; createdAt: string }`
   - `IntentPredictionDto`: `{ id: string; messageId: string; intent: IntentLabel; subtopic: FaqSubtopic | null; confidence: number; decision: PredictionDecision; safetyOverrideApplied: boolean; safetyReason: string | null; extractedSlots: ExtractedSlotsDto; latencyMs: number; modelVersion: string; createdAt: string }`
   - `HandoffEventDto`: `{ id: string; conversationId: string; eventType: HandoffEventType; actorType: 'CUSTOMER' | 'BOT' | 'STAFF' | 'SYSTEM'; actorId: string | null; actorName: string; reason: string; createdAt: string }`
   - `MessageDto`: `{ id: string; conversationId: string; seq: number; clientMessageId: string | null; senderType: SenderType; senderName: string; content: string; createdAt: string; prediction: IntentPredictionDto | null; suggestedProducts: ProductDto[]; quickReplies: string[] }`
   - `ConversationSummaryDto`: `{ id: string; customerSessionId: string; guestDisplayName: string; state: ConversationState; assignedStaffId: string | null; assignedStaffName: string | null; lastSeq: number; lastMessagePreview: string; lastIntent: IntentLabel | null; lastDecision: PredictionDecision | null; unreadForStaff: number; updatedAt: string }`

4. **Hợp đồng Request / Response / Realtime / Simulator Fault:**
   - `GuestSessionInitResponse`: `{ session: CustomerSessionDto; conversation: ConversationSummaryDto; messages: MessageDto[] }`
   - `SendMessageRequest`: `{ sessionToken: string; clientMessageId: string; content: string }`
   - `SendMessageResponse`: `{ conversation: ConversationSummaryDto; customerMessage: MessageDto; immediateReplyMessage: MessageDto | null; isDuplicateReplay: boolean; scheduledBotReplyPending: boolean; mlFallbackError: ApiErrorResponse | null }`
   - `BackfillMessagesResponse`: `{ conversation: ConversationSummaryDto; missedMessages: MessageDto[]; latestSeq: number }`
   - `HandoffRequestPayload`: `{ sessionToken: string; reason: string }`
   - `ClaimConversationRequest`: `{ staffUserId: string }`
   - `StaffReplyRequest`: `{ staffUserId: string; clientMessageId: string; content: string }`
   - `ReturnToBotRequest`: `{ staffUserId: string; reason: string }`
   - `CloseConversationRequest`: `{ staffUserId: string; reason: string }`
   - `ProductUpsertRequest`: `{ id?: string; code: string; name: string; category: ProductCategory; priceVnd: number; sizes: string[]; colors: string[]; material: string; stockQty: number; isActive: boolean; description: string }`
   - `FaqUpsertRequest`: `{ id?: string; intent: 'SHIPPING_POLICY' | 'RETURN_POLICY'; subtopic: FaqSubtopic; title: string; answerTemplate: string; keywords: string[]; isActive: boolean }`
   - `MockNetworkFaultConfig`: `{ simulateWsDisconnected: boolean; simulateMlOutage: boolean; simulateSessionExpired: boolean; simulateRateLimited: boolean; artificialLatencyMs: number }`
   - `RealtimeEventEnvelope`: `{ type: 'MESSAGE_CREATED' | 'CONVERSATION_UPDATED' | 'FAULT_CONFIG_UPDATED' | 'STORE_RESET'; conversationId: string; conversation: ConversationSummaryDto | null; message: MessageDto | null; timestamp: string }`

### B.2. Đặc tả chi tiết từng hàm (Function Contracts & Inline Pseudocode)

#### Nhóm 1: `frontend/src/services/mockBackendService.ts`

1. `generateClientMessageId(): string`
   - **Bước 1:** Kiểm tra `typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'`. Nếu có, trả về `crypto.randomUUID()`.
   - **Bước 2:** Nếu không, tạo chuỗi định dạng `msg_${Date.now()}_${Math.floor(Math.random() * 1000000).toString(36)}` và trả về.

2. `subscribeRealtime(listener: (event: RealtimeEventEnvelope) => void): () => void`
   - **Bước 1:** Thêm `listener` vào `Set` `realtimeListeners`.
   - **Bước 2:** Trả về hàm cleanup gỡ `listener` khỏi `realtimeListeners`.

3. `getFaultConfig(): MockNetworkFaultConfig` / `updateFaultConfig(patch: Partial<MockNetworkFaultConfig>): MockNetworkFaultConfig`
   - `getFaultConfig`: Trả về bản sao shallow (`Object.assign({}, faultConfig)`).
   - `updateFaultConfig`: Gộp `patch` vào `faultConfig` bằng `Object.assign(faultConfig, patch)`. Phát sự kiện `'FAULT_CONFIG_UPDATED'` tới toàn bộ listeners. Nếu `faultConfig.simulateWsDisconnected` chuyển từ `true` sang `false`, không tự bắn bù tin nhắn — để `ChatWidget` tự gọi `getMessagesAfterSeq` nhằm mô phỏng đúng luồng backfill của client thật.

4. `resetAllMockData(): void`
   - **Bước 1:** Hủy toàn bộ `pendingBotTimers` đang chờ bằng `clearTimeout`.
   - **Bước 2:** Khôi phục `productsStore`, `faqsStore`, `conversationsStore`, `messagesStore`, `handoffEventsStore`, `idempotencyStore` về dữ liệu seed ban đầu (`seedData.ts`), reset `faultConfig` về mặc định tất cả `false` và `artificialLatencyMs: 250`.
   - **Bước 3:** Xóa key `ai_chat_guest_session_v1` trong `sessionStorage`.
   - **Bước 4:** Phát sự kiện `'STORE_RESET'`.

5. `initOrRestoreGuestSession(): Promise<GuestSessionInitResponse>`
   - **Bước 1:** Đọc key `ai_chat_guest_session_v1` từ `sessionStorage`.
   - **Bước 2:** Nếu parse JSON hợp lệ và tìm thấy `session.conversationId` trong `conversationsStore`, gọi `delayWithLatency()` rồi trả `{ session, conversation, messages }` (đồng thời lọc sạch `messages` sao cho `seq` tăng dần).
   - **Bước 3:** Nếu chưa có hoặc không khớp store, gọi `createNewGuestSession()`.

6. `createNewGuestSession(): Promise<GuestSessionInitResponse>`
   - **Bước 1:** Tạo `CustomerSessionDto` mới (`sess_${counter}`, `token_${...}`, `conv_${counter}`, `guestDisplayName: 'Khách hàng #' + counter`).
   - **Bước 2:** Tạo `ConversationSummaryDto` trạng thái `'BOT_ACTIVE'`, `lastSeq: 1`, `unreadForStaff: 0`.
   - **Bước 3:** Tạo tin nhắn chào mừng `seq: 1` với `senderType: 'BOT'` kèm `quickReplies` mẫu (`'Tìm áo thun đen dưới 300k'`, `'Phí giao hàng bao nhiêu?'`, `'Điều kiện đổi trả hàng'`, `'Gặp nhân viên tư vấn'`).
   - **Bước 4:** Lưu vào `sessionsStore`, `conversationsStore`, `messagesStore`, ghi JSON vào `sessionStorage`, gọi `emitRealtime('CONVERSATION_UPDATED', ...)`, trả về `GuestSessionInitResponse`.

7. `getMessagesAfterSeq(conversationId: string, sessionToken: string, afterSeq: number): Promise<BackfillMessagesResponse>`
   - **Bước 1:** Gọi `delayWithLatency()`.
   - **Bước 2:** Kiểm tra `faultConfig.simulateSessionExpired` -> nếu `true`, ném `MockApiException(401, 'SESSION_EXPIRED', ...)`.
   - **Bước 3:** Xác thực `conversationId` tồn tại (`404 NOT_FOUND`) và `sessionToken` khớp chủ sở hữu cuộc hội thoại (`401 SESSION_EXPIRED` / `403 FORBIDDEN`).
   - **Bước 4:** Lọc `messagesStore[conversationId]` các phần tử có `m.seq > afterSeq`, sắp xếp theo `seq` tăng dần.
   - **Bước 5:** Trả `{ conversation, missedMessages, latestSeq: conversation.lastSeq }`.

8. `extractSlotsFromText(text: string): ExtractedSlotsDto`
   - **Bước 1:** Chuẩn hóa chữ thường `lower = text.toLowerCase()`.
   - **Bước 2:** Nhận diện `productCode` bằng Regex `/\b(sp\d{3})\b/i` -> viết hoa (`SP001`) nếu khớp.
   - **Bước 3:** Nhận diện `category` qua từ khóa tiếng Việt: `'áo thun' | 'thun' -> 'ao_thun'`, `'sơ mi' -> 'so_mi'`, `'quần jean' | 'jeans' | 'jean' -> 'quan_jeans'`, `'áo khoác' | 'khoác' -> 'ao_khoac'`, `'nón' | 'mũ' | 'túi' | 'tất' | 'vớ' | 'phụ kiện' -> 'phu_kien'`.
   - **Bước 4:** Nhận diện `maxPriceVnd`: kiểm tra Regex `/(\d+(?:[.,]\d+)?)\s*(k|nghin|ngan|ngàn|nghìn)/i` (nhân 1000) hoặc `/(\d+(?:[.,]\d+)?)\s*(tr|trieu|triệu)/i` (nhân 1000000) hoặc `/dưới\s+(\d{5,7})/i`.
   - **Bước 5:** Nhận diện `size` bằng Regex `/\b(xs|s|m|l|xl|xxl|28|29|30|31|32|34|freesize)\b/i`.
   - **Bước 6:** Nhận diện `color` trong tập `'đen' | 'trắng' | 'xám' | 'xanh navy' | 'xanh dương' | 'xanh rêu' | 'be' | 'nâu' | 'đỏ đô'`.
   - **Bước 7:** Trả đối tượng `ExtractedSlotsDto`.

9. `classifyIntentMock(text: string): IntentPredictionDto`
   - **Bước 1:** Gọi `extractSlotsFromText(text)` để lấy `extractedSlots`.
   - **Bước 2 (Hard Safety Override — `BR-CT-03`):**
     - Kiểm tra mã đơn cá nhân `/#dh\d+/i` hoặc cụm `'đơn hàng #'`, `'mã đơn'` -> trả `intent: 'HUMAN_SUPPORT'`, `decision: 'HANDOFF'`, `safetyOverrideApplied: true`, `safetyReason: 'HARD_RULE_PERSONAL_ORDER'`, `confidence: 0.99`.
     - Kiểm tra khiếu nại gay gắt (`'lừa đảo'`, `'hàng rách'`, `'giao sai'`, `'bức xúc'`, `'khiếu nại'`, `'tệ quá'`) -> trả `HANDOFF`, `safetyReason: 'HARD_RULE_COMPLAINT'`.
     - Kiểm tra yêu cầu gặp người thật (`'gặp nhân viên'`, `'nhân viên'`, `'tư vấn viên'`, `'người thật'`, `'chuyển người'`) -> trả `HANDOFF`, `safetyReason: 'HARD_RULE_USER_REQUEST_HUMAN'`.
   - **Bước 3 (Product Code / Info — `PRODUCT_INFO`):** Nếu có `extractedSlots.productCode` hoặc hỏi chất liệu/size/tồn kho/giá của 1 sản phẩm (`'chất liệu'`, `'còn hàng'`, `'mã sp'`, `'chi tiết'`, `'bảng size'`), trả `intent: 'PRODUCT_INFO'`, `decision: 'AUTO_REPLY'`, `confidence: 0.91`.
   - **Bước 4 (Shipping Policy Disambiguation — `SHIPPING_POLICY` / `BR-CT-01`):** Nếu chứa `'ship'`, `'vận chuyển'`, `'giao hàng'`, `'cod'`, `'phí giao'`:
     - Nhánh 1 (`'phí'`, `'bao nhiêu'`, `'freeship'`, `'miễn phí'`): `subtopic: 'SHIPPING_FEE'`, `decision: 'AUTO_REPLY'`, `confidence: 0.90`.
     - Nhánh 2 (`'bao lâu'`, `'mấy ngày'`, `'thời gian giao'`, `'khi nào nhận'`): `subtopic: 'DELIVERY_TIME'`, `decision: 'AUTO_REPLY'`, `confidence: 0.89`.
     - Nhánh 3 (`'cod'`, `'thu hộ'`, `'kiểm hàng'`, `'thanh toán khi nhận'`): `subtopic: 'COD_POLICY'`, `decision: 'AUTO_REPLY'`, `confidence: 0.88`.
     - Nhánh 4 (chung chung chưa rõ subtopic): `subtopic: 'GENERAL'`, `decision: 'CLARIFY'`, `confidence: 0.72`.
   - **Bước 5 (Return Policy Disambiguation — `RETURN_POLICY` / `BR-CT-01`):** Nếu chứa `'đổi trả'`, `'đổi hàng'`, `'trả hàng'`, `'hoàn tiền'`, `'bảo hành'`:
     - Nhánh 1 (`'bao nhiêu ngày'`, `'trong mấy ngày'`, `'thời hạn'`): `subtopic: 'RETURN_TIMEFRAME'`, `decision: 'AUTO_REPLY'`, `confidence: 0.90`.
     - Nhánh 2 (`'điều kiện'`, `'còn tem'`, `'mác'`, `'chưa giặt'`): `subtopic: 'RETURN_CONDITION'`, `decision: 'AUTO_REPLY'`, `confidence: 0.89`.
     - Nhánh 3 (`'hoàn tiền'`, `'chuyển khoản'`, `'tiền về'`): `subtopic: 'REFUND_METHOD'`, `decision: 'AUTO_REPLY'`, `confidence: 0.88`.
     - Nhánh 4 (chung chung chưa rõ subtopic): `subtopic: 'GENERAL'`, `decision: 'CLARIFY'`, `confidence: 0.71`.
   - **Bước 6 (Product Search — `PRODUCT_SEARCH`):** Nếu có slot tìm kiếm (`category` / `maxPriceVnd` / `color` / `size`) hoặc chứa `'tìm'`, `'mua'`, `'gợi ý'`, `'xem mẫu'`, `'có áo'`, `'có quần'`: trả `intent: 'PRODUCT_SEARCH'`, `decision: 'AUTO_REPLY'`, `confidence: 0.88`.
   - **Bước 7 (Other — Low Confidence):** Nếu câu quá ngắn hoặc không khớp luật nào -> `intent: 'OTHER'`, `decision: 'CLARIFY'`, `confidence: 0.42`.

10. `sendCustomerMessage(conversationId: string, payload: SendMessageRequest): Promise<SendMessageResponse>`
    - **Bước 1:** Chờ `delayWithLatency()`.
    - **Bước 2:** Kiểm tra `faultConfig.simulateSessionExpired` -> ném `MockApiException(401, 'SESSION_EXPIRED', ...)`.
    - **Bước 3:** Kiểm tra `faultConfig.simulateRateLimited` -> ném `MockApiException(429, 'RATE_LIMITED', ...)`.
    - **Bước 4:** Chuẩn hóa `trimmed = payload.content.trim()`. Kiểm tra `trimmed.length === 0 || trimmed.length > 1000` -> ném `MockApiException(400, 'VALIDATION_ERROR', ...)`. Kiểm tra `payload.clientMessageId.trim().length === 0` -> ném `400 VALIDATION_ERROR`.
    - **Bước 5:** Tìm `conversation` theo `conversationId` (`404 NOT_FOUND`), xác thực `payload.sessionToken` (`401 SESSION_EXPIRED`).
    - **Bước 6 (Kiểm tra Idempotency `BR-CT-05`):** Tạo `idemKey = ${conversationId}::${payload.clientMessageId}`. Nếu đã tồn tại trong `idempotencyStore`:
      - Nếu `existing.normalizedContent === trimmed` -> trả nguyên `existing.response` với `isDuplicateReplay: true`.
      - Nếu khác nội dung -> ném `MockApiException(409, 'CONFLICT', 'Mã clientMessageId đã được dùng cho nội dung khác.')`.
    - **Bước 7 (Kiểm tra trạng thái `CLOSED`):** Nếu `conversation.state === 'CLOSED'` -> ném `MockApiException(409, 'CONFLICT', 'Hội thoại đã đóng và không tự động mở lại. Vui lòng tạo hội thoại mới.')`.
    - **Bước 8 (Commit Customer Message):** Tăng `conversation.lastSeq += 1`, tạo `customerMessage` (`senderType: 'CUSTOMER'`), lưu vào `messagesStore[conversationId]`. Nếu `conversation.state === 'AGENT_ACTIVE' || conversation.state === 'WAITING_AGENT'`, tăng `conversation.unreadForStaff += 1`. Cập nhật `lastMessagePreview`, `updatedAt`. Phát sự kiện realtime `'MESSAGE_CREATED'` và `'CONVERSATION_UPDATED'`.
    - **Bước 9:** Nếu `conversation.state !== 'BOT_ACTIVE'` (đang chờ hoặc đang chat với Staff): lưu `idempotencyStore`, trả ngay `SendMessageResponse` với `scheduledBotReplyPending: false`.
    - **Bước 10 (ML Fail-safe `BR-CT-06`):** Nếu `faultConfig.simulateMlOutage === true`:
      - Chuyển `conversation.state = 'WAITING_AGENT'`, tạo `HandoffEventDto('REQUESTED', 'SYSTEM', null, 'Hệ thống AI', 'ML Service gián đoạn (503 ML_UNAVAILABLE)')`.
      - Chèn thêm 1 tin `SYSTEM` (`seq = lastSeq + 1`) thông báo đang chuyển nhân viên hỗ trợ.
      - Tạo `mlFallbackError: { code: 'ML_UNAVAILABLE', message: 'Dịch vụ AI tạm thời quá tải (503), hội thoại đã chuyển sang hàng đợi nhân viên.', requestId }`. Lưu `idempotencyStore`, trả `SendMessageResponse`.
    - **Bước 11 (Phân loại & Lên lịch Bot Reply chống Race Condition `BR-CT-04`):**
      - Gọi `prediction = classifyIntentMock(trimmed)`, gán vào `customerMessage.prediction` và cập nhật `conversation.lastIntent`, `conversation.lastDecision`.
      - Nếu `prediction.decision === 'HANDOFF'`: chuyển ngay `conversation.state = 'WAITING_AGENT'`, ghi `HandoffEventDto('REQUESTED')`, chèn đồng bộ tin `SYSTEM` thông báo đã đưa vào hàng đợi nhân viên (`immediateReplyMessage`), lưu `idempotencyStore`, trả kết quả.
      - Nếu `prediction.decision === 'AUTO_REPLY' || prediction.decision === 'CLARIFY'`: lên lịch `setTimeout` (`600ms`) tạo tin nhắn Bot trả lời. Trong callback `setTimeout`:
        - **Kiểm tra lại `currentConv.state === 'BOT_ACTIVE'` (`BR-CT-04`)**. Nếu đã chuyển sang `'AGENT_ACTIVE' | 'WAITING_AGENT' | 'CLOSED'`, return bỏ qua hoàn toàn.
        - Sinh nội dung Bot dựa trên `productsStore` (chỉ lấy `isActive === true`) và `faqsStore` (chỉ lấy `isActive === true`), tăng `seq`, phát `'MESSAGE_CREATED'` nếu `faultConfig.simulateWsDisconnected === false`.

11. `requestHumanHandoff(conversationId: string, payload: HandoffRequestPayload): Promise<ConversationSummaryDto>`
    - Kiểm tra token (`401`), kiểm tra hội thoại tồn tại (`404`). Nếu đang `'CLOSED'`, ném `409 CONFLICT`. Nếu đã `'WAITING_AGENT'` hoặc `'AGENT_ACTIVE'`, trả luôn hội thoại hiện tại (idempotent state). Ngược lại chuyển `'WAITING_AGENT'`, thêm `HandoffEventDto('REQUESTED')`, chèn tin `'SYSTEM'`, phát realtime, trả `ConversationSummaryDto`.

12. `getStaffUsers(): StaffUserDto[]` & `getStaffConversations(staffUserId, stateFilter)` & `getConversationMessagesForStaff(conversationId, staffUserId)`
    - Xác thực `staffUserId` tồn tại trong `INITIAL_STAFF_USERS` (`401`). `getStaffConversations` lọc theo `stateFilter` (nếu khác `'ALL'`) và sắp xếp theo ưu tiên `'WAITING_AGENT'` lên đầu, sau đó theo `updatedAt` giảm dần.

13. `claimConversation(conversationId: string, payload: ClaimConversationRequest): Promise<ConversationSummaryDto>`
    - Xác thực `staffUserId`. Tìm `conversation` (`404`).
    - Nếu `conversation.state === 'CLOSED'` -> ném `409 CONFLICT`.
    - Nếu `conversation.state === 'AGENT_ACTIVE' && conversation.assignedStaffId !== staff.id` -> ném `409 CONFLICT` (`TC-HO-04`: chống 2 nhân viên nhận trùng 1 hội thoại).
    - Hủy bộ đếm Bot đang chờ (nếu có) trong `pendingBotTimers` cho `conversationId`.
    - Cập nhật `state = 'AGENT_ACTIVE'`, `assignedStaffId = staff.id`, `assignedStaffName = staff.fullName`, `unreadForStaff = 0`. Ghi `HandoffEventDto('CLAIMED')`, thêm tin `'SYSTEM'`, phát realtime.

14. `sendStaffMessage(conversationId: string, payload: StaffReplyRequest): Promise<MessageDto>`
    - Kiểm tra độ dài `1..1000` (`400 VALIDATION_ERROR`). Kiểm tra `staffUserId` (`401`).
    - Kiểm tra `conversation.state === 'AGENT_ACTIVE'` và `conversation.assignedStaffId === staff.id` (nếu chưa claim hoặc thuộc nhân viên khác -> ném `409 CONFLICT` hoặc `403 FORBIDDEN`).
    - Kiểm tra Idempotency `${conversationId}::${payload.clientMessageId}`.
    - Tăng `seq`, tạo `MessageDto` với `senderType: 'STAFF'`, lưu vào store. Nếu `faultConfig.simulateWsDisconnected === false`, phát `'MESSAGE_CREATED'` (còn nếu đang giả lập rớt WS thì tin vẫn lưu vào `messagesStore` để Widget backfill sau bằng `afterSeq`).

15. `returnConversationToBot(conversationId: string, payload: ReturnToBotRequest): Promise<ConversationSummaryDto>` & `closeConversation(conversationId: string, payload: CloseConversationRequest): Promise<ConversationSummaryDto>`
    - `returnConversationToBot`: Kiểm tra state khác `'CLOSED'` (`409`), kiểm tra nhân viên hợp lệ, chuyển `state = 'BOT_ACTIVE'`, `assignedStaffId = null`, ghi `HandoffEventDto('RETURNED')`, chèn tin `'SYSTEM'`, phát realtime.
    - `closeConversation`: Kiểm tra chưa `'CLOSED'` (`409`), hủy timer Bot nếu còn, chuyển `state = 'CLOSED'`, ghi `HandoffEventDto('CLOSED')`, chèn tin `'SYSTEM'`, phát realtime.

16. `listProducts(activeOnly)` / `upsertProduct(staffUserId, payload)` / `listFaqs(activeOnly)` / `upsertFaq(staffUserId, payload)`
    - `upsertProduct` và `upsertFaq`: Bắt buộc kiểm tra `staff.role === 'ADMIN'`. Nếu `staff.role === 'STAFF'`, ném `MockApiException(403, 'FORBIDDEN', 'Chỉ tài khoản ADMIN mới được phép chỉnh sửa danh mục Sản phẩm và FAQ.')` (phục vụ kiểm thử `TC-ACL-03`). Validate dữ liệu đầu vào (`400 VALIDATION_ERROR`: tên rỗng, giá âm/0, tồn kho âm). Kiểm tra trùng mã `code` sản phẩm (`409 CONFLICT`). Lưu vào store và phát realtime.

#### Nhóm 2: `frontend/src/components/ChatWidget.tsx`, `AdminDashboard.tsx`, `App.tsx`

- **`ChatWidget.tsx`:**
  - `useEffect` khởi tạo phiên guest bằng `initOrRestoreGuestSession()`, cập nhật `lastSeenSeqRef`.
  - `useEffect` đăng ký `subscribeRealtime`: khi `faultConfig.simulateWsDisconnected === false` và nhận sự kiện cùng `conversationId`, cập nhật `conversation`, gộp `message` mới không trùng lặp theo `id`, nâng `lastSeenSeq`.
  - `useEffect` theo dõi `faultConfig.simulateWsDisconnected`: ngay khi chuyển từ `true` về `false`, tự động gọi `getMessagesAfterSeq(conv.id, sessionToken, lastSeenSeqRef.current)` để backfill toàn bộ tin nhắn bị lỡ và hiển thị banner thông báo số tin đã đồng bộ bù.
  - `handleSendMessage(customText?, overrideClientMsgId?)`: gửi tin nhắn kèm `clientMessageId`, lưu `lastSentAttempt` để hiển thị nút Test Idempotency (`"Gửi lại cùng key (Test 200 Replay)"` và `"Đổi text cùng key (Test 409 Conflict)"`).
  - `handleRequestHandoff()`, `handleStartNewConversation()`, `handleSelectQuickReply(text)`.
- **`AdminDashboard.tsx`:**
  - `refreshQueue()`, `handleSelectConversation(convId)`, `handleClaim()`, `handleSendReply()`, `handleReturnToBot()`, `handleCloseConversation()`.
  - `handleSaveProduct()`, `handleToggleProductActive(product)`, `handleSaveFaq()`, `handleToggleFaqActive(faq)` kèm hiển thị banner lỗi `403 FORBIDDEN` rõ ràng nếu đang đóng vai `STAFF_01`.
- **`App.tsx`:**
  - `handleToggleFault(key, value)`, `handleLatencyChange(ms)`, `handleResetMockData()`, chuyển đổi chế độ xem `SPLIT` / `WIDGET_ONLY` / `ADMIN_ONLY`.

---

## PHẦN C: CODE LÕI GIẢI SẴN 100% (DROP-IN HARD LOGIC)

### C.1. Tài liệu Wireframe & Kịch bản (`docs/W1_TV3_Wireframe_Va_Scenarios.md`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `docs/W1_TV3_Wireframe_Va_Scenarios.md`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

````markdown
# TÀI LIỆU WIREFRAME & KỊCH BẢN HÀNH TRÌNH — TUẦN 1 (TV3: LÊ TRÍ ANH)

- **Dự án:** Hệ thống Web Chat Chăm sóc Khách hàng & Tư vấn Sản phẩm Tích hợp AI (`ai-team4-project`)
- **Phiên bản đặc tả đối chiếu:** `Đặc tả Bài Toán.pdf` v2.0 (30/10/2026)
- **Người lập:** TV3 — Lê Trí Anh (Frontend Lead)
- **Mốc hoàn thành Tuần 1:** 28/10/2026 21:00

---

## PHẦN 1: WIREFRAME CHAT WIDGET (`widget-web`)

### 1.1. Trạng thái `BOT_ACTIVE` (Bot đang hỗ trợ + Gợi ý sản phẩm & Quick Replies)

```text
+-------------------------------------------------------------------+
| [Store Assistant]  Trạng thái: [BOT_ACTIVE]      [WS: CONNECTED]  |
| Phiên: conv_001 | seq đã nhận: #4          [+ Hội thoại mới]      |
+-------------------------------------------------------------------+
|  (i) Mạng ổn định | Idempotency Key: msg_1730... [Cũ]             |
+-------------------------------------------------------------------+
|                                                                   |
|  [BOT - 09:00]                                                    |
|  Xin chào! Tôi là trợ lý AI. Bạn cần tìm sản phẩm hay hỏi phí     |
|  ship, đổi trả?                                                   |
|  +-----------------------+ +-----------------------+              |
|  | Tìm áo thun đen <300k | | Phí giao hàng?        |              |
|  +-----------------------+ +-----------------------+              |
|                                                                   |
|                                        [KHÁCH - 09:01] (seq #2)   |
|                        Tìm áo thun đen size L dưới 300k giúp shop |
|                                                                   |
|  [BOT - 09:01] (seq #3)                                           |
|  Mình tìm thấy 2 mẫu áo thun màu đen có size L dưới 300.000đ:     |
|  +----------------------------+ +----------------------------+    |
|  | [SP001] Áo Thun Cotton Đen | | [SP002] Áo Thun Boxy Đen   |    |
|  | Giá: 199.000đ | Tồn: 24    | | Giá: 259.000đ | Tồn: 15    |    |
|  | Size: S, M, L, XL          | | Size: M, L, XL             |    |
|  +----------------------------+ +----------------------------+    |
|                                                                   |
+-------------------------------------------------------------------+
| [Công cụ kiểm thử nhanh]                                          |
| [Gửi lại cùng Key (200 Replay)] [Đổi text cùng Key (409 Conflict)]|
+-------------------------------------------------------------------+
| [ Nhập câu hỏi của bạn (1-1000 ký tự)...            ] [Gửi] [NV]  |
+-------------------------------------------------------------------+
```

### 1.2. Trạng thái `WAITING_AGENT` (Chờ nhân viên nhận xử lý) & `AGENT_ACTIVE` (Nhân viên trực tiếp tư vấn)

```text
+-------------------------------------------------------------------+
| [Store Assistant]  Trạng thái: [WAITING_AGENT]   [WS: CONNECTED]  |
| Đã chuyển hàng đợi lúc 09:05 | Nhân viên: Chưa có người nhận       |
+-------------------------------------------------------------------+
|  [SYSTEM] Cuộc hội thoại đã chuyển sang hàng đợi nhân viên.       |
|           Vui lòng chờ nhân viên tiếp nhận trong giây lát.        |
+-------------------------------------------------------------------+
|  [Ô nhập vẫn cho phép khách bổ sung thông tin đơn hàng tới Staff] |
+-------------------------------------------------------------------+

>>> Sau khi Staff bấm Claim (nhận xử lý):

+-------------------------------------------------------------------+
| [Store Assistant]  Trạng thái: [AGENT_ACTIVE]    [WS: CONNECTED]  |
| Phụ trách: Nguyễn Minh Khoa (STAFF_01)                            |
+-------------------------------------------------------------------+
|  [SYSTEM] Nhân viên Nguyễn Minh Khoa đã tiếp nhận cuộc hội thoại. |
|  [STAFF - Nguyễn Minh Khoa]                                       |
|  Chào bạn, mình đã kiểm tra mã đơn #DH889 giúp bạn rồi nhé!       |
+-------------------------------------------------------------------+
```

### 1.3. Trạng thái `CLOSED` & Banner rớt mạng WS / Backfill

```text
+-------------------------------------------------------------------+
| [!] Mất kết nối WebSocket (/ws/chat). Tin nhắn Staff gửi lúc này  |
|     sẽ được tự động đồng bộ bù qua afterSeq khi có mạng trở lại.   |
+-------------------------------------------------------------------+

+-------------------------------------------------------------------+
| [OK] Đã khôi phục kết nối: Tự động đồng bộ bù 2 tin nhắn mới.     |
+-------------------------------------------------------------------+

+-------------------------------------------------------------------+
| [Store Assistant]  Trạng thái: [CLOSED]                           |
| [LOCKED] Hội thoại đã đóng. Hệ thống không tự mở lại phiên cũ.    |
|                                      [ Bắt đầu hội thoại mới -> ] |
+-------------------------------------------------------------------+
```

---

## PHẦN 2: WIREFRAME STAFF / ADMIN CONSOLE (`admin-web`)

```text
+=================================================================================+
| STAFF / ADMIN CONSOLE      Tài khoản: [ADMIN_01 (ADMIN) v]  | Vai trò: ADMIN    |
| Tabs:  [ (1) Hàng đợi & Chat (2) ]   [ (2) Quản lý Sản phẩm ]   [ (3) Quản lý FAQ] |
+=================================================================================+

--- TAB 1: HÀNG ĐỢI & HỘI THOẠI ---
+----------------------------+----------------------------------------------------+
| Lọc: [Tất cả] [WAITING]    | Phiên: conv_seed_wait_01  State: [WAITING_AGENT]   |
|      [AGENT] [BOT] [CLOSED]| Khách: Khách hàng #098 | Staff: Chưa gán           |
|----------------------------| [Nhận xử lý (Claim)] [Trả về Bot] [Đóng hội thoại] |
| > conv_seed_wait_01        |----------------------------------------------------|
|   [WAITING_AGENT] Unread:2 | LỊCH SỬ TIN NHẮN (Đồng bộ realtime):               |
|   "Kiểm tra đơn #DH102..." |  [CUSTOMER] Cho mình hỏi đơn #DH102 giao chưa?     |
|----------------------------|  [SYSTEM] Hard Rule: Đơn cá nhân -> Hàng đợi Staff|
|   conv_001                 |----------------------------------------------------|
|   [BOT_ACTIVE]             | AI PREDICTION & SLOTS (Tin gần nhất):              |
|   "Áo thun đen size L..."  |  Intent: HUMAN_SUPPORT | Decision: HANDOFF (0.99)  |
|----------------------------|  Safety Override: TRUE (HARD_RULE_PERSONAL_ORDER)  |
|   conv_seed_closed_02      |  Slots: { category: null, maxPriceVnd: null, ... } |
|   [CLOSED]                 |  Handoff Logs: [REQUESTED] bởi Hệ thống            |
|                            |----------------------------------------------------|
|                            | [Nhập tin nhắn Staff trả lời khách... ] [Gửi Staff] |
+----------------------------+----------------------------------------------------+

--- TAB 2 & 3: QUẢN LÝ SẢN PHẨM / FAQ (Chỉ ADMIN có quyền lưu - STAFF bị 403) ---
+---------------------------------------------------------------------------------+
| Danh sách Sản phẩm (12) | [ + Thêm mới / Chỉnh sửa ]                            |
| Mã     | Tên                  | Danh mục | Giá      | Tồn | Trạng thái | Sửa    |
| SP001  | Áo Thun Cotton Đen   | ao_thun  | 199.000đ | 24  | [ACTIVE]   | [Chọn] |
| ...                                                                             |
| Form Cập nhật: Mã [SP001] Tên [...] Giá [199000] [x] Đang kinh doanh [Lưu SP]  |
+---------------------------------------------------------------------------------+
```

---

## PHẦN 3: 8 KỊCH BẢN HÀNH TRÌNH KHÁCH HÀNG & NHÂN VIÊN (`SC-01` ĐẾN `SC-08`)

| Mã Kịch bản | Tên Kịch bản & Ánh xạ UC/TC | Các bước thực hiện trên Prototype Mock | Kết quả mong đợi (Acceptance Criteria) |
| :--- | :--- | :--- | :--- |
| **SC-01** | **Tư vấn tìm sản phẩm có trích xuất Slot** (`UC-01`, `UC-02`, `UC-03`, `BR-CT-02`, `TC-PROD-01`, `TC-SLOT-01`) | 1. Mở app, kiểm tra Widget khởi tạo phiên `BOT_ACTIVE` và lưu token vào `sessionStorage`.<br>2. Nhập `"Tìm áo thun đen size L dưới 300k"` rồi bấm Gửi. | Tin nhắn khách tăng `seq = 2`. Bot trả lời kèm thẻ gợi ý sản phẩm `SP001` (199k) và `SP002` (259k). Bảng AI Inspector bên Admin hiện `intent: PRODUCT_SEARCH`, `slots: { category: 'ao_thun', color: 'đen', size: 'L', maxPriceVnd: 300000 }`. |
| **SC-02** | **Làm rõ FAQ nhiều nhánh con (Disambiguation)** (`BR-CT-01`, `TC-FAQ-01`, `TC-FAQ-02`) | 1. Khách nhập câu hỏi chung chung `"Chính sách giao hàng bên shop thế nào?"`.<br>2. Quan sát quyết định Bot.<br>3. Bấm Quick Reply `"Phí giao hàng bao nhiêu?"`. | Bước 1 Bot trả `decision: CLARIFY`, hiển thị 3 nút Quick Reply (`Phí giao hàng bao nhiêu?`, `Giao hàng mất bao lâu?`, `Có ship COD không?`). Bước 3 Bot trả lời chính xác nội dung FAQ `SHIPPING_FEE` (`AUTO_REPLY`). |
| **SC-03** | **Hard Safety Override khi nhắc mã đơn cá nhân / khiếu nại** (`BR-CT-03`, `UC-05`, `TC-AI-02`, `TC-HO-01`) | 1. Khách nhập `"Đơn #DH889 của tôi giao sai màu, tôi muốn khiếu nại"`.<br>2. Quan sát trạng thái Widget và Tab Hàng đợi Admin. | Bỏ qua câu trả lời Bot tự động; hệ thống ép `intent: HUMAN_SUPPORT`, `decision: HANDOFF`, `safetyOverrideApplied: true`. Trạng thái chuyển `WAITING_AGENT`, xuất hiện đầu hàng đợi Staff. |
| **SC-04** | **Chuyển nhân viên thủ công, Claim & Tránh Race Condition** (`BR-CT-04`, `TC-HO-02`, `TC-HO-04`) | 1. Khách bấm `"Gặp nhân viên tư vấn"`.<br>2. Tại Admin Console (`STAFF_01`), bấm `Nhận xử lý (Claim)`.<br>3. Gửi tin nhắn từ Staff, sau đó thử đổi sang `ADMIN_01` bấm Claim lại chính phiên đó.<br>4. Test trường hợp gửi tin khách khi `BOT_ACTIVE` rồi bấm Claim ngay trong 600ms. | Sau bước 2: state chuyển `AGENT_ACTIVE`. Bước 3: `ADMIN_01` bị chặn với lỗi `409 CONFLICT` (đã có nhân viên khác phụ trách). Bước 4: timer Bot bị hủy (`BR-CT-04`), không chèn nhầm câu trả lời Bot sau khi đã Claim. |
| **SC-05** | **Đóng hội thoại & Khóa không tự mở lại (`CLOSED`), Trả về Bot** (`UC-05`, `TC-HO-05`, `FR-13`) | 1. Staff bấm `Trả về Bot`, khách chat lại -> Bot trả lời bình thường.<br>2. Staff bấm `Claim` lại rồi bấm `Đóng hội thoại`.<br>3. Khách thử gửi thêm tin vào phiên đã đóng. | Bước 3 trả lỗi `409 CONFLICT` (hội thoại đã đóng, không tự mở lại). Nút `"Bắt đầu hội thoại mới"` xuất hiện cho khách tạo phiên mới hoàn toàn. |
| **SC-06** | **Kiểm thử Idempotency `clientMessageId`** (`BR-CT-05`, `TC-IDEM-01`, `TC-IDEM-02`, `TC-IDEM-03`) | 1. Khách gửi 1 câu bình thường.<br>2. Bấm `"Gửi lại cùng Key (200 Replay)"`.<br>3. Sửa text ở ô nhập rồi bấm `"Đổi text cùng Key (409 Conflict)"`. | Bước 2 không tạo thêm dòng tin mới, hiển thị thông báo `Replay 200 OK`. Bước 3 bắn lỗi `409 CONFLICT` do đụng `clientMessageId` khác nội dung. |
| **SC-07** | **Mất kết nối WS `/ws/chat` -> Backfill `afterSeq` & Lỗi ML 503** (`UC-02`, `BR-CT-06`, `TC-RT-03`, `TC-ML-ERR-01`) | 1. Bật công tắc `Giả lập rớt WS (/ws/chat)`. Staff gửi 2 tin nhắn từ Admin.<br>2. Tắt công tắc rớt WS.<br>3. Bật công tắc `Giả lập ML 503` rồi khách gửi tin nhắn mới. | Bước 1: Widget chưa hiện tin Staff. Bước 2: Widget tự gọi `afterSeq` đồng bộ đủ 2 tin bị lỡ theo đúng `seq`. Bước 3: Tin khách vẫn lưu được vào lịch sử (`seq` tăng chuẩn), hiện thông báo `ML_UNAVAILABLE (503)` và chuyển `WAITING_AGENT`. |
| **SC-08** | **Quản trị Sản phẩm / FAQ & Kiểm tra RBAC (`403 FORBIDDEN`)** (`UC-06`, `BR-CT-07`, `TC-ACL-03`, `TC-ADM-01..03`) | 1. Chọn tài khoản `STAFF_01 (STAFF)`, mở Tab Sản phẩm và bấm `Lưu Sản phẩm`.<br>2. Đổi sang `ADMIN_01 (ADMIN)`, thêm/tắt trạng thái 1 sản phẩm và 1 FAQ rồi quay lại ChatWidget hỏi Bot. | Bước 1: bị chặn với banner `403 FORBIDDEN`. Bước 2: lưu thành công; sản phẩm/FAQ bị tắt (`isActive = false`) lập tức không còn xuất hiện trong câu trả lời mới của Bot. |

---

## PHẦN 4: XÁC NHẬN NỘI BỘ NHÓM 4

| Vai trò | Họ và tên | Nội dung kiểm tra & xác nhận | Trạng thái |
| :--- | :--- | :--- | :--- |
| **Tác giả (TV3 - Frontend Lead)** | Lê Trí Anh | Hoàn thiện wireframe widget/admin và 8 kịch bản `SC-01..SC-08` | `[ ] Đã rà soát & ký xác nhận` |
| **Backend Lead (TV2)** | Dũng | Đối chiếu state machine, lỗi `400/401/403/404/409/429/503`, `afterSeq`, `clientMessageId` | `[ ] Đã thống nhất hợp đồng` |
| **Data & QA (TV4)** | Lê Bá Tùng Dương | Đối chiếu danh sách `SC-01..SC-08` với `TC-*` và `RTM` | `[ ] Đã nghiệm thu kịch bản` |
````

---

### C.2. Mẫu & File Nhật ký Sử dụng AI (`AI_Usage_Log/TEMPLATE.md` & `AI_Usage_Log/W1_TV3_LeTriAnh_Log.md`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `AI_Usage_Log/TEMPLATE.md`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

````markdown
# MẪU NHẬT KÝ SỬ DỤNG AI (AI USAGE LOG TEMPLATE)

> Quy chuẩn bắt buộc theo `TaiLieu/AI_Midterm_Project.pdf` (Mục II) và `TaiLieu/Đặc tả Bài Toán.pdf` (Mục 12.2):
> - Ghi lại trung thực sau mỗi phiên làm việc/cập nhật mã nguồn.
> - Không đánh giá theo số lượng prompt, mà đánh giá theo chất lượng kiểm chứng và giải thích.
> - Nghiêm cấm bịa đặt prompt, bịa đặt kết quả kiểm chứng, hoặc sao chép máy móc không hiểu mã nguồn.

## Bảng Tổng hợp Tương tác

| Mã tương tác | Thời gian | Công cụ AI | Mục đích | Prompt đầy đủ | Phản hồi đầy đủ | Nhận xét, đánh giá | Nội dung được sử dụng | Nội dung chỉnh sửa hoặc loại bỏ | Cách kiểm chứng | Kết quả áp dụng |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `AI-Wx-TVy-001` | `YYYY-MM-DD HH:mm` | Tên công cụ + Model | Mục đích cụ thể | Dán nguyên văn prompt (kèm các lần chỉnh prompt nếu đa lượt) | Tóm tắt cấu trúc + dẫn link file/artifact phản hồi | Phân tích điểm đúng/sai/giới hạn của AI | Phần giữ nguyên dùng lại | Phần phải sửa/bỏ và lý do | Lệnh chạy, test case, đối chiếu tài liệu | Kết quả thực tế trên repo |
````

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `AI_Usage_Log/W1_TV3_LeTriAnh_Log.md`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

````markdown
# NHẬT KÝ SỬ DỤNG AI — TUẦN 1 — TV3 (LÊ TRÍ ANH)

- **Thành viên phụ trách:** Lê Trí Anh (TV3 — Frontend Lead)
- **Giai đoạn:** Tuần 1 (22/10–28/10/2026) — Wireframe Chat Widget & Admin UI + Frontend Mock Prototype
- **Nguyên tắc liêm chính:** Các trường sự thật hệ thống (thời gian, công cụ, prompt gốc, file sinh ra) được ghi nhận trực tiếp; các trường kiểm chứng & đánh giá cá nhân được đánh dấu `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` để thành viên tự thực nghiệm và hoàn thiện trước khi nộp cho TV4 (Lê Bá Tùng Dương).

| Mã tương tác | Thời gian | Công cụ AI | Mục đích | Prompt đầy đủ | Phản hồi đầy đủ | Nhận xét, đánh giá | Nội dung được sử dụng | Nội dung chỉnh sửa hoặc loại bỏ | Cách kiểm chứng | Kết quả áp dụng |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `AI-W1-TV3-001` | `2026-11-15 22:22 (+07:00)` | Antigravity AI Assistant (Architect + Execution) | Lập Hồ sơ Thi công kỹ thuật `HuongDan 1.1.1.md` cho công việc Tuần 1 của TV3 (wireframe widget/admin, kịch bản, khung chat & admin UI dùng mock data) không phụ thuộc Backend | `"Tuần 1 (22/10–28/10): Vẽ wireframe Chat Widget & Admin UI; dựng component khung chat chạy thử bằng dữ liệu giả (mock) mà không cần chờ Dũng code xong Backend. Bắt đầu thực hiện phần này đi. Tạo file hướng dẫn thực thi chi tiết - HuongDan 1.1.1.md - cho model khác thực hiện và ghi log"` (kèm ràng buộc vai trò Principal Architect 5 phần A-E). | AI xuất đầy đủ `HuongDan 1.1.1.md` gồm 5 phần (Bản đồ file/Import, Hợp đồng TypeScript & hàm, Code trọn vẹn 16 file cho `docs/`, `AI_Usage_Log/`, `frontend/src/*`, Diff `README.md`, và 17 bước thực thi/E2E) và khởi tạo thư mục `AI_Usage_Log/`. Xem chi tiết tại `HuongDan 1.1.1.md`. | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Đọc lại HuongDan 1.1.1.md và đối chiếu với Đặc tả Bài Toán.pdf v2.0 xem có lệch enum/luồng nào không]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Liệt kê các module hợp đồng và component được giữ nguyên]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Ghi rõ phần đã tự sửa đổi hoặc lược bỏ so với gợi ý của AI]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Đối chiếu từng bảng trong Đặc tả Bài Toán.pdf + kiểm tra Select-String các phần A-E]` | Đã tạo `HuongDan 1.1.1.md` sẵn sàng bàn giao cho Worker Model thi công mã nguồn. |
| `AI-W1-TV3-002` | `[Worker Model điền thời điểm chạy]` | `[Worker Model điền tên công cụ/model thực thi]` | Thực thi toàn bộ 17 bước trong `HuongDan 1.1.1.md` để dựng `docs/W1_TV3_Wireframe_Va_Scenarios.md`, ứng dụng `frontend/` và cập nhật `README.md` | `"Đọc và thực hiện chính xác 100% Hồ sơ Thi công trong file HuongDan 1.1.1.md theo đúng PHẦN E (Bước 1 đến Bước 17), chạy kiểm tra tsc và vite build, báo cáo kết quả."` | `[Worker Model điền tóm tắt kết quả chạy các bước 1-17 và output thực tế của tsc/build]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Tự giải thích lại state machine, idempotency, afterSeq, RBAC trong code vừa sinh]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Dán kết quả chạy npx tsc --noEmit, npm run build và test tay SC-01..SC-08 trên trình duyệt]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` |
````

---

### C.3. Cấu hình Dự án Frontend (`frontend/package.json`, `tsconfig.json`, `vite.config.ts`, `index.html`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `frontend/package.json`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

```json
{
  "name": "ai-team4-chat-frontend",
  "private": true,
  "version": "0.1.0",
  "type": "module",
  "scripts": {
    "dev": "vite",
    "build": "tsc --noEmit && vite build",
    "preview": "vite preview",
    "typecheck": "tsc --noEmit"
  },
  "dependencies": {
    "lucide-react": "0.454.0",
    "react": "18.3.1",
    "react-dom": "18.3.1"
  },
  "devDependencies": {
    "@types/react": "18.3.12",
    "@types/react-dom": "18.3.1",
    "@vitejs/plugin-react": "4.3.3",
    "typescript": "5.6.3",
    "vite": "5.4.10"
  }
}
```

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `frontend/tsconfig.json`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

```json
{
  "compilerOptions": {
    "target": "ES2020",
    "useDefineForClassFields": true,
    "lib": ["ES2020", "DOM", "DOM.Iterable"],
    "module": "ESNext",
    "skipLibCheck": true,
    "moduleResolution": "Bundler",
    "allowImportingTsExtensions": false,
    "resolveJsonModule": true,
    "isolatedModules": true,
    "noEmit": true,
    "jsx": "react-jsx",
    "strict": true,
    "noUnusedLocals": true,
    "noUnusedParameters": true,
    "noFallthroughCasesInSwitch": true
  },
  "include": ["src"]
}
```

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `frontend/vite.config.ts`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

```typescript
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    host: '127.0.0.1'
  }
});
```

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `frontend/index.html`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

```html
<!doctype html>
<html lang="vi">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
    <title>AI Team 4 — Web Chat & Admin Console (W1 Mock Prototype)</title>
  </head>
  <body>
    <div id="root"></div>
    <script type="module" src="/src/main.tsx"></script>
  </body>
</html>
```

---

### C.4. Hợp đồng Kiểu Dữ liệu (`frontend/src/types/contracts.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `frontend/src/types/contracts.ts`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

```typescript
export type IntentLabel =
  | 'PRODUCT_SEARCH'
  | 'PRODUCT_INFO'
  | 'SHIPPING_POLICY'
  | 'RETURN_POLICY'
  | 'HUMAN_SUPPORT'
  | 'OTHER';

export type FaqSubtopic =
  | 'SHIPPING_FEE'
  | 'DELIVERY_TIME'
  | 'COD_POLICY'
  | 'RETURN_TIMEFRAME'
  | 'RETURN_CONDITION'
  | 'REFUND_METHOD'
  | 'GENERAL';

export type ConversationState =
  | 'BOT_ACTIVE'
  | 'WAITING_AGENT'
  | 'AGENT_ACTIVE'
  | 'CLOSED';

export type SenderType = 'CUSTOMER' | 'BOT' | 'STAFF' | 'SYSTEM';

export type PredictionDecision = 'AUTO_REPLY' | 'HANDOFF' | 'CLARIFY';

export type HandoffEventType = 'REQUESTED' | 'CLAIMED' | 'RETURNED' | 'CLOSED';

export type StaffRole = 'STAFF' | 'ADMIN';

export type ProductCategory =
  | 'ao_thun'
  | 'so_mi'
  | 'quan_jeans'
  | 'ao_khoac'
  | 'phu_kien';

export type ApiErrorCode =
  | 'VALIDATION_ERROR'
  | 'SESSION_EXPIRED'
  | 'FORBIDDEN'
  | 'NOT_FOUND'
  | 'CONFLICT'
  | 'RATE_LIMITED'
  | 'ML_UNAVAILABLE'
  | 'WS_DISCONNECTED';

export interface ApiErrorResponse {
  code: ApiErrorCode;
  message: string;
  requestId: string;
  details?: Record<string, string | number | boolean>;
}

export class MockApiException extends Error {
  public readonly httpStatus: number;
  public readonly payload: ApiErrorResponse;

  constructor(httpStatus: number, payload: ApiErrorResponse) {
    super(payload.message);
    this.name = 'MockApiException';
    this.httpStatus = httpStatus;
    this.payload = payload;
  }
}

export interface ExtractedSlotsDto {
  category: ProductCategory | null;
  maxPriceVnd: number | null;
  size: string | null;
  color: string | null;
  productCode: string | null;
}

export interface ProductDto {
  id: string;
  code: string;
  name: string;
  category: ProductCategory;
  priceVnd: number;
  sizes: string[];
  colors: string[];
  material: string;
  stockQty: number;
  isActive: boolean;
  description: string;
}

export interface FaqDto {
  id: string;
  intent: 'SHIPPING_POLICY' | 'RETURN_POLICY';
  subtopic: FaqSubtopic;
  title: string;
  answerTemplate: string;
  keywords: string[];
  isActive: boolean;
  updatedAt: string;
}

export interface StaffUserDto {
  id: string;
  fullName: string;
  email: string;
  role: StaffRole;
}

export interface CustomerSessionDto {
  sessionId: string;
  sessionToken: string;
  conversationId: string;
  guestDisplayName: string;
  createdAt: string;
}

export interface IntentPredictionDto {
  id: string;
  messageId: string;
  intent: IntentLabel;
  subtopic: FaqSubtopic | null;
  confidence: number;
  decision: PredictionDecision;
  safetyOverrideApplied: boolean;
  safetyReason: string | null;
  extractedSlots: ExtractedSlotsDto;
  latencyMs: number;
  modelVersion: string;
  createdAt: string;
}

export interface HandoffEventDto {
  id: string;
  conversationId: string;
  eventType: HandoffEventType;
  actorType: SenderType;
  actorId: string | null;
  actorName: string;
  reason: string;
  createdAt: string;
}

export interface MessageDto {
  id: string;
  conversationId: string;
  seq: number;
  clientMessageId: string | null;
  senderType: SenderType;
  senderName: string;
  content: string;
  createdAt: string;
  prediction: IntentPredictionDto | null;
  suggestedProducts: ProductDto[];
  quickReplies: string[];
}

export interface ConversationSummaryDto {
  id: string;
  customerSessionId: string;
  guestDisplayName: string;
  state: ConversationState;
  assignedStaffId: string | null;
  assignedStaffName: string | null;
  lastSeq: number;
  lastMessagePreview: string;
  lastIntent: IntentLabel | null;
  lastDecision: PredictionDecision | null;
  unreadForStaff: number;
  updatedAt: string;
}

export interface GuestSessionInitResponse {
  session: CustomerSessionDto;
  conversation: ConversationSummaryDto;
  messages: MessageDto[];
}

export interface SendMessageRequest {
  sessionToken: string;
  clientMessageId: string;
  content: string;
}

export interface SendMessageResponse {
  conversation: ConversationSummaryDto;
  customerMessage: MessageDto;
  immediateReplyMessage: MessageDto | null;
  isDuplicateReplay: boolean;
  scheduledBotReplyPending: boolean;
  mlFallbackError: ApiErrorResponse | null;
}

export interface BackfillMessagesResponse {
  conversation: ConversationSummaryDto;
  missedMessages: MessageDto[];
  latestSeq: number;
}

export interface HandoffRequestPayload {
  sessionToken: string;
  reason: string;
}

export interface ClaimConversationRequest {
  staffUserId: string;
}

export interface StaffReplyRequest {
  staffUserId: string;
  clientMessageId: string;
  content: string;
}

export interface ReturnToBotRequest {
  staffUserId: string;
  reason: string;
}

export interface CloseConversationRequest {
  staffUserId: string;
  reason: string;
}

export interface ProductUpsertRequest {
  id?: string;
  code: string;
  name: string;
  category: ProductCategory;
  priceVnd: number;
  sizes: string[];
  colors: string[];
  material: string;
  stockQty: number;
  isActive: boolean;
  description: string;
}

export interface FaqUpsertRequest {
  id?: string;
  intent: 'SHIPPING_POLICY' | 'RETURN_POLICY';
  subtopic: FaqSubtopic;
  title: string;
  answerTemplate: string;
  keywords: string[];
  isActive: boolean;
}

export interface MockNetworkFaultConfig {
  simulateWsDisconnected: boolean;
  simulateMlOutage: boolean;
  simulateSessionExpired: boolean;
  simulateRateLimited: boolean;
  artificialLatencyMs: number;
}

export interface RealtimeEventEnvelope {
  type:
    | 'MESSAGE_CREATED'
    | 'CONVERSATION_UPDATED'
    | 'FAULT_CONFIG_UPDATED'
    | 'STORE_RESET';
  conversationId: string;
  conversation: ConversationSummaryDto | null;
  message: MessageDto | null;
  timestamp: string;
}
```

---

### C.5. Dữ liệu Khởi tạo Mẫu (`frontend/src/mocks/seedData.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `frontend/src/mocks/seedData.ts`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

```typescript
import type {
  ConversationSummaryDto,
  FaqDto,
  HandoffEventDto,
  MessageDto,
  ProductDto,
  StaffUserDto
} from '../types/contracts';

export const INITIAL_PRODUCTS: ProductDto[] = [
  {
    id: 'prod_01',
    code: 'SP001',
    name: 'Áo Thun Cotton Basic Cổ Tròn',
    category: 'ao_thun',
    priceVnd: 199000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['đen', 'trắng', 'xám'],
    material: '100% Cotton Compact 220gsm thấm hút mồ hôi',
    stockQty: 24,
    isActive: true,
    description: 'Form regular dễ phối đồ hằng ngày, không xù lông sau khi giặt máy.'
  },
  {
    id: 'prod_02',
    code: 'SP002',
    name: 'Áo Thun Boxy Oversize Heavy',
    category: 'ao_thun',
    priceVnd: 259000,
    sizes: ['M', 'L', 'XL'],
    colors: ['đen', 'be', 'xanh navy'],
    material: 'Cotton 260gsm dày dặn đứng form',
    stockQty: 15,
    isActive: true,
    description: 'Dáng boxy trẻ trung, cổ bo dày 2.5cm hạn chế giãn.'
  },
  {
    id: 'prod_03',
    code: 'SP003',
    name: 'Áo Thun Polo Pique Phối Bo',
    category: 'ao_thun',
    priceVnd: 329000,
    sizes: ['S', 'M', 'L', 'XL', 'XXL'],
    colors: ['trắng', 'xanh rêu', 'đen'],
    material: 'Vải cá sấu Cotton Pique thoáng khí',
    stockQty: 18,
    isActive: true,
    description: 'Phù hợp đi làm và đi chơi, khuy cúc khắc logo bền màu.'
  },
  {
    id: 'prod_04',
    code: 'SP004',
    name: 'Áo Sơ Mi Oxford Tay Dài',
    category: 'so_mi',
    priceVnd: 369000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['trắng', 'xanh dương', 'be'],
    material: 'Cotton Oxford chống nhăn nhẹ',
    stockQty: 14,
    isActive: true,
    description: 'Form slim-regular lịch sự, dễ ủi phẳng.'
  },
  {
    id: 'prod_05',
    code: 'SP005',
    name: 'Áo Sơ Mi Đũi Cổ Tàu Mát Mẻ',
    category: 'so_mi',
    priceVnd: 289000,
    sizes: ['M', 'L', 'XL'],
    colors: ['trắng', 'be', 'xám'],
    material: 'Linen pha Cotton mềm nhẹ',
    stockQty: 9,
    isActive: true,
    description: 'Thoáng mát cho thời tiết nắng nóng, phù hợp dạo phố.'
  },
  {
    id: 'prod_06',
    code: 'SP006',
    name: 'Quần Jeans Slimfit Co Giãn',
    category: 'quan_jeans',
    priceVnd: 449000,
    sizes: ['28', '29', '30', '31', '32', '34'],
    colors: ['xanh dương', 'đen', 'xám'],
    material: 'Denim 98% Cotton + 2% Spandex co giãn 2 chiều',
    stockQty: 20,
    isActive: true,
    description: 'Ống ôm vừa phải, tôn dáng nhưng vẫn thoải mái vận động.'
  },
  {
    id: 'prod_07',
    code: 'SP007',
    name: 'Quần Jeans Ống Suông Straight',
    category: 'quan_jeans',
    priceVnd: 489000,
    sizes: ['29', '30', '31', '32'],
    colors: ['xanh navy', 'xanh dương', 'đen'],
    material: '100% Cotton Denim wash vintage 12oz',
    stockQty: 11,
    isActive: true,
    description: 'Form suông che khuyết điểm chân, độ bền màu cao.'
  },
  {
    id: 'prod_08',
    code: 'SP008',
    name: 'Áo Khoác Dù Windbreaker 2 Lớp',
    category: 'ao_khoac',
    priceVnd: 499000,
    sizes: ['M', 'L', 'XL'],
    colors: ['đen', 'xanh rêu', 'xám'],
    material: 'Nylon trượt nước nhẹ + Lót lưới thoáng khí',
    stockQty: 12,
    isActive: true,
    description: 'Chống gió, chống nắng UPF40+, có túi khóa kéo trong tiện lợi.'
  },
  {
    id: 'prod_09',
    code: 'SP009',
    name: 'Áo Khoác Hoodie Nỉ Bông Zip',
    category: 'ao_khoac',
    priceVnd: 549000,
    sizes: ['S', 'M', 'L', 'XL'],
    colors: ['xám', 'đen', 'đỏ đô'],
    material: 'Nỉ Cotton 380gsm giữ ấm tốt',
    stockQty: 7,
    isActive: true,
    description: 'Khóa kéo YKK mượt mà, nón 2 lớp đứng dáng.'
  },
  {
    id: 'prod_010',
    code: 'SP010',
    name: 'Nón Lưỡi Trai Kaki Thêu Chữ',
    category: 'phu_kien',
    priceVnd: 139000,
    sizes: ['FREESIZE'],
    colors: ['đen', 'be', 'xanh navy'],
    material: 'Kaki Cotton 100% có khóa điều chỉnh vòng đầu',
    stockQty: 30,
    isActive: true,
    description: 'Phù hợp vòng đầu 54-60cm, giữ form vành nón tốt.'
  },
  {
    id: 'prod_011',
    code: 'SP011',
    name: 'Túi Tote Canvas Chống Thấm Nhẹ',
    category: 'phu_kien',
    priceVnd: 179000,
    sizes: ['FREESIZE'],
    colors: ['be', 'đen'],
    material: 'Vải bố Canvas 14oz dày, có khóa miệng túi',
    stockQty: 22,
    isActive: true,
    description: 'Đựng vừa laptop 15.6 inch và tài liệu A4.'
  },
  {
    id: 'prod_012',
    code: 'SP012',
    name: 'Áo Thun Thể Thao DryFit (Mẫu Cũ)',
    category: 'ao_thun',
    priceVnd: 159000,
    sizes: ['M', 'L'],
    colors: ['xanh dương', 'đen'],
    material: 'Polyester thoáng khí nhanh khô',
    stockQty: 0,
    isActive: false,
    description: 'Sản phẩm ngừng kinh doanh tạm thời để kiểm chứng bộ lọc isActive.'
  }
];

export const INITIAL_FAQS: FaqDto[] = [
  {
    id: 'faq_01',
    intent: 'SHIPPING_POLICY',
    subtopic: 'SHIPPING_FEE',
    title: 'Phí giao hàng tiêu chuẩn & Miễn phí vận chuyển',
    answerTemplate:
      'Phí giao hàng đồng giá 25.000đ nội thành và 30.000đ toàn quốc. Đơn hàng từ 499.000đ trở lên được MIỄN PHÍ vận chuyển hoàn toàn.',
    keywords: ['phí ship', 'phí giao hàng', 'freeship', 'miễn phí vận chuyển'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_02',
    intent: 'SHIPPING_POLICY',
    subtopic: 'DELIVERY_TIME',
    title: 'Thời gian giao hàng dự kiến',
    answerTemplate:
      'Thời gian giao hàng từ 1-2 ngày làm việc đối với nội thành TP.HCM/Hà Nội và 3-5 ngày làm việc đối với các tỉnh thành khác.',
    keywords: ['bao lâu', 'mấy ngày', 'thời gian giao', 'khi nào nhận'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_03',
    intent: 'SHIPPING_POLICY',
    subtopic: 'COD_POLICY',
    title: 'Chính sách thanh toán khi nhận hàng (COD) & Kiểm hàng',
    answerTemplate:
      'Shop hỗ trợ thanh toán COD toàn quốc và cho phép đồng kiểm ngoại quan (kiểm tra đúng mẫu, đúng size, không rách) trước khi thanh toán.',
    keywords: ['cod', 'thu hộ', 'kiểm hàng', 'thanh toán khi nhận'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_04',
    intent: 'RETURN_POLICY',
    subtopic: 'RETURN_TIMEFRAME',
    title: 'Thời hạn hỗ trợ đổi size / đổi trả sản phẩm',
    answerTemplate:
      'Khách hàng được hỗ trợ đổi size hoặc đổi sản phẩm lỗi trong vòng 07 ngày kể từ ngày nhận hàng thành công.',
    keywords: ['mấy ngày', 'bao nhiêu ngày', 'thời hạn đổi trả'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_05',
    intent: 'RETURN_POLICY',
    subtopic: 'RETURN_CONDITION',
    title: 'Điều kiện sản phẩm đủ chuẩn đổi trả',
    answerTemplate:
      'Sản phẩm đổi trả cần còn nguyên tem mác, chưa qua giặt ủi, không dính mùi lạ hoặc hư hỏng do tác động bên ngoài.',
    keywords: ['điều kiện đổi trả', 'còn tem', 'chưa giặt', 'nhãn mác'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  },
  {
    id: 'faq_06',
    intent: 'RETURN_POLICY',
    subtopic: 'REFUND_METHOD',
    title: 'Hình thức & Thời gian hoàn tiền',
    answerTemplate:
      'Shop hoàn tiền qua chuyển khoản ngân hàng hoặc ví điện tử trong 24-48 giờ làm việc sau khi kho xác nhận đã nhận lại hàng.',
    keywords: ['hoàn tiền', 'chuyển khoản', 'tiền về'],
    isActive: true,
    updatedAt: '2026-10-25T09:00:00.000Z'
  }
];

export const INITIAL_STAFF_USERS: StaffUserDto[] = [
  {
    id: 'STAFF_01',
    fullName: 'Nguyễn Minh Khoa',
    email: 'khoa.staff@team4shop.vn',
    role: 'STAFF'
  },
  {
    id: 'ADMIN_01',
    fullName: 'Lê Trí Anh',
    email: 'trianh.admin@team4shop.vn',
    role: 'ADMIN'
  }
];

export function createInitialConversations(): ConversationSummaryDto[] {
  return [
    {
      id: 'conv_seed_wait_01',
      customerSessionId: 'sess_seed_wait_01',
      guestDisplayName: 'Khách hàng #098',
      state: 'WAITING_AGENT',
      assignedStaffId: null,
      assignedStaffName: null,
      lastSeq: 2,
      lastMessagePreview: 'Đơn hàng #DH102 của mình giao tới đâu rồi shop?',
      lastIntent: 'HUMAN_SUPPORT',
      lastDecision: 'HANDOFF',
      unreadForStaff: 1,
      updatedAt: '2026-10-26T09:10:00.000Z'
    },
    {
      id: 'conv_seed_closed_02',
      customerSessionId: 'sess_seed_closed_02',
      guestDisplayName: 'Khách hàng #097',
      state: 'CLOSED',
      assignedStaffId: 'STAFF_01',
      assignedStaffName: 'Nguyễn Minh Khoa',
      lastSeq: 3,
      lastMessagePreview: 'Nhân viên đã đóng hội thoại (Đã hoàn tất tư vấn).',
      lastIntent: 'SHIPPING_POLICY',
      lastDecision: 'AUTO_REPLY',
      unreadForStaff: 0,
      updatedAt: '2026-10-26T08:40:00.000Z'
    }
  ];
}

export function createInitialMessages(): Record<string, MessageDto[]> {
  return {
    conv_seed_wait_01: [
      {
        id: 'msg_seed_1',
        conversationId: 'conv_seed_wait_01',
        seq: 1,
        clientMessageId: 'seed_cli_1',
        senderType: 'CUSTOMER',
        senderName: 'Khách hàng #098',
        content: 'Đơn hàng #DH102 của mình giao tới đâu rồi shop?',
        createdAt: '2026-10-26T09:09:50.000Z',
        prediction: {
          id: 'pred_seed_1',
          messageId: 'msg_seed_1',
          intent: 'HUMAN_SUPPORT',
          subtopic: null,
          confidence: 0.99,
          decision: 'HANDOFF',
          safetyOverrideApplied: true,
          safetyReason: 'HARD_RULE_PERSONAL_ORDER',
          extractedSlots: {
            category: null,
            maxPriceVnd: null,
            size: null,
            color: null,
            productCode: null
          },
          latencyMs: 14,
          modelVersion: 'fasttext-mock-v1',
          createdAt: '2026-10-26T09:09:51.000Z'
        },
        suggestedProducts: [],
        quickReplies: []
      },
      {
        id: 'msg_seed_2',
        conversationId: 'conv_seed_wait_01',
        seq: 2,
        clientMessageId: null,
        senderType: 'SYSTEM',
        senderName: 'Hệ thống',
        content:
          'Yêu cầu liên quan đến mã đơn hàng cá nhân (#DH102) đã được chuyển ngay sang hàng đợi nhân viên.',
        createdAt: '2026-10-26T09:10:00.000Z',
        prediction: null,
        suggestedProducts: [],
        quickReplies: []
      }
    ],
    conv_seed_closed_02: [
      {
        id: 'msg_seed_3',
        conversationId: 'conv_seed_closed_02',
        seq: 1,
        clientMessageId: 'seed_cli_2',
        senderType: 'CUSTOMER',
        senderName: 'Khách hàng #097',
        content: 'Đơn trên 500k có được freeship không shop?',
        createdAt: '2026-10-26T08:30:00.000Z',
        prediction: {
          id: 'pred_seed_2',
          messageId: 'msg_seed_3',
          intent: 'SHIPPING_POLICY',
          subtopic: 'SHIPPING_FEE',
          confidence: 0.91,
          decision: 'AUTO_REPLY',
          safetyOverrideApplied: false,
          safetyReason: null,
          extractedSlots: {
            category: null,
            maxPriceVnd: 500000,
            size: null,
            color: null,
            productCode: null
          },
          latencyMs: 18,
          modelVersion: 'fasttext-mock-v1',
          createdAt: '2026-10-26T08:30:01.000Z'
        },
        suggestedProducts: [],
        quickReplies: []
      },
      {
        id: 'msg_seed_4',
        conversationId: 'conv_seed_closed_02',
        seq: 2,
        clientMessageId: null,
        senderType: 'BOT',
        senderName: 'Trợ lý AI',
        content:
          'Phí giao hàng đồng giá 25.000đ nội thành và 30.000đ toàn quốc. Đơn hàng từ 499.000đ trở lên được MIỄN PHÍ vận chuyển hoàn toàn.',
        createdAt: '2026-10-26T08:30:02.000Z',
        prediction: null,
        suggestedProducts: [],
        quickReplies: []
      },
      {
        id: 'msg_seed_5',
        conversationId: 'conv_seed_closed_02',
        seq: 3,
        clientMessageId: null,
        senderType: 'SYSTEM',
        senderName: 'Hệ thống',
        content: 'Nhân viên Nguyễn Minh Khoa đã đóng hội thoại (Đã hoàn tất tư vấn).',
        createdAt: '2026-10-26T08:40:00.000Z',
        prediction: null,
        suggestedProducts: [],
        quickReplies: []
      }
    ]
  };
}

export function createInitialHandoffEvents(): Record<string, HandoffEventDto[]> {
  return {
    conv_seed_wait_01: [
      {
        id: 'ho_seed_1',
        conversationId: 'conv_seed_wait_01',
        eventType: 'REQUESTED',
        actorType: 'SYSTEM',
        actorId: null,
        actorName: 'Hệ thống Safety Rule',
        reason: 'Phát hiện mã đơn hàng cá nhân (HARD_RULE_PERSONAL_ORDER)',
        createdAt: '2026-10-26T09:10:00.000Z'
      }
    ],
    conv_seed_closed_02: [
      {
        id: 'ho_seed_2',
        conversationId: 'conv_seed_closed_02',
        eventType: 'CLOSED',
        actorType: 'STAFF',
        actorId: 'STAFF_01',
        actorName: 'Nguyễn Minh Khoa',
        reason: 'Đã hoàn tất tư vấn',
        createdAt: '2026-10-26T08:40:00.000Z'
      }
    ]
  };
}
```

---

### C.6. Dịch vụ Mock Backend & State Machine (`frontend/src/services/mockBackendService.ts`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `frontend/src/services/mockBackendService.ts`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

```typescript
import type {
  ApiErrorCode,
  ApiErrorResponse,
  BackfillMessagesResponse,
  ClaimConversationRequest,
  CloseConversationRequest,
  ConversationState,
  ConversationSummaryDto,
  CustomerSessionDto,
  ExtractedSlotsDto,
  FaqDto,
  FaqSubtopic,
  FaqUpsertRequest,
  GuestSessionInitResponse,
  HandoffEventDto,
  HandoffRequestPayload,
  IntentLabel,
  IntentPredictionDto,
  MessageDto,
  MockNetworkFaultConfig,
  PredictionDecision,
  ProductCategory,
  ProductDto,
  ProductUpsertRequest,
  RealtimeEventEnvelope,
  ReturnToBotRequest,
  SendMessageRequest,
  SendMessageResponse,
  StaffReplyRequest,
  StaffUserDto
} from '../types/contracts';
import { MockApiException } from '../types/contracts';
import {
  INITIAL_FAQS,
  INITIAL_PRODUCTS,
  INITIAL_STAFF_USERS,
  createInitialConversations,
  createInitialHandoffEvents,
  createInitialMessages
} from '../mocks/seedData';

const GUEST_STORAGE_KEY = 'ai_chat_guest_session_v1';

interface IdempotencyRecord {
  normalizedContent: string;
  sendResponse?: SendMessageResponse;
  staffMessage?: MessageDto;
}

let sequenceCounter = 100;
let productsStore: ProductDto[] = INITIAL_PRODUCTS.map((item) =>
  Object.assign({}, item, {
    sizes: item.sizes.slice(),
    colors: item.colors.slice()
  })
);
let faqsStore: FaqDto[] = INITIAL_FAQS.map((item) =>
  Object.assign({}, item, {
    keywords: item.keywords.slice()
  })
);
let staffUsersStore: StaffUserDto[] = INITIAL_STAFF_USERS.map((item) =>
  Object.assign({}, item)
);
let conversationsStore: Record<string, ConversationSummaryDto> = {};
let messagesStore: Record<string, MessageDto[]> = {};
let handoffEventsStore: Record<string, HandoffEventDto[]> = {};
let sessionsStore: Record<string, CustomerSessionDto> = {};
let idempotencyStore: Record<string, IdempotencyRecord> = {};
const pendingBotTimers: Record<string, ReturnType<typeof setTimeout>> = {};
const realtimeListeners = new Set<(event: RealtimeEventEnvelope) => void>();

let faultConfig: MockNetworkFaultConfig = {
  simulateWsDisconnected: false,
  simulateMlOutage: false,
  simulateSessionExpired: false,
  simulateRateLimited: false,
  artificialLatencyMs: 250
};

function nextId(prefix: string): string {
  sequenceCounter += 1;
  return `${prefix}_${Date.now()}_${sequenceCounter}`;
}

function nowIso(): string {
  return new Date().toISOString();
}

export function generateClientMessageId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  const rand = Math.floor(Math.random() * 1000000).toString(36);
  return `cli_${Date.now()}_${rand}`;
}

function cloneProduct(p: ProductDto): ProductDto {
  return Object.assign({}, p, {
    sizes: p.sizes.slice(),
    colors: p.colors.slice()
  });
}

function cloneFaq(f: FaqDto): FaqDto {
  return Object.assign({}, f, {
    keywords: f.keywords.slice()
  });
}

function cloneConversation(c: ConversationSummaryDto): ConversationSummaryDto {
  return Object.assign({}, c);
}

function cloneMessage(m: MessageDto): MessageDto {
  return Object.assign({}, m, {
    prediction: m.prediction
      ? Object.assign({}, m.prediction, {
          extractedSlots: Object.assign({}, m.prediction.extractedSlots)
        })
      : null,
    suggestedProducts: m.suggestedProducts.map(cloneProduct),
    quickReplies: m.quickReplies.slice()
  });
}

function cloneHandoffEvent(e: HandoffEventDto): HandoffEventDto {
  return Object.assign({}, e);
}

function initializeSeedDataIntoMemory(): void {
  productsStore = INITIAL_PRODUCTS.map(cloneProduct);
  faqsStore = INITIAL_FAQS.map(cloneFaq);
  staffUsersStore = INITIAL_STAFF_USERS.map((item) => Object.assign({}, item));
  conversationsStore = {};
  const seededConversations = createInitialConversations();
  for (const conv of seededConversations) {
    conversationsStore[conv.id] = cloneConversation(conv);
  }
  const seededMessages = createInitialMessages();
  messagesStore = {};
  for (const convId of Object.keys(seededMessages)) {
    messagesStore[convId] = seededMessages[convId].map(cloneMessage);
  }
  const seededEvents = createInitialHandoffEvents();
  handoffEventsStore = {};
  for (const convId of Object.keys(seededEvents)) {
    handoffEventsStore[convId] = seededEvents[convId].map(cloneHandoffEvent);
  }
  sessionsStore = {};
  idempotencyStore = {};
}

initializeSeedDataIntoMemory();

function buildError(
  httpStatus: number,
  code: ApiErrorCode,
  message: string,
  details?: Record<string, string | number | boolean>
): MockApiException {
  const payload: ApiErrorResponse = {
    code,
    message,
    requestId: nextId('req'),
    details
  };
  return new MockApiException(httpStatus, payload);
}

function emitRealtime(
  type: RealtimeEventEnvelope['type'],
  conversationId: string,
  conversation: ConversationSummaryDto | null,
  message: MessageDto | null
): void {
  const envelope: RealtimeEventEnvelope = {
    type,
    conversationId,
    conversation: conversation ? cloneConversation(conversation) : null,
    message: message ? cloneMessage(message) : null,
    timestamp: nowIso()
  };
  realtimeListeners.forEach((listener) => {
    listener(envelope);
  });
}

async function delayWithLatency(): Promise<void> {
  const ms = Math.max(0, faultConfig.artificialLatencyMs);
  if (ms === 0) {
    return;
  }
  await new Promise<void>((resolve) => {
    setTimeout(resolve, ms);
  });
}

function cancelPendingBotTimer(conversationId: string): void {
  const existingTimer = pendingBotTimers[conversationId];
  if (existingTimer !== undefined) {
    clearTimeout(existingTimer);
    delete pendingBotTimers[conversationId];
  }
}

function readGuestStorage(): CustomerSessionDto | null {
  try {
    const raw = window.sessionStorage.getItem(GUEST_STORAGE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as CustomerSessionDto;
    if (
      parsed &&
      typeof parsed.sessionId === 'string' &&
      typeof parsed.sessionToken === 'string' &&
      typeof parsed.conversationId === 'string'
    ) {
      return parsed;
    }
    return null;
  } catch (_err) {
    return null;
  }
}

function writeGuestStorage(session: CustomerSessionDto): void {
  try {
    window.sessionStorage.setItem(GUEST_STORAGE_KEY, JSON.stringify(session));
  } catch (_err) {
    return;
  }
}

function clearGuestStorage(): void {
  try {
    window.sessionStorage.removeItem(GUEST_STORAGE_KEY);
  } catch (_err) {
    return;
  }
}

export function subscribeRealtime(
  listener: (event: RealtimeEventEnvelope) => void
): () => void {
  realtimeListeners.add(listener);
  return () => {
    realtimeListeners.delete(listener);
  };
}

export function getFaultConfig(): MockNetworkFaultConfig {
  return Object.assign({}, faultConfig);
}

export function updateFaultConfig(
  patch: Partial<MockNetworkFaultConfig>
): MockNetworkFaultConfig {
  faultConfig = Object.assign({}, faultConfig, patch);
  emitRealtime('FAULT_CONFIG_UPDATED', 'system', null, null);
  return Object.assign({}, faultConfig);
}

export function resetAllMockData(): void {
  for (const convId of Object.keys(pendingBotTimers)) {
    cancelPendingBotTimer(convId);
  }
  initializeSeedDataIntoMemory();
  faultConfig = {
    simulateWsDisconnected: false,
    simulateMlOutage: false,
    simulateSessionExpired: false,
    simulateRateLimited: false,
    artificialLatencyMs: 250
  };
  clearGuestStorage();
  emitRealtime('STORE_RESET', 'system', null, null);
  emitRealtime('FAULT_CONFIG_UPDATED', 'system', null, null);
}

export async function createNewGuestSession(): Promise<GuestSessionInitResponse> {
  await delayWithLatency();
  const sessionNum = sequenceCounter + 1;
  const sessionId = nextId('sess');
  const conversationId = nextId('conv');
  const token = `tok_${Date.now()}_${Math.floor(Math.random() * 1000000).toString(36)}`;
  const guestDisplayName = `Khách hàng #${sessionNum}`;
  const createdAt = nowIso();

  const session: CustomerSessionDto = {
    sessionId,
    sessionToken: token,
    conversationId,
    guestDisplayName,
    createdAt
  };
  sessionsStore[sessionId] = session;

  const welcomeMsg: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: 1,
    clientMessageId: null,
    senderType: 'BOT',
    senderName: 'Trợ lý AI Team 4',
    content:
      'Xin chào! Mình là Trợ lý AI của Shop. Bạn muốn tìm sản phẩm theo giá/màu/size hay hỏi chính sách giao hàng, đổi trả?',
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: [
      'Tìm áo thun đen size L dưới 300k',
      'Chính sách giao hàng bên shop thế nào?',
      'Điều kiện đổi trả hàng',
      'Gặp nhân viên tư vấn'
    ]
  };

  const conversation: ConversationSummaryDto = {
    id: conversationId,
    customerSessionId: sessionId,
    guestDisplayName,
    state: 'BOT_ACTIVE',
    assignedStaffId: null,
    assignedStaffName: null,
    lastSeq: 1,
    lastMessagePreview: welcomeMsg.content,
    lastIntent: null,
    lastDecision: null,
    unreadForStaff: 0,
    updatedAt: createdAt
  };

  conversationsStore[conversationId] = conversation;
  messagesStore[conversationId] = [welcomeMsg];
  handoffEventsStore[conversationId] = [];
  writeGuestStorage(session);

  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  return {
    session: Object.assign({}, session),
    conversation: cloneConversation(conversation),
    messages: [cloneMessage(welcomeMsg)]
  };
}

export async function initOrRestoreGuestSession(): Promise<GuestSessionInitResponse> {
  const saved = readGuestStorage();
  if (saved) {
    const conv = conversationsStore[saved.conversationId];
    const sess = sessionsStore[saved.sessionId];
    if (conv && sess && sess.sessionToken === saved.sessionToken) {
      await delayWithLatency();
      const sortedMsgs = (messagesStore[conv.id] || [])
        .slice()
        .sort((a, b) => a.seq - b.seq)
        .map(cloneMessage);
      return {
        session: Object.assign({}, sess),
        conversation: cloneConversation(conv),
        messages: sortedMsgs
      };
    }
  }
  return createNewGuestSession();
}

function verifyCustomerConversationAccess(
  conversationId: string,
  sessionToken: string
): ConversationSummaryDto {
  if (faultConfig.simulateSessionExpired) {
    throw buildError(
      401,
      'SESSION_EXPIRED',
      'Phiên làm việc của khách hàng đã hết hạn (401 SESSION_EXPIRED).'
    );
  }
  const conversation = conversationsStore[conversationId];
  if (!conversation) {
    throw buildError(
      404,
      'NOT_FOUND',
      `Không tìm thấy cuộc hội thoại ${conversationId}.`
    );
  }
  const ownerSession = sessionsStore[conversation.customerSessionId];
  if (!ownerSession || ownerSession.sessionToken !== sessionToken) {
    throw buildError(
      403,
      'FORBIDDEN',
      'Token phiên khách hàng không hợp lệ cho cuộc hội thoại này.'
    );
  }
  return conversation;
}

export async function getMessagesAfterSeq(
  conversationId: string,
  sessionToken: string,
  afterSeq: number
): Promise<BackfillMessagesResponse> {
  await delayWithLatency();
  const conversation = verifyCustomerConversationAccess(conversationId, sessionToken);
  const allMsgs = messagesStore[conversationId] || [];
  const missed = allMsgs
    .filter((m) => m.seq > afterSeq)
    .sort((a, b) => a.seq - b.seq)
    .map(cloneMessage);

  return {
    conversation: cloneConversation(conversation),
    missedMessages: missed,
    latestSeq: conversation.lastSeq
  };
}

function parseVietnamesePriceVnd(lowerText: string): number | null {
  const trMatch = lowerText.match(/(\d+(?:[.,]\d+)?)\s*(tr|trieu|triệu)/i);
  if (trMatch) {
    const num = Number(trMatch[1].replace(',', '.'));
    if (Number.isFinite(num) && num > 0) {
      return Math.round(num * 1000000);
    }
  }
  const kMatch = lowerText.match(/(\d+(?:[.,]\d+)?)\s*(k|nghin|ngan|ngàn|nghìn)/i);
  if (kMatch) {
    const num = Number(kMatch[1].replace(',', '.'));
    if (Number.isFinite(num) && num > 0) {
      return Math.round(num * 1000);
    }
  }
  const fullMatch = lowerText.match(/(\d{1,3}(?:[.,]\d{3})+|\d{5,8})\s*(đ|d|vnd|vnđ)?/i);
  if (fullMatch) {
    const digitsOnly = fullMatch[1].replace(/[.,]/g, '');
    const num = Number(digitsOnly);
    if (Number.isFinite(num) && num >= 10000) {
      return num;
    }
  }
  return null;
}

export function extractSlotsFromText(text: string): ExtractedSlotsDto {
  const lower = text.toLowerCase();
  const tokens = lower.split(/[\s,.;!?/()]+/).filter((t) => t.length > 0);

  let productCode: string | null = null;
  const codeMatch = text.match(/\b(sp\d{3})\b/i);
  if (codeMatch) {
    productCode = codeMatch[1].toUpperCase();
  }

  let category: ProductCategory | null = null;
  if (lower.includes('áo thun') || lower.includes('thun') || lower.includes('polo')) {
    category = 'ao_thun';
  } else if (lower.includes('sơ mi') || lower.includes('so mi')) {
    category = 'so_mi';
  } else if (lower.includes('jeans') || lower.includes('jean')) {
    category = 'quan_jeans';
  } else if (lower.includes('áo khoác') || lower.includes('hoodie') || lower.includes('khoác')) {
    category = 'ao_khoac';
  } else if (
    lower.includes('nón') ||
    lower.includes('mũ') ||
    lower.includes('túi') ||
    lower.includes('phụ kiện')
  ) {
    category = 'phu_kien';
  }

  const maxPriceVnd = parseVietnamesePriceVnd(lower);

  const validSizes = ['xs', 's', 'm', 'l', 'xl', 'xxl', '28', '29', '30', '31', '32', '34', 'freesize'];
  let size: string | null = null;
  for (const tok of tokens) {
    if (validSizes.includes(tok)) {
      size = tok.toUpperCase();
      break;
    }
  }

  let color: string | null = null;
  const multiWordColors = ['xanh navy', 'xanh dương', 'xanh rêu', 'đỏ đô'];
  for (const mColor of multiWordColors) {
    if (lower.includes(mColor)) {
      color = mColor;
      break;
    }
  }
  if (!color) {
    const singleWordColors = ['đen', 'trắng', 'xám', 'be', 'nâu'];
    for (const tok of tokens) {
      if (singleWordColors.includes(tok)) {
        color = tok;
        break;
      }
    }
  }

  return {
    category,
    maxPriceVnd,
    size,
    color,
    productCode
  };
}

export function classifyIntentMock(text: string): IntentPredictionDto {
  const lower = text.toLowerCase();
  const slots = extractSlotsFromText(text);
  const createdAt = nowIso();
  const baseId = nextId('pred');

  const buildPrediction = (
    intent: IntentLabel,
    subtopic: FaqSubtopic | null,
    confidence: number,
    decision: PredictionDecision,
    safetyOverrideApplied: boolean,
    safetyReason: string | null
  ): IntentPredictionDto => ({
    id: baseId,
    messageId: '',
    intent,
    subtopic,
    confidence,
    decision,
    safetyOverrideApplied,
    safetyReason,
    extractedSlots: slots,
    latencyMs: 18 + (text.length % 25),
    modelVersion: 'fasttext-mock-v1',
    createdAt
  });

  if (/#dh\d+/i.test(text) || lower.includes('đơn hàng #') || lower.includes('mã đơn')) {
    return buildPrediction(
      'HUMAN_SUPPORT',
      null,
      0.99,
      'HANDOFF',
      true,
      'HARD_RULE_PERSONAL_ORDER'
    );
  }

  const complaintKeywords = ['lừa đảo', 'hàng rách', 'giao sai', 'bức xúc', 'khiếu nại', 'tệ quá'];
  if (complaintKeywords.some((kw) => lower.includes(kw))) {
    return buildPrediction(
      'HUMAN_SUPPORT',
      null,
      0.98,
      'HANDOFF',
      true,
      'HARD_RULE_COMPLAINT'
    );
  }

  const humanKeywords = ['gặp nhân viên', 'tư vấn viên', 'người thật', 'nhân viên', 'chuyển người'];
  if (humanKeywords.some((kw) => lower.includes(kw))) {
    return buildPrediction(
      'HUMAN_SUPPORT',
      null,
      0.97,
      'HANDOFF',
      true,
      'HARD_RULE_USER_REQUEST_HUMAN'
    );
  }

  if (
    slots.productCode !== null ||
    lower.includes('chất liệu') ||
    lower.includes('còn hàng') ||
    lower.includes('chi tiết') ||
    lower.includes('bảng size')
  ) {
    return buildPrediction('PRODUCT_INFO', null, 0.91, 'AUTO_REPLY', false, null);
  }

  if (
    lower.includes('ship') ||
    lower.includes('giao hàng') ||
    lower.includes('vận chuyển') ||
    lower.includes('cod')
  ) {
    if (lower.includes('phí') || lower.includes('bao nhiêu') || lower.includes('freeship') || lower.includes('miễn phí')) {
      return buildPrediction('SHIPPING_POLICY', 'SHIPPING_FEE', 0.9, 'AUTO_REPLY', false, null);
    }
    if (lower.includes('bao lâu') || lower.includes('mấy ngày') || lower.includes('thời gian') || lower.includes('khi nào')) {
      return buildPrediction('SHIPPING_POLICY', 'DELIVERY_TIME', 0.89, 'AUTO_REPLY', false, null);
    }
    if (lower.includes('cod') || lower.includes('thu hộ') || lower.includes('kiểm hàng') || lower.includes('thanh toán')) {
      return buildPrediction('SHIPPING_POLICY', 'COD_POLICY', 0.88, 'AUTO_REPLY', false, null);
    }
    return buildPrediction('SHIPPING_POLICY', 'GENERAL', 0.72, 'CLARIFY', false, null);
  }

  if (
    lower.includes('đổi trả') ||
    lower.includes('đổi hàng') ||
    lower.includes('trả hàng') ||
    lower.includes('đổi size') ||
    lower.includes('hoàn tiền')
  ) {
    if (lower.includes('mấy ngày') || lower.includes('bao nhiêu ngày') || lower.includes('thời hạn') || lower.includes('bao lâu')) {
      return buildPrediction('RETURN_POLICY', 'RETURN_TIMEFRAME', 0.9, 'AUTO_REPLY', false, null);
    }
    if (lower.includes('điều kiện') || lower.includes('còn tem') || lower.includes('mác') || lower.includes('chưa giặt')) {
      return buildPrediction('RETURN_POLICY', 'RETURN_CONDITION', 0.89, 'AUTO_REPLY', false, null);
    }
    if (lower.includes('hoàn tiền') || lower.includes('chuyển khoản') || lower.includes('tiền về')) {
      return buildPrediction('RETURN_POLICY', 'REFUND_METHOD', 0.88, 'AUTO_REPLY', false, null);
    }
    return buildPrediction('RETURN_POLICY', 'GENERAL', 0.71, 'CLARIFY', false, null);
  }

  if (
    slots.category !== null ||
    slots.maxPriceVnd !== null ||
    slots.color !== null ||
    slots.size !== null ||
    lower.includes('tìm') ||
    lower.includes('mua') ||
    lower.includes('gợi ý') ||
    lower.includes('sản phẩm') ||
    lower.includes('có áo') ||
    lower.includes('có quần')
  ) {
    return buildPrediction('PRODUCT_SEARCH', null, 0.88, 'AUTO_REPLY', false, null);
  }

  return buildPrediction('OTHER', null, 0.42, 'CLARIFY', false, null);
}

function buildBotReplyFromPrediction(
  conversationId: string,
  prediction: IntentPredictionDto,
  nextSeq: number
): MessageDto {
  const activeProducts = productsStore.filter((p) => p.isActive);
  const activeFaqs = faqsStore.filter((f) => f.isActive);
  const createdAt = nowIso();

  let content = '';
  let suggestedProducts: ProductDto[] = [];
  let quickReplies: string[] = [];

  if (prediction.intent === 'PRODUCT_INFO') {
    if (prediction.extractedSlots.productCode) {
      const targetCode = prediction.extractedSlots.productCode;
      const found = activeProducts.find((p) => p.code.toUpperCase() === targetCode);
      if (found) {
        suggestedProducts = [cloneProduct(found)];
        content = `Thông tin chi tiết [${found.code}] ${found.name}: Giá ${found.priceVnd.toLocaleString('vi-VN')}đ | Chất liệu: ${found.material} | Size: ${found.sizes.join(', ')} | Màu: ${found.colors.join(', ')} | Tồn kho: ${found.stockQty} sản phẩm.`;
      } else {
        content = `Hiện tại mã sản phẩm ${targetCode} đã ngừng kinh doanh hoặc không tồn tại trong danh mục đang bán.`;
        quickReplies = ['Tìm áo thun đen dưới 300k', 'Gặp nhân viên tư vấn'];
      }
    } else {
      content =
        'Bạn vui lòng nhập kèm mã sản phẩm (ví dụ SP001, SP006) để mình tra cứu chính xác chất liệu, size và tồn kho nhé!';
      quickReplies = ['Xem chi tiết SP001', 'Xem chi tiết SP006'];
    }
  } else if (prediction.intent === 'PRODUCT_SEARCH') {
    const s = prediction.extractedSlots;
    const filtered = activeProducts.filter((p) => {
      if (s.category && p.category !== s.category) {
        return false;
      }
      if (s.maxPriceVnd !== null && p.priceVnd > s.maxPriceVnd) {
        return false;
      }
      if (s.size && !p.sizes.some((sz) => sz.toUpperCase() === s.size)) {
        return false;
      }
      if (s.color && !p.colors.some((cl) => cl.toLowerCase() === s.color)) {
        return false;
      }
      return true;
    });

    if (filtered.length > 0) {
      suggestedProducts = filtered.slice(0, 3).map(cloneProduct);
      content = `Mình tìm thấy ${filtered.length} sản phẩm phù hợp (hiển thị tối đa 3 mẫu nổi bật bên dưới):`;
    } else {
      suggestedProducts = activeProducts.slice(0, 2).map(cloneProduct);
      content =
        'Chưa có sản phẩm khớp đồng thời toàn bộ bộ lọc của bạn. Mình gợi ý 2 mẫu đang bán chạy hoặc bạn thử nới mức giá/size nhé!';
      quickReplies = ['Tìm áo thun dưới 400k', 'Gặp nhân viên tư vấn'];
    }
  } else if (
    prediction.intent === 'SHIPPING_POLICY' ||
    prediction.intent === 'RETURN_POLICY'
  ) {
    if (prediction.decision === 'CLARIFY' || prediction.subtopic === 'GENERAL') {
      if (prediction.intent === 'SHIPPING_POLICY') {
        content =
          'Bạn muốn hỏi cụ thể mục nào trong chính sách giao hàng? Chọn nhanh một chủ đề bên dưới nhé:';
        quickReplies = [
          'Phí giao hàng bao nhiêu?',
          'Giao hàng mất bao lâu?',
          'Shop có hỗ trợ ship COD không?'
        ];
      } else {
        content =
          'Bạn muốn xem thông tin nào về chính sách đổi trả? Chọn nhanh bên dưới để mình trả lời chính xác:';
        quickReplies = [
          'Đổi trả trong bao nhiêu ngày?',
          'Điều kiện đổi trả sản phẩm là gì?',
          'Hoàn tiền bằng cách nào?'
        ];
      }
    } else {
      const faq = activeFaqs.find(
        (f) => f.intent === prediction.intent && f.subtopic === prediction.subtopic
      );
      if (faq) {
        content = `[${faq.title}] ${faq.answerTemplate}`;
      } else {
        content =
          'Mục FAQ này hiện đang được quản trị viên cập nhật lại. Bạn có thể bấm gặp nhân viên để được hỗ trợ ngay.';
        quickReplies = ['Gặp nhân viên tư vấn'];
      }
    }
  } else {
    content =
      'Mình chưa hiểu rõ nhu cầu cụ thể của bạn. Bạn có thể chọn nhanh chủ đề dưới đây hoặc kết nối với nhân viên tư vấn nhé!';
    quickReplies = [
      'Tìm áo thun đen size L dưới 300k',
      'Phí giao hàng bao nhiêu?',
      'Điều kiện đổi trả là gì?',
      'Gặp nhân viên tư vấn'
    ];
  }

  return {
    id: nextId('msg'),
    conversationId,
    seq: nextSeq,
    clientMessageId: null,
    senderType: 'BOT',
    senderName: 'Trợ lý AI Team 4',
    content,
    createdAt,
    prediction: null,
    suggestedProducts,
    quickReplies
  };
}

export async function sendCustomerMessage(
  conversationId: string,
  payload: SendMessageRequest
): Promise<SendMessageResponse> {
  await delayWithLatency();

  if (faultConfig.simulateRateLimited) {
    throw buildError(
      429,
      'RATE_LIMITED',
      'Bạn gửi tin nhắn quá nhanh (429 RATE_LIMITED). Vui lòng thử lại sau ít giây.'
    );
  }

  const trimmed = payload.content.trim();
  if (trimmed.length === 0 || trimmed.length > 1000) {
    throw buildError(
      400,
      'VALIDATION_ERROR',
      'Nội dung tin nhắn phải từ 1 đến 1000 ký tự.',
      { minLength: 1, maxLength: 1000, actualLength: trimmed.length }
    );
  }

  const clientMsgId = payload.clientMessageId.trim();
  if (clientMsgId.length === 0) {
    throw buildError(
      400,
      'VALIDATION_ERROR',
      'Thiếu clientMessageId để chống gửi trùng.'
    );
  }

  const conversation = verifyCustomerConversationAccess(
    conversationId,
    payload.sessionToken
  );

  const idemKey = `${conversationId}::${clientMsgId}`;
  const existingRecord = idempotencyStore[idemKey];
  if (existingRecord && existingRecord.sendResponse) {
    if (existingRecord.normalizedContent === trimmed) {
      return Object.assign({}, existingRecord.sendResponse, {
        isDuplicateReplay: true,
        scheduledBotReplyPending: false
      });
    }
    throw buildError(
      409,
      'CONFLICT',
      `clientMessageId "${clientMsgId}" đã được sử dụng cho nội dung khác (409 CONFLICT).`
    );
  }

  if (conversation.state === 'CLOSED') {
    throw buildError(
      409,
      'CONFLICT',
      'Cuộc hội thoại đã đóng và không tự động mở lại. Vui lòng bấm "Bắt đầu hội thoại mới".'
    );
  }

  const createdAt = nowIso();
  conversation.lastSeq += 1;
  const customerMessage: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: conversation.lastSeq,
    clientMessageId: clientMsgId,
    senderType: 'CUSTOMER',
    senderName: conversation.guestDisplayName,
    content: trimmed,
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: []
  };

  if (!messagesStore[conversationId]) {
    messagesStore[conversationId] = [];
  }
  messagesStore[conversationId].push(customerMessage);
  conversation.lastMessagePreview = trimmed;
  conversation.updatedAt = createdAt;
  if (conversation.state === 'WAITING_AGENT' || conversation.state === 'AGENT_ACTIVE') {
    conversation.unreadForStaff += 1;
  }

  emitRealtime('MESSAGE_CREATED', conversationId, conversation, customerMessage);
  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  if (conversation.state !== 'BOT_ACTIVE') {
    const response: SendMessageResponse = {
      conversation: cloneConversation(conversation),
      customerMessage: cloneMessage(customerMessage),
      immediateReplyMessage: null,
      isDuplicateReplay: false,
      scheduledBotReplyPending: false,
      mlFallbackError: null
    };
    idempotencyStore[idemKey] = {
      normalizedContent: trimmed,
      sendResponse: response
    };
    return response;
  }

  if (faultConfig.simulateMlOutage) {
    const fallbackErrorPayload: ApiErrorResponse = {
      code: 'ML_UNAVAILABLE',
      message:
        'Dịch vụ AI tạm thời không phản hồi (503 ML_UNAVAILABLE). Tin nhắn đã được lưu an toàn và chuyển cho nhân viên.',
      requestId: nextId('req')
    };
    conversation.state = 'WAITING_AGENT';
    conversation.lastDecision = 'HANDOFF';
    conversation.unreadForStaff += 1;
    conversation.lastSeq += 1;
    const sysMsg: MessageDto = {
      id: nextId('msg'),
      conversationId,
      seq: conversation.lastSeq,
      clientMessageId: null,
      senderType: 'SYSTEM',
      senderName: 'Hệ thống',
      content: fallbackErrorPayload.message,
      createdAt: nowIso(),
      prediction: null,
      suggestedProducts: [],
      quickReplies: []
    };
    messagesStore[conversationId].push(sysMsg);
    conversation.lastMessagePreview = sysMsg.content;
    conversation.updatedAt = sysMsg.createdAt;
    if (!handoffEventsStore[conversationId]) {
      handoffEventsStore[conversationId] = [];
    }
    handoffEventsStore[conversationId].push({
      id: nextId('ho'),
      conversationId,
      eventType: 'REQUESTED',
      actorType: 'SYSTEM',
      actorId: null,
      actorName: 'Hệ thống Fail-safe',
      reason: 'ML Service timeout / 503 ML_UNAVAILABLE',
      createdAt: sysMsg.createdAt
    });

    emitRealtime('MESSAGE_CREATED', conversationId, conversation, sysMsg);
    emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

    const response: SendMessageResponse = {
      conversation: cloneConversation(conversation),
      customerMessage: cloneMessage(customerMessage),
      immediateReplyMessage: cloneMessage(sysMsg),
      isDuplicateReplay: false,
      scheduledBotReplyPending: false,
      mlFallbackError: fallbackErrorPayload
    };
    idempotencyStore[idemKey] = {
      normalizedContent: trimmed,
      sendResponse: response
    };
    return response;
  }

  const prediction = classifyIntentMock(trimmed);
  prediction.messageId = customerMessage.id;
  customerMessage.prediction = prediction;
  conversation.lastIntent = prediction.intent;
  conversation.lastDecision = prediction.decision;

  if (prediction.decision === 'HANDOFF') {
    cancelPendingBotTimer(conversationId);
    conversation.state = 'WAITING_AGENT';
    conversation.unreadForStaff += 1;
    conversation.lastSeq += 1;
    const handoffMsg: MessageDto = {
      id: nextId('msg'),
      conversationId,
      seq: conversation.lastSeq,
      clientMessageId: null,
      senderType: 'SYSTEM',
      senderName: 'Hệ thống',
      content: `Đã kích hoạt chuyển nhân viên tư vấn (${prediction.safetyReason || 'HUMAN_SUPPORT'}). Hội thoại đang ở hàng đợi chờ tiếp nhận.`,
      createdAt: nowIso(),
      prediction: null,
      suggestedProducts: [],
      quickReplies: []
    };
    messagesStore[conversationId].push(handoffMsg);
    conversation.lastMessagePreview = handoffMsg.content;
    conversation.updatedAt = handoffMsg.createdAt;
    if (!handoffEventsStore[conversationId]) {
      handoffEventsStore[conversationId] = [];
    }
    handoffEventsStore[conversationId].push({
      id: nextId('ho'),
      conversationId,
      eventType: 'REQUESTED',
      actorType: 'SYSTEM',
      actorId: null,
      actorName: 'Safety Rule Engine',
      reason: prediction.safetyReason || 'Khách hàng yêu cầu nhân viên',
      createdAt: handoffMsg.createdAt
    });

    emitRealtime('MESSAGE_CREATED', conversationId, conversation, handoffMsg);
    emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

    const response: SendMessageResponse = {
      conversation: cloneConversation(conversation),
      customerMessage: cloneMessage(customerMessage),
      immediateReplyMessage: cloneMessage(handoffMsg),
      isDuplicateReplay: false,
      scheduledBotReplyPending: false,
      mlFallbackError: null
    };
    idempotencyStore[idemKey] = {
      normalizedContent: trimmed,
      sendResponse: response
    };
    return response;
  }

  cancelPendingBotTimer(conversationId);
  pendingBotTimers[conversationId] = setTimeout(() => {
    delete pendingBotTimers[conversationId];
    const currentConv = conversationsStore[conversationId];
    if (!currentConv || currentConv.state !== 'BOT_ACTIVE') {
      return;
    }
    currentConv.lastSeq += 1;
    const botReply = buildBotReplyFromPrediction(
      conversationId,
      prediction,
      currentConv.lastSeq
    );
    messagesStore[conversationId].push(botReply);
    currentConv.lastMessagePreview = botReply.content;
    currentConv.updatedAt = botReply.createdAt;
    if (!faultConfig.simulateWsDisconnected) {
      emitRealtime('MESSAGE_CREATED', conversationId, currentConv, botReply);
    }
    emitRealtime('CONVERSATION_UPDATED', conversationId, currentConv, null);
  }, 600);

  const response: SendMessageResponse = {
    conversation: cloneConversation(conversation),
    customerMessage: cloneMessage(customerMessage),
    immediateReplyMessage: null,
    isDuplicateReplay: false,
    scheduledBotReplyPending: true,
    mlFallbackError: null
  };
  idempotencyStore[idemKey] = {
    normalizedContent: trimmed,
    sendResponse: response
  };
  return response;
}

export async function requestHumanHandoff(
  conversationId: string,
  payload: HandoffRequestPayload
): Promise<ConversationSummaryDto> {
  await delayWithLatency();
  const conversation = verifyCustomerConversationAccess(
    conversationId,
    payload.sessionToken
  );

  if (conversation.state === 'CLOSED') {
    throw buildError(
      409,
      'CONFLICT',
      'Không thể chuyển nhân viên cho hội thoại đã đóng.'
    );
  }
  if (conversation.state === 'WAITING_AGENT' || conversation.state === 'AGENT_ACTIVE') {
    return cloneConversation(conversation);
  }

  cancelPendingBotTimer(conversationId);
  const createdAt = nowIso();
  conversation.state = 'WAITING_AGENT';
  conversation.unreadForStaff += 1;
  conversation.lastSeq += 1;
  const sysMsg: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: conversation.lastSeq,
    clientMessageId: null,
    senderType: 'SYSTEM',
    senderName: 'Hệ thống',
    content:
      'Khách hàng đã bấm nút gặp nhân viên tư vấn. Cuộc hội thoại đã được đưa vào hàng đợi.',
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: []
  };
  messagesStore[conversationId].push(sysMsg);
  conversation.lastMessagePreview = sysMsg.content;
  conversation.updatedAt = createdAt;
  if (!handoffEventsStore[conversationId]) {
    handoffEventsStore[conversationId] = [];
  }
  handoffEventsStore[conversationId].push({
    id: nextId('ho'),
    conversationId,
    eventType: 'REQUESTED',
    actorType: 'CUSTOMER',
    actorId: conversation.customerSessionId,
    actorName: conversation.guestDisplayName,
    reason: payload.reason.trim() || 'Khách bấm nút chuyển nhân viên',
    createdAt
  });

  emitRealtime('MESSAGE_CREATED', conversationId, conversation, sysMsg);
  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  return cloneConversation(conversation);
}

function findStaffOrThrow(staffUserId: string): StaffUserDto {
  const staff = staffUsersStore.find((u) => u.id === staffUserId);
  if (!staff) {
    throw buildError(401, 'SESSION_EXPIRED', 'Tài khoản nhân viên không hợp lệ.');
  }
  return staff;
}

export function getStaffUsers(): StaffUserDto[] {
  return staffUsersStore.map((u) => Object.assign({}, u));
}

export async function getStaffConversations(
  staffUserId: string,
  stateFilter: ConversationState | 'ALL' = 'ALL'
): Promise<ConversationSummaryDto[]> {
  await delayWithLatency();
  findStaffOrThrow(staffUserId);

  const list = Object.values(conversationsStore)
    .filter((c) => (stateFilter === 'ALL' ? true : c.state === stateFilter))
    .map(cloneConversation);

  const priorityRank: Record<ConversationState, number> = {
    WAITING_AGENT: 0,
    AGENT_ACTIVE: 1,
    BOT_ACTIVE: 2,
    CLOSED: 3
  };

  list.sort((a, b) => {
    const rankDiff = priorityRank[a.state] - priorityRank[b.state];
    if (rankDiff !== 0) {
      return rankDiff;
    }
    return b.updatedAt.localeCompare(a.updatedAt);
  });

  return list;
}

export async function getConversationMessagesForStaff(
  conversationId: string,
  staffUserId: string
): Promise<{
  conversation: ConversationSummaryDto;
  messages: MessageDto[];
  handoffEvents: HandoffEventDto[];
}> {
  await delayWithLatency();
  findStaffOrThrow(staffUserId);
  const conversation = conversationsStore[conversationId];
  if (!conversation) {
    throw buildError(404, 'NOT_FOUND', `Không tìm thấy hội thoại ${conversationId}.`);
  }
  const messages = (messagesStore[conversationId] || [])
    .slice()
    .sort((a, b) => a.seq - b.seq)
    .map(cloneMessage);
  const events = (handoffEventsStore[conversationId] || []).map(cloneHandoffEvent);

  return {
    conversation: cloneConversation(conversation),
    messages,
    handoffEvents: events
  };
}

export async function claimConversation(
  conversationId: string,
  payload: ClaimConversationRequest
): Promise<ConversationSummaryDto> {
  await delayWithLatency();
  const staff = findStaffOrThrow(payload.staffUserId);
  const conversation = conversationsStore[conversationId];
  if (!conversation) {
    throw buildError(404, 'NOT_FOUND', `Không tìm thấy hội thoại ${conversationId}.`);
  }
  if (conversation.state === 'CLOSED') {
    throw buildError(409, 'CONFLICT', 'Hội thoại đã đóng, không thể nhận xử lý.');
  }
  if (
    conversation.state === 'AGENT_ACTIVE' &&
    conversation.assignedStaffId !== staff.id
  ) {
    throw buildError(
      409,
      'CONFLICT',
      `Hội thoại đang được ${conversation.assignedStaffName} xử lý (409 CONFLICT).`
    );
  }

  cancelPendingBotTimer(conversationId);
  const createdAt = nowIso();
  conversation.state = 'AGENT_ACTIVE';
  conversation.assignedStaffId = staff.id;
  conversation.assignedStaffName = staff.fullName;
  conversation.unreadForStaff = 0;
  conversation.lastSeq += 1;

  const sysMsg: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: conversation.lastSeq,
    clientMessageId: null,
    senderType: 'SYSTEM',
    senderName: 'Hệ thống',
    content: `Nhân viên ${staff.fullName} (${staff.role}) đã tiếp nhận cuộc hội thoại.`,
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: []
  };
  if (!messagesStore[conversationId]) {
    messagesStore[conversationId] = [];
  }
  messagesStore[conversationId].push(sysMsg);
  conversation.lastMessagePreview = sysMsg.content;
  conversation.updatedAt = createdAt;
  if (!handoffEventsStore[conversationId]) {
    handoffEventsStore[conversationId] = [];
  }
  handoffEventsStore[conversationId].push({
    id: nextId('ho'),
    conversationId,
    eventType: 'CLAIMED',
    actorType: 'STAFF',
    actorId: staff.id,
    actorName: staff.fullName,
    reason: 'Nhận xử lý từ hàng đợi',
    createdAt
  });

  if (!faultConfig.simulateWsDisconnected) {
    emitRealtime('MESSAGE_CREATED', conversationId, conversation, sysMsg);
  }
  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  return cloneConversation(conversation);
}

export async function sendStaffMessage(
  conversationId: string,
  payload: StaffReplyRequest
): Promise<MessageDto> {
  await delayWithLatency();
  const staff = findStaffOrThrow(payload.staffUserId);
  const trimmed = payload.content.trim();
  if (trimmed.length === 0 || trimmed.length > 1000) {
    throw buildError(
      400,
      'VALIDATION_ERROR',
      'Nội dung phản hồi của nhân viên phải từ 1 đến 1000 ký tự.'
    );
  }

  const conversation = conversationsStore[conversationId];
  if (!conversation) {
    throw buildError(404, 'NOT_FOUND', `Không tìm thấy hội thoại ${conversationId}.`);
  }
  if (conversation.state !== 'AGENT_ACTIVE') {
    throw buildError(
      409,
      'CONFLICT',
      'Bạn cần bấm "Nhận xử lý (Claim)" trước khi gửi tin nhắn cho khách.'
    );
  }
  if (conversation.assignedStaffId !== staff.id) {
    throw buildError(
      403,
      'FORBIDDEN',
      `Hội thoại đang thuộc quyền phụ trách của ${conversation.assignedStaffName}.`
    );
  }

  const idemKey = `staff::${conversationId}::${payload.clientMessageId}`;
  const existing = idempotencyStore[idemKey];
  if (existing && existing.staffMessage) {
    if (existing.normalizedContent === trimmed) {
      return cloneMessage(existing.staffMessage);
    }
    throw buildError(409, 'CONFLICT', 'Trùng clientMessageId nhưng khác nội dung.');
  }

  const createdAt = nowIso();
  conversation.lastSeq += 1;
  const staffMsg: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: conversation.lastSeq,
    clientMessageId: payload.clientMessageId,
    senderType: 'STAFF',
    senderName: `${staff.fullName} (${staff.role})`,
    content: trimmed,
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: []
  };
  messagesStore[conversationId].push(staffMsg);
  conversation.unreadForStaff = 0;
  conversation.lastMessagePreview = trimmed;
  conversation.updatedAt = createdAt;

  idempotencyStore[idemKey] = {
    normalizedContent: trimmed,
    staffMessage: cloneMessage(staffMsg)
  };

  if (!faultConfig.simulateWsDisconnected) {
    emitRealtime('MESSAGE_CREATED', conversationId, conversation, staffMsg);
  }
  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  return cloneMessage(staffMsg);
}

export async function returnConversationToBot(
  conversationId: string,
  payload: ReturnToBotRequest
): Promise<ConversationSummaryDto> {
  await delayWithLatency();
  const staff = findStaffOrThrow(payload.staffUserId);
  const conversation = conversationsStore[conversationId];
  if (!conversation) {
    throw buildError(404, 'NOT_FOUND', `Không tìm thấy hội thoại ${conversationId}.`);
  }
  if (conversation.state === 'CLOSED') {
    throw buildError(409, 'CONFLICT', 'Hội thoại đã đóng, không thể trả về Bot.');
  }

  const createdAt = nowIso();
  conversation.state = 'BOT_ACTIVE';
  conversation.assignedStaffId = null;
  conversation.assignedStaffName = null;
  conversation.unreadForStaff = 0;
  conversation.lastSeq += 1;

  const sysMsg: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: conversation.lastSeq,
    clientMessageId: null,
    senderType: 'SYSTEM',
    senderName: 'Hệ thống',
    content: `Nhân viên ${staff.fullName} đã chuyển hội thoại về Trợ lý AI hỗ trợ tiếp.`,
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: []
  };
  messagesStore[conversationId].push(sysMsg);
  conversation.lastMessagePreview = sysMsg.content;
  conversation.updatedAt = createdAt;
  if (!handoffEventsStore[conversationId]) {
    handoffEventsStore[conversationId] = [];
  }
  handoffEventsStore[conversationId].push({
    id: nextId('ho'),
    conversationId,
    eventType: 'RETURNED',
    actorType: 'STAFF',
    actorId: staff.id,
    actorName: staff.fullName,
    reason: payload.reason.trim() || 'Hoàn tất hỗ trợ, trả về Bot',
    createdAt
  });

  if (!faultConfig.simulateWsDisconnected) {
    emitRealtime('MESSAGE_CREATED', conversationId, conversation, sysMsg);
  }
  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  return cloneConversation(conversation);
}

export async function closeConversation(
  conversationId: string,
  payload: CloseConversationRequest
): Promise<ConversationSummaryDto> {
  await delayWithLatency();
  const staff = findStaffOrThrow(payload.staffUserId);
  const conversation = conversationsStore[conversationId];
  if (!conversation) {
    throw buildError(404, 'NOT_FOUND', `Không tìm thấy hội thoại ${conversationId}.`);
  }
  if (conversation.state === 'CLOSED') {
    throw buildError(409, 'CONFLICT', 'Hội thoại này đã ở trạng thái CLOSED.');
  }

  cancelPendingBotTimer(conversationId);
  const createdAt = nowIso();
  conversation.state = 'CLOSED';
  conversation.unreadForStaff = 0;
  conversation.lastSeq += 1;

  const reasonText = payload.reason.trim() || 'Đã hoàn tất tư vấn';
  const sysMsg: MessageDto = {
    id: nextId('msg'),
    conversationId,
    seq: conversation.lastSeq,
    clientMessageId: null,
    senderType: 'SYSTEM',
    senderName: 'Hệ thống',
    content: `Nhân viên ${staff.fullName} đã đóng hội thoại (${reasonText}).`,
    createdAt,
    prediction: null,
    suggestedProducts: [],
    quickReplies: []
  };
  messagesStore[conversationId].push(sysMsg);
  conversation.lastMessagePreview = sysMsg.content;
  conversation.updatedAt = createdAt;
  if (!handoffEventsStore[conversationId]) {
    handoffEventsStore[conversationId] = [];
  }
  handoffEventsStore[conversationId].push({
    id: nextId('ho'),
    conversationId,
    eventType: 'CLOSED',
    actorType: 'STAFF',
    actorId: staff.id,
    actorName: staff.fullName,
    reason: reasonText,
    createdAt
  });

  if (!faultConfig.simulateWsDisconnected) {
    emitRealtime('MESSAGE_CREATED', conversationId, conversation, sysMsg);
  }
  emitRealtime('CONVERSATION_UPDATED', conversationId, conversation, null);

  return cloneConversation(conversation);
}

export async function listProducts(activeOnly = false): Promise<ProductDto[]> {
  await delayWithLatency();
  return productsStore
    .filter((p) => (activeOnly ? p.isActive : true))
    .map(cloneProduct);
}

export async function upsertProduct(
  staffUserId: string,
  payload: ProductUpsertRequest
): Promise<ProductDto> {
  await delayWithLatency();
  const actor = findStaffOrThrow(staffUserId);
  if (actor.role !== 'ADMIN') {
    throw buildError(
      403,
      'FORBIDDEN',
      `Tài khoản ${actor.fullName} (vai trò ${actor.role}) không có quyền quản trị Sản phẩm (403 FORBIDDEN). Hãy chuyển sang ADMIN_01.`
    );
  }

  const trimmedCode = payload.code.trim().toUpperCase();
  const trimmedName = payload.name.trim();
  if (trimmedCode.length === 0 || trimmedName.length === 0) {
    throw buildError(
      400,
      'VALIDATION_ERROR',
      'Mã sản phẩm và Tên sản phẩm không được để trống.'
    );
  }
  if (!Number.isFinite(payload.priceVnd) || payload.priceVnd <= 0) {
    throw buildError(400, 'VALIDATION_ERROR', 'Giá sản phẩm phải lớn hơn 0.');
  }
  if (!Number.isFinite(payload.stockQty) || payload.stockQty < 0) {
    throw buildError(400, 'VALIDATION_ERROR', 'Số lượng tồn kho không được âm.');
  }

  const duplicateCode = productsStore.find(
    (p) => p.code.toUpperCase() === trimmedCode && p.id !== payload.id
  );
  if (duplicateCode) {
    throw buildError(
      409,
      'CONFLICT',
      `Mã sản phẩm ${trimmedCode} đã tồn tại trong hệ thống.`
    );
  }

  const saved: ProductDto = {
    id: payload.id || nextId('prod'),
    code: trimmedCode,
    name: trimmedName,
    category: payload.category,
    priceVnd: Math.round(payload.priceVnd),
    sizes: payload.sizes.map((s) => s.trim()).filter((s) => s.length > 0),
    colors: payload.colors.map((c) => c.trim().toLowerCase()).filter((c) => c.length > 0),
    material: payload.material.trim(),
    stockQty: Math.round(payload.stockQty),
    isActive: payload.isActive,
    description: payload.description.trim()
  };

  const idx = productsStore.findIndex((p) => p.id === saved.id);
  if (idx >= 0) {
    productsStore[idx] = saved;
  } else {
    productsStore.unshift(saved);
  }

  return cloneProduct(saved);
}

export async function listFaqs(activeOnly = false): Promise<FaqDto[]> {
  await delayWithLatency();
  return faqsStore.filter((f) => (activeOnly ? f.isActive : true)).map(cloneFaq);
}

export async function upsertFaq(
  staffUserId: string,
  payload: FaqUpsertRequest
): Promise<FaqDto> {
  await delayWithLatency();
  const actor = findStaffOrThrow(staffUserId);
  if (actor.role !== 'ADMIN') {
    throw buildError(
      403,
      'FORBIDDEN',
      `Tài khoản ${actor.fullName} (vai trò ${actor.role}) không có quyền quản trị FAQ (403 FORBIDDEN). Hãy chuyển sang ADMIN_01.`
    );
  }

  const trimmedTitle = payload.title.trim();
  const trimmedAnswer = payload.answerTemplate.trim();
  if (trimmedTitle.length === 0 || trimmedAnswer.length === 0) {
    throw buildError(
      400,
      'VALIDATION_ERROR',
      'Tiêu đề FAQ và Nội dung trả lời không được để trống.'
    );
  }

  const saved: FaqDto = {
    id: payload.id || nextId('faq'),
    intent: payload.intent,
    subtopic: payload.subtopic,
    title: trimmedTitle,
    answerTemplate: trimmedAnswer,
    keywords: payload.keywords.map((k) => k.trim().toLowerCase()).filter((k) => k.length > 0),
    isActive: payload.isActive,
    updatedAt: nowIso()
  };

  const idx = faqsStore.findIndex((f) => f.id === saved.id);
  if (idx >= 0) {
    faqsStore[idx] = saved;
  } else {
    faqsStore.unshift(saved);
  }

  return cloneFaq(saved);
}
```

---

### C.7. Giao diện Chat Widget Khách hàng (`frontend/src/components/ChatWidget.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `frontend/src/components/ChatWidget.tsx`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

```typescript
import React, { useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Copy,
  Headset,
  MessageSquare,
  PlusCircle,
  RefreshCw,
  Send,
  ShoppingBag,
  Wifi,
  WifiOff
} from 'lucide-react';
import type {
  ApiErrorResponse,
  ConversationState,
  ConversationSummaryDto,
  MessageDto,
  MockNetworkFaultConfig,
  ProductDto
} from '../types/contracts';
import { MockApiException } from '../types/contracts';
import {
  createNewGuestSession,
  generateClientMessageId,
  getMessagesAfterSeq,
  initOrRestoreGuestSession,
  requestHumanHandoff,
  sendCustomerMessage,
  subscribeRealtime
} from '../services/mockBackendService';

interface ChatWidgetProps {
  faultConfig: MockNetworkFaultConfig;
  syncRevision: number;
  onErrorNotice?: (err: ApiErrorResponse) => void;
}

interface LastAttemptMeta {
  clientMessageId: string;
  content: string;
}

function mergeSortedMessages(existing: MessageDto[], incoming: MessageDto[]): MessageDto[] {
  const byId: Record<string, MessageDto> = {};
  for (const m of existing) {
    byId[m.id] = m;
  }
  for (const m of incoming) {
    byId[m.id] = m;
  }
  return Object.values(byId).sort((a, b) => a.seq - b.seq);
}

function formatStateLabel(state: ConversationState): string {
  switch (state) {
    case 'BOT_ACTIVE':
      return 'BOT ĐANG HỖ TRỢ';
    case 'WAITING_AGENT':
      return 'CHỜ NHÂN VIÊN';
    case 'AGENT_ACTIVE':
      return 'NHÂN VIÊN ĐANG CHAT';
    case 'CLOSED':
      return 'ĐÃ ĐÓNG (CLOSED)';
  }
}

export const ChatWidget: React.FC<ChatWidgetProps> = ({
  faultConfig,
  syncRevision,
  onErrorNotice
}) => {
  const [sessionToken, setSessionToken] = useState<string>('');
  const [conversation, setConversation] = useState<ConversationSummaryDto | null>(null);
  const [messages, setMessages] = useState<MessageDto[]>([]);
  const [draftText, setDraftText] = useState<string>('');
  const [isLoadingSession, setIsLoadingSession] = useState<boolean>(true);
  const [isSending, setIsSending] = useState<boolean>(false);
  const [bannerError, setBannerError] = useState<ApiErrorResponse | null>(null);
  const [syncNotice, setSyncNotice] = useState<string | null>(null);
  const [lastAttempt, setLastAttempt] = useState<LastAttemptMeta | null>(null);

  const conversationRef = useRef<ConversationSummaryDto | null>(null);
  const sessionTokenRef = useRef<string>('');
  const lastSeenSeqRef = useRef<number>(0);
  const prevWsDisconnectedRef = useRef<boolean>(faultConfig.simulateWsDisconnected);
  const faultRef = useRef<MockNetworkFaultConfig>(faultConfig);
  const messagesEndRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    conversationRef.current = conversation;
  }, [conversation]);

  useEffect(() => {
    sessionTokenRef.current = sessionToken;
  }, [sessionToken]);

  useEffect(() => {
    faultRef.current = faultConfig;
  }, [faultConfig]);

  useEffect(() => {
    if (messagesEndRef.current) {
      messagesEndRef.current.scrollIntoView({ behavior: 'smooth' });
    }
  }, [messages]);

  const loadSession = async (): Promise<void> => {
    setIsLoadingSession(true);
    setBannerError(null);
    setSyncNotice(null);
    try {
      const initRes = await initOrRestoreGuestSession();
      setSessionToken(initRes.session.sessionToken);
      setConversation(initRes.conversation);
      setMessages(initRes.messages);
      const maxSeq = initRes.messages.reduce((max, m) => (m.seq > max ? m.seq : max), 0);
      lastSeenSeqRef.current = maxSeq;
      setLastAttempt(null);
    } catch (err) {
      if (err instanceof MockApiException) {
        setBannerError(err.payload);
      }
    } finally {
      setIsLoadingSession(false);
    }
  };

  useEffect(() => {
    void loadSession();
  }, [syncRevision]);

  useEffect(() => {
    const unsubscribe = subscribeRealtime((event) => {
      if (event.type === 'STORE_RESET') {
        void loadSession();
        return;
      }
      const activeConv = conversationRef.current;
      if (!activeConv || event.conversationId !== activeConv.id) {
        return;
      }
      if (faultRef.current.simulateWsDisconnected) {
        return;
      }
      if (event.conversation) {
        setConversation(event.conversation);
      }
      if (event.message) {
        const incoming = event.message;
        setMessages((prev) => mergeSortedMessages(prev, [incoming]));
        if (incoming.seq > lastSeenSeqRef.current) {
          lastSeenSeqRef.current = incoming.seq;
        }
      }
    });
    return unsubscribe;
  }, []);

  useEffect(() => {
    const wasDisconnected = prevWsDisconnectedRef.current;
    const isNowConnected = !faultConfig.simulateWsDisconnected;
    prevWsDisconnectedRef.current = faultConfig.simulateWsDisconnected;

    if (wasDisconnected && isNowConnected && conversationRef.current && sessionTokenRef.current) {
      const targetConvId = conversationRef.current.id;
      const targetToken = sessionTokenRef.current;
      const afterSeq = lastSeenSeqRef.current;

      void (async () => {
        try {
          const backfill = await getMessagesAfterSeq(targetConvId, targetToken, afterSeq);
          setConversation(backfill.conversation);
          if (backfill.missedMessages.length > 0) {
            setMessages((prev) => mergeSortedMessages(prev, backfill.missedMessages));
            lastSeenSeqRef.current = backfill.latestSeq;
            setSyncNotice(
              `Đã khôi phục WebSocket (/ws/chat): Đồng bộ bù ${backfill.missedMessages.length} tin nhắn bị lỡ (afterSeq=${afterSeq} -> #${backfill.latestSeq}).`
            );
          } else {
            setSyncNotice('Đã khôi phục WebSocket (/ws/chat): Dữ liệu đang đồng bộ mới nhất.');
          }
        } catch (err) {
          if (err instanceof MockApiException) {
            setBannerError(err.payload);
          }
        }
      })();
    }
  }, [faultConfig.simulateWsDisconnected]);

  const handleSendMessage = async (
    customText?: string,
    explicitClientMessageId?: string
  ): Promise<void> => {
    if (!conversation || !sessionToken) {
      return;
    }
    const textToSend = customText !== undefined ? customText : draftText;
    const clientMsgId = explicitClientMessageId || generateClientMessageId();

    setIsSending(true);
    setBannerError(null);
    if (!explicitClientMessageId) {
      setSyncNotice(null);
    }

    try {
      const res = await sendCustomerMessage(conversation.id, {
        sessionToken,
        clientMessageId: clientMsgId,
        content: textToSend
      });

      setConversation(res.conversation);
      const addedList: MessageDto[] = [res.customerMessage];
      if (res.immediateReplyMessage) {
        addedList.push(res.immediateReplyMessage);
      }
      setMessages((prev) => mergeSortedMessages(prev, addedList));
      const latestAddedSeq = addedList.reduce((max, m) => (m.seq > max ? m.seq : max), 0);
      if (latestAddedSeq > lastSeenSeqRef.current) {
        lastSeenSeqRef.current = latestAddedSeq;
      }

      setLastAttempt({
        clientMessageId: clientMsgId,
        content: textToSend.trim()
      });

      if (customText === undefined && !explicitClientMessageId) {
        setDraftText('');
      }

      if (res.isDuplicateReplay) {
        setSyncNotice(
          `Idempotency Replay (200 OK): clientMessageId "${clientMsgId}" trả lại bản ghi cũ, không tạo tin trùng.`
        );
      } else if (res.mlFallbackError) {
        setBannerError(res.mlFallbackError);
        if (onErrorNotice) {
          onErrorNotice(res.mlFallbackError);
        }
      }
    } catch (err) {
      if (err instanceof MockApiException) {
        setBannerError(err.payload);
        if (onErrorNotice) {
          onErrorNotice(err.payload);
        }
      }
    } finally {
      setIsSending(false);
    }
  };

  const handleManualSyncBackfill = async (): Promise<void> => {
    if (!conversation || !sessionToken) {
      return;
    }
    setBannerError(null);
    try {
      const afterSeq = lastSeenSeqRef.current;
      const res = await getMessagesAfterSeq(conversation.id, sessionToken, afterSeq);
      setConversation(res.conversation);
      if (res.missedMessages.length > 0) {
        setMessages((prev) => mergeSortedMessages(prev, res.missedMessages));
        lastSeenSeqRef.current = res.latestSeq;
      }
      setSyncNotice(
        `Manual Backfill hoàn tất: tìm thấy ${res.missedMessages.length} tin nhắn sau seq #${afterSeq}.`
      );
    } catch (err) {
      if (err instanceof MockApiException) {
        setBannerError(err.payload);
      }
    }
  };

  const handleRequestHandoff = async (): Promise<void> => {
    if (!conversation || !sessionToken) {
      return;
    }
    setBannerError(null);
    try {
      const updated = await requestHumanHandoff(conversation.id, {
        sessionToken,
        reason: 'Khách hàng bấm nút Gặp nhân viên tư vấn trên Widget'
      });
      setConversation(updated);
    } catch (err) {
      if (err instanceof MockApiException) {
        setBannerError(err.payload);
      }
    }
  };

  const handleStartNewConversation = async (): Promise<void> => {
    setIsLoadingSession(true);
    setBannerError(null);
    setSyncNotice('Đã khởi tạo phiên hội thoại mới (sessionStorage đã cập nhật token mới).');
    try {
      const fresh = await createNewGuestSession();
      setSessionToken(fresh.session.sessionToken);
      setConversation(fresh.conversation);
      setMessages(fresh.messages);
      lastSeenSeqRef.current = 1;
      setLastAttempt(null);
      setDraftText('');
    } catch (err) {
      if (err instanceof MockApiException) {
        setBannerError(err.payload);
      }
    } finally {
      setIsLoadingSession(false);
    }
  };

  const handleFormSubmit = (e: React.FormEvent<HTMLFormElement>): void => {
    e.preventDefault();
    void handleSendMessage();
  };

  const renderProductCard = (product: ProductDto): React.ReactElement => (
    <div key={product.id} className="product-card">
      <div className="product-card-header">
        <span className="product-code">
          <ShoppingBag size={13} /> {product.code}
        </span>
        <span className="product-price">{product.priceVnd.toLocaleString('vi-VN')}đ</span>
      </div>
      <div className="product-name">{product.name}</div>
      <div className="product-meta">
        <span>Size: {product.sizes.join(', ')}</span>
        <span>Màu: {product.colors.join(', ')}</span>
        <span>Tồn: {product.stockQty}</span>
      </div>
      <button
        type="button"
        className="btn-link-xs"
        onClick={() => {
          void handleSendMessage(`Xem chi tiết ${product.code}`);
        }}
      >
        Hỏi chi tiết {product.code}
      </button>
    </div>
  );

  return (
    <section className="panel widget-panel">
      <header className="panel-header widget-header">
        <div className="header-title-row">
          <div className="header-icon-title">
            <MessageSquare size={18} />
            <div>
              <h2>Chat Widget Khách hàng (widget-web)</h2>
              <div className="sub-meta">
                Phiên: <code>{conversation ? conversation.id : '...'}</code> | seq:{' '}
                <code>#{conversation ? conversation.lastSeq : 0}</code>
              </div>
            </div>
          </div>
          <div className="header-badges">
            {conversation && (
              <span className={`state-badge state-${conversation.state.toLowerCase()}`}>
                {formatStateLabel(conversation.state)}
              </span>
            )}
            <span
              className={`ws-badge ${
                faultConfig.simulateWsDisconnected ? 'ws-offline' : 'ws-online'
              }`}
            >
              {faultConfig.simulateWsDisconnected ? (
                <>
                  <WifiOff size={13} /> WS DISCONNECTED
                </>
              ) : (
                <>
                  <Wifi size={13} /> WS CONNECTED
                </>
              )}
            </span>
          </div>
        </div>
        <div className="header-actions-row">
          <span className="token-note">
            Token lưu an toàn trong <code>sessionStorage</code> (ẩn khỏi URL)
          </span>
          <div className="btn-group">
            <button
              type="button"
              className="btn-secondary-xs"
              onClick={() => {
                void handleManualSyncBackfill();
              }}
              disabled={!conversation}
            >
              <RefreshCw size={12} /> Đồng bộ afterSeq
            </button>
            <button
              type="button"
              className="btn-secondary-xs"
              onClick={() => {
                void handleStartNewConversation();
              }}
            >
              <PlusCircle size={12} /> Hội thoại mới
            </button>
          </div>
        </div>
      </header>

      {faultConfig.simulateWsDisconnected && (
        <div className="alert-banner alert-warning">
          <WifiOff size={15} />
          <span>
            Mất kết nối WebSocket (/ws/chat). Tin nhắn nhân viên gửi lúc này sẽ được lưu trên
            server và tự động bù bằng <code>afterSeq</code> khi có mạng lại.
          </span>
        </div>
      )}

      {syncNotice && (
        <div className="alert-banner alert-success">
          <CheckCircle2 size={15} />
          <span>{syncNotice}</span>
        </div>
      )}

      {bannerError && (
        <div className="alert-banner alert-error">
          <AlertTriangle size={15} />
          <div>
            <strong>[{bannerError.code}]</strong> {bannerError.message}{' '}
            <span className="req-id">(reqId: {bannerError.requestId})</span>
          </div>
        </div>
      )}

      <div className="messages-container">
        {isLoadingSession ? (
          <div className="empty-state">Đang khởi tạo phiên khách hàng...</div>
        ) : (
          messages.map((msg) => (
            <div
              key={msg.id}
              className={`msg-row msg-${msg.senderType.toLowerCase()}`}
            >
              <div className="msg-bubble">
                <div className="msg-meta">
                  <span className="msg-sender">{msg.senderName}</span>
                  <span className="msg-seq">
                    seq #{msg.seq} • {new Date(msg.createdAt).toLocaleTimeString('vi-VN')}
                  </span>
                </div>
                <div className="msg-content">{msg.content}</div>
                {msg.suggestedProducts.length > 0 && (
                  <div className="suggested-products-grid">
                    {msg.suggestedProducts.map(renderProductCard)}
                  </div>
                )}
                {msg.quickReplies.length > 0 && (
                  <div className="quick-replies-wrap">
                    {msg.quickReplies.map((qr) => (
                      <button
                        key={qr}
                        type="button"
                        className="quick-reply-chip"
                        disabled={isSending || conversation?.state === 'CLOSED'}
                        onClick={() => {
                          void handleSendMessage(qr);
                        }}
                      >
                        {qr}
                      </button>
                    ))}
                  </div>
                )}
              </div>
            </div>
          ))
        )}
        <div ref={messagesEndRef} />
      </div>

      <div className="idempotency-bar">
        <span className="idem-label">
          Kiểm thử Idempotency (<code>clientMessageId</code>):
        </span>
        <button
          type="button"
          className="btn-secondary-xs"
          disabled={!lastAttempt || isSending}
          onClick={() => {
            if (lastAttempt) {
              void handleSendMessage(lastAttempt.content, lastAttempt.clientMessageId);
            }
          }}
        >
          <Copy size={12} /> Gửi lại cùng Key (Test 200 Replay)
        </button>
        <button
          type="button"
          className="btn-secondary-xs"
          disabled={!lastAttempt || isSending}
          onClick={() => {
            if (lastAttempt) {
              const altered = `${lastAttempt.content} [nội dung khác]`;
              void handleSendMessage(altered, lastAttempt.clientMessageId);
            }
          }}
        >
          <AlertTriangle size={12} /> Đổi text cùng Key (Test 409 Conflict)
        </button>
      </div>

      <form className="chat-composer" onSubmit={handleFormSubmit}>
        <input
          type="text"
          className="chat-input"
          placeholder={
            conversation?.state === 'CLOSED'
              ? 'Hội thoại đã CLOSED (bấm Gửi để kiểm chứng lỗi 409 hoặc tạo Hội thoại mới)'
              : 'Nhập câu hỏi (ví dụ: Tìm áo thun đen size L dưới 300k, hoặc #DH889)...'
          }
          value={draftText}
          onChange={(e) => setDraftText(e.target.value)}
          disabled={isLoadingSession || isSending}
        />
        <button
          type="submit"
          className="btn-primary"
          disabled={isLoadingSession || isSending}
        >
          <Send size={15} /> Gửi
        </button>
        <button
          type="button"
          className="btn-handoff"
          disabled={
            isLoadingSession ||
            !conversation ||
            conversation.state === 'CLOSED' ||
            conversation.state === 'WAITING_AGENT' ||
            conversation.state === 'AGENT_ACTIVE'
          }
          onClick={() => {
            void handleRequestHandoff();
          }}
        >
          <Headset size={15} /> Gặp nhân viên
        </button>
      </form>
    </section>
  );
};
```

---

### C.8. Giao diện Staff / Admin Console (`frontend/src/components/AdminDashboard.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `frontend/src/components/AdminDashboard.tsx`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

```typescript
import React, { useCallback, useEffect, useState } from 'react';
import {
  Check,
  Edit3,
  HelpCircle,
  Package,
  Plus,
  Power,
  RotateCcw,
  Send,
  ShieldAlert,
  Users,
  XCircle
} from 'lucide-react';
import type {
  ApiErrorResponse,
  ConversationState,
  ConversationSummaryDto,
  FaqDto,
  FaqSubtopic,
  HandoffEventDto,
  IntentLabel,
  IntentPredictionDto,
  MessageDto,
  ProductCategory,
  ProductDto,
  StaffUserDto
} from '../types/contracts';
import { MockApiException } from '../types/contracts';
import {
  claimConversation,
  closeConversation,
  generateClientMessageId,
  getConversationMessagesForStaff,
  getStaffConversations,
  getStaffUsers,
  listFaqs,
  listProducts,
  returnConversationToBot,
  sendStaffMessage,
  subscribeRealtime,
  upsertFaq,
  upsertProduct
} from '../services/mockBackendService';

interface AdminDashboardProps {
  syncRevision: number;
}

type AdminTab = 'QUEUE' | 'PRODUCTS' | 'FAQS';

const PRODUCT_CATEGORIES: ProductCategory[] = [
  'ao_thun',
  'so_mi',
  'quan_jeans',
  'ao_khoac',
  'phu_kien'
];

const FAQ_SUBTOPICS: FaqSubtopic[] = [
  'SHIPPING_FEE',
  'DELIVERY_TIME',
  'COD_POLICY',
  'RETURN_TIMEFRAME',
  'RETURN_CONDITION',
  'REFUND_METHOD',
  'GENERAL'
];

function formatIntentLabel(intent: IntentLabel | null): string {
  if (!intent) {
    return 'CHƯA PHÂN LOẠI';
  }
  const map: Record<IntentLabel, string> = {
    PRODUCT_SEARCH: 'PRODUCT_SEARCH (Tìm sản phẩm)',
    PRODUCT_INFO: 'PRODUCT_INFO (Chi tiết SP)',
    SHIPPING_POLICY: 'SHIPPING_POLICY (Giao hàng)',
    RETURN_POLICY: 'RETURN_POLICY (Đổi trả)',
    HUMAN_SUPPORT: 'HUMAN_SUPPORT (Gặp nhân viên)',
    OTHER: 'OTHER (Khác)'
  };
  return map[intent];
}

export const AdminDashboard: React.FC<AdminDashboardProps> = ({ syncRevision }) => {
  const [staffUsers] = useState<StaffUserDto[]>(() => getStaffUsers());
  const [selectedStaffId, setSelectedStaffId] = useState<string>('STAFF_01');
  const [activeTab, setActiveTab] = useState<AdminTab>('QUEUE');
  const [stateFilter, setStateFilter] = useState<ConversationState | 'ALL'>('ALL');
  const [conversations, setConversations] = useState<ConversationSummaryDto[]>([]);
  const [selectedConvId, setSelectedConvId] = useState<string>('');
  const [convDetail, setConvDetail] = useState<ConversationSummaryDto | null>(null);
  const [convMessages, setConvMessages] = useState<MessageDto[]>([]);
  const [handoffEvents, setHandoffEvents] = useState<HandoffEventDto[]>([]);
  const [staffReplyText, setStaffReplyText] = useState<string>('');

  const [products, setProducts] = useState<ProductDto[]>([]);
  const [faqs, setFaqs] = useState<FaqDto[]>([]);
  const [adminError, setAdminError] = useState<ApiErrorResponse | null>(null);
  const [adminSuccess, setAdminSuccess] = useState<string | null>(null);

  const [editingProductId, setEditingProductId] = useState<string | undefined>(undefined);
  const [prodCode, setProdCode] = useState<string>('');
  const [prodName, setProdName] = useState<string>('');
  const [prodCategory, setProdCategory] = useState<ProductCategory>('ao_thun');
  const [prodPrice, setProdPrice] = useState<string>('249000');
  const [prodSizes, setProdSizes] = useState<string>('S, M, L, XL');
  const [prodColors, setProdColors] = useState<string>('đen, trắng');
  const [prodMaterial, setProdMaterial] = useState<string>('100% Cotton');
  const [prodStock, setProdStock] = useState<string>('15');
  const [prodActive, setProdActive] = useState<boolean>(true);
  const [prodDesc, setProdDesc] = useState<string>('');

  const [editingFaqId, setEditingFaqId] = useState<string | undefined>(undefined);
  const [faqIntent, setFaqIntent] = useState<'SHIPPING_POLICY' | 'RETURN_POLICY'>(
    'SHIPPING_POLICY'
  );
  const [faqSubtopic, setFaqSubtopic] = useState<FaqSubtopic>('SHIPPING_FEE');
  const [faqTitle, setFaqTitle] = useState<string>('');
  const [faqAnswer, setFaqAnswer] = useState<string>('');
  const [faqKeywords, setFaqKeywords] = useState<string>('');
  const [faqActive, setFaqActive] = useState<boolean>(true);

  const selectedStaff =
    staffUsers.find((u) => u.id === selectedStaffId) || staffUsers[0];

  const loadQueueAndCatalog = useCallback(async (): Promise<void> => {
    try {
      const [convList, prodList, faqList] = await Promise.all([
        getStaffConversations(selectedStaffId, stateFilter),
        listProducts(false),
        listFaqs(false)
      ]);
      setConversations(convList);
      setProducts(prodList);
      setFaqs(faqList);

      if (convList.length > 0) {
        const stillExists = convList.some((c) => c.id === selectedConvId);
        const targetId = stillExists ? selectedConvId : convList[0].id;
        setSelectedConvId(targetId);
        const detail = await getConversationMessagesForStaff(targetId, selectedStaffId);
        setConvDetail(detail.conversation);
        setConvMessages(detail.messages);
        setHandoffEvents(detail.handoffEvents);
      } else {
        setSelectedConvId('');
        setConvDetail(null);
        setConvMessages([]);
        setHandoffEvents([]);
      }
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  }, [selectedStaffId, stateFilter, selectedConvId]);

  useEffect(() => {
    void loadQueueAndCatalog();
  }, [loadQueueAndCatalog, syncRevision]);

  useEffect(() => {
    const unsubscribe = subscribeRealtime((event) => {
      if (
        event.type === 'MESSAGE_CREATED' ||
        event.type === 'CONVERSATION_UPDATED' ||
        event.type === 'STORE_RESET'
      ) {
        void loadQueueAndCatalog();
      }
    });
    return unsubscribe;
  }, [loadQueueAndCatalog]);

  const handleSelectConversation = async (convId: string): Promise<void> => {
    setSelectedConvId(convId);
    setAdminError(null);
    setAdminSuccess(null);
    try {
      const detail = await getConversationMessagesForStaff(convId, selectedStaffId);
      setConvDetail(detail.conversation);
      setConvMessages(detail.messages);
      setHandoffEvents(detail.handoffEvents);
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const handleClaim = async (): Promise<void> => {
    if (!convDetail) {
      return;
    }
    setAdminError(null);
    setAdminSuccess(null);
    try {
      await claimConversation(convDetail.id, { staffUserId: selectedStaffId });
      setAdminSuccess(
        `Đã tiếp nhận hội thoại ${convDetail.id} dưới tên ${selectedStaff.fullName}.`
      );
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const handleSendStaffReply = async (
    e: React.FormEvent<HTMLFormElement>
  ): Promise<void> => {
    e.preventDefault();
    if (!convDetail) {
      return;
    }
    setAdminError(null);
    setAdminSuccess(null);
    try {
      await sendStaffMessage(convDetail.id, {
        staffUserId: selectedStaffId,
        clientMessageId: generateClientMessageId(),
        content: staffReplyText
      });
      setStaffReplyText('');
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const handleReturnToBot = async (): Promise<void> => {
    if (!convDetail) {
      return;
    }
    setAdminError(null);
    setAdminSuccess(null);
    try {
      await returnConversationToBot(convDetail.id, {
        staffUserId: selectedStaffId,
        reason: 'Nhân viên trả phiên về Bot hỗ trợ tiếp'
      });
      setAdminSuccess(`Đã chuyển ${convDetail.id} về trạng thái BOT_ACTIVE.`);
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const handleCloseConversation = async (): Promise<void> => {
    if (!convDetail) {
      return;
    }
    setAdminError(null);
    setAdminSuccess(null);
    try {
      await closeConversation(convDetail.id, {
        staffUserId: selectedStaffId,
        reason: 'Nhân viên xác nhận đã giải quyết xong'
      });
      setAdminSuccess(`Đã đóng hội thoại ${convDetail.id} (CLOSED).`);
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const resetProductForm = (): void => {
    setEditingProductId(undefined);
    setProdCode('');
    setProdName('');
    setProdCategory('ao_thun');
    setProdPrice('249000');
    setProdSizes('S, M, L, XL');
    setProdColors('đen, trắng');
    setProdMaterial('100% Cotton');
    setProdStock('15');
    setProdActive(true);
    setProdDesc('');
  };

  const handleEditProductSelect = (p: ProductDto): void => {
    setEditingProductId(p.id);
    setProdCode(p.code);
    setProdName(p.name);
    setProdCategory(p.category);
    setProdPrice(String(p.priceVnd));
    setProdSizes(p.sizes.join(', '));
    setProdColors(p.colors.join(', '));
    setProdMaterial(p.material);
    setProdStock(String(p.stockQty));
    setProdActive(p.isActive);
    setProdDesc(p.description);
    setAdminError(null);
    setAdminSuccess(null);
  };

  const handleSaveProduct = async (
    e: React.FormEvent<HTMLFormElement>
  ): Promise<void> => {
    e.preventDefault();
    setAdminError(null);
    setAdminSuccess(null);
    try {
      const saved = await upsertProduct(selectedStaffId, {
        id: editingProductId,
        code: prodCode,
        name: prodName,
        category: prodCategory,
        priceVnd: Number(prodPrice),
        sizes: prodSizes.split(','),
        colors: prodColors.split(','),
        material: prodMaterial,
        stockQty: Number(prodStock),
        isActive: prodActive,
        description: prodDesc
      });
      setAdminSuccess(
        `Đã lưu sản phẩm [${saved.code}] ${saved.name} (isActive=${String(saved.isActive)}).`
      );
      resetProductForm();
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const handleToggleProductActive = async (p: ProductDto): Promise<void> => {
    setAdminError(null);
    setAdminSuccess(null);
    try {
      const updated = await upsertProduct(selectedStaffId, {
        id: p.id,
        code: p.code,
        name: p.name,
        category: p.category,
        priceVnd: p.priceVnd,
        sizes: p.sizes,
        colors: p.colors,
        material: p.material,
        stockQty: p.stockQty,
        isActive: !p.isActive,
        description: p.description
      });
      setAdminSuccess(
        `Đã đổi trạng thái ${updated.code} thành ${updated.isActive ? 'ĐANG BÁN' : 'NGỪNG BÁN'}.`
      );
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const resetFaqForm = (): void => {
    setEditingFaqId(undefined);
    setFaqIntent('SHIPPING_POLICY');
    setFaqSubtopic('SHIPPING_FEE');
    setFaqTitle('');
    setFaqAnswer('');
    setFaqKeywords('');
    setFaqActive(true);
  };

  const handleEditFaqSelect = (f: FaqDto): void => {
    setEditingFaqId(f.id);
    setFaqIntent(f.intent);
    setFaqSubtopic(f.subtopic);
    setFaqTitle(f.title);
    setFaqAnswer(f.answerTemplate);
    setFaqKeywords(f.keywords.join(', '));
    setFaqActive(f.isActive);
    setAdminError(null);
    setAdminSuccess(null);
  };

  const handleSaveFaq = async (e: React.FormEvent<HTMLFormElement>): Promise<void> => {
    e.preventDefault();
    setAdminError(null);
    setAdminSuccess(null);
    try {
      const saved = await upsertFaq(selectedStaffId, {
        id: editingFaqId,
        intent: faqIntent,
        subtopic: faqSubtopic,
        title: faqTitle,
        answerTemplate: faqAnswer,
        keywords: faqKeywords.split(','),
        isActive: faqActive
      });
      setAdminSuccess(
        `Đã lưu FAQ "${saved.title}" (${saved.subtopic}, isActive=${String(saved.isActive)}).`
      );
      resetFaqForm();
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const handleToggleFaqActive = async (f: FaqDto): Promise<void> => {
    setAdminError(null);
    setAdminSuccess(null);
    try {
      const updated = await upsertFaq(selectedStaffId, {
        id: f.id,
        intent: f.intent,
        subtopic: f.subtopic,
        title: f.title,
        answerTemplate: f.answerTemplate,
        keywords: f.keywords,
        isActive: !f.isActive
      });
      setAdminSuccess(
        `Đã đổi trạng thái FAQ "${updated.subtopic}" thành ${updated.isActive ? 'ACTIVE' : 'DISABLED'}.`
      );
      await loadQueueAndCatalog();
    } catch (err) {
      if (err instanceof MockApiException) {
        setAdminError(err.payload);
      }
    }
  };

  const latestPrediction: IntentPredictionDto | null = (() => {
    for (let idx = convMessages.length - 1; idx >= 0; idx -= 1) {
      if (convMessages[idx].prediction !== null) {
        return convMessages[idx].prediction;
      }
    }
    return null;
  })();

  return (
    <section className="panel admin-panel">
      <header className="panel-header admin-header">
        <div className="header-title-row">
          <div>
            <h2>Staff / Admin Console (admin-web)</h2>
            <div className="sub-meta">
              Tài khoản đang thao tác: <strong>{selectedStaff.fullName}</strong> (
              <code>{selectedStaff.role}</code>)
            </div>
          </div>
          <div className="role-switcher">
            <label htmlFor="staff-role-select">Đổi tài khoản (RBAC):</label>
            <select
              id="staff-role-select"
              value={selectedStaffId}
              onChange={(e) => {
                setSelectedStaffId(e.target.value);
                setAdminError(null);
                setAdminSuccess(null);
              }}
            >
              {staffUsers.map((u) => (
                <option key={u.id} value={u.id}>
                  {u.id} — {u.fullName} ({u.role})
                </option>
              ))}
            </select>
          </div>
        </div>

        <nav className="admin-tabs">
          <button
            type="button"
            className={`tab-btn ${activeTab === 'QUEUE' ? 'active' : ''}`}
            onClick={() => setActiveTab('QUEUE')}
          >
            <Users size={15} /> Hàng đợi & Chat ({conversations.length})
          </button>
          <button
            type="button"
            className={`tab-btn ${activeTab === 'PRODUCTS' ? 'active' : ''}`}
            onClick={() => setActiveTab('PRODUCTS')}
          >
            <Package size={15} /> Sản phẩm ({products.length})
          </button>
          <button
            type="button"
            className={`tab-btn ${activeTab === 'FAQS' ? 'active' : ''}`}
            onClick={() => setActiveTab('FAQS')}
          >
            <HelpCircle size={15} /> FAQ ({faqs.length})
          </button>
        </nav>
      </header>

      {adminError && (
        <div className="alert-banner alert-error">
          <ShieldAlert size={16} />
          <div>
            <strong>[{adminError.code}]</strong> {adminError.message}{' '}
            <span className="req-id">(reqId: {adminError.requestId})</span>
          </div>
        </div>
      )}

      {adminSuccess && (
        <div className="alert-banner alert-success">
          <Check size={15} />
          <span>{adminSuccess}</span>
        </div>
      )}

      {activeTab === 'QUEUE' && (
        <div className="queue-layout">
          <aside className="queue-sidebar">
            <div className="filter-pills">
              {(
                ['ALL', 'WAITING_AGENT', 'AGENT_ACTIVE', 'BOT_ACTIVE', 'CLOSED'] as const
              ).map((st) => (
                <button
                  key={st}
                  type="button"
                  className={`filter-chip ${stateFilter === st ? 'active' : ''}`}
                  onClick={() => setStateFilter(st)}
                >
                  {st}
                </button>
              ))}
            </div>
            <div className="queue-list">
              {conversations.map((c) => (
                <button
                  key={c.id}
                  type="button"
                  className={`queue-item ${selectedConvId === c.id ? 'selected' : ''}`}
                  onClick={() => {
                    void handleSelectConversation(c.id);
                  }}
                >
                  <div className="queue-item-top">
                    <strong>{c.guestDisplayName}</strong>
                    <span className={`state-badge state-${c.state.toLowerCase()}`}>
                      {c.state}
                    </span>
                  </div>
                  <div className="queue-item-preview">{c.lastMessagePreview}</div>
                  <div className="queue-item-bottom">
                    <span>seq #{c.lastSeq}</span>
                    {c.unreadForStaff > 0 && (
                      <span className="unread-pill">{c.unreadForStaff} mới</span>
                    )}
                  </div>
                </button>
              ))}
            </div>
          </aside>

          <div className="queue-detail">
            {convDetail ? (
              <>
                <div className="detail-toolbar">
                  <div>
                    <strong>{convDetail.id}</strong> — Phụ trách:{' '}
                    <code>{convDetail.assignedStaffName || 'Chưa gán'}</code>
                  </div>
                  <div className="btn-group">
                    <button
                      type="button"
                      className="btn-claim"
                      disabled={convDetail.state === 'CLOSED'}
                      onClick={() => {
                        void handleClaim();
                      }}
                    >
                      <Check size={14} /> Nhận xử lý (Claim)
                    </button>
                    <button
                      type="button"
                      className="btn-secondary-xs"
                      disabled={convDetail.state === 'CLOSED'}
                      onClick={() => {
                        void handleReturnToBot();
                      }}
                    >
                      <RotateCcw size={14} /> Trả về Bot
                    </button>
                    <button
                      type="button"
                      className="btn-danger-xs"
                      disabled={convDetail.state === 'CLOSED'}
                      onClick={() => {
                        void handleCloseConversation();
                      }}
                    >
                      <XCircle size={14} /> Đóng hội thoại
                    </button>
                  </div>
                </div>

                <div className="detail-body-split">
                  <div className="staff-chat-column">
                    <div className="staff-messages-box">
                      {convMessages.map((m) => (
                        <div
                          key={m.id}
                          className={`msg-row msg-${m.senderType.toLowerCase()}`}
                        >
                          <div className="msg-bubble">
                            <div className="msg-meta">
                              <span className="msg-sender">{m.senderName}</span>
                              <span className="msg-seq">seq #{m.seq}</span>
                            </div>
                            <div className="msg-content">{m.content}</div>
                          </div>
                        </div>
                      ))}
                    </div>

                    <form className="staff-reply-form" onSubmit={handleSendStaffReply}>
                      <input
                        type="text"
                        placeholder={
                          convDetail.state === 'AGENT_ACTIVE'
                            ? 'Nhập tin nhắn Staff gửi khách hàng...'
                            : 'Bấm "Nhận xử lý (Claim)" trước khi nhắn cho khách'
                        }
                        value={staffReplyText}
                        onChange={(e) => setStaffReplyText(e.target.value)}
                        disabled={convDetail.state === 'CLOSED'}
                      />
                      <button
                        type="submit"
                        className="btn-primary"
                        disabled={convDetail.state === 'CLOSED'}
                      >
                        <Send size={14} /> Gửi Staff
                      </button>
                    </form>
                  </div>

                  <aside className="inspector-column">
                    <h4>AI Prediction & Extracted Slots</h4>
                    {latestPrediction ? (
                      <div className="inspector-card">
                        <div>
                          <strong>Intent:</strong>{' '}
                          <code>{formatIntentLabel(latestPrediction.intent)}</code>
                        </div>
                        <div>
                          <strong>Subtopic:</strong>{' '}
                          <code>{latestPrediction.subtopic || 'null'}</code>
                        </div>
                        <div>
                          <strong>Decision:</strong>{' '}
                          <code>{latestPrediction.decision}</code> (
                          {(latestPrediction.confidence * 100).toFixed(0)}%)
                        </div>
                        <div>
                          <strong>Safety Override:</strong>{' '}
                          <code>
                            {latestPrediction.safetyOverrideApplied
                              ? latestPrediction.safetyReason
                              : 'false'}
                          </code>
                        </div>
                        <div className="slots-box">
                          <strong>Slots:</strong>
                          <pre>
                            {JSON.stringify(latestPrediction.extractedSlots, null, 2)}
                          </pre>
                        </div>
                      </div>
                    ) : (
                      <div className="empty-mini">
                        Chưa có tin nhắn khách được phân loại.
                      </div>
                    )}

                    <h4>Handoff Events Audit ({handoffEvents.length})</h4>
                    <div className="audit-list">
                      {handoffEvents.length === 0 ? (
                        <div className="empty-mini">Chưa có sự kiện chuyển tiếp.</div>
                      ) : (
                        handoffEvents.map((ev) => (
                          <div key={ev.id} className="audit-item">
                            <div>
                              <strong>{ev.eventType}</strong> — {ev.actorName}
                            </div>
                            <div>{ev.reason}</div>
                          </div>
                        ))
                      )}
                    </div>
                  </aside>
                </div>
              </>
            ) : (
              <div className="empty-state">Không có hội thoại nào khớp bộ lọc.</div>
            )}
          </div>
        </div>
      )}

      {activeTab === 'PRODUCTS' && (
        <div className="catalog-layout">
          <div className="catalog-table-wrap">
            <div className="catalog-head">
              <h3>Danh mục Sản phẩm (Tắt isActive sẽ ẩn khỏi Bot ngay)</h3>
              <button
                type="button"
                className="btn-secondary-xs"
                onClick={resetProductForm}
              >
                <Plus size={13} /> Tạo SP mới
              </button>
            </div>
            <table className="data-table">
              <thead>
                <tr>
                  <th>Mã</th>
                  <th>Tên sản phẩm</th>
                  <th>Danh mục</th>
                  <th>Giá</th>
                  <th>Tồn</th>
                  <th>Trạng thái</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {products.map((p) => (
                  <tr key={p.id}>
                    <td>
                      <code>{p.code}</code>
                    </td>
                    <td>{p.name}</td>
                    <td>{p.category}</td>
                    <td>{p.priceVnd.toLocaleString('vi-VN')}đ</td>
                    <td>{p.stockQty}</td>
                    <td>
                      <span
                        className={`pill ${p.isActive ? 'pill-active' : 'pill-inactive'}`}
                      >
                        {p.isActive ? 'ACTIVE' : 'HIDDEN'}
                      </span>
                    </td>
                    <td className="table-actions">
                      <button
                        type="button"
                        className="btn-secondary-xs"
                        onClick={() => handleEditProductSelect(p)}
                      >
                        <Edit3 size={12} /> Sửa
                      </button>
                      <button
                        type="button"
                        className="btn-secondary-xs"
                        onClick={() => {
                          void handleToggleProductActive(p);
                        }}
                      >
                        <Power size={12} /> {p.isActive ? 'Ẩn' : 'Bật'}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <form className="catalog-form" onSubmit={handleSaveProduct}>
            <h3>
              {editingProductId
                ? `Cập nhật SP (${prodCode})`
                : 'Thêm Sản phẩm mới (Yêu cầu ADMIN)'}
            </h3>
            <label>
              Mã SP:
              <input
                type="text"
                value={prodCode}
                onChange={(e) => setProdCode(e.target.value)}
                placeholder="VD: SP013"
              />
            </label>
            <label>
              Tên sản phẩm:
              <input
                type="text"
                value={prodName}
                onChange={(e) => setProdName(e.target.value)}
              />
            </label>
            <label>
              Danh mục:
              <select
                value={prodCategory}
                onChange={(e) => setProdCategory(e.target.value as ProductCategory)}
              >
                {PRODUCT_CATEGORIES.map((cat) => (
                  <option key={cat} value={cat}>
                    {cat}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Giá (VNĐ):
              <input
                type="number"
                value={prodPrice}
                onChange={(e) => setProdPrice(e.target.value)}
              />
            </label>
            <label>
              Size (cách nhau dấu phẩy):
              <input
                type="text"
                value={prodSizes}
                onChange={(e) => setProdSizes(e.target.value)}
              />
            </label>
            <label>
              Màu (cách nhau dấu phẩy):
              <input
                type="text"
                value={prodColors}
                onChange={(e) => setProdColors(e.target.value)}
              />
            </label>
            <label>
              Chất liệu:
              <input
                type="text"
                value={prodMaterial}
                onChange={(e) => setProdMaterial(e.target.value)}
              />
            </label>
            <label>
              Tồn kho:
              <input
                type="number"
                value={prodStock}
                onChange={(e) => setProdStock(e.target.value)}
              />
            </label>
            <label>
              Mô tả:
              <textarea
                rows={2}
                value={prodDesc}
                onChange={(e) => setProdDesc(e.target.value)}
              />
            </label>
            <label className="checkbox-row">
              <input
                type="checkbox"
                checked={prodActive}
                onChange={(e) => setProdActive(e.target.checked)}
              />
              Đang mở bán (`isActive`)
            </label>
            <button type="submit" className="btn-primary">
              Lưu Sản phẩm
            </button>
          </form>
        </div>
      )}

      {activeTab === 'FAQS' && (
        <div className="catalog-layout">
          <div className="catalog-table-wrap">
            <div className="catalog-head">
              <h3>Quản lý FAQ theo Intent & Subtopic</h3>
              <button type="button" className="btn-secondary-xs" onClick={resetFaqForm}>
                <Plus size={13} /> Tạo FAQ mới
              </button>
            </div>
            <table className="data-table">
              <thead>
                <tr>
                  <th>Intent</th>
                  <th>Subtopic</th>
                  <th>Tiêu đề</th>
                  <th>Trạng thái</th>
                  <th>Thao tác</th>
                </tr>
              </thead>
              <tbody>
                {faqs.map((f) => (
                  <tr key={f.id}>
                    <td>
                      <code>{f.intent}</code>
                    </td>
                    <td>
                      <code>{f.subtopic}</code>
                    </td>
                    <td>{f.title}</td>
                    <td>
                      <span
                        className={`pill ${f.isActive ? 'pill-active' : 'pill-inactive'}`}
                      >
                        {f.isActive ? 'ACTIVE' : 'DISABLED'}
                      </span>
                    </td>
                    <td className="table-actions">
                      <button
                        type="button"
                        className="btn-secondary-xs"
                        onClick={() => handleEditFaqSelect(f)}
                      >
                        <Edit3 size={12} /> Sửa
                      </button>
                      <button
                        type="button"
                        className="btn-secondary-xs"
                        onClick={() => {
                          void handleToggleFaqActive(f);
                        }}
                      >
                        <Power size={12} /> {f.isActive ? 'Tắt' : 'Bật'}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <form className="catalog-form" onSubmit={handleSaveFaq}>
            <h3>
              {editingFaqId
                ? `Cập nhật FAQ (${faqSubtopic})`
                : 'Thêm / Cập nhật FAQ (Yêu cầu ADMIN)'}
            </h3>
            <label>
              Intent:
              <select
                value={faqIntent}
                onChange={(e) =>
                  setFaqIntent(
                    e.target.value as 'SHIPPING_POLICY' | 'RETURN_POLICY'
                  )
                }
              >
                <option value="SHIPPING_POLICY">SHIPPING_POLICY</option>
                <option value="RETURN_POLICY">RETURN_POLICY</option>
              </select>
            </label>
            <label>
              Subtopic:
              <select
                value={faqSubtopic}
                onChange={(e) => setFaqSubtopic(e.target.value as FaqSubtopic)}
              >
                {FAQ_SUBTOPICS.map((sub) => (
                  <option key={sub} value={sub}>
                    {sub}
                  </option>
                ))}
              </select>
            </label>
            <label>
              Tiêu đề FAQ:
              <input
                type="text"
                value={faqTitle}
                onChange={(e) => setFaqTitle(e.target.value)}
              />
            </label>
            <label>
              Nội dung trả lời chuẩn:
              <textarea
                rows={4}
                value={faqAnswer}
                onChange={(e) => setFaqAnswer(e.target.value)}
              />
            </label>
            <label>
              Từ khóa (cách nhau dấu phẩy):
              <input
                type="text"
                value={faqKeywords}
                onChange={(e) => setFaqKeywords(e.target.value)}
              />
            </label>
            <label className="checkbox-row">
              <input
                type="checkbox"
                checked={faqActive}
                onChange={(e) => setFaqActive(e.target.checked)}
              />
              Kích hoạt (`isActive`)
            </label>
            <button type="submit" className="btn-primary">
              Lưu FAQ
            </button>
          </form>
        </div>
      )}
    </section>
  );
};
```

---

### C.9. Component Gốc & Simulator Control Bar (`frontend/src/App.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `frontend/src/App.tsx`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

```typescript
import { useEffect, useState } from 'react';
import {
  Columns,
  Cpu,
  Gauge,
  LayoutDashboard,
  MessageSquare,
  RotateCcw,
  ShieldOff,
  Wifi,
  WifiOff
} from 'lucide-react';
import type { ApiErrorResponse, MockNetworkFaultConfig } from './types/contracts';
import {
  getFaultConfig,
  resetAllMockData,
  updateFaultConfig
} from './services/mockBackendService';
import { ChatWidget } from './components/ChatWidget';
import { AdminDashboard } from './components/AdminDashboard';

type ViewMode = 'SPLIT' | 'WIDGET_ONLY' | 'ADMIN_ONLY';

export default function App() {
  const [viewMode, setViewMode] = useState<ViewMode>('SPLIT');
  const [faultConfig, setFaultConfig] = useState<MockNetworkFaultConfig>(() =>
    getFaultConfig()
  );
  const [syncRevision, setSyncRevision] = useState<number>(0);
  const [lastWidgetError, setLastWidgetError] = useState<ApiErrorResponse | null>(null);

  useEffect(() => {
    setFaultConfig(getFaultConfig());
  }, [syncRevision]);

  const handleToggleFault = (
    key:
      | 'simulateWsDisconnected'
      | 'simulateMlOutage'
      | 'simulateSessionExpired'
      | 'simulateRateLimited'
  ): void => {
    const nextValue = !faultConfig[key];
    const patch: Partial<MockNetworkFaultConfig> = {};
    patch[key] = nextValue;
    const updated = updateFaultConfig(patch);
    setFaultConfig(updated);
  };

  const handleLatencyChange = (ms: number): void => {
    const updated = updateFaultConfig({ artificialLatencyMs: ms });
    setFaultConfig(updated);
  };

  const handleResetMockData = (): void => {
    resetAllMockData();
    setFaultConfig(getFaultConfig());
    setLastWidgetError(null);
    setSyncRevision((prev) => prev + 1);
  };

  return (
    <div className="app-shell">
      <header className="top-simulator-bar">
        <div className="brand-block">
          <h1>AI Team 4 — Tuần 1 Mock Prototype (TV3: Lê Trí Anh)</h1>
          <p>
            Giả lập toàn bộ REST + WebSocket STOMP + State Machine + RBAC không cần chờ
            Backend
          </p>
        </div>

        <div className="view-mode-switch">
          <button
            type="button"
            className={`mode-btn ${viewMode === 'SPLIT' ? 'active' : ''}`}
            onClick={() => setViewMode('SPLIT')}
          >
            <Columns size={14} /> Song song (Widget + Admin)
          </button>
          <button
            type="button"
            className={`mode-btn ${viewMode === 'WIDGET_ONLY' ? 'active' : ''}`}
            onClick={() => setViewMode('WIDGET_ONLY')}
          >
            <MessageSquare size={14} /> Chỉ Chat Widget
          </button>
          <button
            type="button"
            className={`mode-btn ${viewMode === 'ADMIN_ONLY' ? 'active' : ''}`}
            onClick={() => setViewMode('ADMIN_ONLY')}
          >
            <LayoutDashboard size={14} /> Chỉ Admin Console
          </button>
        </div>

        <div className="fault-controls">
          <button
            type="button"
            className={`fault-btn ${
              faultConfig.simulateWsDisconnected ? 'fault-on' : ''
            }`}
            onClick={() => handleToggleFault('simulateWsDisconnected')}
          >
            {faultConfig.simulateWsDisconnected ? (
              <WifiOff size={14} />
            ) : (
              <Wifi size={14} />
            )}
            {faultConfig.simulateWsDisconnected
              ? 'WS: Đang ngắt (Bấm để nối & Backfill)'
              : 'WS: Đang nối (/ws/chat)'}
          </button>

          <button
            type="button"
            className={`fault-btn ${faultConfig.simulateMlOutage ? 'fault-on' : ''}`}
            onClick={() => handleToggleFault('simulateMlOutage')}
          >
            <Cpu size={14} /> ML Service: {faultConfig.simulateMlOutage ? '503 LỖI' : 'OK'}
          </button>

          <button
            type="button"
            className={`fault-btn ${
              faultConfig.simulateSessionExpired ? 'fault-on' : ''
            }`}
            onClick={() => handleToggleFault('simulateSessionExpired')}
          >
            <ShieldOff size={14} /> Token:{' '}
            {faultConfig.simulateSessionExpired ? '401 Hết hạn' : 'Hợp lệ'}
          </button>

          <button
            type="button"
            className={`fault-btn ${
              faultConfig.simulateRateLimited ? 'fault-on' : ''
            }`}
            onClick={() => handleToggleFault('simulateRateLimited')}
          >
            <Gauge size={14} /> Rate Limit:{' '}
            {faultConfig.simulateRateLimited ? '429 Chặn' : 'Bình thường'}
          </button>

          <label className="latency-select">
            <Gauge size={13} /> Độ trễ:
            <select
              value={faultConfig.artificialLatencyMs}
              onChange={(e) => handleLatencyChange(Number(e.target.value))}
            >
              <option value={0}>0ms</option>
              <option value={250}>250ms</option>
              <option value={1200}>1200ms (Test Claim Race)</option>
            </select>
          </label>

          <button
            type="button"
            className="btn-reset-all"
            onClick={handleResetMockData}
          >
            <RotateCcw size={14} /> Reset Mock Data
          </button>
        </div>

        {lastWidgetError && (
          <div className="global-error-strip">
            Lỗi Widget gần nhất: <code>{lastWidgetError.code}</code> —{' '}
            {lastWidgetError.message}
          </div>
        )}
      </header>

      <main className={`workspace-grid mode-${viewMode.toLowerCase()}`}>
        {(viewMode === 'SPLIT' || viewMode === 'WIDGET_ONLY') && (
          <ChatWidget
            faultConfig={faultConfig}
            syncRevision={syncRevision}
            onErrorNotice={(err) => setLastWidgetError(err)}
          />
        )}
        {(viewMode === 'SPLIT' || viewMode === 'ADMIN_ONLY') && (
          <AdminDashboard syncRevision={syncRevision} />
        )}
      </main>
    </div>
  );
}
```

---

### C.10. Stylesheet & Entry Point (`frontend/src/styles.css` & `frontend/src/main.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `frontend/src/styles.css`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

```css
:root {
  --bg: #f1f5f9;
  --surface: #ffffff;
  --border: #cbd5e1;
  --text: #0f172a;
  --muted: #475569;
  --primary: #2563eb;
  --primary-hover: #1d4ed8;
  --danger: #dc2626;
  --warning: #d97706;
  --success: #16a34a;
}

* {
  box-sizing: border-box;
}

body {
  margin: 0;
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
  background: var(--bg);
  color: var(--text);
  font-size: 14px;
}

.app-shell {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 12px 16px;
}

.top-simulator-bar {
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: 10px;
  padding: 12px 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.brand-block h1 {
  margin: 0;
  font-size: 17px;
}

.brand-block p {
  margin: 2px 0 0;
  color: var(--muted);
  font-size: 12px;
}

.view-mode-switch,
.fault-controls {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.mode-btn,
.fault-btn,
.btn-reset-all,
.tab-btn,
.filter-chip,
.btn-secondary-xs,
.btn-danger-xs,
.btn-claim,
.btn-primary,
.btn-handoff,
.quick-reply-chip,
.btn-link-xs {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  border-radius: 6px;
  cursor: pointer;
  font-size: 12px;
  font-weight: 600;
  border: 1px solid var(--border);
  background: #f8fafc;
  color: var(--text);
  padding: 6px 10px;
}

.mode-btn.active,
.tab-btn.active,
.filter-chip.active {
  background: var(--primary);
  color: #ffffff;
  border-color: var(--primary);
}

.fault-btn.fault-on {
  background: #fee2e2;
  border-color: #ef4444;
  color: #991b1b;
}

.btn-reset-all {
  margin-left: auto;
  background: #fef3c7;
  border-color: #f59e0b;
  color: #92400e;
}

.latency-select {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--muted);
}

.latency-select select,
.role-switcher select {
  padding: 4px 8px;
  border: 1px solid var(--border);
  border-radius: 6px;
  background: #ffffff;
}

.global-error-strip {
  font-size: 12px;
  background: #fef2f2;
  color: #991b1b;
  border: 1px solid #fecaca;
  border-radius: 6px;
  padding: 6px 10px;
}

.workspace-grid {
  display: grid;
  gap: 14px;
  align-items: stretch;
  flex: 1;
}

.workspace-grid.mode-split {
  grid-template-columns: minmax(380px, 0.9fr) minmax(520px, 1.3fr);
}

.workspace-grid.mode-widget_only,
.workspace-grid.mode-admin_only {
  grid-template-columns: 1fr;
}

@media (max-width: 1080px) {
  .workspace-grid.mode-split {
    grid-template-columns: 1fr;
  }
}

.panel {
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: 10px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  min-height: 640px;
}

.panel-header {
  padding: 12px 14px;
  border-bottom: 1px solid var(--border);
  background: #f8fafc;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.header-title-row,
.header-actions-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.header-icon-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.panel-header h2 {
  margin: 0;
  font-size: 15px;
}

.sub-meta,
.token-note {
  font-size: 11px;
  color: var(--muted);
}

.header-badges,
.btn-group {
  display: flex;
  gap: 6px;
  align-items: center;
  flex-wrap: wrap;
}

.state-badge,
.ws-badge,
.pill {
  padding: 3px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.state-bot_active {
  background: #dbeafe;
  color: #1e40af;
}

.state-waiting_agent {
  background: #fef3c7;
  color: #92400e;
}

.state-agent_active {
  background: #dcfce7;
  color: #166534;
}

.state-closed {
  background: #e2e8f0;
  color: #334155;
}

.ws-online,
.pill-active {
  background: #dcfce7;
  color: #166534;
}

.ws-offline,
.pill-inactive {
  background: #fee2e2;
  color: #991b1b;
}

.alert-banner {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 8px 12px;
  font-size: 12px;
  border-bottom: 1px solid var(--border);
}

.alert-warning {
  background: #fffbeb;
  color: #92400e;
}

.alert-error {
  background: #fef2f2;
  color: #991b1b;
}

.alert-success {
  background: #f0fdf4;
  color: #166534;
}

.req-id {
  color: var(--muted);
  font-size: 11px;
}

.messages-container,
.staff-messages-box {
  flex: 1;
  overflow-y: auto;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  background: #f8fafc;
  max-height: 430px;
}

.msg-row {
  display: flex;
}

.msg-row.msg-customer {
  justify-content: flex-end;
}

.msg-row.msg-bot,
.msg-row.msg-staff {
  justify-content: flex-start;
}

.msg-row.msg-system {
  justify-content: center;
}

.msg-bubble {
  max-width: 82%;
  padding: 9px 12px;
  border-radius: 10px;
  border: 1px solid var(--border);
  background: #ffffff;
}

.msg-customer .msg-bubble {
  background: #eff6ff;
  border-color: #bfdbfe;
}

.msg-staff .msg-bubble {
  background: #f0fdf4;
  border-color: #bbf7d0;
}

.msg-system .msg-bubble {
  background: #fefce8;
  border-color: #fde047;
  font-size: 12px;
  text-align: center;
}

.msg-meta {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  font-size: 11px;
  color: var(--muted);
  margin-bottom: 4px;
}

.msg-sender {
  font-weight: 700;
}

.msg-content {
  white-space: pre-wrap;
  line-height: 1.45;
}

.suggested-products-grid {
  margin-top: 8px;
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(185px, 1fr));
  gap: 8px;
}

.product-card {
  border: 1px solid var(--border);
  border-radius: 8px;
  padding: 8px;
  background: #f8fafc;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.product-card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
  font-weight: 700;
}

.product-price {
  color: var(--danger);
}

.product-name {
  font-weight: 600;
  font-size: 12px;
}

.product-meta {
  display: flex;
  flex-direction: column;
  font-size: 11px;
  color: var(--muted);
}

.quick-replies-wrap {
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.quick-reply-chip {
  background: #eff6ff;
  border-color: #93c5fd;
  color: #1d4ed8;
}

.idempotency-bar {
  padding: 8px 12px;
  border-top: 1px solid var(--border);
  background: #f8fafc;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.idem-label {
  font-size: 11px;
  color: var(--muted);
}

.chat-composer,
.staff-reply-form {
  display: flex;
  gap: 8px;
  padding: 10px 12px;
  border-top: 1px solid var(--border);
  background: #ffffff;
}

.chat-input,
.staff-reply-form input {
  flex: 1;
  padding: 8px 10px;
  border: 1px solid var(--border);
  border-radius: 6px;
  font-size: 13px;
}

.btn-primary,
.btn-claim {
  background: var(--primary);
  color: #ffffff;
  border-color: var(--primary);
}

.btn-handoff {
  background: #fffbeb;
  color: #92400e;
  border-color: #f59e0b;
}

.btn-danger-xs {
  background: #fef2f2;
  color: #991b1b;
  border-color: #fca5a5;
}

button:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.admin-tabs {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.queue-layout {
  display: grid;
  grid-template-columns: 260px 1fr;
  flex: 1;
  min-height: 520px;
}

@media (max-width: 760px) {
  .queue-layout,
  .catalog-layout,
  .detail-body-split {
    grid-template-columns: 1fr;
  }
}

.queue-sidebar {
  border-right: 1px solid var(--border);
  display: flex;
  flex-direction: column;
  background: #f8fafc;
}

.filter-pills {
  padding: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  border-bottom: 1px solid var(--border);
}

.queue-list {
  overflow-y: auto;
  display: flex;
  flex-direction: column;
}

.queue-item {
  text-align: left;
  background: #ffffff;
  border: none;
  border-bottom: 1px solid var(--border);
  padding: 10px;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.queue-item.selected {
  background: #eff6ff;
  border-left: 3px solid var(--primary);
}

.queue-item-top,
.queue-item-bottom {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 11px;
}

.queue-item-preview {
  font-size: 12px;
  color: var(--muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.unread-pill {
  background: var(--danger);
  color: #ffffff;
  padding: 1px 6px;
  border-radius: 999px;
  font-weight: 700;
}

.queue-detail {
  display: flex;
  flex-direction: column;
}

.detail-toolbar {
  padding: 10px 12px;
  border-bottom: 1px solid var(--border);
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.detail-body-split {
  display: grid;
  grid-template-columns: 1.4fr 1fr;
  flex: 1;
}

.staff-chat-column {
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--border);
}

.inspector-column {
  padding: 10px 12px;
  overflow-y: auto;
  background: #f8fafc;
  font-size: 12px;
}

.inspector-column h4 {
  margin: 0 0 8px;
  font-size: 13px;
}

.inspector-card,
.audit-item {
  background: #ffffff;
  border: 1px solid var(--border);
  border-radius: 6px;
  padding: 8px;
  margin-bottom: 8px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.slots-box pre {
  margin: 4px 0 0;
  background: #0f172a;
  color: #e2e8f0;
  padding: 6px;
  border-radius: 4px;
  overflow-x: auto;
  font-size: 11px;
}

.catalog-layout {
  display: grid;
  grid-template-columns: 1.5fr 1fr;
  gap: 12px;
  padding: 12px;
}

.catalog-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}

.catalog-head h3,
.catalog-form h3 {
  margin: 0;
  font-size: 14px;
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}

.data-table th,
.data-table td {
  border: 1px solid var(--border);
  padding: 6px 8px;
  text-align: left;
}

.data-table th {
  background: #f1f5f9;
}

.table-actions {
  display: flex;
  gap: 4px;
}

.catalog-form {
  display: flex;
  flex-direction: column;
  gap: 8px;
  background: #f8fafc;
  padding: 12px;
  border: 1px solid var(--border);
  border-radius: 8px;
}

.catalog-form label {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  font-weight: 600;
}

.catalog-form label.checkbox-row {
  flex-direction: row;
  align-items: center;
  gap: 8px;
}

.catalog-form input[type='text'],
.catalog-form input[type='number'],
.catalog-form select,
.catalog-form textarea {
  padding: 6px 8px;
  border: 1px solid var(--border);
  border-radius: 6px;
  font-size: 12px;
}

.empty-state,
.empty-mini {
  padding: 16px;
  text-align: center;
  color: var(--muted);
}
```

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây vào đúng vị trí trong file `frontend/src/main.tsx`, TUYỆT ĐỐI KHÔNG tự ý sửa đổi bất kỳ dòng logic nào.**

```typescript
import React from 'react';
import ReactDOM from 'react-dom/client';
import App from './App';
import './styles.css';

ReactDOM.createRoot(document.getElementById('root') as HTMLElement).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
);
```

---

## PHẦN D: CHỈ DẪN PHẪU THUẬT FILE CŨ (EXACT DIFF / ANCHOR POINTS)

### D.1. File cần chỉnh sửa: `README.md` (`[MODIFY]`)

- **Điểm neo (Toàn bộ nội dung dòng 1 hiện có trong file `README.md`):**

```markdown
# ai-team4-project
```

- **Thao tác:** **Thay thế hoàn toàn** toàn bộ nội dung hiện tại của file `README.md` bằng khối Markdown chuẩn dưới đây.

> **[CHỈ THỊ CHO WORKER MODEL]: Copy nguyên trạng 100% khối code dưới đây để thay thế toàn bộ nội dung file `README.md`, TUYỆT ĐỐI KHÔNG tự ý giữ lại hoặc chế biến thêm.**

````markdown
# ai-team4-project — Hệ thống Web Chat CSKH & Tư vấn Sản phẩm Tích hợp AI (Nhóm 4)

Dự án đồ án giữa kỳ / xây dựng hệ thống Web Chat Thương mại Điện tử kết hợp Trợ lý AI phân loại ý định (Intent Classification), trích xuất thuộc tính sản phẩm (Slot Extraction) và chuyển tiếp liền mạch sang nhân viên tư vấn (Human Handoff).

## Phân công Thành viên (Nhóm 4)

| Thành viên | Vai trò chính | Phụ trách kỹ thuật |
| :--- | :--- | :--- |
| **TV1 — Bảo** | AI / ML Lead | Bộ dữ liệu huấn luyện, fastText, đánh giá mô hình, FastAPI `/predict` |
| **TV2 — Dũng** | Backend Lead | Spring Boot, PostgreSQL, REST + WebSocket STOMP `/ws/chat`, State Machine & Decision Engine |
| **TV3 — Lê Trí Anh** | Frontend Lead | Wireframe, kịch bản hành trình, React `widget-web` & `admin-web`, STOMP/Backfill client |
| **TV4 — Lê Bá Tùng Dương** | Data & QA Coordinator | Chuẩn hóa dữ liệu, bảo mật/E2E/RTM, tổng hợp `AI_Usage_Log` |

## Cấu trúc Mã nguồn & Tài liệu Tuần 1 (TV3 — Lê Trí Anh)

- `TaiLieu/`: Đặc tả bài toán (`Đặc tả Bài Toán.pdf` v2.0) và hướng dẫn đồ án (`AI_Midterm_Project.pdf`).
- `docs/W1_TV3_Wireframe_Va_Scenarios.md`: Wireframe chi tiết cho Chat Widget, Staff/Admin Console và 8 kịch bản kiểm thử hành trình (`SC-01` đến `SC-08`).
- `frontend/`: Ứng dụng React + TypeScript + Vite chạy Mock Prototype độc lập (chưa cần Backend Spring Boot của TV2 và ML Service của TV1).
- `AI_Usage_Log/`: Mẫu chuẩn 11 cột (`TEMPLATE.md`) và nhật ký thực tế từng tuần của thành viên.

## Hướng dẫn Chạy Nhanh Frontend Mock Prototype (Tuần 1)

Yêu cầu Node.js >= 18 và npm >= 9.

```powershell
cd frontend
npm install
npm run dev
```

Mở trình duyệt tại `http://127.0.0.1:5173`. Giao diện cung cấp chế độ **Split View** (Chat Widget bên trái + Admin Console bên phải) cùng **Simulator Control Bar** ở phía trên để kiểm thử:
1. Lọc sản phẩm theo Slot (`PRODUCT_SEARCH` / `PRODUCT_INFO`).
2. Hỏi đáp chính sách có làm rõ nhánh phụ (`CLARIFY` -> `SHIPPING_FEE`, `DELIVERY_TIME`, `COD_POLICY`, `RETURN_TIMEFRAME`, `RETURN_CONDITION`, `REFUND_METHOD`).
3. Hard Safety Override (`#DH...`, khiếu nại, gặp nhân viên) và chống Race Condition Bot/Staff.
4. Idempotency theo `clientMessageId` (`200 Replay` vs `409 Conflict`).
5. Rớt kết nối WebSocket `/ws/chat` và tự động bù tin bằng `afterSeq`.
6. Chuyển đổi tài khoản `STAFF_01 (STAFF)` và `ADMIN_01 (ADMIN)` để kiểm chứng `403 FORBIDDEN`.

## Quy trình Ghi Nhật ký Sử dụng AI (`AI_Usage_Log`)

Mỗi lần sử dụng AI để sinh code, tài liệu hoặc gỡ lỗi, thành viên cập nhật ngay một dòng mới vào `AI_Usage_Log/W<tuần>_TV<số>_<TenKhongDau>_Log.md` theo đúng 11 cột trong `AI_Usage_Log/TEMPLATE.md`, tự tay chạy lệnh kiểm chứng thực tế và không tự động bịa đặt kết quả đánh giá.
````

---

## PHẦN E: KỊCH BẢN THỰC THI TUẦN TỰ (ATOMIC STEP-BY-STEP CHECKLIST)

Worker Model phải thực hiện lần lượt từ **Bước 1** đến **Bước 17** tại thư mục gốc `D:\A_Code\ai-team4-project`. Không bỏ bước và chỉ chuyển sang bước tiếp theo khi lệnh kiểm tra của bước hiện tại thành công.

- **Bước 1 — Tạo tài liệu Wireframe & Scenarios**
  - `[Thao tác]`: Tạo mới file `docs/W1_TV3_Wireframe_Va_Scenarios.md`.
  - `[Nội dung]`: Copy nguyên trạng khối Markdown tại **PHẦN C — Mục C.1**.
  - `[Lệnh kiểm tra]`: `Get-Item D:\A_Code\ai-team4-project\docs\W1_TV3_Wireframe_Va_Scenarios.md`

- **Bước 2 — Tạo thư mục & file mẫu Nhật ký AI**
  - `[Thao tác]`: Tạo mới hai file `AI_Usage_Log/TEMPLATE.md` và `AI_Usage_Log/W1_TV3_LeTriAnh_Log.md` (nếu đã tồn tại thì giữ nguyên hoặc cập nhật không ghi đè mất dữ liệu cũ).
  - `[Nội dung]`: Copy nguyên trạng hai khối Markdown tại **PHẦN C — Mục C.2**.
  - `[Lệnh kiểm tra]`: `Get-Item D:\A_Code\ai-team4-project\AI_Usage_Log\*.md`

- **Bước 3 — Tạo `frontend/package.json`**
  - `[Thao tác]`: Tạo mới file `frontend/package.json`.
  - `[Nội dung]`: Copy nguyên trạng khối JSON đầu tiên tại **PHẦN C — Mục C.3**.
  - `[Lệnh kiểm tra]`: `Get-Content -Raw D:\A_Code\ai-team4-project\frontend\package.json | ConvertFrom-Json | Select-Object name, version`

- **Bước 4 — Tạo `frontend/tsconfig.json`**
  - `[Thao tác]`: Tạo mới file `frontend/tsconfig.json`.
  - `[Nội dung]`: Copy nguyên trạng khối JSON thứ hai tại **PHẦN C — Mục C.3**.
  - `[Lệnh kiểm tra]`: `Get-Content -Raw D:\A_Code\ai-team4-project\frontend\tsconfig.json | ConvertFrom-Json | Out-Null; Write-Output "tsconfig OK"`

- **Bước 5 — Tạo `frontend/vite.config.ts`**
  - `[Thao tác]`: Tạo mới file `frontend/vite.config.ts`.
  - `[Nội dung]`: Copy nguyên trạng khối TypeScript tại **PHẦN C — Mục C.3**.
  - `[Lệnh kiểm tra]`: `Get-Item D:\A_Code\ai-team4-project\frontend\vite.config.ts`

- **Bước 6 — Tạo `frontend/index.html`**
  - `[Thao tác]`: Tạo mới file `frontend/index.html`.
  - `[Nội dung]`: Copy nguyên trạng khối HTML tại **PHẦN C — Mục C.3**.
  - `[Lệnh kiểm tra]`: `Get-Item D:\A_Code\ai-team4-project\frontend\index.html`

- **Bước 7 — Cài đặt Dependencies Frontend cố định phiên bản**
  - `[Thao tác]`: Chạy đúng lệnh cài đặt tại **PHẦN A — Mục A.2** trong PowerShell:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npm install --save-exact react@18.3.1 react-dom@18.3.1 lucide-react@0.454.0
    npm install --save-dev --save-exact @types/react@18.3.12 @types/react-dom@18.3.1 @vitejs/plugin-react@4.3.3 typescript@5.6.3 vite@5.4.10
    ```
  - `[Lệnh kiểm tra]`: `Get-Item D:\A_Code\ai-team4-project\frontend\node_modules`

- **Bước 8 — Tạo Hợp đồng Kiểu Dữ liệu `frontend/src/types/contracts.ts`**
  - `[Thao tác]`: Tạo mới file `frontend/src/types/contracts.ts`.
  - `[Nội dung]`: Copy nguyên trạng khối TypeScript tại **PHẦN C — Mục C.4**.
  - `[Lệnh kiểm tra]`: `Set-Location D:\A_Code\ai-team4-project\frontend; npx tsc --noEmit`

- **Bước 9 — Tạo Dữ liệu Mẫu `frontend/src/mocks/seedData.ts`**
  - `[Thao tác]`: Tạo mới file `frontend/src/mocks/seedData.ts`.
  - `[Nội dung]`: Copy nguyên trạng khối TypeScript tại **PHẦN C — Mục C.5**.
  - `[Lệnh kiểm tra]`: `Set-Location D:\A_Code\ai-team4-project\frontend; npx tsc --noEmit`

- **Bước 10 — Tạo Mock Backend Service `frontend/src/services/mockBackendService.ts`**
  - `[Thao tác]`: Tạo mới file `frontend/src/services/mockBackendService.ts`.
  - `[Nội dung]`: Copy nguyên trạng khối TypeScript tại **PHẦN C — Mục C.6**.
  - `[Lệnh kiểm tra]`: `Set-Location D:\A_Code\ai-team4-project\frontend; npx tsc --noEmit`

- **Bước 11 — Tạo Component `frontend/src/components/ChatWidget.tsx`**
  - `[Thao tác]`: Tạo mới file `frontend/src/components/ChatWidget.tsx`.
  - `[Nội dung]`: Copy nguyên trạng khối TSX tại **PHẦN C — Mục C.7**.
  - `[Lệnh kiểm tra]`: `Get-Item D:\A_Code\ai-team4-project\frontend\src\components\ChatWidget.tsx`

- **Bước 12 — Tạo Component `frontend/src/components/AdminDashboard.tsx`**
  - `[Thao tác]`: Tạo mới file `frontend/src/components/AdminDashboard.tsx`.
  - `[Nội dung]`: Copy nguyên trạng khối TSX tại **PHẦN C — Mục C.8**.
  - `[Lệnh kiểm tra]`: `Get-Item D:\A_Code\ai-team4-project\frontend\src\components\AdminDashboard.tsx`

- **Bước 13 — Tạo Component gốc `frontend/src/App.tsx`**
  - `[Thao tác]`: Tạo mới file `frontend/src/App.tsx`.
  - `[Nội dung]`: Copy nguyên trạng khối TSX tại **PHẦN C — Mục C.9**.
  - `[Lệnh kiểm tra]`: `Get-Item D:\A_Code\ai-team4-project\frontend\src\App.tsx`

- **Bước 14 — Tạo Stylesheet `frontend/src/styles.css` và Entry Point `frontend/src/main.tsx`**
  - `[Thao tác]`: Tạo mới file `frontend/src/styles.css` và `frontend/src/main.tsx`.
  - `[Nội dung]`: Copy nguyên trạng hai khối code tại **PHẦN C — Mục C.10**.
  - `[Lệnh kiểm tra]`: `Get-Item D:\A_Code\ai-team4-project\frontend\src\styles.css, D:\A_Code\ai-team4-project\frontend\src\main.tsx`

- **Bước 15 — Phẫu thuật cập nhật `README.md`**
  - `[Thao tác]`: Sửa file `README.md` theo đúng điểm neo và khối thay thế tại **PHẦN D — Mục D.1**.
  - `[Lệnh kiểm tra]`: `Get-Content D:\A_Code\ai-team4-project\README.md -TotalCount 10`

- **Bước 16 — Kiểm tra Biên dịch TypeScript & Build Production**
  - `[Thao tác]`: Chạy kiểm tra biên dịch strict và đóng gói Vite:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    npm run build
    ```
  - `[Tiêu chí đạt]`: Cả hai lệnh trả exit code `0`, không còn lỗi type hoặc unused variable, thư mục `D:\A_Code\ai-team4-project\frontend\dist` được sinh thành công.

- **Bước 17 — Kịch bản Kiểm thử Đầu-Cuối (End-to-End Verification) & Ghi Log Thực Tế**
  - `[Thao tác 1]`: Khởi chạy máy chủ phát triển:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npm run dev -- --host 127.0.0.1 --port 5173
    ```
  - `[Thao tác 2]`: Mở `http://127.0.0.1:5173`, thực hiện tuần tự đủ **8 kịch bản (`SC-01` đến `SC-08`)** đã mô tả trong `docs/W1_TV3_Wireframe_Va_Scenarios.md`:
    1. `SC-01`: Nhắn `"Tìm áo thun đen size L dưới 300k"` -> xác nhận thẻ `SP001`, `SP002` và bảng Slots bên Admin.
    2. `SC-02`: Nhắn `"Chính sách giao hàng bên shop thế nào?"` -> xác nhận nút Quick Reply (`CLARIFY`) -> bấm `"Phí giao hàng bao nhiêu?"` -> xác nhận Bot trả lời `SHIPPING_FEE`.
    3. `SC-03`: Nhắn `"Đơn #DH889 giao sai màu"` -> xác nhận chuyển ngay `WAITING_AGENT` kèm `HARD_RULE_PERSONAL_ORDER`.
    4. `SC-04`: Bên Admin (`STAFF_01`) bấm `Claim` -> xác nhận `AGENT_ACTIVE`; đổi sang `ADMIN_01` bấm `Claim` lại -> xác nhận chặn bằng `409 CONFLICT`; test độ trễ `1200ms` và bấm `Claim` trước khi Bot trả lời -> xác nhận Bot không chen ngang.
    5. `SC-05`: Bấm `Trả về Bot` -> `Claim` -> `Đóng hội thoại` -> khách thử gửi tin -> xác nhận chặn `409 CONFLICT` và bấm `Hội thoại mới` tạo phiên sạch.
    6. `SC-06`: Bấm `"Gửi lại cùng Key (Test 200 Replay)"` -> không tăng `seq`; bấm `"Đổi text cùng Key (Test 409 Conflict)"` -> hiện banner `409 CONFLICT`.
    7. `SC-07`: Bật `"WS: Đang ngắt"`, bên Admin gửi 2 tin `STAFF`, tắt ngắt WS -> Widget tự backfill `afterSeq` đủ 2 tin; bật `"ML Service: 503 LỖI"`, khách gửi tin -> tin vẫn lưu + chuyển `WAITING_AGENT`.
    8. `SC-08`: Đổi vai `STAFF_01` bấm `Lưu Sản phẩm` -> hiện banner `403 FORBIDDEN`; đổi `ADMIN_01` tắt `isActive` của một FAQ/SP -> xác nhận Bot không còn gợi ý mục vừa tắt.
  - `[Thao tác 3]`: Cập nhật thời gian chạy, tên model Worker thực tế và kết quả output thật của **Bước 16** vào dòng `AI-W1-TV3-002` trong file `AI_Usage_Log/W1_TV3_LeTriAnh_Log.md` (giữ nguyên các ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` để thành viên tự đánh giá và kiểm chứng).
