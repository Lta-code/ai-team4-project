# FP.5 + FP.6 — Acceptance

## Baseline và kết luận

`READY_FOR_OWNER_ACCEPTANCE`. Branch `feature/ai-product-intelligence`; bắt đầu `067f30d` đã nằm trên integration/ai-chatbot. `067f30d` và `07b2a95` là ancestor; integration giữ067f30d, tag v0.3.0-product-intelligence peeled vẫn07b2a95. Không merge/push/tag mới. Final HEAD là commit FP.6 chứa báo cáo này (SHA trong Git log/bàn giao).

FP.5 checkpoint `bbbb358`; mapping correction `ce4e16b`; FP.6 checkpoint có message `feat(ai): improve fashion FAQ and business support`.

## Triển khai

FP.5: normalize cm/kg và labelled measurements; chart SYNTHETIC_DEMO_GUIDELINE từng mẫu đang có, chỉ áo thun/polo/sơ mi; boundary inclusive nêu hai size, không extrapolate/guarantee fit. Comparison hai identity qua catalog; price difference, màu chung/riêng, size count, material/description/gender/tồn thật, không subjective winner. Exact lookup trước; alternative giữ category/gender/size, chỉ đổi màu hoặc budget thông thường một lần; vượt ≤20% và≤100000 VND, không nới hard budget/must-have; max3, stable price/SKU order. Text phân biệt exact/alternative, reuse snapshots/actions v1.

FP.6: active FAQ đúng key; policy thiếu trả chưa xác nhận và mời nhân viên. Shipping/đổi size từ policy đã có; không lấy checklist điện tử làm quyền kiểm hàng. Capability/category discovery từ catalog thật; thanks/farewell/clarification hẹp. Không đổi lifecycle, raw prediction, threshold hoặc safety precedence.

## Kết quả và giới hạn bằng chứng

| Gate | Kết quả |
|---|---|
| FP.5 targeted | Lượt đầu81/82; fixture Mockito restub null lỗi, sửa bằng doReturn. Fix1 85/85 (33 mới+52 cũ) PASS. Fix2 đọc gender_target thay gender: affected48/48 PASS, thêm assertion mạnh hơn. Final bổ sung đúng2 ca coverage còn thiếu (ranking >3/reorder và alternative unknown/size0 dù total>0), chỉ chạy2 ca mới:2/2 PASS; tổng35 ca FP.5, không thêm vòng sửa production. |
| FP.6 targeted |141/141 TEST_PASS;20 mới,121 liên quan/baseline. |
| Full Backend |1096/1096 TEST_PASS đúng một lượt, trước mapping gender key cuối; affected48/48 trên source final;2 test mới cuối cùng PASS riêng, full suite ban đầu chưa chứa2 ca đó. Không full retry. Không coi đây là full PostgreSQL IT suite. |
| Full Frontend |Một lượt:233/240 PASS,7 FAIL do cấu hình Real local áp vào3 test files cần Mock. Frontend source không đổi. Sửa môi trường QA bằng VITE_API_MODE=mock, chỉ rerun3 files:9/9 PASS. Cả240 case đã được xác minh qua full+affected rerun; không tuyên bố có một lượt full240/240 và không sửa assertions để PASS. |
| Package/typecheck/Real build |TEST_PASS. Package ban đầu không rename được JAR đang chạy; dừng đúng process đã xác minh, package skipTests rồi start lại. Không Maven clean hoặc full suite lại. |
| HTTP worker/model/PG |18/18 RUNTIME_PASS với Unicode đúng;07 kiểm tra duplicate ACK/history;18 gồm ADMIN Claim403, STAFF preclaim history403/Claim200, Queue, hai chiều, không BOT sau Claim, Guest/Staff STOMP CONNECTED+MESSAGE notification. |
| Browser |8/8 BROWSER_WEBVIEW_PASS qua UI localhost Real: capability, size, comparison, alternative, hard budget, action, reload, Ask AI/handoff. Không MANUAL_CHROME_PASS; Owner nghiệm thu Chrome. |
| Diff/security |diff --check PASS; explicit staging; không credential/QA identifier/raw logs trong Git. |

QA encoding defect: thao tác đọc script bằng default code page Windows làm sai Unicode. Lượt18 request đầu invalid fixture, không tính là bằng chứng nghiệp vụ PASS. Giữ evidence ignored, sửa UTF-8 script rồi chạy lại18 scenario; không sửa model/rule để khớp chuỗi sai. FP.5 dùng2 vòng sửa có chủ đích, FP.6 không sửa production sau targeted đầu; lỗi môi trường QA được phân biệt rõ. Không chạy historical663/234/854/175 cases hoặc Cartesian matrix.

