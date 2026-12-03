# FP.0 — Feature parity và product experience

Thu thập bằng chứng 03/12/2026; bàn giao 04/12/2026 theo thời gian phiên làm việc. Chỉ audit; **chưa triển khai FP.1–FP.7**.

## Baseline và nguồn đối chiếu

- Workspace `D:\Uet\Third_Year\AI\Project\ai-team4-integration`; branch `feature/ai-product-experience`; HEAD `5f17781`.
- Đã fetch origin thành công bằng `git fetch --no-prune origin`. Reference Frontend `77fedb5771c4199062a425eaa1aeded64f3b8453`; Backend `bf58bec14c120cd7fb37720eefd16504bbe401d9`.
- Tag annotated `v0.2.0-stable-demo` peel về `5f177819de7daab09663514fb8f4d654fd0d3fb0`. Không sửa integration/main/tag/reference branch, không merge/push.
- Tham chiếu source thật bằng Git blobs, không merge cả nhánh. Các refs trong CSV có format `commit:path:line`, trỏ đúng bản source đã đọc.
- Đã đọc audit 175-case, AI.1 và hotfix. AUD-01..05 đã được AI.1 xử lý một phần/toàn phần theo evidence; AUD-11/12 đã sửa ở hotfix. Không gán lại các defect đó cho bản hiện tại chỉ vì báo cáo cũ còn FAIL.

## Kết luận kỹ thuật

Nên tiếp tục **một Real application hiện có**. React đã có phần lớn presentation cần dùng lại; thiếu hụt chính là fact coverage và contract/persistence metadata từ Spring. Không cần chatbot thứ hai, retrain, LLM/RAG/vector DB hay thay WebSocket server.

1. **P0 — Ask AI chưa đủ dùng:** 30/30 prompt do Storefront hiện sinh đều resolve đúng sản phẩm nhờ full name, nhưng HANDOFF vì REQUIRED_STOCK_UNKNOWN. Thay legacy code bằng canonical SKU vẫn 30/30 HANDOFF. Xem `ASK_AI_ROOT_CAUSE.md`.
2. **P0 — Stock chưa thống nhất:** 30 DB product stock_qty NULL nhưng có 180 canonical variants; tổng xác định ở cả 30, kể cả FP-030=0. AI đọc product-level NULL, còn Catalog cộng source variants. Theo màu hoặc size riêng cũng chưa trả số tồn.
3. **P0 — Câu hỏi rõ bị trả khác fact:** chất liệu FP-004 nhận giá/màu/size; mô tả nhận AMBIGUOUS_PRODUCT. Không nên coi AUTO_REPLY là câu trả lời đủ/đúng câu hỏi.
4. **P0 prerequisite / P1 UX — Thiếu structured BOT response:** messages/DTO hiện chỉ có text, không metadata. Widget có renderer cards/QR nhưng Real không cung cấp. Staff mapper còn đặt suggestedProducts=[]; một mình UI không khắc phục persistence.
5. **P1 — Clarification, size, comparison, FAQ:** có khung và một số kết quả tốt nhưng nhiều câu generic, thiếu facts, thiếu paraphrase. Chart size là hướng dẫn demo tổng hợp, không phải bảng hãng.
6. **Boundary cần giữ:** Real order/personal dispute đang Handoff đúng. Demo Order UI vẫn dùng Mock service, là ngoại lệ đã duyệt trước đây chứ không phải Backend order thật; không đưa dữ liệu đó vào Real AI như bằng chứng giao dịch.

## Evidence và cách đọc verdict

`SOURCE_VERIFIED`: đã đối chiếu source/contract; `TEST_PASS`: test đã thực thi; `RUNTIME_PASS`: business observation đúng kỳ vọng qua dependency thật; `BROWSER_PASS`: UI thao tác thật đạt mục tiêu được chỉ rõ. `FAIL`: mục tiêu nghiệp vụ chưa đạt; `NOT_RUN`: chưa chạy; `BLOCKED`: có blocker; `DEFERRED`: feature/phần triển khai chưa được phê duyệt. Probe chạy xong không đồng nghĩa tính năng đúng.

| Kiểm tra mới ở FP.0 | Kết quả |
| --- | --- |
| PostgreSQL read-only schema/catalog/FAQ keys | RUNTIME_PASS; 30 fashion products, 180 variants; không đọc account/token/session cá nhân |
| 148 case raw PhoBERT → slot → DB lookup → decision → renderer | Thu đủ 148/148, không execution error; **không phải 148 business PASS** |
| Prompt Ask AI hiện hành | FAIL 30/30, HANDOFF REQUIRED_STOCK_UNKNOWN; identity đúng 30/30 |
| Chỉ thay legacy code bằng FP-SKU (counterfactual read-only) | FAIL 30/30; chứng minh thay code chưa đủ |
| Giá theo canonical SKU | RUNTIME_PASS 30/30 so với DB |
| Tồn tổng theo SKU | FAIL 30/30 theo gate mới; không ép NULL thành zero |
| Tồn exact pair mẫu | RUNTIME_PASS FP-001 đen/L=17, FP-030 đen/L=0; 180/180 chưa chạy |
| Greeting/return general/no-result | RUNTIME_PASS theo case cụ thể; không mở rộng thành mọi FAQ/intent |
| Backend tests liên quan | TEST_PASS 182/182 |
| Frontend tests liên quan + diagnostic Mock | TEST_PASS 22/22; 2 test diagnostic chỉ xác nhận thu quan sát, không chứng nhận Mock business đúng |
| Browser Real | Tái hiện hai Ask AI FAIL; xem chi tiết canonical và text-history restore BROWSER_PASS |
| Full regression/build/Auth/Staff/WS mới ở FP.0 | NOT_RUN; FP.7 gate, dùng hotfix làm reference lịch sử |

