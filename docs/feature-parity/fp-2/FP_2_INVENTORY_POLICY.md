# FP.2 — Inventory policy

Nguồn số lượng duy nhất là `attributes_json.fashion.variants` đã qua `FashionProductFacts.read`. `source.variants` chỉ là projection/metadata: nếu có phải khớp tập pair và số lượng; không cộng hai projection. `products.stock_qty` không chứng minh tồn Fashion và không được ghi đè canonical read. Không cập nhật hàng loạt DB.

`FashionInventory` là value object read-only dùng chung cho AI, Public và Admin. API trả `attributes.inventory` (total, colors, sizes, pair quantity/status); Frontend đọc projection này, giữ source metadata cho ảnh/variant SKU và legacy checkout.

| Trạng thái | Ý nghĩa |
|---|---|
| KNOWN_POSITIVE | Tập variant được hỏi xác minh đầy đủ, tổng >0; available=true |
| KNOWN_ZERO | Tập tồn tại và toàn bộ số lượng xác minh, tổng=0 |
| UNKNOWN | Thiếu inventory/variant list hoặc có quantity null/missing trong tập cần cộng |
| NOT_FOUND | Có inventory nhưng không tồn tại tập/pair được hỏi; không gán quantity=0 |
| INVALID_DATA | Malformed, âm, duplicate, field identity sai/thiếu, overflow hoặc projection mismatch |

Tổng chỉ cộng các pair khai báo đúng một lần, không suy ra tích Descartes; pair không khai báo là NOT_FOUND. Unknown quantity làm tổng chứa nó unknown; subset khác đủ dữ liệu vẫn có thể known. Không suy tổng chính xác khi quantity bắt buộc thiếu. Các fixture malformed chỉ chạy pure tests; không đưa vào DB Owner.

Lookup invalid inventory fail-closed; Catalog hiển thị unknown thay vì số legacy. Frontend giữ null qua DTO/Admin/Modal; không đổi null thành0. Không checkout khi quantity chưa biết. FP-030 là known zero, không phải unknown.

Admin patch khóa row trong transaction rồi kiểm tra stock và colors/sizes. Giá trị đối nghịch variants bị409 INVENTORY_CONFLICT trước UPDATE; null legacy aggregate được giữ. Material/description metadata vẫn dùng đường CRUD hiện hành. Không xây variant CRUD. Tạo/sửa tổng Fashion khi chưa có canonical variants không được xem là stock đã xác minh; nhập số đối nghịch bị từ chối có chủ đích.

Material/description đọc field hiện hành, fallback source khi field chưa có; explicit null/empty vẫn là unknown. AI trả các facts đã xác minh và nêu rõ phần thiếu bằng CLARIFY, giữ BOT_ACTIVE; không bịa phần thiếu. Legacy/electronics policy được giữ nguyên.
