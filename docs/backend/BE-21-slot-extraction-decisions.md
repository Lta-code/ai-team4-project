# BE-21 — Trích xuất slot và chuẩn hóa entity

## Nguồn và phạm vi

SRS BR-CT-02 yêu cầu tách giá trần, danh mục, thuộc tính và mã/tên sản phẩm khỏi nhãn intent. Roadmap BE-21 yêu cầu kiểm câu “tai nghe Bluetooth dưới 300k”. Quyết định D-04 về giới hạn slots và ngữ cảnh nhiều lượt vẫn cần xác nhận trong SRS. BE-CR-01 chuyển NER sang PhoBERT với hai loại `PRODUCT` và `COLOR`. Wire contract BE-18 giữ nguyên thứ tự, cụm lặp và văn bản entity, đồng thời cho phép danh sách rỗng.

BE-21 chuẩn bị tiêu chí tìm kiếm để BE-22 kiểm active catalog và xác định số kết quả phù hợp. BE-24 dùng tiêu chí, issues, facts và policy đã duyệt để chọn quyết định nghiệp vụ. BE-21 không cần kết nối PostgreSQL hoặc ML.

## Ma trận nguồn dữ liệu

| Trường | Nguồn | Kiểu đích | Chuẩn hóa hoặc kiểm tra |
| --- | --- | --- | --- |
| Cụm sản phẩm và màu | `MlAnalysis.entities` | Evidence có kiểu `PRODUCT` hoặc `COLOR` | Giữ nguyên surface, thứ tự và cụm lặp. Derive NFC, lowercase `Locale.ROOT`, gộp Unicode whitespace. Kiểm cụm có xuất hiện trong CUSTOMER text. |
| SKU | `products.sku VARCHAR(80)`, unique, cùng seed BE-10 | String candidate | Cả 28 SKU seed dùng dạng `RT-(DT\|LT\|PC\|TB\|MH\|PK)-ddd`. Chuỗi đúng dạng vẫn cần BE-22 tra identity. |
| Danh mục | `products.category VARCHAR(120)`, có thể NULL | Category candidate | Sáu giá trị hiện có gồm `dien_thoai`, `laptop`, `may_tinh_de_ban`, `may_tinh_bang`, `man_hinh`, `phu_kien`. |
| Giá | `products.price NUMERIC(12,2)`, có thể NULL | BigDecimal VND | Miền schema từ `0.00` đến `9999999999.99` cho giá có dữ liệu. Phép đổi phải chính xác đến hai chữ số thập phân. |
| Thuộc tính | `products.attributes_json JSONB OBJECT` và seed BE-10 | Tiêu chí kiểu String hoặc Integer | Seed có `accessory_type` và `connection` dạng String, `ram_gb` và `storage_gb` dạng Integer. Cả 28 hàng thiếu key `color` hoặc `colors`. |

Nguồn catalog là [seed v2.1.0 đã bàn giao](../../backend/scripts/seed/electronics-retail-v2.1.0.sql). `accessory_type` gồm Chuột, Bàn phím, Bộ sạc và Hub. `connection` có Bluetooth, USB có dây và USB-C sang HDMI. Kiểu dữ liệu được đối chiếu trực tiếp từ payload seed và Product entity. Giá, tồn kho, thuộc tính NULL hoặc thiếu key vẫn cần được BE-22 xử lý theo dữ liệu thực.

## Quyết định đã duyệt

Backend Owner duyệt vocabulary từ seed, giá trần/sàn và khoảng VND, xử lý NER có provenance, cùng điều kiện completeness theo intent trong yêu cầu “BE-21 — POLICY APPROVAL & CONTINUATION”.

### NER, SKU và completeness

`SlotExtractor` là lớp Java thuần. Kết quả immutable gồm CUSTOMER text nguyên bản, NER evidence theo thứ tự, ứng viên tên/SKU/danh mục, thuộc tính có kiểu, điều kiện giá, criteria chưa xử lý được và issues. Mỗi issue mang một trạng thái `MISSING`, `AMBIGUOUS`, `INVALID` hoặc `UNSUPPORTED`. Customer text giữ trong kết quả transient để kiểm lại ngữ cảnh, nằm ngoài diagnostic `toString`.

NER là nguồn ứng viên tên và màu. Cụm cần xuất hiện nguyên văn trong tin nhắn và khớp biên từ sau chuẩn hóa. Cụm sai vẫn hiện diện dưới dạng evidence với `supportedByText=false`. Các cụm được chuẩn hóa riêng bằng NFC, lowercase theo `Locale.ROOT` và gộp whitespace. Dấu tiếng Việt, chữ số, dấu cộng, dấu gạch ngang, hậu tố model và dung lượng trong tên được giữ. Chuỗi deictic như “mẫu này” cần thêm ngữ cảnh.

