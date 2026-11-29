# BE-23 — FAQ matching theo intent và subtopic

## Căn cứ và catalog

FR-08 và BR-CT-01 yêu cầu tra FAQ theo khóa và chỉ lấy hàng active. BR-01 và BR-03 tách chính sách chung khỏi trạng thái đơn hàng, hoàn tiền cá nhân và khiếu nại. Roadmap yêu cầu phân biệt phí giao với thời lượng giao. BE-CR-01 giữ nguyên taxonomy FAQ. V2 chỉ đổi CHECK constraint của prediction.

V1 lưu `id`, `intent_code`, `subtopic`, `question`, `answer_template`, `is_active` và `updated_at`. Partial unique index `uq_faqs_active_intent_subtopic` giới hạn tối đa một FAQ active cho mỗi cặp intent/subtopic. Các hàng inactive lịch sử có thể cùng khóa. Taxonomy legacy gồm `PRODUCT_SEARCH`, `PRODUCT_INFO`, `SHIPPING_POLICY`, `RETURN_POLICY`, `HUMAN_SUPPORT` và `OTHER`.

Đã đối chiếu file nguồn v2.1.0 của Data Owner và [seed canonical đã bàn giao](../../backend/scripts/seed/electronics-retail-v2.1.0.sql). Nguồn có 100 FAQs, 99 active, 1 inactive. Có 36 template dùng placeholder `{{key}}` với 14 key khác nhau. Seed có 36 active FAQs và toàn bộ template đang là văn bản tĩnh. Phân bố seed gồm 13 PRODUCT_SEARCH, 16 PRODUCT_INFO, 3 SHIPPING_POLICY và 4 RETURN_POLICY. Canonical FAQ có UUID ổn định theo mapping BE-10.

## Mapping đã duyệt

| PhoBERT | Legacy FAQ | Subtopic | Cụm áp dụng và phạm vi |
| --- | --- | --- | --- |
| `SHIPPING_INFO` | `SHIPPING_POLICY` | `SHIPPING_FEE` | “phí ship”, “phí vận chuyển”, “giao hàng có mất phí không” |
| `SHIPPING_INFO` | `SHIPPING_POLICY` | `SHIPPING_TIME` | “bao lâu thì nhận được hàng”, “mất mấy ngày giao hàng”, “thời gian giao hàng là bao lâu”. Khóa lookup đã duyệt. Canonical seed hiện thiếu hàng. |
| `SHIPPING_INFO` | `SHIPPING_POLICY` | `SHIPPING_SCHEDULE` | “chọn giờ giao hàng”, “chọn khung giờ giao” |
| `SHIPPING_INFO` | `SHIPPING_POLICY` | `SHIPPING_MULTIPLE_ITEMS` | “mua nhiều món thì có giao cùng một lần”, “gộp đơn giao chung” |
| `RETURN_REFUND` | `RETURN_POLICY` | `RETURN_CONDITIONS` | “điều kiện đổi trả”, “có thể đổi hoặc trả sản phẩm không” |
| `RETURN_REFUND` | `RETURN_POLICY` | `INSPECT_ON_DELIVERY` | “kiểm tra khi nhận hàng”, “nhận hàng điện tử thì nên kiểm tra những gì” |
| `RETURN_REFUND` | `RETURN_POLICY` | `MISSING_ACCESSORY` | “thiếu phụ kiện”, “hộp không có phụ kiện” |
| `RETURN_REFUND` | `RETURN_POLICY` | `EXCHANGE_WRONG_VARIANT` | “nhận nhầm màu hoặc cấu hình”, “nhận sai phiên bản” |
| `RETURN_REFUND` | `RETURN_POLICY` | Refund, thời hạn đổi trả, quy trình ngoài catalog | Chưa có FAQ canonical cho các chính sách này. Trả `UNSUPPORTED_SUBTOPIC`. |
| `COMPLAINT`, `FALLBACK`, `GREETING`, `ORDER_STATUS`, `PAYMENT_INFO`, `PRODUCT_COMPARISON`, `PRODUCT_INFO`, `PRODUCT_RECOMMENDATION`, `PROMOTION` | Không map | Không có | `UNSUPPORTED_INTENT` hoặc outcome context khi nhận diện được yêu cầu cá nhân. Product Lookup giữ riêng. |

`SHIPPING_TIME` có trong V1, BE-01 và fixture BE-10, chưa có hàng trong seed canonical. Câu nguồn `shipping/eta` dùng `{{source_url}}` và `{{product_name}}`, nên thuộc nhóm hoãn fact binding. Backend Owner duyệt khóa `SHIPPING_TIME` cho câu hỏi thời lượng. Với seed hiện có, lookup trả `FAQ_NOT_AVAILABLE`. `SHIPPING_SCHEDULE` chỉ dùng cho chọn khung giờ. Chỉ có fixture tổng hợp cho thời lượng trong PostgreSQL integration. Để có FAQ thời lượng cho demo cần Data Owner bàn giao và duyệt nội dung riêng.

Đã đối chiếu câu hỏi của đủ 36 dòng canonical trong unit test. Cả 7 hàng thuộc hai intent FAQ được grammar nhận diện đúng khóa. 29 hàng còn lại nằm ngoài mapping, gồm 13 PRODUCT_SEARCH và 16 PRODUCT_INFO. Giữ nguyên taxonomy lưu prediction, ML wire và FAQ.

## Quy tắc phrase và kết quả