Mapping gender sửa sau full suite chỉ đổi một key. HTTP comparison sau đó trả Nam/Nữ; assertion QA phụ dùng lowercase nam/nữ quá chặt đã fail (không production failure). SELECT đúng reply và WebView comparison seq6 trên final runtime xác nhận nguyên giá trị Nam/Nữ, chênh80000 và hai cards; không mở vòng sửa/rerun business mới.

Browser có kernel reset lúc khởi tạo, một reinitialize thành công. Click Ask AI CDP timeout: kiểm tra không có message mới, đúng một retry bằng Enter thành công, không đổi browser/tool để lách giới hạn. Screenshot cuối thấy CHỜ NHÂN VIÊN, card FP004 total140, actions disabled; history trước reload seq1–12 giữ nguyên sau reload.

## Ví dụ runtime đại diện

1. “Tôi cao1m75, nặng70kg, mặc áo thun size gì?” →175cm/70kg; FP001/FP003 XL;31/57 tồn theo size, riêng total80/121 trên card; disclaimer chart demo, không guarantee.
2. “So sánh FP001 và FP002” →249000/169000 VND, FP002 rẻ hơn80000; màu chung trắng, riêng đen/hồng;3 size mỗi mẫu; Nam/Nữ trên final runtime.
3. “Tìm áo thun dưới150k” →không exact; alternative FP002169000, vượt19000, total129. “Tuyệt đối không quá150k” →no-result, không card sai.
4. “Tôi có thể đổi size không?” →đổi7 ngày, nguyên nhãn, chưa sử dụng từ active FAQ, không đòi mã đơn. Quyền kiểm hàng trước khi nhận chưa được xác nhận →safe fallback.
5. “Tìm áo thun đen sizeL dưới300k” →exact FP001249000, total80, exact đen/L17; giữ strict filter và snapshot.

Raw evidence ignored: backend/target/fp56/{fp5-targeted,fp5-fix1,fp5-fix2,fp5-final-coverage,fp6-targeted,backend-full,package-final,http-progress}.local.log và http.local.json (18 compact results +5 examples); frontend/fp56-{tests,frontend-env-fix,typecheck,build}.local.log. Script tái lập: backend/scripts/fp56_qa.py; credential chỉ process env đã cấp, không lưu/in vào file.

## Bảo toàn và giới hạn

Không xóa/disable/nới existing test; chỉ thêm3 test classes. Test FP.5 mới được tăng assertion gender trong fix2. Không đổi Auth/RBAC/ownership/worker persistence/transaction/WS source/insert-only metadata/V1–V4/catalog/giá/tồn/FAQ Owner. Không Frontend source/CSS/dependency change. Dữ liệu QA giữ lại, không bulk cleanup. Không có regression production mới quan sát trong gate này.

Size chart thiếu ngoài3 category hỗ trợ: safe fallback, không bảng hãng. COD/payment/contact/free shipping/inspection permission chưa có active policy tương ứng; Owner bổ sung bằng Admin nếu muốn. Marketing copy Home cũ có cam kết rộng hơn FAQ; ghi nhận baseline content limitation, không tự sửa UI hoặc lấy làm policy bot. Known Staff conversation reload limitation giữ nguyên, không điều tra/sửa/tuyên bố đã sửa. Không dialogue memory, automatic checkout/returns/tracking, không FP.7.

Runtime cuối: Backend PID14852, port8080, profile local,phobert; DB ai_chatbot_dev/runtime role ai_chatbot_app; PostgreSQL PID7728/5432, PhoBERT10476/8000, Vite19800/5173 giữ nguyên, chỉ một Backend. JAR SHA256 `e72110f845ff7a6beedf8f67eb0b03fef9bd1cbf7ea32ed5551f83efe24cfb17`.

Backend đang load source final, không cần restart lại để nghiệm thu. Khi cần: dừng đúng Backend đã xác minh, giữ DB env local; đặt CHAT_WS_ALLOWED_ORIGINS=http://localhost:8080,http://127.0.0.1:8080,http://localhost:5173,http://127.0.0.1:5173; chạy `java -jar target/chatbot-backend-0.1.0.jar --spring.profiles.active=local,phobert` tại backend. Không chạy thêm worker song song. Frontend tại frontend: `npm run dev -- --host 127.0.0.1 --port 5173` nếu chưa chạy. Test Mock baseline cần `$env:VITE_API_MODE='mock'`; Real build dùng real.

## Owner Chrome —14 ca đại diện (NOT_RUN thủ công)

