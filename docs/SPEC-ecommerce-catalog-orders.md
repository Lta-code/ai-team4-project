# Spec: Web Bán Hàng Thời Trang Tích Hợp AI (30 SP Ảnh Thật, Biến Thể, Giỏ Hàng, Thanh Toán & Trạng Thái Đơn) — V1

## Objective

Nâng cấp 2 web độc lập (`/client4` và `/admin4`) từ bản danh mục 24 sản phẩm mock tĩnh thành một **web bán hàng thời trang thương mại hoàn chỉnh ở mức tối giản (MVP)** kết hợp **Trợ lý AI tư vấn biến thể sản phẩm & tra cứu trạng thái đơn hàng**:

1. **Bộ sản phẩm chính 30 SP có ảnh thật (`P001`–`P030`):** Nạp trực tiếp từ [products_clothing.json](file:///d:/A_Code/ai-team4-project/sp/products_clothing.json) gồm 30 sản phẩm thuộc 10 danh mục, 180 biến thể SKU (`color`, `size`, `price`, `stock_quantity`, `variant_image_url`) và 60 `aliases`.
2. **Xem chi tiết sản phẩm & chọn biến thể (`/client4`):** Thẻ sản phẩm có ảnh thật (có fallback nếu ảnh CDN lỗi), bấm xem chi tiết mở modal cho chọn màu (đổi ảnh theo `variant_image_url`), chọn size, xem tồn kho chính xác từng SKU (`Còn X sp` / `Hết hàng`), xem thông số (`material`, `style`, `fit`, `care`), bấm **Thêm vào giỏ**, **Mua ngay**, hoặc **Hỏi tư vấn**.
3. **Giỏ hàng & Thanh toán gọn (`/client4`):** Icon giỏ hàng trên header mở Cart Drawer (chỉnh số lượng, xóa món, tính tổng tiền + phí ship), điền Tên/SĐT/Địa chỉ, chọn phương thức thanh toán (**COD — Thanh toán khi nhận hàng** hoặc **Chuyển khoản QR mô phỏng**), bấm xác nhận sẽ **trừ tồn kho biến thể**, tạo đơn hàng mới (mã `#DHxxx`, trạng thái ban đầu `PREPARING — Đang chuẩn bị đơn`).
4. **Theo dõi & Quản lý 4 trạng thái đơn hàng (`/client4` ↔ `/admin4`):**
   - 4 trạng thái chuẩn: `PREPARING` (*Đang chuẩn bị đơn*) → `SHIPPING` (*Đang vận chuyển*) → `DELIVERING` (*Đang giao hàng*) → `DELIVERED` (*Đã giao*).
   - Khách xem danh sách đơn đã đặt / tra cứu theo mã `#DHxxx` tại mục **"Đơn hàng"** trên `/client4` (có thanh tiến trình 4 bước + trạng thái thanh toán + nút *"Cần hỗ trợ đơn này"*).
   - Nhân viên/Admin xem tất cả đơn hàng tại tab **"Đơn hàng"** trên `/admin4` và bấm chuyển trạng thái; mọi thay đổi đồng bộ real-time sang `/client4` qua Cross-Tab Sync.
5. **Nâng cấp Trợ lý AI (Mock Engine + sẵn sàng nối Backend):**
   - Nhận diện sản phẩm theo mã (`P001`–`P030`), tên, danh mục (10 danh mục) và `aliases` (VD: `"áo phông nam logo"`, `"tee regular nam"`).
   - Trả lời chi tiết sản phẩm (`PRODUCT_INFO`) ngắn gọn, chính xác theo biến thể: **size, màu, tồn kho từng biến thể (còn hàng / hết hàng)**.
   - Hỗ trợ intent mới `ORDER_STATUS`: khi khách hỏi *"Đơn #DH105 giao đến đâu rồi?"* → AI tra trực tiếp kho đơn hàng và trả lời chính xác trạng thái giao hàng + trạng thái thanh toán. Chỉ chuyển sang nhân viên (`Human Handoff`) khi khách **khiếu nại / đòi hủy / đổi địa chỉ** hoặc mã đơn không tồn tại.

### User Stories

- **US-01 (Duyệt 30 SP ảnh thật):** Là khách truy cập `/client4`, tôi thấy 30 sản phẩm thời trang có ảnh thật, lọc theo đủ 10 danh mục hoặc tìm kiếm theo tên/mã/alias/màu/chất liệu.
- **US-02 (Chọn màu/size chính xác):** Là khách bấm vào một sản phẩm, tôi chọn được màu & size, thấy ảnh biến thể và số lượng tồn kho chính xác của biến thể đó (nút mua bị khóa nếu biến thể hết hàng `stock_quantity = 0`).
- **US-03 (Giỏ hàng & Thanh toán):** Là khách hàng, tôi thêm 1 hoặc nhiều biến thể vào giỏ (hoặc bấm Mua ngay), mở giỏ hàng điền thông tin nhận hàng, chọn COD hoặc Chuyển khoản QR mô phỏng và đặt đơn thành công, nhận mã `#DHxxx`, tồn kho sản phẩm giảm tương ứng.
- **US-04 (Theo dõi & Cập nhật trạng thái đơn):** Là nhân viên tại `/admin4`, tôi thấy ngay đơn hàng khách vừa đặt ở tab **Đơn hàng** và cập nhật trạng thái qua 4 bước; bên `/client4` (cả màn hình Đơn hàng lẫn câu trả lời AI) phản ánh trạng thái mới ngay lập tức.
- **US-05 (Hỏi AI về sản phẩm & đơn hàng):** Là khách hàng, tôi hỏi AI về một mẫu (bằng tên, mã `P001` hoặc alias) để biết size/màu/tồn kho, hoặc hỏi tiến độ đơn `#DHxxx` để biết đang ở bước giao hàng nào.

---

## Data & API Contracts (Sẵn sàng nối Backend Spring Boot)

### 1. Mở rộng `ProductCategory` & `ProductDto` / `CatalogProductDto`
Bổ sung 10 danh mục khớp 100% với `sp/products_clothing.json` (giữ backward-compatible cho `phu_kien` nếu cần):

```ts
export type ProductCategory =
  | 'ao_thun'
  | 'so_mi'
  | 'ao_polo'
  | 'ao_khoac'
  | 'quan_jeans'
  | 'quan_kaki'
  | 'quan_short'
  | 'vay'
  | 'do_the_thao'
  | 'hoodie'
  | 'phu_kien';

export interface ProductVariantDto {
  sku: string;
  color: string;
  size: string;
  priceVnd: number;
  stockQty: number;
  imageUrl: string;
}
```

Mở rộng `ProductDto` và `CatalogProductDto` thêm các trường tùy chọn (không phá vỡ contract cũ):
- `imageUrl?: string`
- `variants?: ProductVariantDto[]`
- `aliases?: string[]`
- `style?: string`, `genderTarget?: string`, `season?: string`
- `specifications?: { fit?: string; design_detail?: string; care?: string }`

*(Tổng `stockQty` của sản phẩm = tổng `stockQty` của tất cả `variants`; `priceVnd` = giá thấp nhất trong các `variants`; `sizes` và `colors` = tập giá trị duy nhất từ `variants`.)*

### 2. Order & Payment Contracts (`contracts.ts`)

```ts
export type OrderStatus = 'PREPARING' | 'SHIPPING' | 'DELIVERING' | 'DELIVERED';
export type PaymentMethod = 'COD' | 'BANK_QR';
export type PaymentStatus = 'UNPAID' | 'PAID';

export interface OrderItemDto {
  productId: string;
  productCode: string;
  productName: string;
  variantSku: string;
  color: string;
  size: string;
  unitPriceVnd: number;
  quantity: number;
  imageUrl?: string;
}

export interface OrderDto {
  id: string;
  orderCode: string; // VD: DH101, DH102...
  customerName: string;
  customerPhone: string;
  shippingAddress: string;
  items: OrderItemDto[];
  subtotalVnd: number;
  shippingFeeVnd: number;
  totalVnd: number;
  paymentMethod: PaymentMethod;
  paymentStatus: PaymentStatus;
  status: OrderStatus;
  createdAt: string;
  updatedAt: string;
}

export interface CreateOrderRequest {
  customerName: string;
  customerPhone: string;
  shippingAddress: string;
  paymentMethod: PaymentMethod;
  items: {
    productId: string;
    variantSku: string;
    quantity: number;
  }[];
}
```

**Endpoints dự kiến khi nối Backend thật (`orderApiClient.ts`):**
- `POST /api/v1/orders` → Tạo đơn, trừ tồn kho, trả `OrderDto`.
- `GET /api/v1/orders` & `GET /api/v1/orders/{orderCode}` → Tra cứu danh sách / chi tiết đơn.
- `PATCH /api/v1/admin/orders/{orderCode}/status` → Admin/Staff cập nhật `OrderStatus` (`PREPARING` → `SHIPPING` → `DELIVERING` → `DELIVERED`, tự đánh dấu `PAID` nếu COD chuyển sang `DELIVERED`).

### 3. Mở rộng `IntentLabel`
Thêm `'ORDER_STATUS'` vào `IntentLabel` (hiển thị trên AI Inspector của `/admin4`: `ORDER_STATUS (Tra cứu đơn hàng)`).
- Quy tắc ưu tiên:
  - Tin nhắn có mã đơn `#DHxxx` / `DHxxx` + từ khóa khiếu nại/hủy/đổi địa chỉ (`khiếu nại`, `hủy`, `hoàn tiền`, `sai hàng`, `nhân viên`) → **Human Handoff** (giữ nguyên luật an toàn).
  - Tin nhắn có mã đơn `#DHxxx` / `DHxxx` + hỏi tình trạng (`đến đâu`, `trạng thái`, `giao chưa`, `kiểm tra đơn`) → **Intent `ORDER_STATUS`**, tra trực tiếp `ordersStore`: nếu tìm thấy thì trả lời trạng thái + thanh toán ngay; nếu không tồn tại thì báo không tìm thấy và gợi ý chuyển nhân viên.

### 4. Nguồn dữ liệu sản phẩm
- Copy hoặc import trực tiếp dữ liệu từ `sp/products_clothing.json` vào `frontend/src/mocks/productsClothing.json` (để Vite bundle sạch bên trong `frontend/`, không phụ thuộc đường dẫn ngoài root `frontend/`).
- `frontend/src/mocks/seedData.ts` map 30 sản phẩm + 180 biến thể + 60 alias thành `INITIAL_PRODUCTS` và tạo sẵn 2 đơn hàng mẫu (`DH101` đang `SHIPPING`, `DH102` đang `PREPARING`) để có thể test tra cứu ngay cả trước khi đặt đơn mới.

---

## Tech Stack

- **Framework:** React `18.3.1`, TypeScript `5.6.3`, Vite `5.4.10`
- **Icons:** `lucide-react` `0.454.0`
- **Testing:** Vitest `2.1.8`, `@testing-library/react` `16.0.1`, `jsdom` `25.0.1`
- **Không cài thêm thư viện npm mới** (QR mô phỏng vẽ bằng SVG nội bộ hoặc thẻ thông tin chuyển khoản sạch).

---

## Commands

```powershell
# Dev server (/client4 và /admin4)
cd frontend; npm run dev

# Kiểm tra TypeScript
cd frontend; npm run typecheck

# Chạy toàn bộ test
cd frontend; npm test

# Build production
cd frontend; npm run build
```

---

## Project Structure

```text
frontend/src/
├── mocks/
│   ├── productsClothing.json           # Bản sao dữ liệu 30 SP, 180 variants, 60 aliases từ sp/
│   └── seedData.ts                     # Map 30 SP + seed 2 đơn hàng mẫu (DH101, DH102)
├── types/
│   └── contracts.ts                    # Bổ sung ProductVariantDto, OrderDto, OrderStatus, ORDER_STATUS intent
├── services/
│   ├── mockBackendService.ts           # Thêm ordersStore (cross-tab sync), trừ tồn kho variant, AI tra variant/alias/order
│   └── orderApiClient.ts               # Client tạo/tra cứu/cập nhật đơn hàng (mock + sẵn hook real API)
├── hooks/
│   ├── useCatalog.ts                   # Mở rộng 10 danh mục + tìm kiếm theo alias/SKU/màu/chất liệu
│   └── useCart.ts                      # Quản lý giỏ hàng (localStorage ai_team4_cart_v1)
├── components/
│   ├── storefront/
│   │   ├── ProductCard.tsx             # Ảnh thật + fallback, giá, badge còn/hết, nút Xem/Mua & Hỏi AI
│   │   ├── ProductCatalog.tsx          # Grid 30 SP + bộ lọc 10 danh mục + callback chọn xem/mua
│   │   ├── ProductDetailModal.tsx      # (Mới) Chọn màu (đổi ảnh), chọn size, tồn kho SKU, Thêm vào giỏ / Mua ngay
│   │   ├── CartCheckoutDrawer.tsx      # (Mới) Giỏ hàng + form đặt hàng + chọn COD / QR mô phỏng
│   │   └── OrderTrackerModal.tsx       # (Mới) Danh sách đơn & tra cứu mã #DHxxx với thanh tiến trình 4 bước
│   └── admin/
│       ├── AdminDashboard.tsx          # Thêm tab 'ORDERS' + formatIntentLabel cho ORDER_STATUS
│       └── OrderManager.tsx            # (Mới) Danh sách đơn + nút cập nhật 4 trạng thái đồng bộ real-time
├── apps/
│   ├── StorefrontApp.tsx               # Gắn nút Đơn hàng + Giỏ hàng (có badge số lượng) lên header /client4
│   └── AdminApp.tsx                    # Giữ nguyên cấu trúc cổng quản trị + QA Tools
└── __tests__/
    ├── ecommerceFlow.test.tsx          # (Mới) Test 30 SP, chọn variant, giỏ hàng, thanh toán, trừ kho, đổi trạng thái đơn & AI ORDER_STATUS
    └── (các file test hiện có)         # Cập nhật các assert phụ thuộc mã cũ SP001 -> P001 nếu cần, đảm bảo pass 100%
```

---

## Code Style

- TypeScript strict, không dùng `any`.
- Mỗi ảnh sản phẩm đều có `loading="lazy"` và `onError` fallback sang placeholder SVG gọn để không bao giờ vỡ giao diện nếu CDN bên ngoài chặn hotlink.
- Đặt `data-testid` rõ ràng cho các luồng chính (`product-card-P001`, `ask-bot-P001`, `cart-toggle-btn`, `checkout-submit-btn`, `order-tracker-btn`, `admin-tab-orders`, `order-status-select-DH...`).

---

## Testing Strategy

- **Regression tests (bắt buộc pass 100%):**
  - Rà soát và cập nhật mã sản phẩm mẫu (`SP001` → `P001`, tên sản phẩm tương ứng) trong các test cũ (`editorialFlow.test.tsx`, `ProductCatalog.test.tsx`, `ChatWidget.test.tsx`, `staffQueueAndRbac.test.tsx`, `dualWebIsolation.test.tsx`) để khớp bộ 30 sản phẩm mới mà **không xóa bỏ bất kỳ kịch bản kiểm thử nào**.
- **New tests (`src/__tests__/ecommerceFlow.test.tsx`):**
  1. Danh mục `/client4` hiển thị đủ 30 sản phẩm từ `productsClothing.json`, có ảnh thật, lọc được theo 10 danh mục và tìm được theo `alias` (VD: `"tee regular nam"` → `P001`).
  2. Mở chi tiết `P001`, chọn màu/size, thêm vào giỏ hàng, mở Cart Drawer thanh toán COD/QR → tạo mã đơn `DH...`, tồn kho biến thể giảm đúng số lượng đặt, đơn xuất hiện trong `OrderTrackerModal`.
  3. Chặn đặt hàng khi biến thể hết hàng (`stockQty === 0`, VD: `P030-BLK-XL`).
  4. Admin tại `/admin4` (tab `Đơn hàng`) chuyển trạng thái đơn từ `PREPARING` → `SHIPPING` → `DELIVERING` → `DELIVERED` thành công và lưu xuống `localStorage`.
  5. AI Chat trả lời đúng `size / màu / còn hàng hay hết` khi hỏi `P001` và trả lời đúng trạng thái khi hỏi `"Đơn #DH101 giao đến đâu rồi?"`; vẫn handoff sang nhân viên khi khách nhắn khiếu nại/hủy đơn.

---

## Boundaries

- **Always:**
  - Chạy `npm run typecheck`, `npm test`, `npm run build` và đảm bảo pass 100% trước khi kết thúc.
  - Giữ sạch tách biệt 2 web (`/client4` không lộ admin/QA/chữ kỹ thuật; `/admin4` không có chế độ `Song song`).
  - Giữ Cross-Tab Sync (`localStorage` + `BroadcastChannel`) hoạt động cho cả `ordersStore` và `productsStore` (khi khách đặt đơn ở `/client4`, tab `/admin4` thấy ngay đơn mới và tồn kho mới).
- **Ask first:**
  - Thêm bất kỳ thư viện npm mới nào.
  - Sửa mã nguồn Backend Spring Boot hoặc file `.md` khác.
- **Never:**
  - Xóa hoặc skip test case hiện có để làm xanh test.
  - Cho phép đặt hàng vượt quá tồn kho biến thể hoặc với giỏ hàng rỗng / thiếu Tên, SĐT, Địa chỉ.

---

## Success Criteria

1. `/client4` hiển thị 30 sản phẩm (`P001`–`P030`) kèm ảnh thật, lọc đủ 10 danh mục, tìm được bằng tên/mã/alias.
2. Bấm vào sản phẩm mở được modal chi tiết chọn màu (đổi ảnh theo màu) & chọn size kèm tồn kho chính xác từng SKU; biến thể `stockQty = 0` không cho thêm vào giỏ.
3. Thêm vào giỏ hàng hoặc bấm Mua ngay → thanh toán (COD hoặc QR mô phỏng) tạo ra mã đơn `#DHxxx`, trừ tồn kho biến thể ngay lập tức.
4. Mục **Đơn hàng** trên `/client4` hiển thị tiến trình 4 bước (`Đang chuẩn bị đơn` → `Đang vận chuyển` → `Đang giao hàng` → `Đã giao`); tab **Đơn hàng** trên `/admin4` cập nhật trạng thái và đồng bộ real-time sang `/client4`.
5. Hỏi AI trong chat về sản phẩm (`P001` / alias) ra đúng size, màu, còn/hết hàng; hỏi trạng thái đơn (`#DH101` hoặc đơn vừa đặt) ra đúng trạng thái hiện tại; khiếu nại/hủy đơn vẫn chuyển nhân viên như cũ.
6. `cd frontend && npm run typecheck && npm test && npm run build` pass 100%.

---

## Out of Scope (Deferred — V2 Backlog)

- **Backend Spring Boot (`orders` table, Flyway migration, REST API thật):** Deferred — làm ở giai đoạn ghép Backend sau khi Frontend ổn định.
- **Tài khoản đăng nhập khách hàng:** Deferred — khách vẫn dùng Guest Session + lưu đơn trên trình duyệt.
- **Cổng thanh toán thật (VNPay / MoMo / Stripe):** Deferred — dùng COD và QR chuyển khoản mô phỏng.
- **Mã giảm giá, hủy đơn / hoàn tiền tự động:** Deferred — xử lý qua nhân viên CSKH (`Human Handoff`).

---

## Open Questions

*(Không có câu hỏi mở chặn triển khai — toàn bộ thiết kế đã khớp với các quyết định bạn vừa chốt.)*
