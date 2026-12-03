# FP.2 — Regression & commands

- Backend:1018/1018 TEST_PASS; jar/repackage TEST_PASS, không Maven clean.
- Frontend:218/218 TEST_PASS, giữ150 baseline tests; TypeScript và Vite build Real TEST_PASS. Test runner mặc định Mock cho suite UI cũ; Real contracts và runtime tách riêng.
- Existing safety/auth/live scenarios:21 Handoff/Queue/STOMP, 10 Live Chat, 17 Auth/ownership/Staff/WS đều RUNTIME_PASS. ADMIN Claim403, Staff khác bị chặn, concurrent Claim200/409, dedup và BOT im lặng sau Claim.
- Public/Admin inventory30/30 khớp; PATCH stock mâu thuẫn409; Catalog không đổi. UI Guest -> Inbox tự hiện -> Claim -> hai chiều không F5 BROWSER_PASS.
-175 audit expectations giữ nguyên: {'PASS': 144, 'FAIL': 20, 'FEATURE_GAP': 11}.136 PASS gốc giữ nguyên; cải thiện các ca tổng kho, overview, combined price và Inbox. Không gọi các chức năng memory/advanced comparison/FAQ chưa hỗ trợ là PASS.
-46 frozen filters giữ nguyên oracle, exact boundary/cùng pair/stock>0. GTE “từ” sửa sau lỗi held-out, expected không đổi.

## Commands chính

```powershell
# backend, offline + ByteBuddy javaagent local như baseline
.\mvnw.cmd -o -B -ntp '-DargLine=-javaagent:C:\Users\nguye\.m2\repository\net\bytebuddy\byte-buddy-agent\1.17.8\byte-buddy-agent-1.17.8.jar' test
.\mvnw.cmd -o -B -ntp -DskipTests package
# collector opt-in: RUN_ATELIER_AI_AUDIT=true, input/output target/fp12,
# @SpringBootTest tắt ai-processing; không chạy destructive IT profiles
.\mvnw.cmd -o -B -ntp -Dtest=AiAuditRuntimeIT test
..\ai\.venv\Scripts\python.exe scripts/fp_verify.py
..\ai\.venv\Scripts\python.exe scripts/fp_http.py --base-url http://127.0.0.1:8080 --regression
..\ai\.venv\Scripts\python.exe scripts/fp_worker_evidence.py
..\ai\.venv\Scripts\python.exe scripts/fp_data_control.py
# credentials QA chỉ ở env bộ nhớ, không ghi trong lệnh được lưu/repo
..\ai\.venv\Scripts\python.exe scripts/handoff_queue_qa.py --base-url http://127.0.0.1:8080 --output target/fp12/handoff-queue-private.json
..\ai\.venv\Scripts\python.exe scripts/business_e2e.py --live-chat --base-url http://127.0.0.1:8080 --output target/fp12/live-chat-private.json
..\ai\.venv\Scripts\python.exe scripts/fp_protect_qa.py --catalog-only
# frontend: VITE_API_MODE=mock chỉ cho regression runner; build dùng real
$env:VITE_API_MODE='mock'
npm.cmd test -- --minWorkers=1 --maxWorkers=2 --testTimeout=15000
npm.cmd run typecheck
$env:VITE_API_MODE='real'
npm.cmd run build
git diff --check
```

## Runtime control

Owner phê duyệt reload đúng8080. Kiểm tra PID/profile, backup evidence ngoài target; chờ process cũ kết thúc rồi mới khởi động process mới. Backend mới dùng JAR đã build với local,phobert và cùng DB. PostgreSQL5432/PhoBERT8000/Frontend5173 giữ nguyên PID. Read-only collector không có AI worker.

Đã lưu những lần kiểm tra chưa đạt: 62 UI regression trước FP.1; 3 canonical LOW_CONFIDENCE trước route; 11 description identity trước cleanup; first held-out11/12; một collector bị sharing lock do backup đồng thời và đã chạy lại vào file riêng. Không xóa evidence thất bại hoặc đổi expected. Raw/private QA IDs chỉ nằm trong ignored local evidence; report xuất sanitized.

## Mở lại và kiểm tra thủ công

Backend 8080 đang chạy JAR cuối với local,phobert; PostgreSQL5432, PhoBERT8000 và Vite5173 vẫn hoạt động. Không chạy thêm một worker trên cùng DB. Khi cần restart, dừng đúng Backend hiện hữu rồi dùng cấu hình DB local đã có:

```powershell
# Từ workspace, sau khi Backend cũ đã dừng
java -jar backend/target/chatbot-backend-0.1.0.jar --spring.profiles.active=local,phobert
# Frontend chỉ khi chưa có Vite; .env.local giữ Real Mode
cd frontend
npm.cmd run dev
```

Chrome Desktop thủ công: mở /client4, bấm Hỏi AI trên Card; trong FP-004 chọn Xanh nhạt/M và hỏi AI (29). Kiểm tra FP-030 hết hàng và không mua được; hỏi chất liệu/mô tả/giá; tìm áo thun từ249000 (FP-001,FP-003). Từ host/session Staff riêng, nghiệm thu Guest handoff tự hiện Inbox -> Claim -> hai chiều, không F5 và không BOT sau Claim. Chrome manual vẫn NOT_RUN trong evidence tự động.