1. Mở /client4; greeting/capability nêu đúng phạm vi,3 actions.
2. 1m75/70kg áo thun →XL theo chart demo, disclaimer rõ.
3. Thiếu chiều cao/cân nặng/category →hỏi lại, không tự thêm áo thun.
4. 5m hoặc-10kg →kiểm tra số đo, không size.
5. FP001171cm/66kg →L hoặc XL, không kết luận chắc chắn.
6. Quần jeans size theo chiều cao/cân nặng →chưa hỗ trợ chart phù hợp.
7. So sánh FP001/FP002 →hai cards, Nam/Nữ, chênh80000 theo giá DB hiện tại.
8. So sánh thiếu mã/duplicate/unknown →hỏi lại, không sản phẩm giả.
9. Áo thun đen/L dưới300k →exact FP001, total80 riêng pair17.
10. Áo thun dưới150k →alternative169k, ghi vượt19k.
11. Hard budget150k và dưới1k →không card vượt/xa ngân sách.
12. Áo thun nam màu hồng/L dưới300k →nếu alternative, chỉ đổi màu, giữ size/gender/budget.
13. Đổi size →policy7 ngày; kiểm hàng/COD thiếu policy →chưa xác nhận; cảm ơn/tạm biệt lịch sự.
14. Click action canonical đúng một message; F5 giữ snapshot; Ask AI còn hoạt động, Handoff sang CHỜ NHÂN VIÊN và khóa action AI cũ.

Dừng FP.5/FP.6. Không merge, không push.

## FP.6 final micro hotfix — FEATURE FREEZE (2026-12-04)

Owner đã nghiệm thu FP.5/FP.6. Baseline hotfix dd792ea, stable checkpoint/tag v0.4.0-rich-chat-demo giữ067f30d; branch feature/ai-product-intelligence. Commit mới có message `fix(ai): correct category discovery and farewell routing` (SHA xem Git log/bàn giao).

- BUG-01: BusinessSupport discovery grammar chỉ nhận riêng `loại áo`/`loại quần`; chưa nhận nhóm kép. Hai predicate lọc cũ là giao các điều kiện, không thể biểu diễn hợp. Fix tại BusinessSupport.java:28: nhận đúng cụm quần áo/áo quần/áo và quần/quần và áo trong câu discovery hoàn chỉnh; lấy hợp nhóm được hỏi, distinct. `shop bán gì` giữ toàn bộ danh mục active. Không hardcode danh mục tồn tại; giữ query active canonical catalog hiện hữu, giữ Product Search riêng.
- BUG-02: farewell regex chỉ nhận một cụm đơn nên `tạm biệt và hẹn gặp lại` rơi về greeting. Fix tại BusinessSupport.java:22: thêm cụm farewell kết hợp trong exact grammar; không consume business request nối sau, không thay lifecycle/safety/handoff.
- Files: BusinessSupport.java; BusinessSupportFreezeTest.java (mới); chính acceptance report này. Không sửa Frontend/CSS/Auth/DB/migration/WS/persistence/model/threshold. Không dịch vụ/kiến trúc mới.
- TEST_PASS: đúng12 targeted scenarios (CATEGORY01–06, TALK01–05, SAFETY01). Trước sửa7/12 PASS,5 FAIL; sau đúng một vòng sửa/rerun12/12 PASS, không bỏ/nới assertions. Fixtures kiểm tra tập danh mục đầy đủ/không thừa/không duplicate, category mở rộng từ catalog, strict Product Search, farewell/greeting/thanks và explicit human ưu tiên.
- RUNTIME_PASS: đúng4 HTTP scenarios qua Backend/PhoBERT/PostgreSQL. Nhóm áo+quần khớp catalog hiện tại, không váy/đồ thể thao; farewell giữ BOT_ACTIVE, không greeting/cards; search dưới300k trả đúng FP001/FP002; human request chuyển WAITING_AGENT/SYSTEM, không card. Raw evidence ignored tại backend/target/fp6-freeze/{before,after,package,http-progress}.local.log và http.local.json.
- Package skipTests BUILD SUCCESS; diff --check PASS. Backend PID14852 được xác minh rồi thay bằng9544, profile local,phobert; giữ DB/runtime role, origins localhost/127.0.0.1:5173. PostgreSQL7728/5432, PhoBERT10476/8000, Vite19800/5173 không restart. JAR SHA256 c4df5a3be265fb8ac52fdad95e1958cbca9c24956b98d373654d08b1457d7a2c.
- NOT_RUN có chủ đích: full Backend/Frontend, Browser/WebView, historical matrices; không Maven clean, không migration hoặc thay dữ liệu catalog. QA chỉ tạo một hội thoại thử, không cleanup/reset dữ liệu. Các giới hạn cũ đã nêu giữ nguyên (chart demo/phạm vi3 nhóm, policy thiếu safe fallback, Staff reload); không có blocker mới trong4 gate này.

FEATURE FREEZE. Không thêm chức năng AI, không FP.7, không tạo tag/merge/push.
