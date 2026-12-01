# HỒ SƠ THI CÔNG KỸ THUẬT (HANDOFF SPEC) — TUẦN 5 / TV3 (LÊ TRÍ ANH)

- **Dự án:** Hệ thống Web Chat Chăm sóc Khách hàng & Tư vấn Sản phẩm Tích hợp AI (`ai-team4-project`)
- **Phạm vi thực thi:** **Tuần 5 (19/11–25/11/2026)** của **TV3 (Lê Trí Anh — Frontend Lead)** theo `TaiLieu/Đặc tả Bài Toán.pdf` v2.0 (Mục 8.4, 10, 11.4, 11.5, 13/W5) và `docs/HuongDan_MASTER_Plan.md`, chạy nối tiếp chính xác sau khi hoàn tất `HuongDan 4.1.1.md`.
- **Triết lý thiết kế (Ponytail — Hoàn thiện 100% P0, Sẵn sàng UI Polish, Không phình abstraction):**
  1. **Không cài thêm thư viện ngoài.** Rà soát và chốt đủ **8 mã lỗi Mục 8.4** (`400`, `401`, `403`, `404` không lộ ID, `409`, `429`, `503 ML_UNAVAILABLE` giữ nguyên tin khách không treo chat, `WS_DISCONNECTED`) trên **cả `ChatWidget` lẫn `AdminDashboard`**.
  2. Tách toàn bộ điều khiển giả lập QA (`WS`, `ML 503`, `Token 401`, `Rate Limit 429`, `Độ trễ`, `Reset`, `Idempotency Replay 200 / Conflict 409`) sang component độc lập `QaSimulatorDrawer.tsx` (mặc định ẩn khi demo, mở bằng nút góc trên và đóng bằng phím `Escape` kèm trả focus).
  3. Hoàn thiện Accessibility cơ bản (semantic landmarks, `role="log"` + `aria-live="polite"` cho vùng tin nhắn mới và banner lỗi, `aria-label` đầy đủ cho mọi nút icon/input, `Enter` gửi tin, `Escape` đóng drawer/thu gọn widget và focus management).
  4. Hoàn thiện trọn bộ **4 file test chuẩn trong `frontend/src/__tests__/`** (`chatSendAndRetry.test.tsx`, `reconnectBackfill.test.tsx`, `errorHandling.test.tsx`, `staffQueueAndRbac.test.tsx`) kết hợp giữ nguyên 2 file test W2/W3 -> tổng **6 test files / 39 test cases**, phủ đủ `TC-VAL-01`, `TC-IDEM-01..02`, `TC-RT-01..05`, `TC-HO-01..05`, `TC-ACL-01..03`, `TC-ADM-01..02`, `TC-ML-ERR-01`.
  5. Bàn giao tài liệu `docs/W5_TV3_E2E_And_Security_Checklist.md` hướng dẫn test E2E 2 cửa sổ Khách + 2 cửa sổ Nhân viên và rà soát bảo mật phối hợp cùng TV2 (Dũng) & TV4 (Dương).

---

## CHỈ THỊ BẮT BUỘC DÀNH CHO WORKER MODEL

1. **Điều kiện tiên quyết:** Repo đã chạy hoàn tất `HuongDan 2.1.1.md`, `HuongDan 3.1.1.md` và `HuongDan 4.1.1.md` (`npx tsc --noEmit`, `npm test` 23/23 pass, `npm run build` pass).
2. Thực hiện tuần tự từ **Bước 1** đến **Bước 17** tại **PHẦN E** theo đúng thứ tự phụ thuộc.
3. **Chế độ ghi đè sạch 100%:** Mọi file `[NEW]` ở **PHẦN C** và `[MODIFY]` ở **PHẦN D** đều xuất **NGUYÊN NỘI DUNG FILE ĐẦY ĐỦ 100%** (tuyệt đối không rút gọn, giữ nguyên toàn bộ `data-testid` để sang bước UI Polish không gãy test).
4. Sau mỗi Checkpoint, chạy đúng lệnh PowerShell kiểm tra (`npx tsc --noEmit`, `npm test`, `npm run build`, rà soát XSS/token). Bước cuối cập nhật `AI_Usage_Log/W5_TV3_LeTriAnh_Log.md`.

---

## PHẦN A: BẢN ĐỒ TÁC ĐỘNG & MÔI TRƯỜNG (FILE TREE & IMPORTS)

### A.1. Cây thư mục tác động (Tổng cộng 17 files: 6 `[NEW]`, 11 `[MODIFY]`)

```text
ai-team4-project/
├── README.md                                            [MODIFY] Cập nhật hướng dẫn Tuần 5 (QA Drawer ẩn khi demo, A11y, 39 Vitest tests, E2E & Security)
├── AI_Usage_Log/
│   └── W5_TV3_LeTriAnh_Log.md                           [NEW]    Nhật ký sử dụng AI Tuần 5 chuẩn 11 cột
├── docs/
│   └── W5_TV3_E2E_And_Security_Checklist.md             [NEW]    Kịch bản E2E 2 Khách + 2 Nhân viên & Checklist Bảo mật (XSS, Token, IDOR)
└── frontend/
    └── src/
        ├── main.tsx                                     [MODIFY] Import thêm ./styles/qa.css
        ├── App.tsx                                      [MODIFY] Giao diện demo gọn sạch + nút bật/tắt QaSimulatorDrawer + chuyển qaAction sang ChatWidget
        ├── styles/
        │   └── qa.css                                   [NEW]    CSS cho QaSimulatorDrawer, focus-visible ring A11y, nút thu gọn widget
        ├── services/
        │   └── httpClient.ts                            [MODIFY] Thêm sanitizeSafeErrorForDisplay (chặn lộ ID với 404 NOT_FOUND)
        ├── hooks/
        │   ├── useStaffQueue.ts                         [MODIFY] Bổ sung onSessionExpired (401), validate inline 400 trên reply, áp sanitizeSafeErrorForDisplay
        │   └── useAdminCatalog.ts                       [MODIFY] Bổ sung onSessionExpired (401) và áp sanitizeSafeErrorForDisplay
        ├── components/
        │   ├── ChatWidget.tsx                           [MODIFY] Gỡ thanh Idempotency vào QA Drawer (qaAction), 404 không lộ ID, lọc hội thoại lạ (TC-RT-03), A11y đầy đủ
        │   ├── qa/
        │   │   └── QaSimulatorDrawer.tsx                [NEW]    Drawer QA độc lập (ẩn mặc định, Escape đóng + trả focus, gom WS/ML/401/429/Latency/Reset/Idempotency)
        │   └── admin/
        │       ├── AdminDashboard.tsx                   [MODIFY] Xử lý đủ 8 mã lỗi Mục 8.4 (401 tự đăng xuất, staff-ws-disconnected-banner, 404 an toàn), A11y đầy đủ
        │       └── ProductManager.tsx                   [MODIFY] Validate inline 400 (giá <= 0, tồn < 0, SKU rỗng — TC-ADM-01) + aria-label
        └── __tests__/
            ├── chatSendAndRetry.test.tsx                [NEW]    6 tests: TC-VAL-01, TC-RT-01, TC-IDEM-01..02, TC-RT-04, Storefront->Bot, Enter/aria-live
            ├── reconnectBackfill.test.tsx               [MODIFY] Bổ sung TC-RT-03 (STOMP push đúng hội thoại, chặn rò rỉ hội thoại khác) -> 5 tests
            ├── errorHandling.test.tsx                   [NEW]    6 tests: đủ 8 mã lỗi Mục 8.4, 404 không lộ ID, TC-ACL-01..02, TC-ML-ERR-01, QaDrawer Escape/focus, Widget A11y
            └── staffQueueAndRbac.test.tsx               [MODIFY] Phủ đủ TC-HO-01..05, TC-ACL-03, TC-ADM-01..02, Admin 401 session expired -> 7 tests
```

**Các file giữ nguyên tuyệt đối (không chạm tới):** `frontend/package.json`, `frontend/tsconfig.json`, `frontend/vite.config.ts`, `frontend/.env.example`, `frontend/index.html`, `frontend/src/vite-env.d.ts`, `frontend/src/test/setup.ts`, `frontend/src/styles.css`, `frontend/src/styles/storefront.css`, `frontend/src/styles/admin.css`, `frontend/src/types/contracts.ts`, `frontend/src/mocks/seedData.ts`, `frontend/src/services/mockBackendService.ts`, `frontend/src/services/chatApiClient.ts`, `frontend/src/services/realChatApiClient.ts`, `frontend/src/services/stompClient.ts`, `frontend/src/services/staffApiClient.ts`, `frontend/src/hooks/useCatalog.ts`, `frontend/src/components/AdminDashboard.tsx`, `frontend/src/components/admin/AdminLogin.tsx`, `frontend/src/components/admin/FaqManager.tsx`, `frontend/src/components/storefront/ProductCard.tsx`, `frontend/src/components/storefront/ProductCatalog.tsx`, `frontend/src/components/ChatWidget.test.tsx`, `frontend/src/components/storefront/ProductCatalog.test.tsx`.

### A.2. Thư viện & Điều kiện môi trường

Không cần cài đặt thêm thư viện nào ở Tuần 5. Chỉ cần xác minh trạng thái sạch từ Tuần 4:

```powershell
Set-Location D:\A_Code\ai-team4-project\frontend
npx tsc --noEmit
npm test
```

### A.3. Bản đồ Import/Export (Import Map)

| File nguồn | Export cung cấp (Exact) | Import từ file khác |
| :--- | :--- | :--- |
| `frontend/src/services/httpClient.ts` | Giữ `ApiFetchOptions`, `normalizeHttpError`, `apiFetch` + **Named export mới:** `sanitizeSafeErrorForDisplay` | `../types/contracts`: `ApiErrorCode`, `ApiErrorResponse`, `ApiException` |
| `frontend/src/components/qa/QaSimulatorDrawer.tsx` | **Named exports:** `QaSimulatorDrawerProps`, `QaSimulatorDrawer` | `'react'`: `React`, `{ useEffect, useRef }`<br>`'lucide-react'`: `{ AlertTriangle, Copy, Cpu, Gauge, RotateCcw, ShieldOff, SlidersHorizontal, Wifi, WifiOff, X }`<br>`../../types/contracts`: `ApiErrorResponse`, `MockNetworkFaultConfig`<br>`../../services/chatApiClient`: `ApiMode` |
| `frontend/src/hooks/useStaffQueue.ts` | Giữ `UseStaffQueueOptions` (+ `onSessionExpired?`), `UseStaffQueueResult` (+ `replyValidationError`), `useStaffQueue` | Thêm `../services/httpClient`: `sanitizeSafeErrorForDisplay` |
| `frontend/src/hooks/useAdminCatalog.ts` | Giữ `UseAdminCatalogOptions` (+ `onSessionExpired?`), `UseAdminCatalogResult`, `useAdminCatalog` | Thêm `../services/httpClient`: `sanitizeSafeErrorForDisplay` |
| `frontend/src/components/ChatWidget.tsx` | Giữ `PendingChatPrompt`, `ChatWidgetProps` (+ `qaAction?`, `onQaActionConsumed?`, `onLastAttemptChange?`), `mergeWidgetMessages`, `ChatWidget` + **Named export mới:** `QaWidgetAction` | Thêm `lucide-react`: `Maximize2`, `Minimize2` (gỡ `Copy`); `../services/httpClient`: `sanitizeSafeErrorForDisplay` |
| `frontend/src/components/admin/AdminDashboard.tsx` | Giữ `AdminDashboardProps`, `AdminDashboard` | Giữ nguyên import W4 + `lucide-react`: `AlertTriangle` |
| `frontend/src/components/admin/ProductManager.tsx` | Giữ `ProductManagerProps`, `ProductManager` | Giữ nguyên import W4 + `lucide-react`: `AlertTriangle` |
| `frontend/src/App.tsx` | **Default export:** `App` | Gỡ icon fault trực tiếp sang `./components/qa/QaSimulatorDrawer`; thêm `SlidersHorizontal` |
| `frontend/src/main.tsx` | Entry point (không export) | Thêm `./styles/qa.css` |
| `frontend/src/__tests__/chatSendAndRetry.test.tsx` | Test suite Vitest (6 tests) | `'react'`, `'vitest'`, `'@testing-library/react'`, `../components/ChatWidget`, `../components/storefront/ProductCatalog`, `../services/chatApiClient`, `../services/stompClient`, `../types/contracts` |
| `frontend/src/__tests__/errorHandling.test.tsx` | Test suite Vitest (6 tests) | `'react'`, `'vitest'`, `'@testing-library/react'`, `../components/ChatWidget`, `../components/qa/QaSimulatorDrawer`, `../services/httpClient`, `../services/chatApiClient`, `../services/stompClient`, `../types/contracts` |
| `frontend/src/__tests__/reconnectBackfill.test.tsx` | Test suite Vitest (5 tests) | Giữ nguyên import W4 |
| `frontend/src/__tests__/staffQueueAndRbac.test.tsx` | Test suite Vitest (7 tests) | Giữ nguyên import W4 + `../services/mockBackendService`: `claimConversation`, `createNewGuestSession`, `getConversationMessagesForStaff`, `sendCustomerMessage` |

---

## PHẦN B: HỢP ĐỒNG DỮ LIỆU & KHUNG XƯƠNG HÀM (CONTRACTS & SKELETONS)

### B.1. Ma trận 8 Mã lỗi Mục 8.4 trên Cả `ChatWidget` & `AdminDashboard`

| Mã lỗi Mục 8.4 | Hành vi trên `ChatWidget` | Hành vi trên `AdminDashboard` |
| :--- | :--- | :--- |
| `400 VALIDATION_ERROR` | Chặn rỗng / `> 1000` ký tự, hiện inline `input-validation-error` + `char-counter`, không gọi API; nếu BE trả `400` thì xóa bubble tạm & hiện lỗi cạnh ô nhập. | Validate inline `staff-reply-error` (tin Staff rỗng/`> 1000`), `product-form-error` (SKU/tên rỗng, giá `<= 0`, tồn `< 0` — `TC-ADM-01`), và hiện `400` từ BE trong `admin-error-banner`. |
| `401 SESSION_EXPIRED` | Xóa `sessionStorage['ai_chat_guest_session_v1']`, khóa composer, không chuyển lịch sử cũ sang phiên mới, hiện nút `"Bắt đầu phiên mới"`. | Gọi `onSessionExpired`: xóa `sessionStorage['ai_chat_staff_session_v1']`, đăng xuất khỏi Dashboard quay về `<AdminLogin>` kèm thông báo `[SESSION_EXPIRED]`. |
| `403 FORBIDDEN` | Xóa bubble tạm, không hiển thị dữ liệu trái quyền, hiện `[FORBIDDEN]` trên banner `role="alert"`. | Ẩn tab CRUD với `STAFF` + hiện `staff-rbac-notice`; chặn trong `ProductManager`/`FaqManager` (`403`); nếu Staff B gửi vào hội thoại Staff A (`TC-ACL-03`) → hiện `[FORBIDDEN]` không lưu tin. |
| `404 NOT_FOUND` | Qua `sanitizeSafeErrorForDisplay`: **tuyệt đối không lộ ID** trong thông báo; xóa danh sách tin nếu lỗi bootstrap, hiện nút `"Bắt đầu phiên mới"`. | Qua `sanitizeSafeErrorForDisplay`: **tuyệt đối không lộ ID**; hiện thông báo chung an toàn trong `admin-error-banner`. |
| `409 CONFLICT` | Đánh dấu bubble `failed`, hiện `[CONFLICT]` và tự chạy `syncIncrementalBackfill` để đồng bộ trạng thái (`CLOSED` / idempotency khác content `TC-IDEM-02`). | Hiện `[CONFLICT]` trong `admin-error-banner` và tự gọi `reloadQueue({ preserveFeedback: true })` để cập nhật nhân viên thắng cuộc (`TC-HO-04`). |
| `429 RATE_LIMITED` | Đánh dấu bubble `failed` + nút `"Thử lại"` giữ nguyên `clientMessageId`, hiện chỉ dẫn chờ giây lát. | Hiện `[RATE_LIMITED]` trong `admin-error-banner` nhắc chờ trước khi thao tác lại. |
| `503 ML_UNAVAILABLE` | Giữ nguyên tin nhắn khách (không mất tin, không treo spinner), hiện `ml-unavailable-fallback` kèm nút `"Chuyển nhân viên hỗ trợ"` (`btn-fallback-handoff`) và `"Thử lại"`. | Tắt trạng thái loading (không treo UI), hiện `[ML_UNAVAILABLE]` kèm nút `"Làm mới"` để thử lại. |
| `WS_DISCONNECTED` | Hiện `ws-status-badge` + `ws-disconnected-banner`, vẫn gửi REST bình thường, tự reconnect backoff và backfill vòng lặp `afterSeq`. | Hiện `staff-ws-badge` + `staff-ws-disconnected-banner`, tự reload hàng đợi khi STOMP nối lại. |

### B.2. Đặc tả Accessibility (A11y) & Focus Management

1. **Vùng tin nhắn & lỗi (`aria-live="polite"`):**
   - `ChatWidget`: vùng danh sách tin mang `role="log" aria-live="polite" aria-relevant="additions text" aria-label="Danh sách tin nhắn hội thoại"` (`data-testid="chat-messages-log"`).
   - Banner lỗi & thông báo đồng bộ trên cả `ChatWidget` và `AdminDashboard` mang `aria-live="polite"` (`role="alert"` cho lỗi, `role="status"` cho thông báo thành công/WS).
2. **Bàn phím & Focus:**
   - `Enter`: gửi tin nhắn trong `ChatWidget` và `AdminDashboard`.
   - `Escape` trong `QaSimulatorDrawer`: đóng drawer và trả focus về nút kích hoạt (`qa-drawer-toggle`); khi mở drawer tự focus nút đóng (`qa-drawer-close`).
   - `Escape` trong `ChatWidget` (khi đang mở): thu gọn khung chat (`isCollapsed = true`) và trả focus về `widget-collapse-btn`; khi bấm mở lại tự focus vào ô nhập `"Nội dung tin nhắn"`.
   - Mọi nút icon có `aria-label` rõ ràng; mọi icon `lucide-react` trang trí mang `aria-hidden="true"`.

---

## PHẦN C: CODE ĐẦY ĐỦ 100% CHO CÁC FILE MỚI (`[NEW]`)

### C.1. Component QA Simulator Drawer Độc lập (`frontend/src/components/qa/QaSimulatorDrawer.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/components/qa/QaSimulatorDrawer.tsx` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import React, { useEffect, useRef } from 'react';
import {
  AlertTriangle,
  Copy,
  Cpu,
  Gauge,
  RotateCcw,
  ShieldOff,
  SlidersHorizontal,
  Wifi,
  WifiOff,
  X
} from 'lucide-react';
import type { ApiErrorResponse, MockNetworkFaultConfig } from '../../types/contracts';
import type { ApiMode } from '../../services/chatApiClient';

export interface QaSimulatorDrawerProps {
  isOpen: boolean;
  onClose: () => void;
  apiMode: ApiMode;
  faultConfig: MockNetworkFaultConfig;
  onToggleFault: (
    key:
      | 'simulateWsDisconnected'
      | 'simulateMlOutage'
      | 'simulateSessionExpired'
      | 'simulateRateLimited'
  ) => void;
  onLatencyChange: (ms: number) => void;
  onResetMockData: () => void;
  hasLastAttempt: boolean;
  onTriggerIdempotencyReplay: () => void;
  onTriggerIdempotencyConflict: () => void;
  lastWidgetError: ApiErrorResponse | null;
}