Hotfix cùng source baseline đã ghi Backend987/987, Frontend150/150, Python6/6, 56 ca HTTP/STOMP và Browser queue55. Chúng được **kế thừa làm reference**, không được đổi ngày hay gọi là chạy lại ở FP.0. AI.1 matrix 175 ca sau sửa có 136 PASS / 28 FAIL / 11 FEATURE_GAP; không thay expected cũ bằng tiêu chí dễ hơn.

## Browser và DB trace đã đối chiếu

Frontend5173 → Backend8080 PID 38448, khởi động 2026-12-03T22:45:08.086727+07:00; PhoBERT8000 và PostgreSQL5432. Không tạo Backend/Frontend QA mới, không restart dịch vụ Owner. Collector Spring dùng random port, AI worker disabled, tự kết thúc.

- Card FP-004 hiện canonical SKU, 499000 VND và tổng140; click Hỏi AI gửi full name `(P004)` rồi SYSTEM seq2/WAITING_AGENT. DB audit reason **DECISION_REQUIRED_STOCK_UNKNOWN**.
- Modal FP-004 chọn Xanh nhạt/M, UI hiện stock29; click Ask vẫn gửi cùng prompt tổng quan P004, bỏ lựa chọn màu/size, rồi Handoff với cùng reason.
- Hội thoại mới `Thông tin FP-004` trả đúng SKU/giá/màu/size và BOT_ACTIVE. F5/mở chat giữ text; không Product Cards/Quick Replies trước hoặc sau F5.
- Browser chỉ sample FP-004, **không phải 30/30 browser coverage**. Ba conversation QA được tạo qua ứng dụng; không xóa/đóng/sửa trực tiếp DB. ID và log cá nhân chỉ ở target, không đưa vào tài liệu commit.

## Mock không phải oracle

Probe isolated jsdom xác nhận: welcome có QR bị gắn CLARIFY; “dưới249k” vẫn trả P001=249000; query navy/XL trả P008 dù exact pair stock0, cho thấy filter chỉ bảo đảm danh sách options chứ chưa bảo đảm biến thể còn hàng (query probe không nêu “còn hàng” tường minh); no-result ngân sách1k gợi 249k/169k kèm “bán chạy” không có căn cứ; order code DH101 tra trong global memory không ownership. Synthetic normalization fixture chứng minh unknown stock→0 và giá variant200 bị parent price100 ghi đè. Đây không phải dữ liệu đã ghi vào DB; dataset thật hiện không có chênh lệch giá giữa variants cùng sản phẩm.

## Phạm vi kiểm tra và hạn chế

Source audit bao gồm toàn bộ module được directive liệt kê, các adapter/types/seed/FAQ/schema/security/realtime và inventory 106 test files (gồm một diagnostic tạm đã xóa; không phải review hay execute đủ mọi assertion). Test case cụ thể liên quan được đọc/chạy; full Postgres destructive IT không chạy trên DB demo. Không fault-inject dịch vụ Owner. Không kiểm chứng lại cross-account/Claim/browser Staff trong FP.0; giữ reference hotfix.

`FEATURE_PARITY_MATRIX.csv` có 35 capability, implementation hai phía, source refs, actual observation, status/gap/strategy/severity/dependency/gates. Scope tương lai chỉ là thiết kế; các gate vẫn BLOCKED/DEFERRED tới khi được duyệt.

## Evidence local có thể truy vết

Không thêm dataset/log/credential cá nhân vào Git. Các artifact máy local:

| Artifact dưới backend/target/fp0 | SHA256 |
| --- | --- |
| inputs.json (148 câu tổng hợp từ Catalog/requirements) | `2d03e5cb2a6e99c6f1e15b91f9090a0a41ad0b3878c4c778f3992223bb238236` |
| layers.json (raw model, lookup, decision, renderer) | `dac992f492c3fb890cd18c2b084d8facc99739f0342e1927e41cd3b2832795b7` |
| database.json (product facts, schema và FAQ key counts) | `31365b9364d64e9f26744b4f4ee4e7c5397baa30b9f9edc124d7f625d7ed6a16` |
| results.json (summary từng case) | `8bf78352c38dda77660510512790cdfd50a48ec632941e0fc10f2727383aa84b` |
| mock-observations.json (synthetic, không DB writes) | `f36bc05ddc546da49e6514c4c975625d52fd3cf2ddb8500661200ea79caf6b22` |
| browser-database.json (QA IDs, chỉ lưu local) | `3f669fb18ab802c0d921ceb0c1d23c7a1bcfe551c4dd29b13be1c9c57f7c3148` |

Lệnh đã chạy: Git fetch/show/diff/blob comparison; `AiAuditRuntimeIT` opt-in với AI_AUDIT_INPUT/OUTPUT trỏ target/fp0 và DB credential có sẵn; 7 Backend test classes; 5 Frontend test files; psql `BEGIN READ ONLY`; thao tác Browser qua UI. Không thay dependency/threshold/model. Không chạy seed, cleanup, migration. Tệp test diagnostic dùng trong audit đã xóa sau thu kết quả; production và test tracked giữ nguyên. Chỉ giao bảy tài liệu FP.0, chưa triển khai hoặc commit phase tiếp theo.