`FaqMatchingService.match(customerText, intent)` nhận nhãn PhoBERT có kiểu và text tối đa 4.000 Unicode scalar, giữ dấu qua NFC, lowercase và chuẩn hóa khoảng trắng giống BE-21. Pattern cố định dùng biên từ Unicode. Chỉ các subtopic thuộc intent đã map thành candidates. Nếu phát hiện cue khác intent cùng với topic trong intent, giữ ambiguity. Các pattern và candidates hữu hạn, state xử lý nằm trong từng lời gọi.

Nhiều topic độc lập trả `MULTIPLE_TOPICS`. Phủ định hoặc lựa chọn phát hiện sát cụm từ trả `AMBIGUOUS_SUBTOPIC`. “Giao hàng có mất phí không?” vẫn khớp phí. Câu chung thiếu topic trả `SUBTOPIC_NOT_RECOGNIZED`. Những trường hợp grammar nhận ra nhưng catalog chưa có, như refund hoặc thời hạn đổi trả, trả `UNSUPPORTED_SUBTOPIC`. Grammar có phạm vi cố định và không suy diễn từ cách diễn đạt tự do.

Cue như “đơn hàng của tôi”, mã đơn cụ thể và “chưa được hoàn tiền” trả `PERSONAL_CASE`. Tham chiếu “đơn này”, khiếu nại hoặc yêu cầu gặp người thật trả `UNRESOLVED_CONTEXT`. Các outcome này kết thúc trước lookup, kể cả khi có câu hỏi FAQ chung trong cùng tin nhắn.

## Truy vấn và an toàn template

Chỉ truy vấn khi có một subtopic rõ. Spring Data JPA đọc projection theo đúng intent legacy, subtopic và active, với tham số bind và giới hạn hai hàng. Transaction read-only có timeout 5 giây. Không có hàng active trả `FAQ_NOT_AVAILABLE`. Nhiều hàng hoặc key bất thường trả `CATALOG_INCONSISTENCY`. Lỗi query hoặc lỗi lấy transaction trả `DATABASE_FAILURE`. Log chỉ ghi outcome cố định.

Evidence của `MATCHED` gồm UUID, legacy intent, subtopic và `answer_template` nguyên văn từ hàng active. Template rỗng, sai Unicode, quá 4.000 scalar, có control ngoài tab/CR/LF hoặc dùng dấu ngoặc nhọn hay marker `<%`/`%>` bị coi là `UNUSABLE_TEMPLATE`. Dấu câu và ký tự thường trong template tĩnh được giữ. Service xử lý template như dữ liệu, giữ nội dung ra khỏi diagnostic và không chạy binding hoặc render.

BE-24 nhận original intent, mapped intent, candidates, outcome và evidence nếu match. BE-24 dùng dữ liệu này cùng policy eligibility và confidence của riêng mình. BE-23 không sinh quyết định hoặc BOT reply và không thay đổi worker BE-20.

## PostgreSQL và kiểm chứng

Database `ai_chatbot_be23_it` chỉ áp V1 với checksum `159877715` qua role `_migrator`. App chỉ SELECT `faqs(id,intent_code,subtopic,answer_template,is_active)`. Fixture chỉ INSERT `faqs(intent_code,subtopic,question,answer_template,is_active)`. Đã kiểm quyền, PostgreSQL từ chối INSERT từ runtime và unique index từ chối khóa active trùng. Snapshot app đọc được giữ fingerprint qua lookup. Migrator xác minh 11 hàng đều là fixture tổng hợp. History và ACL giữ nguyên, đã dọn và xác minh vắng mặt cả bốn tài nguyên. Dev/shared nằm ngoài phạm vi.

| Yêu cầu | Rule hoặc query | Test | Kết quả |
| --- | --- | --- | --- |
| FR-08, BR-CT-01 | Mapping cố định, phrase có biên từ và query exact active | All-intents unit, mandatory fee/time/schedule | Giữ nhãn gốc, ba khóa riêng, không chọn FAQ vắng mặt |
| BR-01, BR-03 | Guard context trước query | Personal, complaint, mixed topics, missing topic | Giữ outcome riêng, không trả evidence khi không đủ điều kiện |
| Canonical seed | Đối chiếu grammar với câu hỏi từng hàng | `rulesCoverApprovedPolicyRowsAndReserveDurationWithoutClaimingItExistsInSeed` | 7/36 đúng policy, 29 ngoài mapping. `SHIPPING_TIME` vắng mặt. |
| FAQ active và truy xuất template | Projection đọc đúng key, kiểm static template | PostgreSQL fixture active/inactive, duplicate, template invalid/placeholder | Nguyên văn từ hàng đúng. Khóa inactive/thiếu và template không dùng được có outcome riêng. |
| Giới hạn và lỗi | Shared Unicode, pattern tĩnh, role SELECT-only | Unicode, oversized, concurrency, mocked DB failures, PostgreSQL ACL | Bounded, diagnostics an toàn, DB failure tách khỏi missing |

Chạy `mvnw.cmd -o -B -ntp verify` và `mvnw.cmd -o -B -ntp -Ppostgres-it -Dtest=FaqMatchingServiceTest -Dit.test=FaqMatchingIT verify` từ Backend bằng Java 21.0.10 và Maven 3.9.12. Evidence ở thư mục ignored `backend/target/be23-final/`. Shared database regression, live PhoBERT và policy lookup trên dữ liệu demo thật nằm ngoài phạm vi kiểm chứng.

## AI Usage Log

Codex đối chiếu SRS, roadmap, schema, seed canonical, nguồn Data Owner và hợp đồng BE trước. Backend Owner duyệt mapping, khóa thời lượng và phạm vi disposable. Codex triển khai matcher, chạy regression, thử PostgreSQL, đối chiếu quyền, dữ liệu và Git. Technical self-review kiểm boundaries, phrase, template và các trường hợp chưa hỗ trợ.