export const QaSimulatorDrawer: React.FC<QaSimulatorDrawerProps> = ({
  isOpen,
  onClose,
  apiMode,
  faultConfig,
  onToggleFault,
  onLatencyChange,
  onResetMockData,
  hasLastAttempt,
  onTriggerIdempotencyReplay,
  onTriggerIdempotencyConflict,
  lastWidgetError
}) => {
  const isRealMode = apiMode === 'real';
  const closeBtnRef = useRef<HTMLButtonElement | null>(null);

  useEffect(() => {
    if (!isOpen) {
      return;
    }
    closeBtnRef.current?.focus();

    const handleKeyDown = (event: KeyboardEvent): void => {
      if (event.key === 'Escape') {
        event.preventDefault();
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => {
      window.removeEventListener('keydown', handleKeyDown);
    };
  }, [isOpen, onClose]);

  if (!isOpen) {
    return null;
  }

  return (
    <aside
      id="qa-simulator-drawer"
      role="dialog"
      aria-modal="false"
      aria-label="Bảng công cụ giả lập kiểm thử QA"
      data-testid="qa-simulator-drawer"
      className="qa-drawer"
    >
      <div className="qa-drawer-header">
        <div className="header-icon-title">
          <SlidersHorizontal size={16} aria-hidden="true" />
          <strong>QA Fault &amp; Idempotency Simulator</strong>
          <span className={`mode-pill mode-pill-${apiMode}`}>
            {apiMode.toUpperCase()}
          </span>
        </div>
        <button
          ref={closeBtnRef}
          type="button"
          className="btn-secondary-xs"
          data-testid="qa-drawer-close"
          aria-label="Đóng bảng công cụ QA"
          onClick={onClose}
        >
          <X size={14} aria-hidden="true" /> Đóng (Esc)
        </button>
      </div>

      <div className="qa-drawer-section">
        <div className="qa-section-label">Giả lập lỗi mạng, ML &amp; Auth (chỉ chế độ MOCK):</div>
        <div className="fault-controls">
          <button
            type="button"
            disabled={isRealMode}
            data-testid="qa-toggle-ws"
            className={`fault-btn ${
              faultConfig.simulateWsDisconnected ? 'fault-on' : ''
            }`}
            onClick={() => onToggleFault('simulateWsDisconnected')}
          >
            {faultConfig.simulateWsDisconnected ? (
              <WifiOff size={14} aria-hidden="true" />
            ) : (
              <Wifi size={14} aria-hidden="true" />
            )}
            {faultConfig.simulateWsDisconnected
              ? 'WS: Đang ngắt (Bấm nối & Backfill)'
              : 'WS: Đang nối (/ws/chat)'}
          </button>

          <button
            type="button"
            disabled={isRealMode}
            data-testid="qa-toggle-ml"
            className={`fault-btn ${faultConfig.simulateMlOutage ? 'fault-on' : ''}`}
            onClick={() => onToggleFault('simulateMlOutage')}
          >
            <Cpu size={14} aria-hidden="true" /> ML Service:{' '}
            {faultConfig.simulateMlOutage ? '503 LỖI' : 'OK'}
          </button>

          <button
            type="button"
            disabled={isRealMode}
            data-testid="qa-toggle-401"
            className={`fault-btn ${
              faultConfig.simulateSessionExpired ? 'fault-on' : ''
            }`}
            onClick={() => onToggleFault('simulateSessionExpired')}
          >
            <ShieldOff size={14} aria-hidden="true" /> Token:{' '}
            {faultConfig.simulateSessionExpired ? '401 Hết hạn' : 'Hợp lệ'}
          </button>

          <button
            type="button"
            disabled={isRealMode}
            data-testid="qa-toggle-429"
            className={`fault-btn ${
              faultConfig.simulateRateLimited ? 'fault-on' : ''
            }`}
            onClick={() => onToggleFault('simulateRateLimited')}
          >
            <Gauge size={14} aria-hidden="true" /> Rate Limit:{' '}
            {faultConfig.simulateRateLimited ? '429 Chặn' : 'Bình thường'}
          </button>

          <label className="latency-select">
            <Gauge size={13} aria-hidden="true" /> Độ trễ:
            <select
              aria-label="Độ trễ mạng giả lập"
              disabled={isRealMode}
              value={faultConfig.artificialLatencyMs}
              onChange={(e) => onLatencyChange(Number(e.target.value))}
            >
              <option value={0}>0ms</option>
              <option value={250}>250ms</option>
              <option value={1200}>1200ms (Test Claim Race)</option>
            </select>
          </label>

          <button
            type="button"
            disabled={isRealMode}
            data-testid="qa-reset-mock"
            className="btn-reset-all"
            onClick={onResetMockData}
          >
            <RotateCcw size={14} aria-hidden="true" /> Reset Mock Data
          </button>
        </div>
      </div>

      <div className="qa-drawer-section">
        <div className="qa-section-label">
          Kiểm thử Idempotency (<code>clientMessageId</code>):
        </div>
        <div className="fault-controls">
          <button
            type="button"
            className="btn-secondary-xs"
            data-testid="qa-idempotency-replay"
            disabled={isRealMode || !hasLastAttempt}
            onClick={onTriggerIdempotencyReplay}
          >
            <Copy size={12} aria-hidden="true" /> Replay cùng Key (200)
          </button>
          <button
            type="button"
            className="btn-secondary-xs"
            data-testid="qa-idempotency-conflict"
            disabled={isRealMode || !hasLastAttempt}
            onClick={onTriggerIdempotencyConflict}
          >
            <AlertTriangle size={12} aria-hidden="true" /> Conflict cùng Key (409)
          </button>
        </div>
      </div>

      {lastWidgetError && (
        <div
          className="global-error-strip"
          role="status"
          aria-live="polite"
          data-testid="qa-last-error"
        >
          Lỗi Widget gần nhất: <code>{lastWidgetError.code}</code> —{' '}
          {lastWidgetError.message}
        </div>
      )}
    </aside>
  );
};
```

---

### C.2. Stylesheet cho QA Drawer & Accessibility (`frontend/src/styles/qa.css`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/styles/qa.css` và copy nguyên trạng 100% khối code dưới đây.**

```css
.top-header-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.qa-toggle-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  border-radius: 6px;
  border: 1px dashed var(--border);
  background: #f8fafc;
  color: var(--muted);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}

.qa-toggle-btn.active {
  border-style: solid;
  border-color: var(--primary);
  background: #eff6ff;
  color: var(--primary-hover);
}

.qa-drawer {
  background: #ffffff;
  border: 1px solid #93c5fd;
  border-radius: 10px;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  box-shadow: 0 4px 12px rgba(15, 23, 42, 0.08);
}

.qa-drawer-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--border);
}

.qa-drawer-section {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.qa-section-label {
  font-size: 11px;
  font-weight: 600;
  color: var(--muted);
}

.widget-panel.widget-collapsed {
  min-height: auto;
}

.widget-collapsed-notice {
  padding: 12px 14px;
  font-size: 12px;
  color: var(--muted);
  background: #f8fafc;
}

button:focus-visible,
input:focus-visible,
select:focus-visible,
textarea:focus-visible {
  outline: 2px solid var(--primary);
  outline-offset: 2px;
}
```

---

### C.3. Bộ Test Vitest `chatSendAndRetry.test.tsx` (`frontend/src/__tests__/chatSendAndRetry.test.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/__tests__/chatSendAndRetry.test.tsx` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import { useState } from 'react';
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import {
  ChatWidget,
  type PendingChatPrompt,
  type QaWidgetAction
} from '../components/ChatWidget';
import { ProductCatalog } from '../components/storefront/ProductCatalog';
import type { ChatApiClient } from '../services/chatApiClient';
import {
  createNoopStompHandle,
  type StompConnectionHandle,
  type StompSubscribeOptions
} from '../services/stompClient';
import {
  ApiException,
  MAX_MESSAGE_LENGTH,
  type CatalogProductDto,
  type MockNetworkFaultConfig
} from '../types/contracts';

const DEFAULT_FAULT_CONFIG: MockNetworkFaultConfig = {
  simulateWsDisconnected: false,
  simulateMlOutage: false,
  simulateSessionExpired: false,
  simulateRateLimited: false,
  artificialLatencyMs: 0
};

function noopStompConnect(opts: StompSubscribeOptions): StompConnectionHandle {
  opts.onStateChange('CONNECTED');
  return createNoopStompHandle('CONNECTED');
}

const SAMPLE_PRODUCT: CatalogProductDto = {
  id: 'prod_01',
  sku: 'SP001',
  code: 'SP001',
  name: 'Áo Thun Cotton Basic Cổ Tròn',
  category: 'ao_thun',
  price: 199000,
  priceVnd: 199000,
  stockQty: 24,
  attributes: {
    sizes: ['S', 'M', 'L'],
    colors: ['đen'],
    material: 'Cotton',
    description: 'Áo thun basic.'
  },
  sizes: ['S', 'M', 'L'],
  colors: ['đen'],
  material: 'Cotton',
  isActive: true,
  description: 'Áo thun basic.'
};

function createFakeClient(overrides: Partial<ChatApiClient> = {}): ChatApiClient {
  const base: ChatApiClient = {
    mode: 'real',
    createGuestSession: vi.fn().mockResolvedValue({
      sessionToken: 'tok_sr_1',
      conversationId: 'conv_sr_1',
      status: 'BOT_ACTIVE'
    }),
    getMessages: vi.fn().mockResolvedValue({
      conversationId: 'conv_sr_1',
      status: 'BOT_ACTIVE',
      messages: [],
      nextSeq: 0,
      hasMore: false
    }),
    sendMessage: vi.fn().mockResolvedValue({
      messageId: 'srv_default',
      conversationId: 'conv_sr_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      createdAt: '2026-11-20T10:00:00.000Z'
    }),
    requestHandoff: vi.fn().mockResolvedValue({
      conversationId: 'conv_sr_1',
      status: 'WAITING_AGENT'
    }),
    getProducts: vi.fn().mockResolvedValue([SAMPLE_PRODUCT])
  };
  return Object.assign({}, base, overrides);
}

describe('chatSendAndRetry — TC-VAL-01, TC-RT-01, TC-IDEM-01..02, TC-RT-04 & A11y', () => {
  it('TC-VAL-01 (BVA): chặn độ dài 0 và max+1 (1001); chấp nhận độ dài 1 và max (1000)', async () => {
    const sendMessage = vi
      .fn()
      .mockResolvedValueOnce({
        messageId: 'm_len_1',
        conversationId: 'conv_sr_1',
        sequenceNo: 1,
        senderType: 'CUSTOMER',
        content: 'A',
        createdAt: '2026-11-20T10:00:01.000Z'
      })
      .mockResolvedValueOnce({
        messageId: 'm_len_1000',
        conversationId: 'conv_sr_1',
        sequenceNo: 2,
        senderType: 'CUSTOMER',
        content: 'x'.repeat(MAX_MESSAGE_LENGTH),
        createdAt: '2026-11-20T10:00:02.000Z'
      });

    const client = createFakeClient({ sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={noopStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());
    const sendBtn = screen.getByRole('button', { name: /Gửi/i });

    // length = 0 -> blocked
    fireEvent.change(input, { target: { value: '' } });
    fireEvent.click(sendBtn);
    expect(screen.getByTestId('input-validation-error')).toBeInTheDocument();
    expect(sendMessage).not.toHaveBeenCalled();

    // length = max + 1 (1001) -> blocked
    fireEvent.change(input, { target: { value: 'x'.repeat(MAX_MESSAGE_LENGTH + 1) } });
    fireEvent.click(sendBtn);
    expect(screen.getByTestId('input-validation-error')).toHaveTextContent('1000');
    expect(sendMessage).not.toHaveBeenCalled();

    // length = 1 -> accepted
    fireEvent.change(input, { target: { value: 'A' } });
    fireEvent.click(sendBtn);
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(1));

    // length = max (1000) -> accepted
    fireEvent.change(input, { target: { value: 'x'.repeat(MAX_MESSAGE_LENGTH) } });
    fireEvent.click(sendBtn);
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(2));
  });

  it('TC-RT-01: gửi 2 tin nhắn liên tiếp nhận sequenceNo tăng dần, không mất hoặc trùng', async () => {
    const sendMessage = vi
      .fn()
      .mockResolvedValueOnce({
        messageId: 'srv_seq_1',
        conversationId: 'conv_sr_1',
        sequenceNo: 1,
        senderType: 'CUSTOMER',
        content: 'Tin thứ nhất',
        createdAt: '2026-11-20T10:01:00.000Z'
      })
      .mockResolvedValueOnce({
        messageId: 'srv_seq_2',
        conversationId: 'conv_sr_1',
        sequenceNo: 2,
        senderType: 'CUSTOMER',
        content: 'Tin thứ hai',
        createdAt: '2026-11-20T10:01:05.000Z'
      });

    const client = createFakeClient({ sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={noopStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Tin thứ nhất' } });
    fireEvent.submit(input.closest('form') as HTMLFormElement);
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(1));

    fireEvent.change(input, { target: { value: 'Tin thứ hai' } });
    fireEvent.submit(input.closest('form') as HTMLFormElement);
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(2));

    const items = screen.getAllByTestId('chat-message');
    expect(items).toHaveLength(2);
    expect(items.map((el) => el.getAttribute('data-seq'))).toEqual(['1', '2']);
  });

  it('TC-IDEM-01 & TC-RT-04: retry và replay cùng clientMessageId giữ nguyên ID/seq, không tạo tin trùng', async () => {
    const sendMessage = vi
      .fn()
      .mockResolvedValueOnce({
        messageId: 'srv_idem_1',
        conversationId: 'conv_sr_1',
        sequenceNo: 1,
        senderType: 'CUSTOMER',
        content: 'Giá áo SP001 bao nhiêu?',
        createdAt: '2026-11-20T10:02:00.000Z'
      })
      .mockResolvedValueOnce({
        messageId: 'srv_idem_1',
        conversationId: 'conv_sr_1',
        sequenceNo: 1,
        senderType: 'CUSTOMER',
        content: 'Giá áo SP001 bao nhiêu?',
        createdAt: '2026-11-20T10:02:00.000Z',
        isReplay: true
      });

    const client = createFakeClient({ sendMessage });

    function ReplayHarness() {
      const [qaAction, setQaAction] = useState<QaWidgetAction | null>(null);
      return (
        <div>
          <button
            type="button"
            data-testid="trigger-replay"
            onClick={() => setQaAction({ id: 1, type: 'REPLAY' })}
          >
            Trigger Replay
          </button>
          <ChatWidget
            faultConfig={DEFAULT_FAULT_CONFIG}
            syncRevision={0}
            apiClient={client}
            stompConnect={noopStompConnect}
            qaAction={qaAction}
            onQaActionConsumed={() => setQaAction(null)}
          />
        </div>
      );
    }

    render(<ReplayHarness />);

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Giá áo SP001 bao nhiêu?' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(1));

    fireEvent.click(screen.getByTestId('trigger-replay'));
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(2));

    const firstKey = (sendMessage.mock.calls[0][2] as { clientMessageId: string })
      .clientMessageId;
    const secondKey = (sendMessage.mock.calls[1][2] as { clientMessageId: string })
      .clientMessageId;
    expect(secondKey).toBe(firstKey);
    expect(screen.getAllByTestId('chat-message')).toHaveLength(1);
    expect(await screen.findByText(/Idempotency Replay/i)).toBeInTheDocument();
  });

  it('TC-IDEM-02: gửi lại cùng clientMessageId nhưng khác nội dung nhận 409 CONFLICT và giữ bản gốc', async () => {
    const sendMessage = vi
      .fn()
      .mockResolvedValueOnce({
        messageId: 'srv_idem_orig',
        conversationId: 'conv_sr_1',
        sequenceNo: 1,
        senderType: 'CUSTOMER',
        content: 'Nội dung gốc ban đầu',
        createdAt: '2026-11-20T10:03:00.000Z'
      })
      .mockRejectedValueOnce(
        new ApiException(409, {
          code: 'CONFLICT',
          message: 'Cùng clientMessageId nhưng khác nội dung (409 CONFLICT).',
          requestId: 'req_idem_409'
        })
      );

    const client = createFakeClient({ sendMessage });

    function ConflictHarness() {
      const [qaAction, setQaAction] = useState<QaWidgetAction | null>(null);
      return (
        <div>
          <button
            type="button"
            data-testid="trigger-conflict"
            onClick={() => setQaAction({ id: 2, type: 'CONFLICT' })}
          >
            Trigger Conflict
          </button>
          <ChatWidget
            faultConfig={DEFAULT_FAULT_CONFIG}
            syncRevision={0}
            apiClient={client}
            stompConnect={noopStompConnect}
            qaAction={qaAction}
            onQaActionConsumed={() => setQaAction(null)}
          />
        </div>
      );
    }

    render(<ConflictHarness />);

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Nội dung gốc ban đầu' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(1));

    fireEvent.click(screen.getByTestId('trigger-conflict'));
    expect(await screen.findByRole('alert')).toHaveTextContent('[CONFLICT]');
    expect(screen.getByText('Nội dung gốc ban đầu')).toBeInTheDocument();
    expect(screen.getAllByTestId('chat-message')).toHaveLength(1);
  });

  it('Storefront bấm "Hỏi Bot về sản phẩm này" tự động gửi SKU vào ChatWidget và hiện thẻ sản phẩm', async () => {
    const sendMessage = vi.fn().mockResolvedValue({
      messageId: 'm_store_1',
      conversationId: 'conv_sr_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      content: 'Hỏi thông tin chi tiết sản phẩm SP001 (Áo Thun Cotton Basic Cổ Tròn)',
      createdAt: '2026-11-20T10:04:00.000Z',
      immediateReply: {
        messageId: 'm_store_bot_1',
        conversationId: 'conv_sr_1',
        sequenceNo: 2,
        senderType: 'BOT',
        content: 'Thông tin chi tiết [SP001] Áo Thun Cotton Basic Cổ Tròn',
        createdAt: '2026-11-20T10:04:01.000Z',
        suggestedProducts: [SAMPLE_PRODUCT],
        quickReplies: []
      }
    });
    const client = createFakeClient({ sendMessage });

    function Harness() {
      const [pendingPrompt, setPendingPrompt] = useState<PendingChatPrompt | null>(null);
      return (
        <div>
          <ProductCatalog
            apiClient={client}
            onAskProduct={(p) =>
              setPendingPrompt({ id: 1, text: `Hỏi thông tin chi tiết sản phẩm ${p.sku}` })
            }
          />
          <ChatWidget
            faultConfig={DEFAULT_FAULT_CONFIG}
            syncRevision={0}
            apiClient={client}
            stompConnect={noopStompConnect}
            pendingPrompt={pendingPrompt}
            onPendingPromptConsumed={() => setPendingPrompt(null)}
          />
        </div>
      );
    }

    render(<Harness />);
    const askBtn = await screen.findByTestId('ask-bot-SP001');
    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.click(askBtn);
    expect(await screen.findByTestId('suggested-product-SP001')).toBeInTheDocument();
  });

  it('Accessibility: vùng tin nhắn có role="log" và aria-live="polite", nhấn Enter gửi tin hợp lệ', async () => {
    const sendMessage = vi.fn().mockResolvedValue({
      messageId: 'm_a11y_1',
      conversationId: 'conv_sr_1',
      sequenceNo: 1,
      senderType: 'CUSTOMER',
      content: 'Gửi bằng Enter',
      createdAt: '2026-11-20T10:05:00.000Z'
    });
    const client = createFakeClient({ sendMessage });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={noopStompConnect}
      />
    );

    const logRegion = screen.getByTestId('chat-messages-log');
    expect(logRegion).toHaveAttribute('role', 'log');
    expect(logRegion).toHaveAttribute('aria-live', 'polite');

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Gửi bằng Enter' } });
    fireEvent.submit(input.closest('form') as HTMLFormElement);

    await waitFor(() => expect(sendMessage).toHaveBeenCalledTimes(1));
  });
});
```

---

### C.4. Bộ Test Vitest `errorHandling.test.tsx` (`frontend/src/__tests__/errorHandling.test.tsx`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `frontend/src/__tests__/errorHandling.test.tsx` và copy nguyên trạng 100% khối code dưới đây.**

```typescript
import { useRef, useState } from 'react';
import { describe, expect, it, vi } from 'vitest';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ChatWidget } from '../components/ChatWidget';
import { QaSimulatorDrawer } from '../components/qa/QaSimulatorDrawer';
import { sanitizeSafeErrorForDisplay } from '../services/httpClient';
import type { ChatApiClient } from '../services/chatApiClient';
import {
  createNoopStompHandle,
  type StompConnectionHandle,
  type StompSubscribeOptions
} from '../services/stompClient';
import {
  ApiException,
  type MockNetworkFaultConfig
} from '../types/contracts';

const DEFAULT_FAULT_CONFIG: MockNetworkFaultConfig = {
  simulateWsDisconnected: false,
  simulateMlOutage: false,
  simulateSessionExpired: false,
  simulateRateLimited: false,
  artificialLatencyMs: 0
};

function noopStompConnect(opts: StompSubscribeOptions): StompConnectionHandle {
  opts.onStateChange('CONNECTED');
  return createNoopStompHandle('CONNECTED');
}

function createFakeClient(overrides: Partial<ChatApiClient> = {}): ChatApiClient {
  const base: ChatApiClient = {
    mode: 'real',
    createGuestSession: vi.fn().mockResolvedValue({
      sessionToken: 'tok_err_1',
      conversationId: 'conv_err_1',
      status: 'BOT_ACTIVE'
    }),
    getMessages: vi.fn().mockResolvedValue({
      conversationId: 'conv_err_1',
      status: 'BOT_ACTIVE',
      messages: [],
      nextSeq: 0,
      hasMore: false
    }),
    sendMessage: vi.fn(),
    requestHandoff: vi.fn().mockResolvedValue({
      conversationId: 'conv_err_1',
      status: 'WAITING_AGENT'
    }),
    getProducts: vi.fn().mockResolvedValue([])
  };
  return Object.assign({}, base, overrides);
}