SKU lấy từ nguyên token theo dạng seed, đưa về uppercase. Dữ liệu sai sau nhãn `SKU` hoặc tiền tố `RT-` sinh `INVALID_SKU`. Nếu một NER PRODUCT trùng với SKU có trong text, hai evidence cùng đại diện một tham chiếu từ vựng. Cụm ngắn chỉ xuất hiện bên trong tên dài không tạo thêm ứng viên độc lập để đủ điều kiện comparison. Việc đối chiếu trong text dùng vị trí cục bộ, không cung cấp NER offsets.

| Intent | Điều kiện đủ evidence |
| --- | --- |
| `PRODUCT_INFO` | Ít nhất một tên cụ thể từ PRODUCT hoặc SKU hợp lệ về cú pháp. Nhiều tham chiếu sinh issue mơ hồ. |
| `PRODUCT_COMPARISON` | Ít nhất hai tham chiếu khác nhau có dấu hiệu xuất hiện độc lập trong text. Hai ứng viên vẫn có thể trỏ cùng một hàng ở BE-22. |
| `PRODUCT_RECOMMENDATION` | Danh mục có nghĩa, tham chiếu sản phẩm hoặc bộ lọc được hỗ trợ. Số tiền đứng riêng không đáp ứng điều kiện này. |
| `GREETING`, `FALLBACK` và các intent còn lại | Không yêu cầu slot sản phẩm. |

Giữ mọi COLOR entity, kể cả lặp. Evidence nhiều màu, phủ định hoặc lựa chọn sinh issue thích hợp. Nếu có nhiều tham chiếu sản phẩm, ghi mơ hồ liên kết màu. Catalog hiện thiếu trường màu, nên màu xuất hiện trong criteria chưa hỗ trợ và không sinh bộ lọc catalog.

### Vocabulary và đơn vị thuộc tính

Alias trực tiếp gồm “điện thoại”, “laptop”/“máy tính xách tay”, “máy tính để bàn”/“PC”, “máy tính bảng”, “màn hình” và “phụ kiện”. Hỗ trợ slug gốc. Tên loại phụ kiện trong seed tạo category `phu_kien` cùng `accessory_type` đúng case. Tiêu chí như “tai nghe”, loại ngoài vocabulary đã biết hoặc giá trị ngoài danh mục sau nhãn “danh mục” được giữ riêng với `UNKNOWN_CATEGORY`. “Màn hình 6,7 inch” là yêu cầu thông số ngoài grammar MVP.

Hỗ trợ `connection` với đúng ba giá trị seed. `ram_gb` và `storage_gb` nhận số nguyên dương trong miền Java Integer kèm `GB` và nhãn rõ, ví dụ “RAM 16GB”, “16GB RAM”, “SSD 512GB” hoặc “bộ nhớ trong 256GB”. Dung lượng đứng riêng ngoài tên vẫn mơ hồ. TB/GiB/MB, khoảng dung lượng, phiên bản Bluetooth, một số thông số thường gặp và thuộc tính ngoài danh sách sau nhãn “thuộc tính” được giữ dưới dạng issue khi phát hiện. Phủ định hoặc lựa chọn nhận diện được giữ làm criteria chưa xử lý. Nhiều giá trị khác nhau của cùng thuộc tính sinh issue. Danh sách quy tắc có kiểm soát và không nhận diện mọi cách diễn đạt tự do.

### Grammar giá VND

| Dạng | Giá trị |
| --- | --- |
| “dưới”, `<` | LT |
| “không quá”, “tối đa”, `<=`, `≤` | LTE |
| “trên”, `>` | GT |
| “ít nhất”, “tối thiểu”, `>=`, `≥` | GTE |
| “từ 500k đến 1 triệu” | GTE 500000.00 và LTE 1000000.00. Cả hai đầu cần đơn vị rõ. |
| “300 nghìn”, “2,5 triệu” | `AMOUNT_ONLY`, kèm issue vì thiếu toán tử. |

`k`/“nghìn”/“ngàn” nhân 1.000, “triệu” nhân 1.000.000, “đồng”/`VND` giữ nguyên. Dấu phẩy dùng cho thập phân. Dấu chấm nhóm ba chữ số chỉ nhận với đơn vị VND trực tiếp như “300.000 đồng”. Giá dùng BigDecimal với hai chữ số thập phân chính xác. Giá âm, quá miền hoặc cần làm tròn sinh `INVALID_PRICE`. Kiểm giao các biên theo bước 0,01 VND để phát hiện miền rỗng, kể cả khoảng “trên 0,01 và dưới 0,02” với hai đơn vị VND rõ ràng.

Dạng “dưới 300” thiếu đơn vị. “2.500” đứng riêng thiếu evidence giá. “2.500 triệu” mơ hồ về dấu phân cách. Ngoại tệ, xấp xỉ, giảm giá, trả góp, tiền cọc, giá ghép khẩu ngữ và khoảng rút gọn được flag theo grammar nhận diện. Số model, SKU, dung lượng, phiên bản Bluetooth và kích cỡ màn hình không tự thành tiền.

## Handoff cho BE-22 và BE-24

BE-22 cần đọc `issues` và `unresolved` trước khi áp bộ lọc. Không bỏ tiêu chí chưa xử lý để trả kết quả gần đúng. Đặc biệt, “tai nghe Bluetooth dưới 300k” giữ loại được yêu cầu riêng, giữ Bluetooth và LT 300000.00. Giá hoặc stock NULL vẫn là unknown khi đọc facts. BE-24 quyết định cần thêm thông tin hay hành động khác dựa trên policy, evidence và facts từ lookup. Không có consumer mới nối vào worker BE-20 trong task này.

## Traceability và ví dụ tổng hợp

| Yêu cầu | Quy tắc | Test | Kết quả kỳ vọng |
| --- | --- | --- | --- |
| BR-CT-02, ví dụ roadmap | Tách loại, kết nối, biên giá | `SlotExtractorTest.headphoneExampleKeepsTheRequestedTypeInsteadOfRetrievingABluetoothMouse` | Unsupported category tai nghe, Bluetooth, LT 300000.00, không đổi category |
| FR-07, BE-10 | Dùng đúng taxonomy, SKU và kiểu thuộc tính seed | `resolvesOnlyCatalogBackedCategoryValues`, `extractsCompleteCanonicalSkuCandidateWithoutCatalogLookup`, `extractsPositiveTypedRamAndStorageCriteria` | 6 category, SKU dạng canonical, RAM/storage kiểu Integer |
| BE-CR-01, BE-18 | Giữ PRODUCT/COLOR nguyên bản và ứng viên tách riêng | `preservesOrderedRepeatedEntityEvidenceAndRedactsDiagnostics`, `keepsConflictingEntitiesVisibleWithoutUsingThemAsProductReferences` | Thứ tự và cụm lặp bất biến, NER lệch text có issue |
| Quy tắc comparison | Ít nhất hai tham chiếu từ vựng độc lập | `comparisonRequiresIndependentReferencesAndDoesNotPickTheFirst` | iPhone 17 và iPhone 17 Pro tách được khi nêu riêng. Lặp/nested thiếu ứng viên |
| Giữ uncertainty | Kiểm intent, màu và thuộc tính chưa hỗ trợ | `doesNotUseGenericOrDeicticEntityAsASpecificProduct`, `preservesColorNegationAlternativesAndUncertainAssociation`, `retainsUnsupportedInvalidOrAmbiguousAttributes` | “Laptop mẫu này” thiếu tên. Màu đen/trắng giữ evidence. RAM 0GB invalid, SSD 1TB unsupported |
| Grammar VND | Scale chính xác và kiểm tổ hợp biên | `PriceExpressionsTest` | Phân biệt LT/LTE/GT/GTE. Giá vượt `NUMERIC(12,2)` hoặc miền rỗng sinh issue |
| BE-15, BE-20 | Input hữu hạn, xử lý đồng thời độc lập | `SlotInputTest`, `handlesMaximumTextRepeatedNumericTokensAndOversizedRejection`, `callsCanShareExtractorWithoutSharingRequestState` | 4.000 scalar, tối đa 2.500 entities và 65.536 UTF-16 units tổng. Regex tĩnh, input lỗi được báo an toàn |

## Kiểm chứng

Chạy `.\mvnw.cmd -o -B -ntp verify` từ thư mục Backend với JDK 21.0.10. Default suite kiểm tương thích BE-18/20. Evidence ở thư mục ignored `backend/target/be21-final/`, gồm snapshot catalog, lệnh, test output và Git review. Các fixture NER là tổng hợp. Kết quả không đánh giá độ chính xác của PhoBERT live hoặc khả năng lookup catalog PostgreSQL.

## AI Usage Log

Codex đối chiếu BE-01, SRS, roadmap, contract ML, schema, seed BE-10 và AJBEF v1.0, sau đó triển khai parser và các test tham số, biên, phủ định, concurrency. Backend Owner duyệt ba nhóm chính sách trước khi hoàn tất implementation. Technical self-review kiểm precision, textual evidence, biên Unicode, regex, contract BE-18/20 và phạm vi Git.