describe('errorHandling — Đủ 8 mã lỗi Mục 8.4, TC-ACL-01..02, TC-ML-ERR-01, QA Drawer & A11y', () => {
  it('TC-ACL-01 & TC-ACL-02 (404 NOT_FOUND / 403 FORBIDDEN): không lộ ID hội thoại và không hiển thị dữ liệu trái quyền', async () => {
    const sanitized = sanitizeSafeErrorForDisplay({
      code: 'NOT_FOUND',
      message: 'Không tìm thấy cuộc hội thoại conv_secret_999.',
      requestId: 'req_404_secret'
    });
    expect(sanitized.message).not.toContain('conv_secret_999');

    window.sessionStorage.setItem(
      'ai_chat_guest_session_v1',
      JSON.stringify({
        sessionToken: 'tok_guest_A',
        conversationId: 'conv_guest_B_secret',
        status: 'BOT_ACTIVE'
      })
    );

    const getMessages = vi.fn().mockRejectedValueOnce(
      new ApiException(404, {
        code: 'NOT_FOUND',
        message: 'Không tìm thấy cuộc hội thoại conv_guest_B_secret.',
        requestId: 'req_idor_404'
      })
    );

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={createFakeClient({ getMessages })}
        stompConnect={noopStompConnect}
      />
    );

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('[NOT_FOUND]');
    expect(alert).not.toHaveTextContent('conv_guest_B_secret');
    expect(screen.queryAllByTestId('chat-message')).toHaveLength(0);
    expect(
      screen.getByRole('button', { name: /Bắt đầu phiên mới/i })
    ).toBeInTheDocument();
  });

  it('xử lý 400 VALIDATION_ERROR từ server và 403 FORBIDDEN: xóa bubble tạm và thông báo an toàn', async () => {
    const sendMessage = vi
      .fn()
      .mockRejectedValueOnce(
        new ApiException(400, {
          code: 'VALIDATION_ERROR',
          message: 'Nội dung chứa ký tự không hợp lệ.',
          requestId: 'req_400'
        })
      )
      .mockRejectedValueOnce(
        new ApiException(403, {
          code: 'FORBIDDEN',
          message: 'Bạn không thuộc cuộc hội thoại này.',
          requestId: 'req_403'
        })
      );

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={createFakeClient({ sendMessage })}
        stompConnect={noopStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Test 400 server' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    expect(await screen.findByTestId('input-validation-error')).toHaveTextContent(
      'Nội dung chứa ký tự không hợp lệ.'
    );
    expect(screen.queryAllByTestId('chat-message')).toHaveLength(0);

    fireEvent.change(input, { target: { value: 'Test 403 server' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    expect(await screen.findByRole('alert')).toHaveTextContent('[FORBIDDEN]');
    expect(screen.queryAllByTestId('chat-message')).toHaveLength(0);
  });

  it('TC-ML-ERR-01 (503 ML_UNAVAILABLE): không mất tin khách, không treo chat, cho phép chuyển nhân viên', async () => {
    const sendMessage = vi.fn().mockRejectedValueOnce(
      new ApiException(503, {
        code: 'ML_UNAVAILABLE',
        message: 'FastAPI ML không phản hồi (503).',
        requestId: 'req_ml_503'
      })
    );
    const requestHandoff = vi.fn().mockResolvedValue({
      conversationId: 'conv_err_1',
      status: 'WAITING_AGENT'
    });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={createFakeClient({ sendMessage, requestHandoff })}
        stompConnect={noopStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Shop còn quần jeans size 30 không?' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    expect(await screen.findByTestId('ml-unavailable-fallback')).toBeInTheDocument();
    expect(
      screen.getByText('Shop còn quần jeans size 30 không?')
    ).toBeInTheDocument();
    expect(input).not.toBeDisabled();

    fireEvent.click(screen.getByTestId('btn-fallback-handoff'));
    await waitFor(() => expect(requestHandoff).toHaveBeenCalledTimes(1));
  });

  it('xử lý 429 RATE_LIMITED, 409 CONFLICT (tự đồng bộ lại) và WS_DISCONNECTED', async () => {
    let capturedOpts: StompSubscribeOptions | null = null;
    const stompConnect = (opts: StompSubscribeOptions): StompConnectionHandle => {
      capturedOpts = opts;
      opts.onStateChange('CONNECTED');
      return createNoopStompHandle('CONNECTED');
    };

    const getMessages = vi
      .fn()
      .mockResolvedValueOnce({
        conversationId: 'conv_err_1',
        status: 'BOT_ACTIVE',
        messages: [],
        nextSeq: 0,
        hasMore: false
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_err_1',
        status: 'CLOSED',
        messages: [],
        nextSeq: 0,
        hasMore: false
      });

    const sendMessage = vi
      .fn()
      .mockRejectedValueOnce(
        new ApiException(429, {
          code: 'RATE_LIMITED',
          message: 'Gửi quá nhanh.',
          requestId: 'req_429'
        })
      )
      .mockRejectedValueOnce(
        new ApiException(409, {
          code: 'CONFLICT',
          message: 'Hội thoại đã đóng.',
          requestId: 'req_409'
        })
      );

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={createFakeClient({ getMessages, sendMessage })}
        stompConnect={stompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.change(input, { target: { value: 'Spam nhanh' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    expect(await screen.findByRole('alert')).toHaveTextContent('[RATE_LIMITED]');

    fireEvent.change(input, { target: { value: 'Tin sau khi đóng' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));
    await waitFor(() => {
      expect(getMessages).toHaveBeenCalledTimes(2);
    });
    expect(screen.getByText('ĐÃ ĐÓNG (CLOSED)')).toBeInTheDocument();

    act(() => {
      capturedOpts?.onStateChange('DISCONNECTED', 'WS_DISCONNECTED');
    });
    expect(screen.getByTestId('ws-disconnected-banner')).toHaveTextContent(
      '[WS_DISCONNECTED]'
    );
  });

  it('QaSimulatorDrawer mặc định ẩn, bấm mở tự focus nút Đóng, nhấn Escape đóng drawer và trả focus về nút mở', () => {
    function DrawerHarness() {
      const [open, setOpen] = useState(false);
      const toggleRef = useRef<HTMLButtonElement | null>(null);
      return (
        <div>
          <button
            ref={toggleRef}
            type="button"
            data-testid="qa-drawer-toggle"
            onClick={() => setOpen((prev) => !prev)}
          >
            Mở QA
          </button>
          <QaSimulatorDrawer
            isOpen={open}
            onClose={() => {
              setOpen(false);
              toggleRef.current?.focus();
            }}
            apiMode="mock"
            faultConfig={DEFAULT_FAULT_CONFIG}
            onToggleFault={vi.fn()}
            onLatencyChange={vi.fn()}
            onResetMockData={vi.fn()}
            hasLastAttempt={false}
            onTriggerIdempotencyReplay={vi.fn()}
            onTriggerIdempotencyConflict={vi.fn()}
            lastWidgetError={null}
          />
        </div>
      );
    }

    render(<DrawerHarness />);
    expect(screen.queryByTestId('qa-simulator-drawer')).not.toBeInTheDocument();

    const toggleBtn = screen.getByTestId('qa-drawer-toggle');
    fireEvent.click(toggleBtn);
    expect(screen.getByTestId('qa-simulator-drawer')).toBeInTheDocument();
    expect(document.activeElement).toBe(screen.getByTestId('qa-drawer-close'));

    fireEvent.keyDown(window, { key: 'Escape' });
    expect(screen.queryByTestId('qa-simulator-drawer')).not.toBeInTheDocument();
    expect(document.activeElement).toBe(toggleBtn);
  });

  it('ChatWidget hỗ trợ phím Escape thu gọn widget và trả focus sạch về nút thu gọn/mở rộng', async () => {
    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={createFakeClient()}
        stompConnect={noopStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => expect(input).not.toBeDisabled());

    fireEvent.keyDown(input, { key: 'Escape' });
    const collapseBtn = screen.getByTestId('widget-collapse-btn');
    expect(collapseBtn).toHaveAttribute('aria-expanded', 'false');
    expect(document.activeElement).toBe(collapseBtn);

    fireEvent.click(collapseBtn);
    expect(collapseBtn).toHaveAttribute('aria-expanded', 'true');
  });
});
```

---

### C.5. Tài liệu E2E & Kiểm tra Bảo mật Tuần 5 (`docs/W5_TV3_E2E_And_Security_Checklist.md`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `docs/W5_TV3_E2E_And_Security_Checklist.md` và copy nguyên trạng 100% khối nội dung dưới đây.**

````markdown
# CHECKLIST KIỂM THỬ E2E (2 KHÁCH + 2 NHÂN VIÊN) & BẢO MẬT FRONTEND — TUẦN 5 (TV3)

- **Phạm vi:** Phối hợp kiểm thử tích hợp giữa **TV3 (Lê Trí Anh — Frontend)**, **TV2 (Dũng — Backend)** và **TV4 (Lê Bá Tùng Dương — QA/RTM)** theo `TaiLieu/Đặc tả Bài Toán.pdf` (Mục 8.4, 10, 11.4, 11.5).
- **Nguyên tắc ghi nhận (Mục 11.4):** Chỉ đánh dấu `PASS` sau khi thực thi thật và lưu bằng chứng (screenshot / terminal output); chưa chạy bắt buộc giữ `NOT RUN`.

---

## 1. Chuẩn bị Môi trường Kiểm thử E2E (4 Cửa sổ Trình duyệt Đồng thời)

1. **Khởi động dịch vụ nền** (khi test `VITE_API_MODE=real`):
   - PostgreSQL + Flyway migration + seed 24 sản phẩm & FAQ.
   - Python FastAPI ML Service (`http://127.0.0.1:8000/health`).
   - Spring Boot Backend (`http://127.0.0.1:8080`).
   - Frontend (`frontend/.env.local` đặt `VITE_API_MODE=real`, chạy `npm run dev` tại `http://127.0.0.1:5173`).
   - *(Có thể chạy diễn tập trước bằng `VITE_API_MODE=mock` với QA Drawer bật lên).*
2. **Mở 4 phiên độc lập** (dùng 2 cửa sổ ẩn danh khác profile/tab để tách hoàn toàn `sessionStorage`):
   - **Cửa sổ G1 (Khách A):** chế độ `Cửa hàng + Chat` → tạo `sessionToken A`, `conversationId A`.
   - **Cửa sổ G2 (Khách B):** chế độ `Cửa hàng + Chat` → tạo `sessionToken B`, `conversationId B`.
   - **Cửa sổ S1 (Nhân viên `STAFF_01`):** chế độ `Chỉ Admin Console` → đăng nhập `khoa.staff@team4shop.vn` (role `STAFF`).
   - **Cửa sổ S2 (Quản trị `ADMIN_01`):** chế độ `Chỉ Admin Console` → đăng nhập `trianh.admin@team4shop.vn` (role `ADMIN`).

---

## 2. Kịch bản E2E Bắt buộc (Đối chiếu Mục 11.1 & 11.5)

| Mã TC | Kịch bản thao tác (4 cửa sổ G1, G2, S1, S2) | Kết quả kỳ vọng | Trạng thái |
| :--- | :--- | :--- | :--- |
| `TC-VAL-01` | Tại **G1**, gửi tin rỗng (`0` ký tự) và `1001` ký tự; sau đó gửi `1` ký tự và `1000` ký tự. | `0` và `1001` báo lỗi inline `input-validation-error`, không gọi POST; `1` và `1000` gửi thành công `201`. | `NOT RUN` |
| `TC-IDEM-01..02` | Mở **QA Drawer** tại **G1** → bấm `Replay cùng Key (200)` rồi `Conflict cùng Key (409)`. | Replay trả cùng `messageId`/`sequenceNo`, không nhân đôi; Conflict trả `409 CONFLICT`, giữ nguyên tin gốc. | `NOT RUN` |
| `TC-RT-01..05` | Tại **G1**, gửi 2 tin liên tiếp; ngắt WS (QA Drawer hoặc tắt mạng) → gửi 1 tin REST → bật lại WS + F5 reload. | `sequenceNo` tăng dần; lúc mất WS hiện `[WS_DISCONNECTED]`; nối lại tự chạy `GET /messages?afterSeq=...` đủ tin, không trùng `messageId`; **G2** không nhận tin của **G1**. | `NOT RUN` |
| `TC-HO-01` | Tại **G1**, gửi `"Đơn #DH102 của tôi ở đâu?"` hoặc bấm **"Gặp nhân viên"**. | Chuyển `WAITING_AGENT`, xuất hiện ở hàng đợi **S1** & **S2**, Bot dừng auto-reply. | `NOT RUN` |
| `TC-HO-02 / 04` | **S1** và **S2** bấm **"Nhận xử lý (Claim)"** gần như đồng thời trên hội thoại của **G1**. | Đúng 1 người thành công (`AGENT_ACTIVE`), người còn lại nhận `[CONFLICT]` (`409`) và hàng đợi tự reload hiển thị đúng chủ sở hữu. | `NOT RUN` |
| `TC-HO-03` | Người đã Claim gửi phản hồi sang **G1**, sau đó bấm **"Trả về Bot"** hoặc **"Đóng hội thoại"**. | **G1** nhận tin Staff realtime; sau `CLOSED`, mọi thao tác gửi/claim/return bị chặn `409`. | `NOT RUN` |
| `TC-HO-05` | Tại **G1**, gửi câu hỏi sản phẩm trong khi độ trễ ML cao, ngay lập tức **S1** bấm Claim. | Sau khi chuyển `AGENT_ACTIVE`, tuyệt đối không chèn thêm tin `BOT` muộn. | `NOT RUN` |
| `TC-ACL-01..02` | Dùng token của **G1** gọi `GET /api/v1/conversations/<convId của G2>/messages` (qua DevTools/curl). | Trả `403`/`404`, giao diện không hiển thị tin của **G2** và **không lộ ID** trong thông báo lỗi. | `NOT RUN` |
| `TC-ACL-03` | Khi **S1** đang phụ trách **G1**, **S2** (chưa được gán) thử gửi tin vào hội thoại của **G1**. | Trả `403 FORBIDDEN`, không lưu tin nhắn. | `NOT RUN` |
| `TC-ADM-01` | Tại **S1 (`STAFF`)**: xác nhận ẩn tab Sản phẩm/FAQ và gọi API CRUD bị `403`. Tại **S2 (`ADMIN`)**: nhập giá `-10000` (chặn `400`), sau đó tạo SP hợp lệ. | `STAFF` bị chặn `403`; `ADMIN` bị chặn giá âm và tạo SP hợp lệ hiện lên Storefront. | `NOT RUN` |
| `TC-ADM-02` | Tại **S2 (`ADMIN`)**: tắt `isActive` của FAQ phí giao hàng → tại **G2** hỏi `"Phí giao hàng bao nhiêu?"`. | Bot không trả nội dung FAQ đã tắt; trả fallback/chuyển nhân viên an toàn. | `NOT RUN` |
| `TC-ML-ERR-01` | Tắt FastAPI ML (hoặc bật `ML Service: 503 LỖI` trong QA Drawer) → **G1** gửi câu hỏi. | Tin nhắn khách vẫn còn (không mất, không treo chat), hiện `[ML_UNAVAILABLE]` + nút chuyển nhân viên. | `NOT RUN` |

---

## 3. Checklist Kiểm tra Bảo mật Frontend (Mục 8.3, 8.5, 10)

Chạy trực tiếp các lệnh PowerShell dưới đây tại `D:\A_Code\ai-team4-project` trước khi ký bàn giao với TV4:

```powershell
# 1. Xác nhận KHÔNG có dangerouslySetInnerHTML, innerHTML, eval trong frontend/src (chống XSS)
Get-ChildItem D:\A_Code\ai-team4-project\frontend\src -Recurse -Include *.ts,*.tsx | Select-String -Pattern "dangerouslySetInnerHTML|innerHTML|eval\("

# 2. Xác nhận KHÔNG gắn token lên URL query string (?token=, &token=)
Get-ChildItem D:\A_Code\ai-team4-project\frontend\src -Recurse -Include *.ts,*.tsx | Select-String -Pattern "\?.*token=|&token="

# 3. Xác nhận KHÔNG in raw token ra console.log
Get-ChildItem D:\A_Code\ai-team4-project\frontend\src -Recurse -Include *.ts,*.tsx | Select-String -Pattern "console\.log"
```

| Hạng mục Bảo mật | Tiêu chí đạt | Trạng thái |
| :--- | :--- | :--- |
| **Chống XSS** | 0 kết quả `dangerouslySetInnerHTML`, `innerHTML`, `eval(`; toàn bộ dữ liệu sản phẩm/FAQ/tin nhắn render qua React text node. | `NOT RUN` |
| **Bảo vệ Token** | Guest token chỉ gửi qua `Authorization: Guest <token>` (REST & STOMP `CONNECT` header); Staff token chỉ gửi qua `Authorization: Bearer <token>`; 0 xuất hiện trên URL/log. | `NOT RUN` |
| **Chống lộ thông tin lỗi** | `httpClient.ts` lọc sạch khóa `stack|trace|token|secret|password|authorization`; `sanitizeSafeErrorForDisplay` ẩn ID với `404 NOT_FOUND`. | `NOT RUN` |
| **Cách ly IDOR & Session** | `sessionStorage` tách riêng `ai_chat_guest_session_v1` và `ai_chat_staff_session_v1`; `ChatWidget` bỏ qua sự kiện STOMP khác `conversationId`; `401` tự xóa session và không tự ghép lịch sử cũ. | `NOT RUN` |
````

---

### C.6. File Nhật ký Sử dụng AI Tuần 5 (`AI_Usage_Log/W5_TV3_LeTriAnh_Log.md`)

> **[CHỈ THỊ CHO WORKER MODEL]: Tạo file mới `AI_Usage_Log/W5_TV3_LeTriAnh_Log.md` từ mẫu dưới đây. Sau khi hoàn tất Bước 16, điền thời điểm thực thi thực tế, tên model thực thi và kết quả output thật của `tsc --noEmit`, `npm test`, `npm run build` và lệnh quét XSS/token vào dòng `AI-W5-TV3-002` (TUYỆT ĐỐI giữ nguyên mọi ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]`).**

````markdown
# NHẬT KÝ SỬ DỤNG AI — TUẦN 5 — TV3 (LÊ TRÍ ANH)

- **Thành viên phụ trách:** Lê Trí Anh (TV3 — Frontend Lead)
- **Giai đoạn:** Tuần 5 (19/11–25/11/2026) — Hoàn thiện đủ 8 mã lỗi Mục 8.4 trên cả Widget & Admin, tách `QaSimulatorDrawer`, Accessibility cơ bản, trọn bộ 4 test suite `src/__tests__/` (tổng 39 tests) và Checklist E2E + Bảo mật
- **Nguyên tắc liêm chính:** Các trường sự thật hệ thống (thời gian quan sát, prompt gốc, file sinh ra, lệnh chạy) được ghi nhận trực tiếp; các cột đánh giá và kiểm chứng cá nhân giữ nhãn `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` theo Mục II `AI_Midterm_Project.pdf`.

| Mã tương tác | Thời gian | Công cụ AI | Mục đích | Prompt đầy đủ | Phản hồi đầy đủ | Nhận xét, đánh giá | Nội dung được sử dụng | Nội dung chỉnh sửa hoặc loại bỏ | Cách kiểm chứng | Kết quả áp dụng |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `AI-W5-TV3-001` | `2026-11-29 16:39–16:55 (+07:00)` | Antigravity AI Assistant | Lập Hồ sơ Thi công Kỹ thuật Tuần 5 `HuongDan 5.1.1.md` nối tiếp `HuongDan 4.1.1.md`, đối chiếu `docs/HuongDan_MASTER_Plan.md` và `TaiLieu/Đặc tả Bài Toán.pdf` (Mục 8.4, 10, 11.4, 11.5, W5 TV3) | `"/planning-and-task-breakdown /ponytail Tiếp nối chính xác trạng thái sau HuongDan 4.1.1.md, đối chiếu docs/HuongDan_MASTER_Plan.md và TaiLieu/Đặc tả Bài Toán.pdf (Mục 8.4, 10, 11.4, 11.5, W5 của TV3). Hãy xuất trọn vẹn file HuongDan 5.1.1.md ở thư mục gốc theo đúng bố cục 5 phần (A–E) kèm bước ghi AI_Usage_Log/W5_TV3_LeTriAnh_Log.md: 1. Rà soát & hoàn thiện xử lý đủ 8 mã lỗi Mục 8.4 trên cả ChatWidget và AdminDashboard (400, 401, 403, 404 không lộ ID, 409, 429, 503 ML_UNAVAILABLE, WS_DISCONNECTED). 2. Tách toàn bộ thanh giả lập lỗi/độ trễ/idempotency ra frontend/src/components/qa/QaSimulatorDrawer.tsx. 3. Hoàn thiện Accessibility cơ bản (semantic HTML, aria-live='polite', aria-label, Enter/Escape, focus management). 4. Hoàn thiện trọn bộ 4 file test Vitest trong frontend/src/__tests__/ phủ đủ TC-VAL-01, TC-IDEM-01..02, TC-RT-01..05, TC-HO-01..05, TC-ACL-01..03, TC-ADM-01..02, TC-ML-ERR-01. 5. Tạo docs/W5_TV3_E2E_And_Security_Checklist.md."` | AI đối chiếu đầy đủ trạng thái sau `HuongDan 4.1.1.md`, Master Plan và `Đặc tả Bài Toán.pdf`, xuất trọn vẹn `HuongDan 5.1.1.md` gồm 5 phần A–E (6 file `[NEW]`, 11 file `[MODIFY]` ghi đè nguyên file 100%, 17 bước checklist PowerShell + lệnh rà soát bảo mật XSS/token). | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Rà soát lại 8 mã lỗi Mục 8.4, A11y và ánh xạ TC trong HuongDan 5.1.1.md]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Đối chiếu 39 test cases và chạy checklist E2E 4 cửa sổ cùng TV2/TV4]` | Đã tạo `HuongDan 5.1.1.md` sẵn sàng giao Worker Model thi công nối tiếp sau Tuần 4. |
| `AI-W5-TV3-002` | `[Worker Model điền thời điểm thực thi]` | `[Worker Model điền tên công cụ/model]` | Thực thi 17 bước trong `HuongDan 5.1.1.md` để hoàn thiện 8 mã lỗi, QA Drawer, A11y, 39 Vitest tests, tài liệu E2E/Security và rà soát bảo mật | `"Đọc và thực hiện chính xác 100% Hồ sơ Thi công trong file HuongDan 5.1.1.md theo đúng PHẦN E (Bước 1 đến Bước 17), chạy npx tsc --noEmit, npm test, npm run build và lệnh quét XSS/token, báo cáo kết quả thực tế."` | `[Worker Model điền tóm tắt file đã tạo/cập nhật và output thực tế của tsc, vitest, vite build, lệnh quét XSS/token]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Tự kiểm tra bàn phím Enter/Escape, screen reader aria-live và chạy E2E 2 Khách + 2 Nhân viên]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN: Dán kết quả chạy npx tsc --noEmit, npm test, npm run build và bảng E2E đã chạy thật]` | `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` |
````

---

## PHẦN D: FILE CẬP NHẬT — NGUYÊN NỘI DUNG FILE MỚI 100% (`[MODIFY]` — CLEAN OVERWRITE)

> **Lưu ý cho Worker Model:** Toàn bộ 11 file dưới đây đều là **NGUYÊN NỘI DUNG FILE ĐẦY ĐỦ 100%** bám sát trạng thái sau `HuongDan 4.1.1.md`. Ghi đè sạch từng file, không cắt xén.

### D.1. File `frontend/src/services/httpClient.ts` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/services/httpClient.ts` bằng khối code dưới đây (thêm `sanitizeSafeErrorForDisplay` chống lộ ID với `404 NOT_FOUND`).**

```typescript
import type { ApiErrorCode, ApiErrorResponse } from '../types/contracts';
import { ApiException } from '../types/contracts';

export interface ApiFetchOptions {
  method?: 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE';
  guestToken?: string;
  staffToken?: string;
  body?: unknown;
  timeoutMs?: number;
}

const VALID_ERROR_CODES: readonly ApiErrorCode[] = [
  'VALIDATION_ERROR',
  'SESSION_EXPIRED',
  'FORBIDDEN',
  'NOT_FOUND',
  'CONFLICT',
  'RATE_LIMITED',
  'ML_UNAVAILABLE',
  'WS_DISCONNECTED'
];

const SENSITIVE_KEY_PATTERN = /stack|trace|token|secret|password|authorization/i;
const SAFE_NOT_FOUND_MESSAGE =
  'Không tìm thấy cuộc hội thoại hoặc bạn không có quyền truy cập.';

function isValidErrorCode(value: unknown): value is ApiErrorCode {
  return (
    typeof value === 'string' &&
    VALID_ERROR_CODES.includes(value as ApiErrorCode)
  );
}

function createClientRequestId(): string {
  const rand = Math.floor(Math.random() * 1000000).toString(36);
  return `req_fe_${Date.now()}_${rand}`;
}

function sanitizeDetails(
  raw: unknown
): Record<string, string | number | boolean> | undefined {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return undefined;
  }
  const source = raw as Record<string, unknown>;
  const safe: Record<string, string | number | boolean> = {};
  let hasEntries = false;

  for (const key of Object.keys(source)) {
    if (SENSITIVE_KEY_PATTERN.test(key)) {
      continue;
    }
    const val = source[key];
    if (
      typeof val === 'string' ||
      typeof val === 'number' ||
      typeof val === 'boolean'
    ) {
      safe[key] = val;
      hasEntries = true;
    }
  }

  return hasEntries ? safe : undefined;
}

export function sanitizeSafeErrorForDisplay(
  payload: ApiErrorResponse
): ApiErrorResponse {
  if (payload.code === 'NOT_FOUND') {
    return {
      code: 'NOT_FOUND',
      message: SAFE_NOT_FOUND_MESSAGE,
      requestId: payload.requestId
    };
  }
  return {
    code: payload.code,
    message: payload.message,
    requestId: payload.requestId,
    details: sanitizeDetails(payload.details)
  };
}

function defaultErrorByHttpStatus(httpStatus: number): {
  code: ApiErrorCode;
  message: string;
} {
  switch (httpStatus) {
    case 400:
      return {
        code: 'VALIDATION_ERROR',
        message: 'Dữ liệu gửi lên không hợp lệ. Vui lòng kiểm tra lại nội dung.'
      };
    case 401:
      return {
        code: 'SESSION_EXPIRED',
        message: 'Phiên làm việc đã hết hạn. Vui lòng đăng nhập hoặc bắt đầu phiên mới.'
      };
    case 403:
      return {
        code: 'FORBIDDEN',
        message: 'Bạn không có quyền thực hiện thao tác này.'
      };
    case 404:
      return {
        code: 'NOT_FOUND',
        message: SAFE_NOT_FOUND_MESSAGE
      };
    case 409:
      return {
        code: 'CONFLICT',
        message: 'Trạng thái hội thoại đã thay đổi hoặc yêu cầu bị xung đột.'
      };
    case 429:
      return {
        code: 'RATE_LIMITED',
        message: 'Bạn gửi yêu cầu quá nhanh. Vui lòng chờ giây lát trước khi thử lại.'
      };
    case 503:
    case 504:
      return {
        code: 'ML_UNAVAILABLE',
        message: 'Dịch vụ tạm thời gián đoạn (503). Vui lòng thử lại sau ít giây.'
      };
    default:
      return {
        code: 'ML_UNAVAILABLE',
        message: 'Hệ thống tạm thời gặp sự cố kết nối. Vui lòng thử lại.'
      };
  }
}

export function normalizeHttpError(
  httpStatus: number,
  rawBody: unknown
): ApiException {
  if (rawBody && typeof rawBody === 'object' && !Array.isArray(rawBody)) {
    const obj = rawBody as Record<string, unknown>;
    if (
      isValidErrorCode(obj.code) &&
      typeof obj.message === 'string' &&
      obj.message.trim().length > 0
    ) {
      const payload = sanitizeSafeErrorForDisplay({
        code: obj.code,
        message: obj.message.trim(),
        requestId:
          typeof obj.requestId === 'string' && obj.requestId.trim().length > 0
            ? obj.requestId.trim()
            : createClientRequestId(),
        details: sanitizeDetails(obj.details)
      });
      return new ApiException(httpStatus, payload);
    }
  }

  const fallback = defaultErrorByHttpStatus(httpStatus);
  return new ApiException(httpStatus, {
    code: fallback.code,
    message: fallback.message,
    requestId: createClientRequestId()
  });
}

export async function apiFetch<T>(
  path: string,
  options: ApiFetchOptions = {}
): Promise<T> {
  const baseUrl = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/+$/, '');
  const url = `${baseUrl}${path}`;
  const timeoutMs = options.timeoutMs ?? 10000;
  const controller = new AbortController();
  const timer = setTimeout(() => {
    controller.abort();
  }, timeoutMs);

  const headers: Record<string, string> = {
    Accept: 'application/json'
  };
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }
  if (options.guestToken && options.guestToken.trim().length > 0) {
    headers.Authorization = `Guest ${options.guestToken.trim()}`;
  } else if (options.staffToken && options.staffToken.trim().length > 0) {
    headers.Authorization = `Bearer ${options.staffToken.trim()}`;
  }

  try {
    const response = await fetch(url, {
      method: options.method || 'GET',
      headers,
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
      signal: controller.signal
    });

    const rawText = await response.text();
    let parsedBody: unknown = null;
    if (rawText.trim().length > 0) {
      try {
        parsedBody = JSON.parse(rawText) as unknown;
      } catch (_parseErr) {
        parsedBody = null;
      }
    }

    if (!response.ok) {
      throw normalizeHttpError(response.status, parsedBody);
    }

    return parsedBody as T;
  } catch (err) {
    if (err instanceof ApiException) {
      throw err;
    }
    throw new ApiException(503, {
      code: 'ML_UNAVAILABLE',
      message:
        'Không thể kết nối tới máy chủ hoặc quá thời gian chờ. Vui lòng thử lại.',
      requestId: createClientRequestId()
    });
  } finally {
    clearTimeout(timer);
  }
}
```

---

### D.2. File `frontend/src/hooks/useStaffQueue.ts` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/hooks/useStaffQueue.ts` bằng khối code dưới đây.**

```typescript
import { useCallback, useEffect, useRef, useState } from 'react';
import type {
  ApiErrorResponse,
  ConversationState,
  ConversationSummaryDto,
  HandoffEventDto,
  MessageDto,
  StaffAuthSession,
  WsConnectionState
} from '../types/contracts';
import { ApiException, MAX_MESSAGE_LENGTH } from '../types/contracts';
import { sanitizeSafeErrorForDisplay } from '../services/httpClient';
import { type StaffApiClient, staffApiClient } from '../services/staffApiClient';
import {
  type StompConnectionHandle,
  type StompSubscribeOptions,
  connectChatStomp
} from '../services/stompClient';
import { generateClientMessageId } from '../services/mockBackendService';

export interface UseStaffQueueOptions {
  session: StaffAuthSession | null;
  staffClient?: StaffApiClient;
  stompConnect?: (options: StompSubscribeOptions) => StompConnectionHandle;
  syncRevision?: number;
  onSessionExpired?: (err: ApiErrorResponse) => void;
}

export interface UseStaffQueueResult {
  stateFilter: ConversationState | 'ALL';
  setStateFilter: (filter: ConversationState | 'ALL') => void;
  conversations: ConversationSummaryDto[];
  selectedConvId: string;
  convDetail: ConversationSummaryDto | null;
  convMessages: MessageDto[];
  handoffEvents: HandoffEventDto[];
  wsState: WsConnectionState;
  isLoading: boolean;
  error: ApiErrorResponse | null;
  replyValidationError: string | null;
  notice: string | null;
  clearFeedback: () => void;
  clearReplyValidationError: () => void;
  reloadQueue: (opts?: { preserveFeedback?: boolean }) => Promise<void>;
  selectConversation: (convId: string) => Promise<void>;
  claimSelected: () => Promise<void>;
  sendReply: (content: string) => Promise<boolean>;
  returnToBot: (reason?: string) => Promise<void>;
  closeSelected: (reason?: string) => Promise<void>;
}

export function useStaffQueue(
  options: UseStaffQueueOptions
): UseStaffQueueResult {
  const {
    session,
    staffClient = staffApiClient,
    stompConnect = connectChatStomp,
    syncRevision = 0,
    onSessionExpired
  } = options;

  const [stateFilter, setStateFilter] = useState<ConversationState | 'ALL'>('ALL');
  const [conversations, setConversations] = useState<ConversationSummaryDto[]>([]);
  const [selectedConvId, setSelectedConvId] = useState<string>('');
  const [convDetail, setConvDetail] = useState<ConversationSummaryDto | null>(null);
  const [convMessages, setConvMessages] = useState<MessageDto[]>([]);
  const [handoffEvents, setHandoffEvents] = useState<HandoffEventDto[]>([]);
  const [wsState, setWsState] = useState<WsConnectionState>('DISCONNECTED');
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [error, setError] = useState<ApiErrorResponse | null>(null);
  const [replyValidationError, setReplyValidationError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const selectedConvIdRef = useRef<string>('');
  selectedConvIdRef.current = selectedConvId;

  const handleApiError = useCallback(
    (err: unknown): ApiErrorResponse | null => {
      if (!(err instanceof ApiException)) {
        return null;
      }
      const safe = sanitizeSafeErrorForDisplay(err.payload);
      if (safe.code === 'SESSION_EXPIRED' && onSessionExpired) {
        onSessionExpired(safe);
        return safe;
      }
      setError(safe);
      return safe;
    },
    [onSessionExpired]
  );

  const clearFeedback = useCallback((): void => {
    setError(null);
    setReplyValidationError(null);
    setNotice(null);
  }, []);

  const clearReplyValidationError = useCallback((): void => {
    setReplyValidationError(null);
  }, []);

  const reloadQueue = useCallback(
    async (opts?: { preserveFeedback?: boolean }): Promise<void> => {
      if (!session) {
        setConversations([]);
        setSelectedConvId('');
        setConvDetail(null);
        setConvMessages([]);
        setHandoffEvents([]);
        return;
      }
      if (!opts?.preserveFeedback) {
        setError(null);
      }
      setIsLoading(true);
      try {
        const list = await staffClient.getQueue(session, stateFilter);
        setConversations(list);

        if (list.length === 0) {
          setSelectedConvId('');
          setConvDetail(null);
          setConvMessages([]);
          setHandoffEvents([]);
          return;
        }

        const currentId = selectedConvIdRef.current;
        const matched = list.find((c) => c.id === currentId) || list[0];
        setSelectedConvId(matched.id);

        const detail = await staffClient.getConversationDetail(
          session,
          matched.id,
          matched
        );
        setConvDetail(detail.conversation);
        setConvMessages(detail.messages);
        setHandoffEvents(detail.handoffEvents);
      } catch (err) {
        handleApiError(err);
      } finally {
        setIsLoading(false);
      }
    },
    [handleApiError, session, staffClient, stateFilter]
  );

  useEffect(() => {
    void reloadQueue();
  }, [reloadQueue, syncRevision]);

  useEffect(() => {
    if (!session) {
      setWsState('DISCONNECTED');
      return;
    }
    const handle = stompConnect({
      mode: staffClient.mode,
      role: 'STAFF',
      token: session.token,
      onEvent: () => {
        void reloadQueue({ preserveFeedback: true });
      },
      onStateChange: (nextState) => {
        setWsState(nextState);
      },
      onReconnected: () => {
        void reloadQueue({ preserveFeedback: true });
      }
    });
    return () => {
      handle.disconnect();
    };
  }, [reloadQueue, session, staffClient.mode, stompConnect]);

  const selectConversation = useCallback(
    async (convId: string): Promise<void> => {
      if (!session) {
        return;
      }
      setSelectedConvId(convId);
      setError(null);
      setReplyValidationError(null);
      setNotice(null);
      try {
        const summary = conversations.find((c) => c.id === convId);
        const detail = await staffClient.getConversationDetail(
          session,
          convId,
          summary
        );
        setConvDetail(detail.conversation);
        setConvMessages(detail.messages);
        setHandoffEvents(detail.handoffEvents);
      } catch (err) {
        handleApiError(err);
      }
    },
    [conversations, handleApiError, session, staffClient]
  );

  const claimSelected = useCallback(async (): Promise<void> => {
    if (!session || !convDetail) {
      return;
    }
    setError(null);
    setNotice(null);
    try {
      await staffClient.claimConversation(session, convDetail.id);
      setNotice(
        `Đã tiếp nhận hội thoại ${convDetail.id} dưới tên ${session.user.fullName}.`
      );
      await reloadQueue({ preserveFeedback: true });
    } catch (err) {
      const safe = handleApiError(err);
      if (safe && (safe.code === 'CONFLICT' || safe.code === 'NOT_FOUND')) {
        await reloadQueue({ preserveFeedback: true });
      }
    }
  }, [convDetail, handleApiError, reloadQueue, session, staffClient]);

  const sendReply = useCallback(
    async (content: string): Promise<boolean> => {
      if (!session || !convDetail) {
        return false;
      }
      const trimmed = content.trim();
      if (trimmed.length === 0) {
        setReplyValidationError('Vui lòng nhập nội dung phản hồi (1–1000 ký tự).');
        return false;
      }
      if (trimmed.length > MAX_MESSAGE_LENGTH) {
        setReplyValidationError(
          `Nội dung phản hồi vượt quá ${MAX_MESSAGE_LENGTH} ký tự (${trimmed.length}/${MAX_MESSAGE_LENGTH}).`
        );
        return false;
      }

      setReplyValidationError(null);
      setError(null);
      setNotice(null);
      try {
        await staffClient.sendStaffMessage(session, convDetail.id, {
          clientMessageId: generateClientMessageId(),
          content: trimmed
        });
        await reloadQueue({ preserveFeedback: true });
        return true;
      } catch (err) {
        if (err instanceof ApiException && err.payload.code === 'VALIDATION_ERROR') {
          setReplyValidationError(err.payload.message);
          return false;
        }
        const safe = handleApiError(err);
        if (safe && safe.code === 'CONFLICT') {
          await reloadQueue({ preserveFeedback: true });
        }
        return false;
      }
    },
    [convDetail, handleApiError, reloadQueue, session, staffClient]
  );

  const returnToBot = useCallback(
    async (reason = 'Nhân viên trả phiên về Bot hỗ trợ tiếp'): Promise<void> => {
      if (!session || !convDetail) {
        return;
      }
      setError(null);
      setNotice(null);
      try {
        await staffClient.returnToBot(session, convDetail.id, reason);
        setNotice(`Đã chuyển ${convDetail.id} về trạng thái BOT_ACTIVE.`);
        await reloadQueue({ preserveFeedback: true });
      } catch (err) {
        const safe = handleApiError(err);
        if (safe && safe.code === 'CONFLICT') {
          await reloadQueue({ preserveFeedback: true });
        }
      }
    },
    [convDetail, handleApiError, reloadQueue, session, staffClient]
  );

  const closeSelected = useCallback(
    async (reason = 'Nhân viên xác nhận đã giải quyết xong'): Promise<void> => {
      if (!session || !convDetail) {
        return;
      }
      setError(null);
      setNotice(null);
      try {
        await staffClient.closeConversation(session, convDetail.id, reason);
        setNotice(`Đã đóng hội thoại ${convDetail.id} (CLOSED).`);
        await reloadQueue({ preserveFeedback: true });
      } catch (err) {
        const safe = handleApiError(err);
        if (safe && safe.code === 'CONFLICT') {
          await reloadQueue({ preserveFeedback: true });
        }
      }
    },
    [convDetail, handleApiError, reloadQueue, session, staffClient]
  );

  return {
    stateFilter,
    setStateFilter,
    conversations,
    selectedConvId,
    convDetail,
    convMessages,
    handoffEvents,
    wsState,
    isLoading,
    error,
    replyValidationError,
    notice,
    clearFeedback,
    clearReplyValidationError,
    reloadQueue,
    selectConversation,
    claimSelected,
    sendReply,
    returnToBot,
    closeSelected
  };
}
```

---

### D.3. File `frontend/src/hooks/useAdminCatalog.ts` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/hooks/useAdminCatalog.ts` bằng khối code dưới đây.**

```typescript
import { useCallback, useEffect, useState } from 'react';
import type {
  ApiErrorResponse,
  FaqDto,
  FaqUpsertRequest,
  ProductDto,
  ProductUpsertRequest,
  StaffAuthSession
} from '../types/contracts';
import { ApiException } from '../types/contracts';
import { sanitizeSafeErrorForDisplay } from '../services/httpClient';
import { type StaffApiClient, staffApiClient } from '../services/staffApiClient';

export interface UseAdminCatalogOptions {
  session: StaffAuthSession | null;
  staffClient?: StaffApiClient;
  syncRevision?: number;
  onSessionExpired?: (err: ApiErrorResponse) => void;
}

export interface UseAdminCatalogResult {
  isAdmin: boolean;
  products: ProductDto[];
  faqs: FaqDto[];
  isLoading: boolean;
  error: ApiErrorResponse | null;
  notice: string | null;
  clearFeedback: () => void;
  reloadCatalog: (opts?: { preserveFeedback?: boolean }) => Promise<void>;
  saveProduct: (payload: ProductUpsertRequest) => Promise<boolean>;
  toggleProductActive: (product: ProductDto) => Promise<void>;
  saveFaq: (payload: FaqUpsertRequest) => Promise<boolean>;
  toggleFaqActive: (faq: FaqDto) => Promise<void>;
}

export function useAdminCatalog(
  options: UseAdminCatalogOptions
): UseAdminCatalogResult {
  const {
    session,
    staffClient = staffApiClient,
    syncRevision = 0,
    onSessionExpired
  } = options;
  const isAdmin = session?.user.role === 'ADMIN';

  const [products, setProducts] = useState<ProductDto[]>([]);
  const [faqs, setFaqs] = useState<FaqDto[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [error, setError] = useState<ApiErrorResponse | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const handleApiError = useCallback(
    (err: unknown): void => {
      if (!(err instanceof ApiException)) {
        return;
      }
      const safe = sanitizeSafeErrorForDisplay(err.payload);
      if (safe.code === 'SESSION_EXPIRED' && onSessionExpired) {
        onSessionExpired(safe);
        return;
      }
      setError(safe);
    },
    [onSessionExpired]
  );

  const clearFeedback = useCallback((): void => {
    setError(null);
    setNotice(null);
  }, []);

  const reloadCatalog = useCallback(
    async (opts?: { preserveFeedback?: boolean }): Promise<void> => {
      if (!session || session.user.role !== 'ADMIN') {
        setProducts([]);
        setFaqs([]);
        return;
      }
      if (!opts?.preserveFeedback) {
        setError(null);
      }
      setIsLoading(true);
      try {
        const [prodList, faqList] = await Promise.all([
          staffClient.listProducts(session),
          staffClient.listFaqs(session)
        ]);
        setProducts(prodList);
        setFaqs(faqList);
      } catch (err) {
        handleApiError(err);
      } finally {
        setIsLoading(false);
      }
    },
    [handleApiError, session, staffClient]
  );

  useEffect(() => {
    void reloadCatalog();
  }, [reloadCatalog, syncRevision]);

  const saveProduct = useCallback(
    async (payload: ProductUpsertRequest): Promise<boolean> => {
      if (!session) {
        return false;
      }
      setError(null);
      setNotice(null);
      try {
        const saved = await staffClient.saveProduct(session, payload);
        setNotice(
          `Đã lưu sản phẩm [${saved.code}] ${saved.name} (isActive=${String(saved.isActive)}).`
        );
        await reloadCatalog({ preserveFeedback: true });
        return true;
      } catch (err) {
        handleApiError(err);
        return false;
      }
    },
    [handleApiError, reloadCatalog, session, staffClient]
  );

  const toggleProductActive = useCallback(
    async (product: ProductDto): Promise<void> => {
      await saveProduct({
        id: product.id,
        code: product.code,
        name: product.name,
        category: product.category,
        priceVnd: product.priceVnd,
        sizes: product.sizes,
        colors: product.colors,
        material: product.material,
        stockQty: product.stockQty,
        isActive: !product.isActive,
        description: product.description
      });
    },
    [saveProduct]
  );

  const saveFaq = useCallback(
    async (payload: FaqUpsertRequest): Promise<boolean> => {
      if (!session) {
        return false;
      }
      setError(null);
      setNotice(null);
      try {
        const saved = await staffClient.saveFaq(session, payload);
        setNotice(
          `Đã lưu FAQ "${saved.title}" (${saved.subtopic}, isActive=${String(saved.isActive)}).`
        );
        await reloadCatalog({ preserveFeedback: true });
        return true;
      } catch (err) {
        handleApiError(err);
        return false;
      }
    },
    [handleApiError, reloadCatalog, session, staffClient]
  );

  const toggleFaqActive = useCallback(
    async (faq: FaqDto): Promise<void> => {
      await saveFaq({
        id: faq.id,
        intent: faq.intent,
        subtopic: faq.subtopic,
        title: faq.title,
        answerTemplate: faq.answerTemplate,
        keywords: faq.keywords,
        isActive: !faq.isActive
      });
    },
    [saveFaq]
  );

  return {
    isAdmin,
    products,
    faqs,
    isLoading,
    error,
    notice,
    clearFeedback,
    reloadCatalog,
    saveProduct,
    toggleProductActive,
    saveFaq,
    toggleFaqActive
  };
}
```

---

### D.4. File `frontend/src/components/ChatWidget.tsx` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/components/ChatWidget.tsx` bằng khối code dưới đây (hoàn thiện 8 mã lỗi, lọc hội thoại lạ `TC-RT-03`, A11y `aria-live="polite"`, `Escape` thu gọn/trả focus, nối `qaAction` từ `QaSimulatorDrawer`).**

```typescript
import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  Headset,
  HelpCircle,
  Maximize2,
  MessageSquare,
  Minimize2,
  PlusCircle,
  RefreshCw,
  RotateCcw,
  Send,
  ShoppingBag,
  Wifi,
  WifiOff
} from 'lucide-react';
import type {
  ApiErrorResponse,
  ConversationState,
  MockNetworkFaultConfig,
  RestMessageDto,
  SuggestedProductDto,
  WidgetMessageItem,
  WsConnectionState
} from '../types/contracts';
import { ApiException, MAX_MESSAGE_LENGTH } from '../types/contracts';
import { sanitizeSafeErrorForDisplay } from '../services/httpClient';
import type { ChatApiClient } from '../services/chatApiClient';
import { chatApiClient } from '../services/chatApiClient';
import { generateClientMessageId } from '../services/mockBackendService';
import {
  type StompConnectionHandle,
  type StompSubscribeOptions,
  connectChatStomp
} from '../services/stompClient';

const GUEST_STORAGE_KEY = 'ai_chat_guest_session_v1';
const MAX_BACKFILL_PAGES = 20;

export interface PendingChatPrompt {
  id: number;
  text: string;
}

export interface QaWidgetAction {
  id: number;
  type: 'REPLAY' | 'CONFLICT';
}

export interface ChatWidgetProps {
  faultConfig: MockNetworkFaultConfig;
  syncRevision: number;
  onErrorNotice?: (err: ApiErrorResponse) => void;
  apiClient?: ChatApiClient;
  pendingPrompt?: PendingChatPrompt | null;
  onPendingPromptConsumed?: (promptId: number) => void;
  stompConnect?: (options: StompSubscribeOptions) => StompConnectionHandle;
  qaAction?: QaWidgetAction | null;
  onQaActionConsumed?: (actionId: number) => void;
  onLastAttemptChange?: (hasAttempt: boolean) => void;
}

interface StoredGuestSession {
  sessionId?: string;
  sessionToken: string;
  conversationId: string;
  status: ConversationState;
}

interface LastAttemptMeta {
  clientMessageId: string;
  content: string;
}

function defaultSenderName(senderType: RestMessageDto['senderType']): string {
  switch (senderType) {
    case 'CUSTOMER':
      return 'Bạn';
    case 'BOT':
      return 'Trợ lý AI';
    case 'STAFF':
      return 'Nhân viên tư vấn';
    case 'SYSTEM':
      return 'Hệ thống';
  }
}

function toAckedWidgetItem(msg: RestMessageDto): WidgetMessageItem {
  return {
    messageId: msg.messageId,
    conversationId: msg.conversationId,
    sequenceNo: msg.sequenceNo,
    clientMessageId: msg.clientMessageId ?? null,
    senderType: msg.senderType,
    senderName: msg.senderName || defaultSenderName(msg.senderType),
    content: typeof msg.content === 'string' ? msg.content : '',
    createdAt: msg.createdAt,
    suggestedProducts: Array.isArray(msg.suggestedProducts) ? msg.suggestedProducts : [],
    quickReplies: Array.isArray(msg.quickReplies) ? msg.quickReplies : [],
    replyKind: msg.replyKind,
    faqTitle: msg.faqTitle,
    decision: msg.decision,
    deliveryStatus: 'acked'
  };
}

function parseFaqContent(
  msg: WidgetMessageItem
): { title: string; body: string } | null {
  if (msg.senderType !== 'BOT') {
    return null;
  }
  const content = (msg.content || '').trim();
  const hasProducts = Boolean(msg.suggestedProducts && msg.suggestedProducts.length > 0);
  if (msg.faqTitle && msg.faqTitle.trim().length > 0) {
    const cleanTitle = msg.faqTitle.trim();
    const prefix = `[${cleanTitle}]`;
    const body = content.startsWith(prefix)
      ? content.slice(prefix.length).trim()
      : content;
    return {
      title: cleanTitle,
      body: body || content
    };
  }
  if (!hasProducts) {
    const match = content.match(/^\[([^\]]+)\]\s+([\s\S]+)$/);
    if (match) {
      return {
        title: match[1].trim(),
        body: match[2].trim()
      };
    }
  }
  return null;
}

export function mergeWidgetMessages(
  existing: WidgetMessageItem[],
  incoming: WidgetMessageItem[]
): WidgetMessageItem[] {
  const byId: Record<string, WidgetMessageItem> = {};

  for (const item of existing) {
    byId[item.messageId] = item;
  }

  for (const item of incoming) {
    if (item.deliveryStatus === 'acked' && item.clientMessageId) {
      const tempKey = `temp:${item.clientMessageId}`;
      if (byId[tempKey]) {
        delete byId[tempKey];
      }
    }
    const current = byId[item.messageId];
    if (
      current &&
      current.deliveryStatus === 'acked' &&
      item.deliveryStatus !== 'acked'
    ) {
      continue;
    }
    byId[item.messageId] = item;
  }

  return Object.values(byId).sort((a, b) => {
    const aAcked = a.deliveryStatus === 'acked';
    const bAcked = b.deliveryStatus === 'acked';
    if (aAcked && bAcked) {
      if (a.sequenceNo !== b.sequenceNo) {
        return a.sequenceNo - b.sequenceNo;
      }
      return a.createdAt.localeCompare(b.createdAt);
    }
    if (aAcked && !bAcked) {
      return -1;
    }
    if (!aAcked && bAcked) {
      return 1;
    }
    return a.createdAt.localeCompare(b.createdAt);
  });
}

function readStoredGuestSession(): StoredGuestSession | null {
  try {
    const raw = window.sessionStorage.getItem(GUEST_STORAGE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as Partial<StoredGuestSession>;
    if (
      parsed &&
      typeof parsed.sessionToken === 'string' &&
      parsed.sessionToken.length > 0 &&
      typeof parsed.conversationId === 'string' &&
      parsed.conversationId.length > 0
    ) {
      return {
        sessionId: parsed.sessionId,
        sessionToken: parsed.sessionToken,
        conversationId: parsed.conversationId,
        status: parsed.status || 'BOT_ACTIVE'
      };
    }
    return null;
  } catch (_err) {
    return null;
  }
}

function writeStoredGuestSession(session: StoredGuestSession): void {
  try {
    window.sessionStorage.setItem(GUEST_STORAGE_KEY, JSON.stringify(session));
  } catch (_err) {
    return;
  }
}

function clearStoredGuestSession(): void {
  try {
    window.sessionStorage.removeItem(GUEST_STORAGE_KEY);
  } catch (_err) {
    return;
  }
}

async function backfillAllPages(
  client: ChatApiClient,
  conversationId: string,
  token: string,
  startAfterSeq: number
): Promise<{
  messages: RestMessageDto[];
  latestSeq: number;
  status?: ConversationState;
}> {
  let cursor = startAfterSeq;
  let pages = 0;
  let latestStatus: ConversationState | undefined;
  const collected: RestMessageDto[] = [];

  while (pages < MAX_BACKFILL_PAGES) {
    const page = await client.getMessages(conversationId, token, cursor);
    if (page.status) {
      latestStatus = page.status;
    }
    for (const m of page.messages) {
      collected.push(m);
    }
    const maxInPage = page.messages.reduce(
      (max, item) => (item.sequenceNo > max ? item.sequenceNo : max),
      cursor
    );
    const nextCursor = Math.max(page.nextSeq, maxInPage);
    if (!page.hasMore || nextCursor <= cursor) {
      cursor = nextCursor;
      break;
    }
    cursor = nextCursor;
    pages += 1;
  }

  return {
    messages: collected,
    latestSeq: cursor,
    status: latestStatus
  };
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
  onErrorNotice,
  apiClient = chatApiClient,
  pendingPrompt = null,
  onPendingPromptConsumed,
  stompConnect = connectChatStomp,
  qaAction = null,
  onQaActionConsumed,
  onLastAttemptChange
}) => {
  const [sessionToken, setSessionToken] = useState<string>('');
  const [conversationId, setConversationId] = useState<string>('');
  const [conversationStatus, setConversationStatus] =
    useState<ConversationState>('BOT_ACTIVE');
  const [messages, setMessages] = useState<WidgetMessageItem[]>([]);
  const [draftText, setDraftText] = useState<string>('');
  const [inputError, setInputError] = useState<string | null>(null);
  const [isLoadingSession, setIsLoadingSession] = useState<boolean>(true);
  const [sessionExpired, setSessionExpired] = useState<boolean>(false);
  const [bannerError, setBannerError] = useState<ApiErrorResponse | null>(null);
  const [syncNotice, setSyncNotice] = useState<string | null>(null);
  const [lastAttempt, setLastAttempt] = useState<LastAttemptMeta | null>(null);
  const [isCollapsed, setIsCollapsed] = useState<boolean>(false);
  const [wsState, setWsState] = useState<WsConnectionState>(() =>
    faultConfig.simulateWsDisconnected ? 'DISCONNECTED' : 'CONNECTING'
  );

  const conversationIdRef = useRef<string>('');
  const sessionTokenRef = useRef<string>('');
  const draftTextRef = useRef<string>(draftText);
  const lastSeenSeqRef = useRef<number>(0);
  const lastConsumedPromptIdRef = useRef<number | null>(null);
  const lastConsumedQaActionIdRef = useRef<number | null>(null);
  const stompHandleRef = useRef<StompConnectionHandle | null>(null);
  const faultRef = useRef<MockNetworkFaultConfig>(faultConfig);
  const messagesEndRef = useRef<HTMLDivElement | null>(null);
  const collapseBtnRef = useRef<HTMLButtonElement | null>(null);
  const inputRef = useRef<HTMLInputElement | null>(null);

  draftTextRef.current = draftText;

  useEffect(() => {
    conversationIdRef.current = conversationId;
  }, [conversationId]);

  useEffect(() => {
    sessionTokenRef.current = sessionToken;
  }, [sessionToken]);

  useEffect(() => {
    faultRef.current = faultConfig;
  }, [faultConfig]);

  useEffect(() => {
    if (onLastAttemptChange) {
      onLastAttemptChange(Boolean(lastAttempt));
    }
  }, [lastAttempt, onLastAttemptChange]);

  useEffect(() => {
    if (!isCollapsed && messagesEndRef.current) {
      messagesEndRef.current.scrollIntoView({ behavior: 'smooth' });
    }
  }, [isCollapsed, messages]);

  const notifyError = useCallback(
    (payload: ApiErrorResponse): void => {
      const safe = sanitizeSafeErrorForDisplay(payload);
      setBannerError(safe);
      if (onErrorNotice) {
        onErrorNotice(safe);
      }
    },
    [onErrorNotice]
  );

  const handleSessionExpired = useCallback(
    (payload: ApiErrorResponse): void => {
      clearStoredGuestSession();
      setSessionExpired(true);
      setSessionToken('');
      setSyncNotice(null);
      notifyError(payload);
    },
    [notifyError]
  );

  const startFreshSession = useCallback(async (): Promise<void> => {
    setIsLoadingSession(true);
    setBannerError(null);
    setInputError(null);
    setSessionExpired(false);
    setMessages([]);
    setLastAttempt(null);
    setDraftText('');
    lastSeenSeqRef.current = 0;

    try {
      const created = await apiClient.createGuestSession();
      const nextStatus: ConversationState = created.status || 'BOT_ACTIVE';
      setSessionToken(created.sessionToken);
      setConversationId(created.conversationId);
      setConversationStatus(nextStatus);
      writeStoredGuestSession({
        sessionId: created.sessionId,
        sessionToken: created.sessionToken,
        conversationId: created.conversationId,
        status: nextStatus
      });

      const initialPage = await backfillAllPages(
        apiClient,
        created.conversationId,
        created.sessionToken,
        0
      );
      if (initialPage.status) {
        setConversationStatus(initialPage.status);
        writeStoredGuestSession({
          sessionId: created.sessionId,
          sessionToken: created.sessionToken,
          conversationId: created.conversationId,
          status: initialPage.status
        });
      }
      setMessages(mergeWidgetMessages([], initialPage.messages.map(toAckedWidgetItem)));
      lastSeenSeqRef.current = initialPage.latestSeq;
    } catch (err) {
      if (err instanceof ApiException) {
        if (err.payload.code === 'SESSION_EXPIRED') {
          handleSessionExpired(err.payload);
        } else {
          notifyError(err.payload);
        }
      }
    } finally {
      setIsLoadingSession(false);
    }
  }, [apiClient, handleSessionExpired, notifyError]);

  const bootstrapSession = useCallback(async (): Promise<void> => {
    setIsLoadingSession(true);
    setBannerError(null);
    setInputError(null);
    setSyncNotice(null);
    setSessionExpired(false);

    const saved = readStoredGuestSession();
    if (!saved) {
      await startFreshSession();
      return;
    }

    try {
      const loaded = await backfillAllPages(
        apiClient,
        saved.conversationId,
        saved.sessionToken,
        0
      );
      const effectiveStatus = loaded.status || saved.status || 'BOT_ACTIVE';
      setSessionToken(saved.sessionToken);
      setConversationId(saved.conversationId);
      setConversationStatus(effectiveStatus);
      writeStoredGuestSession({
        sessionId: saved.sessionId,
        sessionToken: saved.sessionToken,
        conversationId: saved.conversationId,
        status: effectiveStatus
      });
      setMessages(mergeWidgetMessages([], loaded.messages.map(toAckedWidgetItem)));
      lastSeenSeqRef.current = loaded.latestSeq;
      setLastAttempt(null);
    } catch (err) {
      if (err instanceof ApiException) {
        if (err.payload.code === 'SESSION_EXPIRED') {
          setMessages([]);
          handleSessionExpired(err.payload);
        } else if (err.payload.code === 'NOT_FOUND' && apiClient.mode === 'mock') {
          clearStoredGuestSession();
          await startFreshSession();
          return;
        } else {
          setMessages([]);
          notifyError(err.payload);
        }
      }
    } finally {
      setIsLoadingSession(false);
    }
  }, [apiClient, handleSessionExpired, notifyError, startFreshSession]);

  useEffect(() => {
    void bootstrapSession();
  }, [bootstrapSession, syncRevision]);

  const syncIncrementalBackfill = useCallback(
    async (reasonLabel: string): Promise<void> => {
      const targetConvId = conversationIdRef.current;
      const targetToken = sessionTokenRef.current;
      if (!targetConvId || !targetToken) {
        return;
      }
      const afterSeq = lastSeenSeqRef.current;
      try {
        const res = await backfillAllPages(apiClient, targetConvId, targetToken, afterSeq);
        if (res.status) {
          setConversationStatus(res.status);
          writeStoredGuestSession({
            sessionToken: targetToken,
            conversationId: targetConvId,
            status: res.status
          });
        }
        if (res.messages.length > 0) {
          setMessages((prev) =>
            mergeWidgetMessages(prev, res.messages.map(toAckedWidgetItem))
          );
          lastSeenSeqRef.current = res.latestSeq;
          setSyncNotice(
            `${reasonLabel}: Đồng bộ bù ${res.messages.length} tin nhắn mới (afterSeq=${afterSeq} -> #${res.latestSeq}).`
          );
        } else {
          setSyncNotice(`${reasonLabel}: Dữ liệu đang đồng bộ mới nhất.`);
        }
      } catch (err) {
        if (err instanceof ApiException) {
          if (err.payload.code === 'SESSION_EXPIRED') {
            handleSessionExpired(err.payload);
          } else {
            notifyError(err.payload);
          }
        }
      }
    },
    [apiClient, handleSessionExpired, notifyError]
  );

  useEffect(() => {
    if (!conversationId || !sessionToken || sessionExpired) {
      setWsState('DISCONNECTED');
      return;
    }

    const handle = stompConnect({
      mode: apiClient.mode,
      role: 'GUEST',
      token: sessionToken,
      conversationId,
      isMockDisconnected: () => faultRef.current.simulateWsDisconnected,
      onEvent: (event) => {
        if (event.type === 'STORE_RESET') {
          void bootstrapSession();
          return;
        }
        if (
          event.conversationId &&
          conversationIdRef.current &&
          event.conversationId !== conversationIdRef.current
        ) {
          return;
        }
        if (
          event.message &&
          event.message.conversationId &&
          conversationIdRef.current &&
          event.message.conversationId !== conversationIdRef.current
        ) {
          return;
        }
        if (event.status) {
          setConversationStatus(event.status);
          if (sessionTokenRef.current && conversationIdRef.current) {
            writeStoredGuestSession({
              sessionToken: sessionTokenRef.current,
              conversationId: conversationIdRef.current,
              status: event.status
            });
          }
        }
        if (event.message) {
          const acked = toAckedWidgetItem(event.message);
          setMessages((prev) => mergeWidgetMessages(prev, [acked]));
          if (acked.sequenceNo > lastSeenSeqRef.current) {
            lastSeenSeqRef.current = acked.sequenceNo;
          }
        }
      },
      onStateChange: (nextState) => {
        setWsState(nextState);
      },
      onReconnected: () => {
        void syncIncrementalBackfill('WS tự động kết nối lại');
      }
    });

    stompHandleRef.current = handle;
    return () => {
      handle.disconnect();
      stompHandleRef.current = null;
    };
  }, [
    apiClient.mode,
    bootstrapSession,
    conversationId,
    sessionExpired,
    sessionToken,
    stompConnect,
    syncIncrementalBackfill
  ]);

  useEffect(() => {
    if (stompHandleRef.current?.setSimulatedDisconnected) {
      stompHandleRef.current.setSimulatedDisconnected(
        faultConfig.simulateWsDisconnected
      );
    }
  }, [faultConfig.simulateWsDisconnected]);

  const dispatchSend = useCallback(
    async (
      rawText: string,
      explicitClientMessageId?: string,
      isRetry = false,
      isIdempotencyProbe = false
    ): Promise<void> => {
      if (!conversationId || !sessionToken || sessionExpired) {
        return;
      }

      const trimmed = rawText.trim();
      if (!isRetry && !isIdempotencyProbe) {
        if (trimmed.length === 0) {
          setInputError('Vui lòng nhập nội dung tin nhắn (1–1000 ký tự).');
          return;
        }
        if (trimmed.length > MAX_MESSAGE_LENGTH) {
          setInputError(
            `Tin nhắn vượt quá giới hạn ${MAX_MESSAGE_LENGTH} ký tự (${trimmed.length}/${MAX_MESSAGE_LENGTH}).`
          );
          return;
        }
      }

      setInputError(null);
      setBannerError(null);
      if (!isIdempotencyProbe) {
        setSyncNotice(null);
      }

      const clientMessageId = explicitClientMessageId || generateClientMessageId();
      const tempMessageId = `temp:${clientMessageId}`;

      if (!isIdempotencyProbe) {
        const optimisticBubble: WidgetMessageItem = {
          messageId: tempMessageId,
          conversationId,
          sequenceNo: Number.MAX_SAFE_INTEGER,
          clientMessageId,
          senderType: 'CUSTOMER',
          senderName: 'Bạn',
          content: trimmed,
          createdAt: new Date().toISOString(),
          suggestedProducts: [],
          quickReplies: [],
          deliveryStatus: 'pending'
        };
        setMessages((prev) => mergeWidgetMessages(prev, [optimisticBubble]));
        if (!isRetry && rawText === draftTextRef.current) {
          setDraftText('');
        }
      }

      try {
        const res = await apiClient.sendMessage(conversationId, sessionToken, {
          clientMessageId,
          content: trimmed
        });

        const ackedCustomer: WidgetMessageItem = {
          messageId: res.messageId,
          conversationId: res.conversationId || conversationId,
          sequenceNo: res.sequenceNo,
          clientMessageId: res.clientMessageId || clientMessageId,
          senderType: res.senderType || 'CUSTOMER',
          senderName: res.senderName || defaultSenderName(res.senderType || 'CUSTOMER'),
          content: res.content && res.content.length > 0 ? res.content : trimmed,
          createdAt: res.createdAt,
          suggestedProducts: res.suggestedProducts || [],
          quickReplies: res.quickReplies || [],
          replyKind: res.replyKind,
          faqTitle: res.faqTitle,
          decision: res.decision,
          deliveryStatus: 'acked'
        };

        const incomingBatch: WidgetMessageItem[] = [ackedCustomer];
        if (res.immediateReply) {
          incomingBatch.push(toAckedWidgetItem(res.immediateReply));
        }

        setMessages((prev) => mergeWidgetMessages(prev, incomingBatch));

        const maxAddedSeq = incomingBatch.reduce(
          (max, item) => (item.sequenceNo > max ? item.sequenceNo : max),
          lastSeenSeqRef.current
        );
        lastSeenSeqRef.current = maxAddedSeq;

        if (res.conversationStatus) {
          setConversationStatus(res.conversationStatus);
          writeStoredGuestSession({
            sessionToken,
            conversationId,
            status: res.conversationStatus
          });
        }

        setLastAttempt({ clientMessageId, content: trimmed });

        if (res.isReplay) {
          setSyncNotice(
            `Idempotency Replay (200 OK): clientMessageId "${clientMessageId}" trả lại tin cũ, không nhân đôi.`
          );
        } else if (res.mlFallbackError) {
          notifyError(res.mlFallbackError);
        }
      } catch (err) {
        if (!(err instanceof ApiException)) {
          return;
        }

        const safePayload = sanitizeSafeErrorForDisplay(err.payload);
        const code = safePayload.code;

        if (code === 'VALIDATION_ERROR') {
          setInputError(safePayload.message);
          setMessages((prev) => prev.filter((m) => m.messageId !== tempMessageId));
          return;
        }

        if (code === 'FORBIDDEN') {
          setMessages((prev) => prev.filter((m) => m.messageId !== tempMessageId));
          notifyError(safePayload);
          return;
        }

        if (!isIdempotencyProbe) {
          setMessages((prev) =>
            prev.map((m) =>
              m.messageId === tempMessageId
                ? Object.assign({}, m, {
                    deliveryStatus: 'failed' as const,
                    errorCode: code,
                    errorMessage: safePayload.message
                  })
                : m
            )
          );
        }

        if (code === 'SESSION_EXPIRED') {
          handleSessionExpired(safePayload);
          return;
        }

        notifyError(safePayload);

        if (code === 'CONFLICT') {
          void syncIncrementalBackfill('Đồng bộ lại sau 409 CONFLICT');
        }
      }
    },
    [
      apiClient,
      conversationId,
      handleSessionExpired,
      notifyError,
      sessionExpired,
      sessionToken,
      syncIncrementalBackfill
    ]
  );

  useEffect(() => {
    if (
      !pendingPrompt ||
      pendingPrompt.id === lastConsumedPromptIdRef.current ||
      isLoadingSession ||
      !conversationId ||
      !sessionToken ||
      sessionExpired
    ) {
      return;
    }
    lastConsumedPromptIdRef.current = pendingPrompt.id;
    setIsCollapsed(false);
    void dispatchSend(pendingPrompt.text);
    if (onPendingPromptConsumed) {
      onPendingPromptConsumed(pendingPrompt.id);
    }
  }, [
    conversationId,
    dispatchSend,
    isLoadingSession,
    onPendingPromptConsumed,
    pendingPrompt,
    sessionExpired,
    sessionToken
  ]);

  useEffect(() => {
    if (
      !qaAction ||
      qaAction.id === lastConsumedQaActionIdRef.current ||
      !lastAttempt ||
      sessionExpired
    ) {
      return;
    }
    lastConsumedQaActionIdRef.current = qaAction.id;
    const textToSend =
      qaAction.type === 'CONFLICT'
        ? `${lastAttempt.content} [nội dung khác]`
        : lastAttempt.content;
    void dispatchSend(textToSend, lastAttempt.clientMessageId, false, true);
    if (onQaActionConsumed) {
      onQaActionConsumed(qaAction.id);
    }
  }, [dispatchSend, lastAttempt, onQaActionConsumed, qaAction, sessionExpired]);

  const handleFormSubmit = (e: React.FormEvent<HTMLFormElement>): void => {
    e.preventDefault();
    void dispatchSend(draftText);
  };

  const handleRetryMessage = (failedItem: WidgetMessageItem): void => {
    if (!failedItem.clientMessageId) {
      return;
    }
    void dispatchSend(failedItem.content, failedItem.clientMessageId, true, false);
  };

  const handleRequestHandoff = async (): Promise<void> => {
    if (!conversationId || !sessionToken || sessionExpired) {
      return;
    }
    setBannerError(null);
    try {
      const updated = await apiClient.requestHandoff(
        conversationId,
        sessionToken,
        'Khách hàng bấm nút Gặp nhân viên tư vấn trên Widget'
      );
      setConversationStatus(updated.status);
      writeStoredGuestSession({
        sessionToken,
        conversationId,
        status: updated.status
      });
      setSyncNotice('Đã chuyển cuộc hội thoại sang hàng đợi nhân viên tư vấn.');
    } catch (err) {
      if (err instanceof ApiException) {
        if (err.payload.code === 'SESSION_EXPIRED') {
          handleSessionExpired(err.payload);
        } else {
          notifyError(err.payload);
        }
      }
    }
  };

  const handleStartNewSessionClick = async (): Promise<void> => {
    clearStoredGuestSession();
    await startFreshSession();
    setSyncNotice('Đã khởi tạo phiên hội thoại mới (lịch sử phiên cũ đã được tách sạch).');
  };

  const handleToggleCollapse = (): void => {
    setIsCollapsed((prev) => {
      const next = !prev;
      if (!next) {
        setTimeout(() => {
          inputRef.current?.focus();
        }, 0);
      }
      return next;
    });
  };

  const handleSectionKeyDown = (e: React.KeyboardEvent<HTMLElement>): void => {
    if (e.key === 'Escape' && !isCollapsed) {
      e.stopPropagation();
      setIsCollapsed(true);
      collapseBtnRef.current?.focus();
    }
  };

  const renderSuggestedProductCard = (
    product: SuggestedProductDto,
    index: number
  ): React.ReactElement => {
    const rawSku = (product.sku || product.code || '').trim();
    const displaySku = rawSku || 'Chưa rõ mã';
    const displayName = (product.name || '').trim() || 'Sản phẩm chưa cập nhật tên';
    const rawPrice = product.price ?? product.priceVnd;
    const hasValidPrice =
      typeof rawPrice === 'number' && Number.isFinite(rawPrice) && rawPrice >= 0;
    const hasValidStock =
      typeof product.stockQty === 'number' &&
      Number.isFinite(product.stockQty) &&
      product.stockQty >= 0;
    const sizes = product.attributes?.sizes ?? product.sizes ?? [];
    const colors = product.attributes?.colors ?? product.colors ?? [];
    const cardKey = product.id || rawSku || `suggested_${index}`;

    return (
      <div
        key={cardKey}
        className="product-card"
        data-testid={`suggested-product-${rawSku || index}`}
      >
        <div className="product-card-header">
          <span className="product-code">
            <ShoppingBag size={13} aria-hidden="true" /> {displaySku}
          </span>
          <span className="product-price">
            {hasValidPrice
              ? `${(rawPrice as number).toLocaleString('vi-VN')}đ`
              : 'Chưa có dữ liệu giá'}
          </span>
        </div>
        <div className="product-name">
          {displayName}{' '}
          {product.isActive === false && (
            <span className="pill pill-inactive">Ngừng bán</span>
          )}
        </div>
        <div className="product-meta">
          <span>Size: {sizes.length > 0 ? sizes.join(', ') : 'Đang cập nhật'}</span>
          <span>Màu: {colors.length > 0 ? colors.join(', ') : 'Đang cập nhật'}</span>
          <span>
            Tồn kho:{' '}
            {hasValidStock
              ? product.stockQty === 0
                ? 'Hết hàng (0)'
                : `Còn ${product.stockQty}`
              : 'Chưa có dữ liệu tồn kho'}
          </span>
        </div>
        {rawSku.length > 0 && product.isActive !== false && (
          <button
            type="button"
            className="btn-link-xs"
            disabled={sessionExpired || conversationStatus === 'CLOSED'}
            onClick={() => {
              void dispatchSend(`Xem chi tiết ${rawSku}`);
            }}
          >
            Hỏi chi tiết {rawSku}
          </button>
        )}
      </div>
    );
  };

  const renderMessageBody = (msg: WidgetMessageItem): React.ReactElement => {
    const trimmed = (msg.content || '').trim();
    const hasProducts = Boolean(msg.suggestedProducts && msg.suggestedProducts.length > 0);
    const hasQuickReplies = Boolean(msg.quickReplies && msg.quickReplies.length > 0);

    if (
      msg.senderType === 'BOT' &&
      trimmed.length === 0 &&
      !hasProducts &&
      !hasQuickReplies
    ) {
      return (
        <div className="bot-safe-fallback" data-testid="bot-safe-fallback">
          Hiện chưa đủ dữ liệu xác thực để trả lời câu hỏi này. Bạn có thể bấm
          &quot;Gặp nhân viên&quot; để được hỗ trợ trực tiếp.
        </div>
      );
    }

    const faqInfo = parseFaqContent(msg);
    if (faqInfo) {
      return (
        <div className="bot-faq-card" data-testid="bot-faq-answer">
          <div className="bot-faq-badge">
            <HelpCircle size={13} aria-hidden="true" /> Chính sách / FAQ: {faqInfo.title}
          </div>
          <div className="msg-content">{faqInfo.body}</div>
        </div>
      );
    }

    return <div className="msg-content">{msg.content}</div>;
  };

  const isOverLimit = draftText.length > MAX_MESSAGE_LENGTH;
  const currentSeqDisplay = lastSeenSeqRef.current;
  const isWsDisconnected =
    wsState === 'DISCONNECTED' ||
    wsState === 'RECONNECTING' ||
    faultConfig.simulateWsDisconnected;

  return (
    <section
      aria-label="Hộp thoại Chat Khách hàng"
      className={`panel widget-panel ${isCollapsed ? 'widget-collapsed' : ''}`}
      onKeyDown={handleSectionKeyDown}
    >
      <header className="panel-header widget-header">
        <div className="header-title-row">
          <div className="header-icon-title">
            <MessageSquare size={18} aria-hidden="true" />
            <div>
              <h2>Chat Widget Khách hàng (widget-web)</h2>
              <div className="sub-meta">
                Mode: <code>{apiClient.mode.toUpperCase()}</code> | Phiên:{' '}
                <code>{conversationId || 'chưa có'}</code> | seq:{' '}
                <code>#{currentSeqDisplay}</code>
              </div>
            </div>
          </div>
          <div className="header-badges">
            <span className={`state-badge state-${conversationStatus.toLowerCase()}`}>
              {formatStateLabel(conversationStatus)}
            </span>
            <span
              data-testid="ws-status-badge"
              className={`ws-badge ${
                wsState === 'RECONNECTING'
                  ? 'ws-reconnecting'
                  : isWsDisconnected
                    ? 'ws-offline'
                    : 'ws-online'
              }`}
            >
              {wsState === 'RECONNECTING' ? (
                <>
                  <WifiOff size={13} aria-hidden="true" /> WS RECONNECTING
                </>
              ) : isWsDisconnected ? (
                <>
                  <WifiOff size={13} aria-hidden="true" /> WS DISCONNECTED
                </>
              ) : (
                <>
                  <Wifi size={13} aria-hidden="true" /> WS CONNECTED
                </>
              )}
            </span>
            <button
              ref={collapseBtnRef}
              type="button"
              className="btn-secondary-xs"
              data-testid="widget-collapse-btn"
              aria-expanded={!isCollapsed}
              aria-label={isCollapsed ? 'Mở rộng khung chat' : 'Thu gọn khung chat'}
              onClick={handleToggleCollapse}
            >
              {isCollapsed ? (
                <Maximize2 size={12} aria-hidden="true" />
              ) : (
                <Minimize2 size={12} aria-hidden="true" />
              )}
            </button>
          </div>
        </div>
        {!isCollapsed && (
          <div className="header-actions-row">
            <span className="token-note">
              Auth: <code>Authorization: Guest &lt;token&gt;</code> (lưu{' '}
              <code>sessionStorage</code>)
            </span>
            <div className="btn-group">
              <button
                type="button"
                className="btn-secondary-xs"
                aria-label="Đồng bộ bổ sung tin nhắn bằng afterSeq"
                onClick={() => {
                  void syncIncrementalBackfill('Đồng bộ thủ công');
                }}
                disabled={!conversationId || sessionExpired}
              >
                <RefreshCw size={12} aria-hidden="true" /> Đồng bộ afterSeq
              </button>
              <button
                type="button"
                className="btn-secondary-xs"
                aria-label="Khởi tạo cuộc hội thoại mới"
                onClick={() => {
                  void handleStartNewSessionClick();
                }}
              >
                <PlusCircle size={12} aria-hidden="true" /> Hội thoại mới
              </button>
            </div>
          </div>
        )}
      </header>

      {isCollapsed ? (
        <div className="widget-collapsed-notice">
          Khung chat đang thu gọn. Bấm nút mở rộng ở góc trên phải để tiếp tục trò chuyện.
        </div>
      ) : (
        <>
          {isWsDisconnected && (
            <div
              className="alert-banner alert-warning"
              role="status"
              aria-live="polite"
              data-testid="ws-disconnected-banner"
            >
              <WifiOff size={15} aria-hidden="true" />
              <span>
                <strong>[WS_DISCONNECTED]</strong> Mất kết nối STOMP (
                <code>/ws/chat</code>). Hệ thống đang tự kết nối lại theo backoff; tin
                nhắn vẫn gửi qua REST và sẽ tự bù bằng <code>afterSeq</code> khi nối lại.
              </span>
            </div>
          )}

          {syncNotice && (
            <div
              className="alert-banner alert-success"
              role="status"
              aria-live="polite"
            >
              <CheckCircle2 size={15} aria-hidden="true" />
              <span>{syncNotice}</span>
            </div>
          )}

          {bannerError && (
            <div
              className="alert-banner alert-error"
              role="alert"
              aria-live="polite"
            >
              <AlertTriangle size={15} aria-hidden="true" />
              <div className="banner-error-body">
                <div>
                  <strong>[{bannerError.code}]</strong> {bannerError.message}{' '}
                  <span className="req-id">(reqId: {bannerError.requestId})</span>
                </div>
                {(sessionExpired || bannerError.code === 'NOT_FOUND') && (
                  <button
                    type="button"
                    className="btn-new-session"
                    onClick={() => {
                      void handleStartNewSessionClick();
                    }}
                  >
                    <PlusCircle size={13} aria-hidden="true" /> Bắt đầu phiên mới
                  </button>
                )}
                {bannerError.code === 'ML_UNAVAILABLE' && (
                  <div
                    className="ml-fallback-actions"
                    data-testid="ml-unavailable-fallback"
                  >
                    <span>Tin nhắn của bạn vẫn được giữ an toàn, không bị mất.</span>
                    {conversationStatus === 'BOT_ACTIVE' && !sessionExpired ? (
                      <button
                        type="button"
                        className="btn-handoff"
                        data-testid="btn-fallback-handoff"
                        onClick={() => {
                          void handleRequestHandoff();
                        }}
                      >
                        <Headset size={13} aria-hidden="true" /> Chuyển nhân viên hỗ trợ
                      </button>
                    ) : conversationStatus === 'WAITING_AGENT' ? (
                      <span className="ml-fallback-waiting">
                        Hội thoại đã được đưa vào hàng đợi nhân viên tư vấn.
                      </span>
                    ) : null}
                  </div>
                )}
              </div>
            </div>
          )}

          <div
            className="messages-container"
            role="log"
            aria-live="polite"
            aria-relevant="additions text"
            aria-label="Danh sách tin nhắn hội thoại"
            data-testid="chat-messages-log"
          >
            {isLoadingSession ? (
              <div className="empty-state">Đang khởi tạo phiên khách hàng...</div>
            ) : messages.length === 0 ? (
              <div className="empty-state">
                Chưa có tin nhắn nào. Hãy nhập câu hỏi hoặc bấm hỏi từ Danh mục sản phẩm.
              </div>
            ) : (
              messages.map((msg) => {
                const isRetryable =
                  msg.deliveryStatus === 'failed' &&
                  !sessionExpired &&
                  conversationStatus !== 'CLOSED' &&
                  msg.errorCode !== 'SESSION_EXPIRED' &&
                  msg.errorCode !== 'NOT_FOUND' &&
                  Boolean(msg.clientMessageId);

                const isClarify =
                  msg.decision === 'CLARIFY' || msg.replyKind === 'CLARIFY';

                return (
                  <div
                    key={msg.messageId}
                    data-testid="chat-message"
                    data-seq={msg.sequenceNo}
                    data-status={msg.deliveryStatus}
                    className={`msg-row msg-${msg.senderType.toLowerCase()} msg-delivery-${msg.deliveryStatus}`}
                  >
                    <div className="msg-bubble">
                      <div className="msg-meta">
                        <span className="msg-sender">
                          {msg.senderName || defaultSenderName(msg.senderType)}
                        </span>
                        <span className="msg-seq">
                          {msg.deliveryStatus === 'acked'
                            ? `seq #${msg.sequenceNo}`
                            : 'chờ cấp seq'}{' '}
                          • {new Date(msg.createdAt).toLocaleTimeString('vi-VN')}
                        </span>
                      </div>

                      {renderMessageBody(msg)}

                      {msg.senderType === 'CUSTOMER' && (
                        <div className="delivery-status-row">
                          {msg.deliveryStatus === 'pending' && (
                            <span className="delivery-pill delivery-pending">
                              <Clock size={11} aria-hidden="true" /> Đang gửi
                            </span>
                          )}
                          {msg.deliveryStatus === 'acked' && (
                            <span className="delivery-pill delivery-acked">
                              <CheckCircle2 size={11} aria-hidden="true" /> Đã gửi
                            </span>
                          )}
                          {msg.deliveryStatus === 'failed' && (
                            <span className="delivery-pill delivery-failed">
                              <AlertTriangle size={11} aria-hidden="true" /> Gửi thất bại
                            </span>
                          )}
                          {isRetryable && (
                            <button
                              type="button"
                              className="btn-retry-xs"
                              onClick={() => handleRetryMessage(msg)}
                            >
                              <RotateCcw size={11} aria-hidden="true" /> Thử lại
                            </button>
                          )}
                        </div>
                      )}

                      {msg.suggestedProducts && msg.suggestedProducts.length > 0 && (
                        <div
                          className="suggested-products-grid"
                          data-testid="bot-suggested-products"
                        >
                          {msg.suggestedProducts.map(renderSuggestedProductCard)}
                        </div>
                      )}

                      {msg.quickReplies && msg.quickReplies.length > 0 && (
                        <div
                          className="quick-replies-section"
                          data-testid="bot-quick-replies"
                        >
                          {isClarify && (
                            <div className="clarify-hint" data-testid="bot-clarify-hint">
                              Cần làm rõ thêm — chọn nhanh gợi ý bên dưới:
                            </div>
                          )}
                          <div className="quick-replies-wrap">
                            {msg.quickReplies.map((qr) => (
                              <button
                                key={qr}
                                type="button"
                                data-testid="quick-reply-btn"
                                className="quick-reply-chip"
                                disabled={
                                  sessionExpired || conversationStatus === 'CLOSED'
                                }
                                onClick={() => {
                                  void dispatchSend(qr);
                                }}
                              >
                                {qr}
                              </button>
                            ))}
                          </div>
                        </div>
                      )}
                    </div>
                  </div>
                );
              })
            )}
            <div ref={messagesEndRef} />
          </div>

          <div className="composer-wrapper">
            {inputError && (
              <div
                className="input-inline-error"
                role="alert"
                aria-live="polite"
                data-testid="input-validation-error"
              >
                <AlertTriangle size={13} aria-hidden="true" /> {inputError}
              </div>
            )}
            <form className="chat-composer" onSubmit={handleFormSubmit}>
              <input
                ref={inputRef}
                type="text"
                aria-label="Nội dung tin nhắn"
                className={`chat-input ${
                  inputError || isOverLimit ? 'chat-input-invalid' : ''
                }`}
                placeholder={
                  sessionExpired
                    ? 'Phiên đã hết hạn — bấm "Bắt đầu phiên mới" để tiếp tục'
                    : conversationStatus === 'CLOSED'
                      ? 'Hội thoại đã CLOSED — bấm "Hội thoại mới" để tạo phiên khác'
                      : 'Nhập câu hỏi rồi nhấn Enter (VD: Tìm áo thun đen size L dưới 300k)...'
                }
                value={draftText}
                onChange={(e) => {
                  setDraftText(e.target.value);
                  if (inputError) {
                    setInputError(null);
                  }
                }}
                disabled={isLoadingSession || sessionExpired}
              />
              <span
                data-testid="char-counter"
                className={`char-counter ${isOverLimit ? 'char-counter-over' : ''}`}
              >
                {draftText.length}/{MAX_MESSAGE_LENGTH}
              </span>
              <button
                type="submit"
                className="btn-primary"
                aria-label="Gửi tin nhắn"
                disabled={isLoadingSession || sessionExpired}
              >
                <Send size={15} aria-hidden="true" /> Gửi
              </button>
              <button
                type="button"
                className="btn-handoff"
                aria-label="Yêu cầu gặp nhân viên tư vấn"
                disabled={
                  isLoadingSession ||
                  sessionExpired ||
                  !conversationId ||
                  conversationStatus === 'CLOSED' ||
                  conversationStatus === 'WAITING_AGENT' ||
                  conversationStatus === 'AGENT_ACTIVE'
                }
                onClick={() => {
                  void handleRequestHandoff();
                }}
              >
                <Headset size={15} aria-hidden="true" /> Gặp nhân viên
              </button>
            </form>
          </div>
        </>
      )}
    </section>
  );
};
```

---

### D.5. File `frontend/src/components/admin/AdminDashboard.tsx` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/components/admin/AdminDashboard.tsx` bằng khối code dưới đây (đủ 8 mã lỗi Mục 8.4, tự đăng xuất khi `401 SESSION_EXPIRED`, A11y `aria-live="polite"`).**

```typescript
import React, { useCallback, useState } from 'react';
import {
  AlertTriangle,
  Check,
  HelpCircle,
  Lock,
  LogOut,
  Package,
  RefreshCw,
  RotateCcw,
  Send,
  ShieldAlert,
  Users,
  Wifi,
  WifiOff,
  XCircle
} from 'lucide-react';
import type {
  ApiErrorResponse,
  ConversationState,
  IntentLabel,
  IntentPredictionDto,
  StaffAuthSession
} from '../../types/contracts';
import { ApiException } from '../../types/contracts';
import {
  type StaffApiClient,
  clearStoredStaffSession,
  readStoredStaffSession,
  staffApiClient,
  writeStoredStaffSession
} from '../../services/staffApiClient';
import type {
  StompConnectionHandle,
  StompSubscribeOptions
} from '../../services/stompClient';
import { useStaffQueue } from '../../hooks/useStaffQueue';
import { useAdminCatalog } from '../../hooks/useAdminCatalog';
import { AdminLogin } from './AdminLogin';
import { ProductManager } from './ProductManager';
import { FaqManager } from './FaqManager';

export interface AdminDashboardProps {
  syncRevision: number;
  staffClient?: StaffApiClient;
  stompConnect?: (options: StompSubscribeOptions) => StompConnectionHandle;
  initialSession?: StaffAuthSession | null;
}

type AdminTab = 'QUEUE' | 'PRODUCTS' | 'FAQS';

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

export const AdminDashboard: React.FC<AdminDashboardProps> = ({
  syncRevision,
  staffClient = staffApiClient,
  stompConnect,
  initialSession
}) => {
  const [session, setSession] = useState<StaffAuthSession | null>(() =>
    initialSession !== undefined ? initialSession : readStoredStaffSession()
  );
  const [loginError, setLoginError] = useState<ApiErrorResponse | null>(null);
  const [isLoggingIn, setIsLoggingIn] = useState<boolean>(false);
  const [activeTab, setActiveTab] = useState<AdminTab>('QUEUE');
  const [staffReplyText, setStaffReplyText] = useState<string>('');

  const handleSessionExpired = useCallback((err: ApiErrorResponse): void => {
    clearStoredStaffSession();
    setSession(null);
    setActiveTab('QUEUE');
    setLoginError(err);
  }, []);

  const queue = useStaffQueue({
    session,
    staffClient,
    stompConnect,
    syncRevision,
    onSessionExpired: handleSessionExpired
  });

  const catalog = useAdminCatalog({
    session,
    staffClient,
    syncRevision,
    onSessionExpired: handleSessionExpired
  });

  const handleLogin = async (email: string, password: string): Promise<void> => {
    setLoginError(null);
    setIsLoggingIn(true);
    try {
      const created = await staffClient.login({ email, password });
      writeStoredStaffSession(created);
      setSession(created);
      setActiveTab('QUEUE');
    } catch (err) {
      if (err instanceof ApiException) {
        setLoginError(err.payload);
      } else {
        setLoginError({
          code: 'ML_UNAVAILABLE',
          message: 'Không thể kết nối máy chủ đăng nhập.',
          requestId: `req_login_${Date.now()}`
        });
      }
    } finally {
      setIsLoggingIn(false);
    }
  };

  const handleLogout = (): void => {
    clearStoredStaffSession();
    setSession(null);
    setActiveTab('QUEUE');
    setLoginError(null);
    queue.clearFeedback();
    catalog.clearFeedback();
  };

  if (!session) {
    return (
      <AdminLogin
        mode={staffClient.mode}
        onLogin={handleLogin}
        isSubmitting={isLoggingIn}
        error={loginError}
      />
    );
  }

  const isAdmin = session.user.role === 'ADMIN';
  const activeError = activeTab === 'QUEUE' ? queue.error : catalog.error;
  const activeNotice = activeTab === 'QUEUE' ? queue.notice : catalog.notice;
  const isStaffWsOffline =
    queue.wsState === 'DISCONNECTED' || queue.wsState === 'RECONNECTING';

  const latestPrediction: IntentPredictionDto | null = (() => {
    for (let idx = queue.convMessages.length - 1; idx >= 0; idx -= 1) {
      if (queue.convMessages[idx].prediction !== null) {
        return queue.convMessages[idx].prediction;
      }
    }
    return null;
  })();

  const handleSendReplySubmit = async (
    e: React.FormEvent<HTMLFormElement>
  ): Promise<void> => {
    e.preventDefault();
    const ok = await queue.sendReply(staffReplyText);
    if (ok) {
      setStaffReplyText('');
    }
  };

  return (
    <section
      aria-label="Bảng điều khiển Nhân viên và Quản trị"
      className="panel admin-panel"
    >
      <header className="panel-header admin-header">
        <div className="header-title-row">
          <div>
            <h2>Staff / Admin Console (admin-web)</h2>
            <div className="sub-meta">
              Tài khoản: <strong>{session.user.fullName}</strong> (
              <code>{session.user.email}</code>) | Quyền:{' '}
              <span
                className={`pill ${isAdmin ? 'pill-active' : 'pill-warning'}`}
                data-testid="staff-role-badge"
              >
                {session.user.role}
              </span>
            </div>
          </div>

          <div className="btn-group">
            <span
              data-testid="staff-ws-badge"
              className={`ws-badge ${
                queue.wsState === 'CONNECTED'
                  ? 'ws-online'
                  : queue.wsState === 'RECONNECTING' || queue.wsState === 'CONNECTING'
                    ? 'ws-reconnecting'
                    : 'ws-offline'
              }`}
            >
              {queue.wsState === 'CONNECTED' ? (
                <>
                  <Wifi size={12} aria-hidden="true" /> STOMP CONNECTED
                </>
              ) : (
                <>
                  <WifiOff size={12} aria-hidden="true" /> STOMP {queue.wsState}
                </>
              )}
            </span>

            <button
              type="button"
              className="btn-secondary-xs"
              onClick={() => {
                void queue.reloadQueue();
                if (isAdmin) {
                  void catalog.reloadCatalog();
                }
              }}
            >
              <RefreshCw size={12} aria-hidden="true" /> Làm mới
            </button>

            <button
              type="button"
              className="btn-danger-xs"
              data-testid="staff-logout-btn"
              onClick={handleLogout}
            >
              <LogOut size={12} aria-hidden="true" /> Đăng xuất
            </button>
          </div>
        </div>

        <nav aria-label="Điều hướng tab quản trị" className="admin-tabs">
          <button
            type="button"
            data-testid="admin-tab-queue"
            className={`tab-btn ${activeTab === 'QUEUE' ? 'active' : ''}`}
            onClick={() => {
              setActiveTab('QUEUE');
              catalog.clearFeedback();
            }}
          >
            <Users size={15} aria-hidden="true" /> Hàng đợi &amp; Chat (
            {queue.conversations.length})
          </button>

          {isAdmin ? (
            <>
              <button
                type="button"
                data-testid="admin-tab-products"
                className={`tab-btn ${activeTab === 'PRODUCTS' ? 'active' : ''}`}
                onClick={() => {
                  setActiveTab('PRODUCTS');
                  queue.clearFeedback();
                }}
              >
                <Package size={15} aria-hidden="true" /> Sản phẩm (
                {catalog.products.length})
              </button>
              <button
                type="button"
                data-testid="admin-tab-faqs"
                className={`tab-btn ${activeTab === 'FAQS' ? 'active' : ''}`}
                onClick={() => {
                  setActiveTab('FAQS');
                  queue.clearFeedback();
                }}
              >
                <HelpCircle size={15} aria-hidden="true" /> FAQ ({catalog.faqs.length})
              </button>
            </>
          ) : (
            <span className="rbac-staff-note" data-testid="staff-rbac-notice">
              <Lock size={13} aria-hidden="true" /> Vai trò STAFF chỉ truy cập Hàng đợi
              &amp; Chat (CRUD Sản phẩm/FAQ yêu cầu ADMIN — 403 FORBIDDEN).
            </span>
          )}
        </nav>
      </header>

      {isStaffWsOffline && (
        <div
          className="alert-banner alert-warning"
          role="status"
          aria-live="polite"
          data-testid="staff-ws-disconnected-banner"
        >
          <WifiOff size={15} aria-hidden="true" />
          <span>
            <strong>[WS_DISCONNECTED]</strong> Mất kết nối STOMP của nhân viên. Hàng đợi
            sẽ tự động đồng bộ lại khi kết nối phục hồi hoặc bấm &quot;Làm mới&quot;.
          </span>
        </div>
      )}

      {activeError && (
        <div
          className="alert-banner alert-error"
          role="alert"
          aria-live="polite"
          data-testid="admin-error-banner"
        >
          <ShieldAlert size={16} aria-hidden="true" />
          <div>
            <strong>[{activeError.code}]</strong> {activeError.message}{' '}
            <span className="req-id">(reqId: {activeError.requestId})</span>
          </div>
        </div>
      )}

      {activeNotice && (
        <div
          className="alert-banner alert-success"
          role="status"
          aria-live="polite"
          data-testid="admin-success-banner"
        >
          <Check size={15} aria-hidden="true" />
          <span>{activeNotice}</span>
        </div>
      )}

      {activeTab === 'QUEUE' && (
        <div className="queue-layout">
          <aside aria-label="Danh sách hàng đợi hội thoại" className="queue-sidebar">
            <div className="filter-pills">
              {(
                ['ALL', 'WAITING_AGENT', 'AGENT_ACTIVE', 'BOT_ACTIVE', 'CLOSED'] as const
              ).map((st: ConversationState | 'ALL') => (
                <button
                  key={st}
                  type="button"
                  className={`filter-chip ${queue.stateFilter === st ? 'active' : ''}`}
                  onClick={() => queue.setStateFilter(st)}
                >
                  {st}
                </button>
              ))}
            </div>
            <div className="queue-list" data-testid="staff-queue-list">
              {queue.conversations.map((c) => (
                <button
                  key={c.id}
                  type="button"
                  data-testid={`queue-item-${c.id}`}
                  className={`queue-item ${
                    queue.selectedConvId === c.id ? 'selected' : ''
                  }`}
                  onClick={() => {
                    void queue.selectConversation(c.id);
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
                    <span>
                      seq #{c.lastSeq}
                      {c.assignedStaffName ? ` • ${c.assignedStaffName}` : ''}
                    </span>
                    {c.unreadForStaff > 0 && (
                      <span className="unread-pill">{c.unreadForStaff} mới</span>
                    )}
                  </div>
                </button>
              ))}
            </div>
          </aside>

          <div className="queue-detail">
            {queue.convDetail ? (
              <>
                <div className="detail-toolbar">
                  <div>
                    <strong>{queue.convDetail.id}</strong> — Phụ trách:{' '}
                    <code data-testid="assigned-staff-name">
                      {queue.convDetail.assignedStaffName || 'Chưa gán'}
                    </code>
                  </div>
                  <div className="btn-group">
                    <button
                      type="button"
                      className="btn-claim"
                      data-testid="btn-claim-conversation"
                      disabled={queue.convDetail.state === 'CLOSED'}
                      onClick={() => {
                        void queue.claimSelected();
                      }}
                    >
                      <Check size={14} aria-hidden="true" /> Nhận xử lý (Claim)
                    </button>
                    <button
                      type="button"
                      className="btn-secondary-xs"
                      data-testid="btn-return-to-bot"
                      disabled={queue.convDetail.state === 'CLOSED'}
                      onClick={() => {
                        void queue.returnToBot();
                      }}
                    >
                      <RotateCcw size={14} aria-hidden="true" /> Trả về Bot
                    </button>
                    <button
                      type="button"
                      className="btn-danger-xs"
                      data-testid="btn-close-conversation"
                      disabled={queue.convDetail.state === 'CLOSED'}
                      onClick={() => {
                        void queue.closeSelected();
                      }}
                    >
                      <XCircle size={14} aria-hidden="true" /> Đóng hội thoại
                    </button>
                  </div>
                </div>

                <div className="detail-body-split">
                  <div className="staff-chat-column">
                    <div
                      className="staff-messages-box"
                      role="log"
                      aria-live="polite"
                      aria-label="Tin nhắn trong hội thoại đang chọn"
                    >
                      {queue.convMessages.map((m) => (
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

                    {queue.replyValidationError && (
                      <div
                        className="input-inline-error"
                        role="alert"
                        aria-live="polite"
                        data-testid="staff-reply-error"
                      >
                        <AlertTriangle size={13} aria-hidden="true" />{' '}
                        {queue.replyValidationError}
                      </div>
                    )}

                    <form
                      className="staff-reply-form"
                      onSubmit={(e) => {
                        void handleSendReplySubmit(e);
                      }}
                    >
                      <input
                        type="text"
                        aria-label="Nội dung phản hồi của nhân viên"
                        data-testid="staff-reply-input"
                        placeholder={
                          queue.convDetail.state === 'AGENT_ACTIVE'
                            ? 'Nhập tin nhắn Staff gửi khách hàng rồi nhấn Enter...'
                            : 'Bấm "Nhận xử lý (Claim)" trước khi nhắn cho khách'
                        }
                        value={staffReplyText}
                        onChange={(e) => {
                          setStaffReplyText(e.target.value);
                          if (queue.replyValidationError) {
                            queue.clearReplyValidationError();
                          }
                        }}
                        disabled={queue.convDetail.state === 'CLOSED'}
                      />
                      <button
                        type="submit"
                        className="btn-primary"
                        data-testid="staff-reply-submit"
                        disabled={queue.convDetail.state === 'CLOSED'}
                      >
                        <Send size={14} aria-hidden="true" /> Gửi Staff
                      </button>
                    </form>
                  </div>

                  <aside
                    aria-label="Chi tiết phân loại AI và lịch sử bàn giao"
                    className="inspector-column"
                  >
                    <h4>AI Prediction &amp; Extracted Slots</h4>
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

                    <h4>Handoff Events Audit ({queue.handoffEvents.length})</h4>
                    <div className="audit-list">
                      {queue.handoffEvents.length === 0 ? (
                        <div className="empty-mini">Chưa có sự kiện chuyển tiếp.</div>
                      ) : (
                        queue.handoffEvents.map((ev) => (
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
        <ProductManager
          products={catalog.products}
          isAdmin={isAdmin}
          onSave={catalog.saveProduct}
          onToggleActive={catalog.toggleProductActive}
        />
      )}

      {activeTab === 'FAQS' && (
        <FaqManager
          faqs={catalog.faqs}
          isAdmin={isAdmin}
          onSave={catalog.saveFaq}
          onToggleActive={catalog.toggleFaqActive}
        />
      )}
    </section>
  );
};
```

---

### D.6. File `frontend/src/components/admin/ProductManager.tsx` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/components/admin/ProductManager.tsx` bằng khối code dưới đây (thêm validate inline giá âm / tồn âm / SKU rỗng cho `TC-ADM-01`).**

```typescript
import React, { useState } from 'react';
import { AlertTriangle, Edit3, Lock, Plus, Power } from 'lucide-react';
import type {
  ProductCategory,
  ProductDto,
  ProductUpsertRequest
} from '../../types/contracts';

const PRODUCT_CATEGORIES: readonly ProductCategory[] = [
  'ao_thun',
  'so_mi',
  'quan_jeans',
  'ao_khoac',
  'phu_kien'
];

export interface ProductManagerProps {
  products: ProductDto[];
  isAdmin: boolean;
  onSave: (payload: ProductUpsertRequest) => Promise<boolean>;
  onToggleActive: (product: ProductDto) => Promise<void>;
}

export const ProductManager: React.FC<ProductManagerProps> = ({
  products,
  isAdmin,
  onSave,
  onToggleActive
}) => {
  const [editingId, setEditingId] = useState<string | undefined>(undefined);
  const [code, setCode] = useState<string>('');
  const [name, setName] = useState<string>('');
  const [category, setCategory] = useState<ProductCategory>('ao_thun');
  const [price, setPrice] = useState<string>('249000');
  const [sizes, setSizes] = useState<string>('S, M, L, XL');
  const [colors, setColors] = useState<string>('đen, trắng');
  const [material, setMaterial] = useState<string>('100% Cotton');
  const [stock, setStock] = useState<string>('15');
  const [isActive, setIsActive] = useState<boolean>(true);
  const [description, setDescription] = useState<string>('');
  const [formError, setFormError] = useState<string | null>(null);

  if (!isAdmin) {
    return (
      <div
        className="rbac-forbidden-box"
        role="alert"
        aria-live="polite"
        data-testid="product-manager-forbidden"
      >
        <Lock size={18} aria-hidden="true" />
        <div>
          <strong>[403 FORBIDDEN]</strong> Chỉ tài khoản vai trò <code>ADMIN</code> mới
          được phép thêm, sửa hoặc ngừng kinh doanh sản phẩm.
        </div>
      </div>
    );
  }

  const resetForm = (): void => {
    setEditingId(undefined);
    setCode('');
    setName('');
    setCategory('ao_thun');
    setPrice('249000');
    setSizes('S, M, L, XL');
    setColors('đen, trắng');
    setMaterial('100% Cotton');
    setStock('15');
    setIsActive(true);
    setDescription('');
    setFormError(null);
  };

  const handleSelectEdit = (p: ProductDto): void => {
    setEditingId(p.id);
    setCode(p.code);
    setName(p.name);
    setCategory(p.category);
    setPrice(String(p.priceVnd));
    setSizes(p.sizes.join(', '));
    setColors(p.colors.join(', '));
    setMaterial(p.material);
    setStock(String(p.stockQty));
    setIsActive(p.isActive);
    setDescription(p.description);
    setFormError(null);
  };

  const handleSubmit = async (
    e: React.FormEvent<HTMLFormElement>
  ): Promise<void> => {
    e.preventDefault();
    const trimmedCode = code.trim();
    const trimmedName = name.trim();
    const priceNum = Number(price);
    const stockNum = Number(stock);

    if (trimmedCode.length === 0 || trimmedName.length === 0) {
      setFormError(
        'Mã SKU và Tên sản phẩm không được để trống (400 VALIDATION_ERROR).'
      );
      return;
    }
    if (!Number.isFinite(priceNum) || priceNum <= 0) {
      setFormError('Giá sản phẩm phải lớn hơn 0 (400 VALIDATION_ERROR).');
      return;
    }
    if (!Number.isFinite(stockNum) || stockNum < 0) {
      setFormError('Số lượng tồn kho không được âm (400 VALIDATION_ERROR).');
      return;
    }

    setFormError(null);
    const ok = await onSave({
      id: editingId,
      code: trimmedCode,
      name: trimmedName,
      category,
      priceVnd: priceNum,
      sizes: sizes.split(','),
      colors: colors.split(','),
      material,
      stockQty: stockNum,
      isActive,
      description
    });
    if (ok) {
      resetForm();
    }
  };

  return (
    <div className="catalog-layout" data-testid="product-manager">
      <div className="catalog-table-wrap">
        <div className="catalog-head">
          <h3>Danh mục Sản phẩm (Tắt isActive sẽ ẩn khỏi Bot ngay)</h3>
          <button
            type="button"
            className="btn-secondary-xs"
            onClick={resetForm}
          >
            <Plus size={13} aria-hidden="true" /> Tạo SP mới
          </button>
        </div>
        <table className="data-table">
          <thead>
            <tr>
              <th>SKU</th>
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
              <tr key={p.id} data-testid={`product-row-${p.code}`}>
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
                    onClick={() => handleSelectEdit(p)}
                  >
                    <Edit3 size={12} aria-hidden="true" /> Sửa
                  </button>
                  <button
                    type="button"
                    className="btn-secondary-xs"
                    onClick={() => {
                      void onToggleActive(p);
                    }}
                  >
                    <Power size={12} aria-hidden="true" /> {p.isActive ? 'Ẩn' : 'Bật'}
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <form
        className="catalog-form"
        data-testid="product-form"
        onSubmit={(e) => {
          void handleSubmit(e);
        }}
      >
        <h3>
          {editingId ? `Cập nhật SP (${code})` : 'Thêm Sản phẩm mới (ADMIN)'}
        </h3>
        {formError && (
          <div
            className="input-inline-error"
            role="alert"
            aria-live="polite"
            data-testid="product-form-error"
          >
            <AlertTriangle size={13} aria-hidden="true" /> {formError}
          </div>
        )}
        <label>
          Mã SKU:
          <input
            type="text"
            aria-label="Mã SKU"
            value={code}
            onChange={(e) => {
              setCode(e.target.value);
              if (formError) setFormError(null);
            }}
            placeholder="VD: SP025"
          />
        </label>
        <label>
          Tên sản phẩm:
          <input
            type="text"
            aria-label="Tên sản phẩm"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              if (formError) setFormError(null);
            }}
          />
        </label>
        <label>
          Danh mục:
          <select
            aria-label="Danh mục"
            value={category}
            onChange={(e) => setCategory(e.target.value as ProductCategory)}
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
            aria-label="Giá VNĐ"
            value={price}
            onChange={(e) => {
              setPrice(e.target.value);
              if (formError) setFormError(null);
            }}
          />
        </label>
        <label>
          Size (cách nhau dấu phẩy):
          <input
            type="text"
            aria-label="Size sản phẩm"
            value={sizes}
            onChange={(e) => setSizes(e.target.value)}
          />
        </label>
        <label>
          Màu (cách nhau dấu phẩy):
          <input
            type="text"
            aria-label="Màu sắc sản phẩm"
            value={colors}
            onChange={(e) => setColors(e.target.value)}
          />
        </label>
        <label>
          Chất liệu:
          <input
            type="text"
            aria-label="Chất liệu sản phẩm"
            value={material}
            onChange={(e) => setMaterial(e.target.value)}
          />
        </label>
        <label>
          Tồn kho:
          <input
            type="number"
            aria-label="Tồn kho"
            value={stock}
            onChange={(e) => {
              setStock(e.target.value);
              if (formError) setFormError(null);
            }}
          />
        </label>
        <label>
          Mô tả:
          <textarea
            rows={2}
            aria-label="Mô tả sản phẩm"
            value={description}
            onChange={(e) => setDescription(e.target.value)}
          />
        </label>
        <label className="checkbox-row">
          <input
            type="checkbox"
            checked={isActive}
            onChange={(e) => setIsActive(e.target.checked)}
          />
          Đang mở bán (isActive)
        </label>
        <button type="submit" className="btn-primary">
          Lưu Sản phẩm
        </button>
      </form>
    </div>
  );
};
```

---

### D.7. File `frontend/src/App.tsx` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/App.tsx` bằng khối code dưới đây (ẩn toàn bộ công cụ QA vào `QaSimulatorDrawer` để giao diện demo sạch sẽ).**

```typescript
import { useCallback, useEffect, useRef, useState } from 'react';
import {
  Columns,
  LayoutDashboard,
  MessageSquare,
  SlidersHorizontal,
  Store
} from 'lucide-react';
import type {
  ApiErrorResponse,
  CatalogProductDto,
  MockNetworkFaultConfig
} from './types/contracts';
import {
  getFaultConfig,
  resetAllMockData,
  updateFaultConfig
} from './services/mockBackendService';
import { getApiMode } from './services/chatApiClient';
import {
  ChatWidget,
  type PendingChatPrompt,
  type QaWidgetAction
} from './components/ChatWidget';
import { AdminDashboard } from './components/admin/AdminDashboard';
import { ProductCatalog } from './components/storefront/ProductCatalog';
import { QaSimulatorDrawer } from './components/qa/QaSimulatorDrawer';

type ViewMode = 'STOREFRONT' | 'SPLIT' | 'WIDGET_ONLY' | 'ADMIN_ONLY';

export default function App() {
  const apiMode = getApiMode();
  const isRealMode = apiMode === 'real';
  const [viewMode, setViewMode] = useState<ViewMode>('STOREFRONT');
  const [isQaOpen, setIsQaOpen] = useState<boolean>(false);
  const [faultConfig, setFaultConfig] = useState<MockNetworkFaultConfig>(() =>
    getFaultConfig()
  );
  const [syncRevision, setSyncRevision] = useState<number>(0);
  const [lastWidgetError, setLastWidgetError] = useState<ApiErrorResponse | null>(null);
  const [pendingPrompt, setPendingPrompt] = useState<PendingChatPrompt | null>(null);
  const [hasLastAttempt, setHasLastAttempt] = useState<boolean>(false);
  const [qaAction, setQaAction] = useState<QaWidgetAction | null>(null);

  const promptCounterRef = useRef<number>(0);
  const qaActionCounterRef = useRef<number>(0);
  const qaToggleRef = useRef<HTMLButtonElement | null>(null);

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
    setPendingPrompt(null);
    setHasLastAttempt(false);
    setSyncRevision((prev) => prev + 1);
  };

  const handleAskProduct = (product: CatalogProductDto): void => {
    promptCounterRef.current += 1;
    setPendingPrompt({
      id: promptCounterRef.current,
      text: `Hỏi thông tin chi tiết sản phẩm ${product.sku} (${product.name})`
    });
    if (viewMode === 'ADMIN_ONLY') {
      setViewMode('STOREFRONT');
    }
  };

  const handleCloseQaDrawer = useCallback((): void => {
    setIsQaOpen(false);
    qaToggleRef.current?.focus();
  }, []);

  const triggerQaIdempotency = (type: 'REPLAY' | 'CONFLICT'): void => {
    qaActionCounterRef.current += 1;
    setQaAction({ id: qaActionCounterRef.current, type });
  };

  return (
    <div className="app-shell">
      <header className="top-simulator-bar">
        <div className="top-header-row">
          <div className="brand-block">
            <h1>
              AI Team 4 — Website Tư vấn &amp; CSKH AI Chatbot{' '}
              <span className={`mode-pill mode-pill-${apiMode}`}>
                API: {apiMode.toUpperCase()}
              </span>
            </h1>
            <p>
              {isRealMode
                ? 'Kết nối REST (/api/v1/...) + WebSocket STOMP (/ws/chat) thật tới Spring Boot Backend.'
                : 'Chế độ Mock cục bộ (VITE_API_MODE=mock) sẵn sàng demo Storefront 24 SP, Chat AI & Admin RBAC.'}
            </p>
          </div>

          <button
            ref={qaToggleRef}
            type="button"
            className={`qa-toggle-btn ${isQaOpen ? 'active' : ''}`}
            data-testid="qa-drawer-toggle"
            aria-expanded={isQaOpen}
            aria-controls="qa-simulator-drawer"
            aria-label={isQaOpen ? 'Đóng bảng kiểm thử QA' : 'Mở bảng kiểm thử QA'}
            onClick={() => setIsQaOpen((prev) => !prev)}
          >
            <SlidersHorizontal size={14} aria-hidden="true" />
            {isQaOpen ? 'Ẩn QA Tools' : 'QA Tools'}
          </button>
        </div>

        <nav aria-label="Chế độ hiển thị màn hình" className="view-mode-switch">
          <button
            type="button"
            className={`mode-btn ${viewMode === 'STOREFRONT' ? 'active' : ''}`}
            onClick={() => setViewMode('STOREFRONT')}
          >
            <Store size={14} aria-hidden="true" /> Cửa hàng + Chat
          </button>
          <button
            type="button"
            className={`mode-btn ${viewMode === 'SPLIT' ? 'active' : ''}`}
            onClick={() => setViewMode('SPLIT')}
          >
            <Columns size={14} aria-hidden="true" /> Song song (Widget + Admin)
          </button>
          <button
            type="button"
            className={`mode-btn ${viewMode === 'WIDGET_ONLY' ? 'active' : ''}`}
            onClick={() => setViewMode('WIDGET_ONLY')}
          >
            <MessageSquare size={14} aria-hidden="true" /> Chỉ Chat Widget
          </button>
          <button
            type="button"
            className={`mode-btn ${viewMode === 'ADMIN_ONLY' ? 'active' : ''}`}
            onClick={() => setViewMode('ADMIN_ONLY')}
          >
            <LayoutDashboard size={14} aria-hidden="true" /> Chỉ Admin Console
          </button>
        </nav>
      </header>

      <QaSimulatorDrawer
        isOpen={isQaOpen}
        onClose={handleCloseQaDrawer}
        apiMode={apiMode}
        faultConfig={faultConfig}
        onToggleFault={handleToggleFault}
        onLatencyChange={handleLatencyChange}
        onResetMockData={handleResetMockData}
        hasLastAttempt={hasLastAttempt}
        onTriggerIdempotencyReplay={() => triggerQaIdempotency('REPLAY')}
        onTriggerIdempotencyConflict={() => triggerQaIdempotency('CONFLICT')}
        lastWidgetError={lastWidgetError}
      />

      <main className={`workspace-grid mode-${viewMode.toLowerCase()}`}>
        {viewMode === 'STOREFRONT' && (
          <ProductCatalog
            onAskProduct={handleAskProduct}
            syncRevision={syncRevision}
          />
        )}
        {(viewMode === 'STOREFRONT' ||
          viewMode === 'SPLIT' ||
          viewMode === 'WIDGET_ONLY') && (
          <ChatWidget
            faultConfig={faultConfig}
            syncRevision={syncRevision}
            onErrorNotice={(err) => setLastWidgetError(err)}
            pendingPrompt={pendingPrompt}
            onPendingPromptConsumed={() => setPendingPrompt(null)}
            qaAction={qaAction}
            onQaActionConsumed={() => setQaAction(null)}
            onLastAttemptChange={setHasLastAttempt}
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

### D.8. File `frontend/src/main.tsx` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/main.tsx` bằng khối code dưới đây.**

```typescript
import React from 'react';
import ReactDOM from 'react-dom/client';
import App from './App';
import './styles.css';
import './styles/storefront.css';
import './styles/admin.css';
import './styles/qa.css';

ReactDOM.createRoot(document.getElementById('root') as HTMLElement).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
);
```

---

### D.9. File `frontend/src/__tests__/reconnectBackfill.test.tsx` (`[MODIFY]` — Ghi đè toàn bộ file, 5 test cases)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/__tests__/reconnectBackfill.test.tsx` bằng khối code dưới đây (bổ sung `TC-RT-03`).**

```typescript
import { describe, expect, it, vi } from 'vitest';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ChatWidget } from '../components/ChatWidget';
import {
  computeReconnectBackoffMs,
  parseStompPayload,
  resolveStompDestination,
  type StompConnectionHandle,
  type StompSubscribeOptions
} from '../services/stompClient';
import type { ChatApiClient } from '../services/chatApiClient';
import type { MockNetworkFaultConfig } from '../types/contracts';

const DEFAULT_FAULT_CONFIG: MockNetworkFaultConfig = {
  simulateWsDisconnected: false,
  simulateMlOutage: false,
  simulateSessionExpired: false,
  simulateRateLimited: false,
  artificialLatencyMs: 0
};

function createFakeChatClient(
  overrides: Partial<ChatApiClient> = {}
): ChatApiClient {
  const base: ChatApiClient = {
    mode: 'real',
    createGuestSession: vi.fn().mockResolvedValue({
      sessionToken: 'tok_ws_1',
      conversationId: 'conv_ws_1',
      status: 'BOT_ACTIVE'
    }),
    getMessages: vi.fn().mockResolvedValue({
      conversationId: 'conv_ws_1',
      status: 'BOT_ACTIVE',
      messages: [
        {
          messageId: 'm_1',
          conversationId: 'conv_ws_1',
          sequenceNo: 1,
          senderType: 'BOT',
          content: 'Xin chào từ Bot',
          createdAt: '2026-11-14T10:00:00.000Z'
        }
      ],
      nextSeq: 1,
      hasMore: false
    }),
    sendMessage: vi.fn().mockResolvedValue({
      messageId: 'm_2',
      conversationId: 'conv_ws_1',
      sequenceNo: 2,
      senderType: 'CUSTOMER',
      content: 'Tin gửi qua REST lúc mất WS',
      createdAt: '2026-11-14T10:00:05.000Z'
    }),
    requestHandoff: vi.fn().mockResolvedValue({
      conversationId: 'conv_ws_1',
      status: 'WAITING_AGENT'
    }),
    getProducts: vi.fn().mockResolvedValue([])
  };
  return Object.assign({}, base, overrides);
}

describe('STOMP Client & Reconnect Backfill afterSeq — TC-RT-02, TC-RT-03, TC-RT-05', () => {
  it('computeReconnectBackoffMs tăng theo cấp số nhân và chặn trần maxMs', () => {
    expect(computeReconnectBackoffMs(0, 1000, 15000)).toBe(1000);
    expect(computeReconnectBackoffMs(1, 1000, 15000)).toBe(2000);
    expect(computeReconnectBackoffMs(2, 1000, 15000)).toBe(4000);
    expect(computeReconnectBackoffMs(3, 1000, 15000)).toBe(8000);
    expect(computeReconnectBackoffMs(4, 1000, 15000)).toBe(15000);
    expect(computeReconnectBackoffMs(10, 1000, 15000)).toBe(15000);
  });

  it('resolveStompDestination thay {conversationId} và parseStompPayload chịu lỗi JSON an toàn', () => {
    expect(
      resolveStompDestination(
        'GUEST',
        'conv-99',
        '/user/queue/conversations/{conversationId}'
      )
    ).toBe('/user/queue/conversations/conv-99');

    const parsed = parseStompPayload(
      JSON.stringify({
        type: 'MESSAGE_CREATED',
        conversationId: 'conv-99',
        messageId: 'msg-16',
        sequenceNo: 16,
        senderType: 'BOT',
        content: 'Phản hồi realtime'
      })
    );
    expect(parsed).not.toBeNull();
    expect(parsed?.type).toBe('MESSAGE_CREATED');
    expect(parsed?.message?.messageId).toBe('msg-16');
    expect(parsed?.message?.sequenceNo).toBe(16);

    expect(parseStompPayload('{not-json')).toBeNull();
    expect(parseStompPayload('')).toBeNull();
  });

  it('TC-RT-02 & TC-RT-05: mất WS -> nối lại tự gọi GET /messages?afterSeq=lastSeenSeq (hết hasMore), khử trùng messageId và sort tăng dần', async () => {
    let capturedOpts: StompSubscribeOptions | null = null;
    const mockStompConnect = (
      opts: StompSubscribeOptions
    ): StompConnectionHandle => {
      capturedOpts = opts;
      opts.onStateChange('CONNECTED');
      return {
        disconnect: vi.fn(),
        getState: () => 'CONNECTED'
      };
    };

    const getMessages = vi
      .fn()
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_1',
            conversationId: 'conv_ws_1',
            sequenceNo: 1,
            senderType: 'BOT',
            content: 'Tin khởi tạo #1',
            createdAt: '2026-11-14T10:00:00.000Z'
          }
        ],
        nextSeq: 1,
        hasMore: false
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_3',
            conversationId: 'conv_ws_1',
            sequenceNo: 3,
            senderType: 'BOT',
            content: 'Tin bị lỡ #3',
            createdAt: '2026-11-14T10:00:20.000Z'
          },
          {
            messageId: 'm_2',
            conversationId: 'conv_ws_1',
            sequenceNo: 2,
            senderType: 'CUSTOMER',
            content: 'Tin bị lỡ #2',
            createdAt: '2026-11-14T10:00:10.000Z'
          }
        ],
        nextSeq: 3,
        hasMore: true
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'AGENT_ACTIVE',
        messages: [
          {
            messageId: 'm_3',
            conversationId: 'conv_ws_1',
            sequenceNo: 3,
            senderType: 'BOT',
            content: 'Tin bị lỡ #3',
            createdAt: '2026-11-14T10:00:20.000Z'
          },
          {
            messageId: 'm_4',
            conversationId: 'conv_ws_1',
            sequenceNo: 4,
            senderType: 'STAFF',
            content: 'Nhân viên trả lời #4',
            createdAt: '2026-11-14T10:00:30.000Z'
          }
        ],
        nextSeq: 4,
        hasMore: false
      });

    const client = createFakeChatClient({ getMessages });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={mockStompConnect}
      />
    );

    expect(await screen.findByText('Tin khởi tạo #1')).toBeInTheDocument();
    expect(capturedOpts).not.toBeNull();

    act(() => {
      capturedOpts?.onStateChange('DISCONNECTED', 'WS_DISCONNECTED');
    });

    expect(screen.getByTestId('ws-disconnected-banner')).toBeInTheDocument();
    expect(screen.getByTestId('ws-status-badge')).toHaveTextContent('WS DISCONNECTED');

    act(() => {
      capturedOpts?.onStateChange('CONNECTED');
      capturedOpts?.onReconnected?.();
    });

    await waitFor(() => {
      expect(screen.getAllByTestId('chat-message')).toHaveLength(4);
    });

    expect(getMessages).toHaveBeenNthCalledWith(2, 'conv_ws_1', 'tok_ws_1', 1);
    expect(getMessages).toHaveBeenNthCalledWith(3, 'conv_ws_1', 'tok_ws_1', 3);

    const seqs = screen
      .getAllByTestId('chat-message')
      .map((el) => el.getAttribute('data-seq'));
    expect(seqs).toEqual(['1', '2', '3', '4']);
    expect(screen.queryByTestId('ws-disconnected-banner')).not.toBeInTheDocument();
  });

  it('gửi tin qua REST trong lúc WS_DISCONNECTED vẫn thành công và không bị nhân đôi khi reconnect backfill', async () => {
    let capturedOpts: StompSubscribeOptions | null = null;
    const mockStompConnect = (
      opts: StompSubscribeOptions
    ): StompConnectionHandle => {
      capturedOpts = opts;
      opts.onStateChange('DISCONNECTED', 'WS_DISCONNECTED');
      return {
        disconnect: vi.fn(),
        getState: () => 'DISCONNECTED'
      };
    };

    const getMessages = vi
      .fn()
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_1',
            conversationId: 'conv_ws_1',
            sequenceNo: 1,
            senderType: 'BOT',
            content: 'Chào bạn',
            createdAt: '2026-11-14T10:00:00.000Z'
          }
        ],
        nextSeq: 1,
        hasMore: false
      })
      .mockResolvedValueOnce({
        conversationId: 'conv_ws_1',
        status: 'BOT_ACTIVE',
        messages: [
          {
            messageId: 'm_2',
            conversationId: 'conv_ws_1',
            sequenceNo: 2,
            senderType: 'CUSTOMER',
            content: 'Tin gửi qua REST lúc mất WS',
            createdAt: '2026-11-14T10:00:05.000Z'
          },
          {
            messageId: 'm_3',
            conversationId: 'conv_ws_1',
            sequenceNo: 3,
            senderType: 'BOT',
            content: 'Bot đã phản hồi trong lúc mất socket',
            createdAt: '2026-11-14T10:00:08.000Z'
          }
        ],
        nextSeq: 3,
        hasMore: false
      });

    const client = createFakeChatClient({ getMessages });

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={client}
        stompConnect={mockStompConnect}
      />
    );

    const input = await screen.findByLabelText('Nội dung tin nhắn');
    await waitFor(() => {
      expect(input).not.toBeDisabled();
    });
    expect(screen.getByTestId('ws-disconnected-banner')).toBeInTheDocument();

    fireEvent.change(input, { target: { value: 'Tin gửi qua REST lúc mất WS' } });
    fireEvent.click(screen.getByRole('button', { name: /Gửi/i }));

    await waitFor(() => {
      expect(screen.getByText('Đã gửi')).toBeInTheDocument();
    });

    act(() => {
      capturedOpts?.onStateChange('CONNECTED');
      capturedOpts?.onReconnected?.();
    });

    expect(
      await screen.findByText('Bot đã phản hồi trong lúc mất socket')
    ).toBeInTheDocument();
    expect(screen.getAllByTestId('chat-message')).toHaveLength(3);
  });

  it('TC-RT-03: STOMP push phản hồi Bot vào đúng hội thoại và bỏ qua tin nhắn của hội thoại khác', async () => {
    let capturedOpts: StompSubscribeOptions | null = null;
    const mockStompConnect = (
      opts: StompSubscribeOptions
    ): StompConnectionHandle => {
      capturedOpts = opts;
      opts.onStateChange('CONNECTED');
      return {
        disconnect: vi.fn(),
        getState: () => 'CONNECTED'
      };
    };

    render(
      <ChatWidget
        faultConfig={DEFAULT_FAULT_CONFIG}
        syncRevision={0}
        apiClient={createFakeChatClient()}
        stompConnect={mockStompConnect}
      />
    );

    expect(await screen.findByText('Xin chào từ Bot')).toBeInTheDocument();

    act(() => {
      // Foreign conversation event -> MUST be ignored
      capturedOpts?.onEvent({
        type: 'MESSAGE_CREATED',
        conversationId: 'conv_other_guest',
        message: {
          messageId: 'm_foreign',
          conversationId: 'conv_other_guest',
          sequenceNo: 2,
          senderType: 'BOT',
          content: 'Tin rò rỉ từ hội thoại khác tuyệt đối không được hiện',
          createdAt: '2026-11-14T10:01:00.000Z'
        }
      });

      // Matching conversation event -> MUST render
      capturedOpts?.onEvent({
        type: 'MESSAGE_CREATED',
        conversationId: 'conv_ws_1',
        message: {
          messageId: 'm_bot_push_2',
          conversationId: 'conv_ws_1',
          sequenceNo: 2,
          senderType: 'BOT',
          content: 'Phản hồi Bot đúng hội thoại conv_ws_1',
          createdAt: '2026-11-14T10:01:05.000Z'
        }
      });
    });

    expect(
      screen.getByText('Phản hồi Bot đúng hội thoại conv_ws_1')
    ).toBeInTheDocument();
    expect(
      screen.queryByText('Tin rò rỉ từ hội thoại khác tuyệt đối không được hiện')
    ).not.toBeInTheDocument();
  });
});
```

---

### D.10. File `frontend/src/__tests__/staffQueueAndRbac.test.tsx` (`[MODIFY]` — Ghi đè toàn bộ file, 7 test cases)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `frontend/src/__tests__/staffQueueAndRbac.test.tsx` bằng khối code dưới đây (phủ đủ `TC-HO-01..05`, `TC-ACL-03`, `TC-ADM-01..02`, Admin `401`).**

```typescript
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { AdminDashboard } from '../components/admin/AdminDashboard';
import {
  STAFF_SESSION_STORAGE_KEY,
  createStaffApiClient,
  type StaffApiClient
} from '../services/staffApiClient';
import {
  createNoopStompHandle,
  type StompSubscribeOptions
} from '../services/stompClient';
import {
  claimConversation,
  createNewGuestSession,
  getConversationMessagesForStaff,
  resetAllMockData,
  sendCustomerMessage,
  updateFaultConfig
} from '../services/mockBackendService';
import {
  ApiException,
  type ConversationSummaryDto,
  type StaffAuthSession
} from '../types/contracts';

const STAFF_SESSION: StaffAuthSession = {
  token: 'tok_staff_01',
  user: {
    id: 'STAFF_01',
    fullName: 'Nguyễn Minh Khoa',
    email: 'khoa.staff@team4shop.vn',
    role: 'STAFF'
  }
};

const ADMIN_SESSION: StaffAuthSession = {
  token: 'tok_admin_01',
  user: {
    id: 'ADMIN_01',
    fullName: 'Lê Trí Anh',
    email: 'trianh.admin@team4shop.vn',
    role: 'ADMIN'
  }
};

const WAITING_CONV: ConversationSummaryDto = {
  id: 'conv_race_1',
  customerSessionId: 'sess_race_1',
  guestDisplayName: 'Khách hàng #201',
  state: 'WAITING_AGENT',
  assignedStaffId: null,
  assignedStaffName: null,
  lastSeq: 1,
  lastMessagePreview: 'Cần nhân viên hỗ trợ đơn #DH900',
  lastIntent: 'HUMAN_SUPPORT',
  lastDecision: 'HANDOFF',
  unreadForStaff: 1,
  updatedAt: '2026-11-15T09:00:00.000Z'
};

const CLAIMED_BY_OTHER_CONV: ConversationSummaryDto = Object.assign({}, WAITING_CONV, {
  state: 'AGENT_ACTIVE' as const,
  assignedStaffId: 'ADMIN_01',
  assignedStaffName: 'Lê Trí Anh',
  unreadForStaff: 0
});

function noopStompConnect(opts: StompSubscribeOptions) {
  opts.onStateChange('CONNECTED');
  return createNoopStompHandle('CONNECTED');
}

describe('AdminDashboard W4 + W5 — TC-HO-01..05, TC-ACL-03, TC-ADM-01..02 & Admin 401', () => {
  beforeEach(() => {
    resetAllMockData();
    updateFaultConfig({ artificialLatencyMs: 0 });
  });

  it('TC-ACL-03 & RBAC STAFF 403: STAFF ẩn tab CRUD, gọi CRUD bị 403, và Staff B không được nhắn vào hội thoại của Staff A', async () => {
    const mockStaffClient = createStaffApiClient('mock');

    // Staff A (ADMIN_01) claims conv_seed_wait_01 first
    await claimConversation('conv_seed_wait_01', { staffUserId: 'ADMIN_01' });

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={mockStaffClient}
        stompConnect={noopStompConnect}
      />
    );

    fireEvent.click(await screen.findByTestId('quick-login-staff'));

    expect(await screen.findByTestId('staff-role-badge')).toHaveTextContent('STAFF');
    expect(screen.getByTestId('admin-tab-queue')).toBeInTheDocument();
    expect(screen.getByTestId('staff-rbac-notice')).toBeInTheDocument();
    expect(screen.queryByTestId('admin-tab-products')).not.toBeInTheDocument();
    expect(screen.queryByTestId('admin-tab-faqs')).not.toBeInTheDocument();

    // Staff B (STAFF_01) tries to reply in ADMIN_01's conversation -> 403 FORBIDDEN
    fireEvent.click(await screen.findByTestId('queue-item-conv_seed_wait_01'));
    fireEvent.change(screen.getByTestId('staff-reply-input'), {
      target: { value: 'Staff B cố gửi trái quyền' }
    });
    fireEvent.click(screen.getByTestId('staff-reply-submit'));

    expect(await screen.findByTestId('admin-error-banner')).toHaveTextContent(
      '[FORBIDDEN]'
    );

    // Direct CRUD by STAFF -> 403 FORBIDDEN
    await expect(
      mockStaffClient.saveProduct(STAFF_SESSION, {
        code: 'SP999',
        name: 'SP trái quyền',
        category: 'ao_thun',
        priceVnd: 199000,
        sizes: ['M'],
        colors: ['đen'],
        material: 'Cotton',
        stockQty: 5,
        isActive: true,
        description: 'Test 403'
      })
    ).rejects.toMatchObject({
      httpStatus: 403,
      payload: { code: 'FORBIDDEN' }
    });
  });

  it('TC-HO-02 & TC-HO-04: Claim bị 409 CONFLICT hiển thị rõ thông báo và tự động reload hàng đợi', async () => {
    const getQueue = vi
      .fn()
      .mockResolvedValueOnce([WAITING_CONV])
      .mockResolvedValueOnce([CLAIMED_BY_OTHER_CONV]);

    const getConversationDetail = vi
      .fn()
      .mockResolvedValueOnce({
        conversation: WAITING_CONV,
        messages: [],
        handoffEvents: []
      })
      .mockResolvedValueOnce({
        conversation: CLAIMED_BY_OTHER_CONV,
        messages: [],
        handoffEvents: []
      });

    const claimConversationMock = vi.fn().mockRejectedValueOnce(
      new ApiException(409, {
        code: 'CONFLICT',
        message: 'Hội thoại đã được Lê Trí Anh nhận xử lý trước (409 CONFLICT).',
        requestId: 'req_claim_409'
      })
    );

    const fakeStaffClient: StaffApiClient = {
      mode: 'real',
      login: vi.fn(),
      getQueue,
      getConversationDetail,
      claimConversation: claimConversationMock,
      sendStaffMessage: vi.fn(),
      returnToBot: vi.fn(),
      closeConversation: vi.fn(),
      listProducts: vi.fn().mockResolvedValue([]),
      saveProduct: vi.fn(),
      listFaqs: vi.fn().mockResolvedValue([]),
      saveFaq: vi.fn()
    };

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={fakeStaffClient}
        stompConnect={noopStompConnect}
        initialSession={STAFF_SESSION}
      />
    );

    const claimBtn = await screen.findByTestId('btn-claim-conversation');
    expect(screen.getByTestId('assigned-staff-name')).toHaveTextContent('Chưa gán');

    fireEvent.click(claimBtn);

    const errorBanner = await screen.findByTestId('admin-error-banner');
    expect(errorBanner).toHaveTextContent('[CONFLICT]');
    expect(errorBanner).toHaveTextContent('Lê Trí Anh');

    await waitFor(() => {
      expect(getQueue).toHaveBeenCalledTimes(2);
    });
    expect(screen.getByTestId('assigned-staff-name')).toHaveTextContent('Lê Trí Anh');
  });

  it('TC-HO-01 & TC-HO-03: STAFF Claim thành công, gửi phản hồi, trả về Bot và đóng hội thoại (CLOSED khóa thao tác)', async () => {
    const mockStaffClient = createStaffApiClient('mock');

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={mockStaffClient}
        stompConnect={noopStompConnect}
        initialSession={STAFF_SESSION}
      />
    );

    fireEvent.click(await screen.findByTestId('queue-item-conv_seed_wait_01'));
    fireEvent.click(await screen.findByTestId('btn-claim-conversation'));
    await waitFor(() => {
      expect(screen.getByTestId('assigned-staff-name')).toHaveTextContent(
        'Nguyễn Minh Khoa'
      );
    });

    fireEvent.change(screen.getByTestId('staff-reply-input'), {
      target: { value: 'Mình đang kiểm tra đơn #DH102 cho bạn.' }
    });
    fireEvent.click(screen.getByTestId('staff-reply-submit'));
    expect(
      await screen.findByText('Mình đang kiểm tra đơn #DH102 cho bạn.')
    ).toBeInTheDocument();

    fireEvent.click(screen.getByTestId('btn-return-to-bot'));
    expect(await screen.findByTestId('admin-success-banner')).toHaveTextContent(
      'BOT_ACTIVE'
    );

    fireEvent.click(screen.getByTestId('btn-close-conversation'));
    expect(await screen.findByTestId('admin-success-banner')).toHaveTextContent(
      'CLOSED'
    );
    expect(screen.getByTestId('btn-claim-conversation')).toBeDisabled();
    expect(screen.getByTestId('staff-reply-input')).toBeDisabled();
  });

  it('TC-HO-05: Agent claim khi Bot/ML đang xử lý bất đồng bộ thì tuyệt đối không chèn BOT reply sau AGENT_ACTIVE', async () => {
    vi.useFakeTimers();
    try {
      const init = await createNewGuestSession();
      await sendCustomerMessage(init.conversation.id, {
        sessionToken: init.session.sessionToken,
        clientMessageId: 'cli_race_ho05',
        content: 'Tìm áo thun đen dưới 300k'
      });

      await claimConversation(init.conversation.id, { staffUserId: 'STAFF_01' });
      await vi.advanceTimersByTimeAsync(1000);

      const detail = await getConversationMessagesForStaff(
        init.conversation.id,
        'STAFF_01'
      );
      expect(detail.conversation.state).toBe('AGENT_ACTIVE');
      const lateBotMessages = detail.messages.filter(
        (m) => m.senderType === 'BOT' && m.seq > 1
      );
      expect(lateBotMessages).toHaveLength(0);
    } finally {
      vi.useRealTimers();
    }
  });

  it('TC-ADM-01: ADMIN bị chặn 400 với giá âm và tạo được sản phẩm hợp lệ', async () => {
    const mockStaffClient = createStaffApiClient('mock');

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={mockStaffClient}
        stompConnect={noopStompConnect}
        initialSession={ADMIN_SESSION}
      />
    );

    fireEvent.click(await screen.findByTestId('admin-tab-products'));
    expect(await screen.findByTestId('product-manager')).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText('Mã SKU'), { target: { value: 'SP025' } });
    fireEvent.change(screen.getByLabelText('Tên sản phẩm'), {
      target: { value: 'Áo Polo Demo W5' }
    });
    fireEvent.change(screen.getByLabelText('Giá VNĐ'), { target: { value: '-50000' } });
    fireEvent.click(screen.getByRole('button', { name: /Lưu Sản phẩm/i }));

    expect(screen.getByTestId('product-form-error')).toHaveTextContent('400');

    await expect(
      mockStaffClient.saveProduct(ADMIN_SESSION, {
        code: 'SP025',
        name: 'Áo Polo Demo W5',
        category: 'ao_thun',
        priceVnd: -50000,
        sizes: ['M'],
        colors: ['đen'],
        material: 'Cotton',
        stockQty: 5,
        isActive: true,
        description: 'Giá âm'
      })
    ).rejects.toMatchObject({
      httpStatus: 400,
      payload: { code: 'VALIDATION_ERROR' }
    });

    fireEvent.change(screen.getByLabelText('Giá VNĐ'), { target: { value: '279000' } });
    fireEvent.click(screen.getByRole('button', { name: /Lưu Sản phẩm/i }));

    expect(await screen.findByTestId('product-row-SP025')).toBeInTheDocument();
  });

  it('TC-ADM-02: ADMIN tắt FAQ thì Bot không trả nội dung FAQ inactive nữa', async () => {
    const mockStaffClient = createStaffApiClient('mock');
    const faqs = await mockStaffClient.listFaqs(ADMIN_SESSION);
    const shippingFeeFaq = faqs.find((f) => f.subtopic === 'SHIPPING_FEE');
    expect(shippingFeeFaq).toBeDefined();

    await mockStaffClient.saveFaq(ADMIN_SESSION, {
      id: shippingFeeFaq?.id,
      intent: 'SHIPPING_POLICY',
      subtopic: 'SHIPPING_FEE',
      title: shippingFeeFaq?.title || 'Phí giao hàng',
      answerTemplate: shippingFeeFaq?.answerTemplate || '',
      keywords: shippingFeeFaq?.keywords || [],
      isActive: false
    });

    vi.useFakeTimers();
    try {
      const init = await createNewGuestSession();
      await sendCustomerMessage(init.conversation.id, {
        sessionToken: init.session.sessionToken,
        clientMessageId: 'cli_faq_disabled_1',
        content: 'Phí giao hàng bao nhiêu?'
      });
      await vi.advanceTimersByTimeAsync(1000);

      const detail = await getConversationMessagesForStaff(
        init.conversation.id,
        'ADMIN_01'
      );
      const botReplies = detail.messages.filter(
        (m) => m.senderType === 'BOT' && m.seq > 1
      );
      expect(botReplies).toHaveLength(1);
      expect(botReplies[0].content).not.toContain('25.000đ');
      expect(botReplies[0].content).toContain('cập nhật lại');
    } finally {
      vi.useRealTimers();
    }
  });

  it('Admin gặp 401 SESSION_EXPIRED tự xóa session quay về AdminLogin và hiện banner khi WS_DISCONNECTED', async () => {
    window.sessionStorage.setItem(
      STAFF_SESSION_STORAGE_KEY,
      JSON.stringify(STAFF_SESSION)
    );

    const getQueue = vi.fn().mockRejectedValueOnce(
      new ApiException(401, {
        code: 'SESSION_EXPIRED',
        message: 'Token nhân viên đã hết hạn.',
        requestId: 'req_staff_401'
      })
    );

    const fakeStaffClient: StaffApiClient = {
      mode: 'real',
      login: vi.fn(),
      getQueue,
      getConversationDetail: vi.fn(),
      claimConversation: vi.fn(),
      sendStaffMessage: vi.fn(),
      returnToBot: vi.fn(),
      closeConversation: vi.fn(),
      listProducts: vi.fn().mockResolvedValue([]),
      saveProduct: vi.fn(),
      listFaqs: vi.fn().mockResolvedValue([]),
      saveFaq: vi.fn()
    };

    render(
      <AdminDashboard
        syncRevision={0}
        staffClient={fakeStaffClient}
        stompConnect={noopStompConnect}
        initialSession={STAFF_SESSION}
      />
    );

    expect(await screen.findByTestId('admin-login-form')).toBeInTheDocument();
    expect(screen.getByTestId('admin-login-error')).toHaveTextContent(
      '[SESSION_EXPIRED]'
    );
    expect(window.sessionStorage.getItem(STAFF_SESSION_STORAGE_KEY)).toBeNull();
  });
});
```

---

### D.11. File `README.md` (`[MODIFY]` — Ghi đè toàn bộ file)

> **[CHỈ THỊ CHO WORKER MODEL]: Ghi đè toàn bộ file `README.md` ở thư mục gốc bằng khối nội dung dưới đây.**

````markdown
# ai-team4-project — Hệ thống Web Chat CSKH & Tư vấn Sản phẩm Tích hợp AI (Nhóm 4)

Dự án đồ án giữa kỳ / xây dựng hệ thống Web Chat Thương mại Điện tử kết hợp Trợ lý AI phân loại ý định (Intent Classification), trích xuất thuộc tính sản phẩm (Slot Extraction) và chuyển tiếp liền mạch sang nhân viên tư vấn (Human Handoff).

## Phân công Thành viên (Nhóm 4)

| Thành viên | Vai trò chính | Phụ trách kỹ thuật |
| :--- | :--- | :--- |
| **TV1 — Bảo** | AI / ML Lead | Bộ dữ liệu huấn luyện, fastText, đánh giá mô hình, FastAPI `/predict` |
| **TV2 — Dũng** | Backend Lead | Spring Boot, PostgreSQL, REST + WebSocket STOMP `/ws/chat`, State Machine & Decision Engine |
| **TV3 — Lê Trí Anh** | Frontend Lead | Wireframe, kịch bản hành trình, React Storefront + `widget-web` & `admin-web`, STOMP/Backfill, QA & A11y |
| **TV4 — Lê Bá Tùng Dương** | Data & QA Coordinator | Chuẩn hóa dữ liệu, bảo mật/E2E/RTM, tổng hợp `AI_Usage_Log` |

## Cấu trúc Mã nguồn & Tài liệu (Tuần 1 – Tuần 5 / TV3)

- `TaiLieu/`: Đặc tả bài toán (`Đặc tả Bài Toán.pdf` v2.0) và hướng dẫn đồ án (`AI_Midterm_Project.pdf`).
- `docs/HuongDan_MASTER_Plan.md`: Kiến trúc đích Frontend (Headless Hooks & khóa `data-testid`).
- `docs/W5_TV3_E2E_And_Security_Checklist.md`: Kịch bản kiểm thử E2E 4 cửa sổ (2 Khách + 2 Nhân viên) và Checklist rà soát bảo mật XSS / Token / IDOR.
- `frontend/`: Ứng dụng React + TypeScript + Vite sẵn sàng nghiệm thu P0 & bước UI Polish:
  - **Storefront Catalog:** 24 sản phẩm demo (`SP001`–`SP024`) qua `GET /api/v1/products`, lọc danh mục/tìm kiếm, nút **"Hỏi Bot về sản phẩm này"** bắn thẳng câu hỏi kèm SKU vào `ChatWidget`.
  - **Chat Widget & STOMP Real-time:** REST Mục 8, Optimistic UI + Retry idempotent, `@stomp/stompjs@7.0.0` (`/ws/chat`, token trong STOMP `CONNECT` header), reconnect backoff + backfill vòng lặp `afterSeq` (`hasMore`), xử lý đủ 8 mã lỗi Mục 8.4 (không lộ ID với `404`), Accessibility (`aria-live="polite"`, `Enter`/`Escape`, focus management).
  - **Staff / Admin Console & RBAC:** Đăng nhập riêng (`POST /api/v1/auth/login`), `STAFF` chỉ Hàng đợi & Chat (`403 FORBIDDEN` khi đụng CRUD), `ADMIN` mở CRUD Sản phẩm/FAQ, Claim `409 CONFLICT` tự reload hàng đợi, `401 SESSION_EXPIRED` tự đăng xuất sạch.
  - **QA Simulator Drawer:** Mặc định ẩn gọn khi demo, bấm nút **QA Tools** (đóng bằng `Escape`) để bật giả lập WS / ML 503 / Token 401 / Rate Limit 429 / Độ trễ / Idempotency.
- `AI_Usage_Log/`: Mẫu chuẩn 11 cột (`TEMPLATE.md`) và nhật ký thực tế từng tuần của thành viên.

## Hướng dẫn Chạy & Kiểm thử Frontend (Tuần 5 — 6 test files / 39 tests)

Yêu cầu Node.js >= 18 và npm >= 9.

```powershell
cd frontend
npm install
npm run dev
```

Mở trình duyệt tại `http://127.0.0.1:5173`. Copy `frontend/.env.example` thành `frontend/.env.local` để chuyển giữa `VITE_API_MODE=mock` và `VITE_API_MODE=real`.

```powershell
cd frontend
npx tsc --noEmit
npm test
npm run build
```

## Quy trình Ghi Nhật ký Sử dụng AI (`AI_Usage_Log`)

Mỗi lần sử dụng AI để sinh code, tài liệu hoặc gỡ lỗi, thành viên cập nhật ngay một dòng mới vào `AI_Usage_Log/W<tuần>_TV<số>_<TenKhongDau>_Log.md` theo đúng 11 cột trong `AI_Usage_Log/TEMPLATE.md`, tự tay chạy lệnh kiểm chứng thực tế và không tự động bịa đặt kết quả đánh giá.
````

---

## PHẦN E: KỊCH BẢN THỰC THI TUẦN TỰ (ATOMIC STEP-BY-STEP CHECKLIST)

Worker Model thực hiện tuần tự từ **Bước 1** đến **Bước 17** tại thư mục gốc `D:\A_Code\ai-team4-project`. Không bỏ bước; chỉ chuyển giai đoạn khi Checkpoint đạt 100%.

### Giai đoạn 1: Xác minh nền Tuần 4 & Chuẩn hóa 8 Mã lỗi Tầng Service/Hooks (Bước 1–4)

- **Bước 1 — Xác minh trạng thái sạch sau `HuongDan 4.1.1.md`**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    npm test
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, 4 file test / 23 tests pass sạch.

- **Bước 2 — Cập nhật `frontend/src/services/httpClient.ts` (`sanitizeSafeErrorForDisplay`)**
  - `[Thao tác]`: Ghi đè toàn bộ file theo **PHẦN D — Mục D.1**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\services\httpClient.ts -Pattern "sanitizeSafeErrorForDisplay|SAFE_NOT_FOUND_MESSAGE"
    ```
  - `[Tiêu chí Pass]`: Tìm thấy đủ `sanitizeSafeErrorForDisplay` và `SAFE_NOT_FOUND_MESSAGE`.

- **Bước 3 — Cập nhật `useStaffQueue.ts` và `useAdminCatalog.ts` (`401` tự đăng xuất, inline `400`, `404` an toàn)**
  - `[Thao tác]`: Ghi đè toàn bộ 2 file theo **PHẦN D — Mục D.2 và D.3**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\hooks\useStaffQueue.ts, D:\A_Code\ai-team4-project\frontend\src\hooks\useAdminCatalog.ts -Pattern "onSessionExpired|sanitizeSafeErrorForDisplay|replyValidationError"
    ```
  - `[Tiêu chí Pass]`: Khớp đủ 3 cơ chế xử lý lỗi trên cả 2 hook.

- **Bước 4 — Checkpoint Giai đoạn 1 (Typecheck services & hooks)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, 0 lỗi TypeScript.

---

### Giai đoạn 2: Tách `QaSimulatorDrawer` & Hoàn thiện A11y trên Widget / Admin / App (Bước 5–9)

- **Bước 5 — Tạo `frontend/src/components/qa/QaSimulatorDrawer.tsx` và `frontend/src/styles/qa.css`**
  - `[Thao tác]`: Tạo 2 file mới theo nguyên trạng **PHẦN C — Mục C.1 và C.2**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\components\qa\QaSimulatorDrawer.tsx -Pattern "qa-simulator-drawer|qa-drawer-close|Escape|qa-idempotency-replay|qa-idempotency-conflict"
    ```
  - `[Tiêu chí Pass]`: Khớp đủ 5 dấu mốc QA Drawer & bàn phím `Escape`.

- **Bước 6 — Cập nhật `frontend/src/components/ChatWidget.tsx` (8 mã lỗi, lọc hội thoại lạ `TC-RT-03`, A11y, `qaAction`)**
  - `[Thao tác]`: Ghi đè toàn bộ file theo **PHẦN D — Mục D.4**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\components\ChatWidget.tsx -Pattern "chat-messages-log|aria-live=""polite""|widget-collapse-btn|sanitizeSafeErrorForDisplay|QaWidgetAction"
    ```
  - `[Tiêu chí Pass]`: Đủ 5 điểm đánh dấu A11y, bảo mật `404` và `qaAction`.

- **Bước 7 — Cập nhật `admin/AdminDashboard.tsx` và `admin/ProductManager.tsx`**
  - `[Thao tác]`: Ghi đè toàn bộ 2 file theo **PHẦN D — Mục D.5 và D.6**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\components\admin\AdminDashboard.tsx, D:\A_Code\ai-team4-project\frontend\src\components\admin\ProductManager.tsx -Pattern "staff-ws-disconnected-banner|staff-reply-error|handleSessionExpired|product-form-error"
    ```
  - `[Tiêu chí Pass]`: Khớp đủ 4 cơ chế lỗi trên Admin Console.

- **Bước 8 — Cập nhật `frontend/src/App.tsx` và `frontend/src/main.tsx`**
  - `[Thao tác]`: Ghi đè toàn bộ 2 file theo **PHẦN D — Mục D.7 và D.8**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Select-String -Path D:\A_Code\ai-team4-project\frontend\src\App.tsx, D:\A_Code\ai-team4-project\frontend\src\main.tsx -Pattern "QaSimulatorDrawer|qa-drawer-toggle|qa\.css"
    ```
  - `[Tiêu chí Pass]`: Khớp đủ `QaSimulatorDrawer`, `qa-drawer-toggle`, `qa.css`.

- **Bước 9 — Checkpoint Giai đoạn 2 (Typecheck toàn bộ mã nguồn UI)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, 0 lỗi biên dịch TypeScript.

---

### Giai đoạn 3: Hoàn thiện 4 File Test Chuẩn `src/__tests__/` & Tài liệu E2E/Bảo mật (Bước 10–13)

- **Bước 10 — Tạo `chatSendAndRetry.test.tsx` và `errorHandling.test.tsx`**
  - `[Thao tác]`: Tạo 2 file mới theo nguyên trạng **PHẦN C — Mục C.3 và C.4**:
    - `frontend/src/__tests__/chatSendAndRetry.test.tsx`
    - `frontend/src/__tests__/errorHandling.test.tsx`
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\frontend\src\__tests__\chatSendAndRetry.test.tsx, D:\A_Code\ai-team4-project\frontend\src\__tests__\errorHandling.test.tsx | Select-Object Name, Length
    ```
  - `[Tiêu chí Pass]`: Cả 2 file test tồn tại, dung lượng > 0 byte.

- **Bước 11 — Cập nhật `reconnectBackfill.test.tsx` và `staffQueueAndRbac.test.tsx`**
  - `[Thao tác]`: Ghi đè toàn bộ 2 file theo **PHẦN D — Mục D.9 và D.10**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx vitest run src/__tests__/
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, **`4 passed` test files / `24 passed` tests** trong `src/__tests__/`.

- **Bước 12 — Tạo `docs/W5_TV3_E2E_And_Security_Checklist.md` và cập nhật `README.md`**
  - `[Thao tác]`:
    1. Tạo mới `docs/W5_TV3_E2E_And_Security_Checklist.md` theo nguyên trạng **PHẦN C — Mục C.5**.
    2. Ghi đè toàn bộ `README.md` theo **PHẦN D — Mục D.11**.
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\docs\W5_TV3_E2E_And_Security_Checklist.md | Select-Object Name, Length
    Select-String -Path D:\A_Code\ai-team4-project\docs\W5_TV3_E2E_And_Security_Checklist.md -Pattern "TC-VAL-01|TC-IDEM-01|TC-RT-01|TC-HO-05|TC-ACL-03|TC-ADM-02|TC-ML-ERR-01"
    ```
  - `[Tiêu chí Pass]`: File tồn tại và phủ đủ danh mục TC bắt buộc.

- **Bước 13 — Rà soát bảo mật tĩnh Frontend (XSS / Token URL / Console Log)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project
    $srcFiles = Get-ChildItem frontend\src -Recurse -Include *.ts,*.tsx
    $xss = $srcFiles | Select-String -Pattern "dangerouslySetInnerHTML|innerHTML|eval\("
    $urlTok = $srcFiles | Select-String -Pattern "\?.*token=|&token="
    $logs = $srcFiles | Select-String -Pattern "console\.log"
    Write-Output "XSS=$(@($xss).Count) | UrlToken=$(@($urlTok).Count) | ConsoleLog=$(@($logs).Count)"
    ```
  - `[Tiêu chí Pass]`: `XSS=0 | UrlToken=0 | ConsoleLog=0`.

---

### Giai đoạn 4: Nghiệm thu Toàn phần Tuần 5 & Ghi Nhật ký AI (Bước 14–17)

- **Bước 14 — Kiểm tra khóa `data-testid` cốt lõi (Sẵn sàng cho bước UI Polish)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-ChildItem D:\A_Code\ai-team4-project\frontend\src\components -Recurse -Include *.tsx | Select-String -Pattern "catalog-grid|product-card-|chat-message|chat-messages-log|ws-disconnected-banner|qa-simulator-drawer|btn-claim-conversation|admin-error-banner"
    ```
  - `[Tiêu chí Pass]`: Tìm thấy đầy đủ toàn bộ `data-testid` đã khóa.

- **Bước 15 — Chạy toàn bộ bộ test Vitest dự án (6 test files)**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npm test
    ```
  - `[Tiêu chí Pass]`: Exit code `0`, **`6 passed` test files**, **`39 passed` tests** (`ChatWidget.test.tsx`: 10, `ProductCatalog.test.tsx`: 5, `chatSendAndRetry.test.tsx`: 6, `reconnectBackfill.test.tsx`: 5, `errorHandling.test.tsx`: 6, `staffQueueAndRbac.test.tsx`: 7).

- **Bước 16 — Checkpoint Cuối: Chạy đồng thời Typecheck + Vitest + Production Build**
  - `[Lệnh kiểm tra]`:
    ```powershell
    Set-Location D:\A_Code\ai-team4-project\frontend
    npx tsc --noEmit
    npm test
    npm run build
    ```
  - `[Tiêu chí Pass]`:
    1. `npx tsc --noEmit` → exit code `0`, 0 lỗi TypeScript strict.
    2. `npm test` → exit code `0`, `6 passed` files / `39 passed` tests.
    3. `npm run build` → exit code `0`, đóng gói bản release candidate vào `frontend/dist/` không lỗi.

- **Bước 17 — Tạo & Cập nhật Nhật ký AI Tuần 5 (`AI_Usage_Log/W5_TV3_LeTriAnh_Log.md`)**
  - `[Thao tác]`:
    1. Tạo file `AI_Usage_Log/W5_TV3_LeTriAnh_Log.md` từ mẫu nguyên trạng tại **PHẦN C — Mục C.6**.
    2. Điền thời điểm thực thi thực tế, tên model thực thi và kết quả output thật của **Bước 13** (quét bảo mật) và **Bước 16** (`npx tsc --noEmit`, `npm test`, `npm run build`) vào dòng `AI-W5-TV3-002`.
    3. **Tuyệt đối giữ nguyên** mọi ô `[CẦN TV3 LÊ TRÍ ANH KIỂM CHỨNG & ĐIỀN]` (không tự bịa đặt nhận xét hoặc xác nhận cá nhân).
  - `[Lệnh kiểm tra]`:
    ```powershell
    Get-Item D:\A_Code\ai-team4-project\AI_Usage_Log\W5_TV3_LeTriAnh_Log.md
    Select-String -Path D:\A_Code\ai-team4-project\AI_Usage_Log\W5_TV3_LeTriAnh_Log.md -Pattern "AI-W5-TV3-001|AI-W5-TV3-002"
    ```
  - `[Tiêu chí Pass]`: File tồn tại, đủ 11 cột chuẩn và cả 2 mã tương tác `AI-W5-TV3-001`, `AI-W5-TV3-002`.
