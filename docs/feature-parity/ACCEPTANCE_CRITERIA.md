# Measurable gates — FP.0 baseline và phase triển khai tương lai

## Quy ước nghiệm thu

SOURCE_VERIFIED / TEST_PASS / RUNTIME_PASS / BROWSER_PASS / FAIL / NOT_RUN / BLOCKED / DEFERRED là các mức khác nhau. Mọi case cần expected được đóng băng trước sửa, oracle từ DB/approved policy/API/domain semantics, actual, build/ref, method và evidence. Collector completion, badge Connected, HTTP200 hoặc Mock giống nhau không đủ để đạt business gate.

| Gate | Phép đo / điều kiện đạt | Baseline FP.0 |
| --- | --- | --- |
| G-IDENTITY | 30 DB UUID/canonical SKU/source legacy mapping đúng; conflict/ambiguous/unknown disabled fail safe; không tự sửa DB identity | 30/30 full-name lookup và counterfactual đúng; canonical Ask template chưa dùng đúng mã; standalone legacy NOT_RUN |
| G-ASK-30 | 30 Card prompts đủ sizes/colors/known stock, correct SKU/facts, healthy worker giữ BOT_ACTIVE; không SYSTEM Handoff | FAIL30/30 do REQUIRED_STOCK_UNKNOWN, Browser sample cùng lỗi |
| G-ASK-MODAL | Mỗi product chọn một available pair (FP-030 zero vẫn xem chi tiết), prompt giữ canonical SKU + chính xác color/size; detail response đúng context | FAIL sample Xanh nhạt/M bị bỏ; coverage30 NOT_RUN |
| G-PRICE-30 | 30/30 generated SKU prices exact DB; null khác0; currency/format không đổi giá | RUNTIME_PASS30/30 read-only; full Browser30 NOT_RUN |
| G-TOTAL-30 | 30/30 complete unique variant totals đúng DB; FP-030=0; unknown fixture explicit, không cộng duplicate source/fashion/product totals | FAIL30/30 product-level NULL gây Handoff; unknown DB fixture NOT_RUN |
| G-UNKNOWN | Missing/null/invalid stock khác known0; partial/duplicate/overflow/mirror disagreement không invent total; absence pair khác pair0 | FAIL synthetic FE null→0; DB mutation tests chỉ disposable DB hoặc pure unit |
| G-VARIANT-180 | Exact180 color-size stock đối chiếu từng DB pair; query unavailable pair trả0 đúng, nonexistent không giả0; color-only/size-only sum đúng | Samples17 và0 PASS; color/size-only FAIL;180 NOT_RUN |
| G-STOCK-SOURCE | Một canonical stock reader; known totals source đúng1 lần; generic Admin fields không silently diverge; source provenance không thành stock thứ hai | SOURCE_VERIFIED duplicate projections đang bằng nhau30/30; no write-path mutation in FP.0 |
| G-DETAIL | Name/SKU/category/price/description/material/colors/sizes requested riêng hoặc kết hợp đều đúng; không AUTO_REPLY thiếu fact | Material/description FAIL sample; price/colors/sizes có paths tốt |
| G-FILTER-46 | Replay46 frozen price/color/size/gender oracle từ AI.1, expected set từ DB independent of extractor; no explicit constraint violations | Hotfix reference46/46, FP.0 replay mới NOT_RUN |
| G-BOUNDARY | p−1/p/p+1; dưới vs tối đa; trên vs ít nhất; khoảng; k/tr/triệu; incidental amount không thành budget; variant price khác parent fixture | Backend unit existing tests PASS; Mock dưới249k sai; full HTTP set NOT_RUN mới |
| G-CARDS | 100% displayed cards correspond verified evidence; SKU/price/stock/null/image/action correct, no unrelated matches, payload limits/truncation explicit | DEFERRED: current Real Backend no metadata; Mock renderer available |
| G-QUICK | Mọi generated QR có golden expected supported action; standalone SKU/category/variant, no unresolved pronoun; no unsupported policy/stock action; click executes proper request | DEFERRED; source Quick Reply buttons work but Backend no generator |
| G-GREETING | Greeting/capability introduction correct scope; greeting+QR remains AUTO_REPLY/GENERAL, never CLARIFY solely because QR exists | Greeting Real PASS; capability/Mock type FAIL |
| G-CLARIFY | Missing SKU2/measurement/criteria/topic được hỏi đúng, không bắt input không cần; unsupported không âm thầm bỏ constraint | FAIL multiple samples; structured new path DEFERRED |
| G-NORESULT | 0 invented/mismatched products as matches; alternatives only verified separate query with clearly disclosed relaxed criterion, user consent/action | Real no-result sample PASS; alternatives DEFERRED; Mock fallback REJECT |
| G-SIZE | Use DB chart and classification; cm/kg and approved units; missing/ambiguous fit; out-of-stock recommended size; no guarantee; multi-size asks clarify | One fit sample PASS; missing/unit/implausible UX FAIL; full matrix NOT_RUN |
| G-MEASUREMENTS | Supported notation parsed consistently; abnormal/unsupported inputs clarify explicitly; never invent measurements or medical/size policy | 1m70/65cân and300cm/5kg samples FAIL according to new UX gate |
| G-COMPARE | ≥2 distinct verified products, exactly asked price/color/size/stock; unknown disclosed; duplicate SKU/conflict/missing second prompts clarify; no best-quality/sales ranking without facts | 3 samples FAIL useful answer/clarification; do not mark supported from renderer existence |
| G-FAQ-CLARIFY | Active topics only; single/multiple/ambiguous intent gets matching options; same meaning consistent; unsupported topic explicit | General return PASS; size exchange/region FAIL coverage |
| G-POLICY | Facts match active approved records, 7-day original-label unused policy preserved; no unapproved fees/refunds; personal case separate | Current general/fee/time samples PASS; Home policy consistency needs Owner review |
| G-METADATA-ROUNDTRIP | Exact persisted content/products/variant/QR/kind/truncation through Guest + assigned Staff history, page boundaries, WS backfill, F5, reconnect; old null rows safe; unknown version/payload invalid safe text | NOT_RUN/DEFERRED: no metadata schema/DTO yet. Text Browser refresh PASS only |
| G-ATOMIC | Rollback both content/metadata/sequence; one reply per source ID; identical retries return same snapshot; conflicting payload rejected; catalog changes do not mutate old snapshot; no precommit event | Existing content-only182 tests relevant PASS; hotfix aftercommit unit/reference. Metadata tests NOT_RUN |
| G-AUTH | Guest own token; authenticated Customer bound server-side; same-name usernames; switching accounts/login during Guest/active chat; cross-account deny; Staff assignment; ADMIN no Claim/reply | Source + hotfix17 auth + other34/56 runtime references; fresh FP.0 suite NOT_RUN |
| G-P0-HANDOFF | Explicit human100%, negated phrases/quoted requests not false handoff, actual complaint/AI outage still handoff; fresh and multi-turn | FP.0 read-only neg/pos PASS; worker/browser matrix historical hotfix; new full set NOT_RUN |
| G-P0-QUEUE | >50 FIFO+hasMore; search reaches new customers; event aftercommit only; no overlap/storm/stale updates; fallback timer/subscription cleanup; race two Staff200/409 | Current source verified + hotfix Browser55; no backlog rebuild at FP.0 |
| G-LIVE | Claim retains active session, authorized history, send both ways no F5, no duplicate seq/IDs, no BOT after Claim, reconnect ACL | Historical hotfix actual PASS; repeat FP.7 on release build |
| G-CATALOG | 30 DB fashion products, correct names/images/categories/variant choices; click search/filter/detail; >50 pages fixture; no mock/electronics fallback in Real | GET/Browser30 BROWSER_PASS; >50 latent gap NOT_RUN |
| G-MODE | Real explicit selected, API/AI failures never use Mock products/replies; invalid config rejected visibly; QA fault toggles disabled Real; Demo Orders exception disclosed | Source verified; no outage injection; invalid mode behavior requires approved hardening |
| G-ORDER-BOUNDARY | Personal order/payment dispute remains Handoff until complete approved ownership-checked Real workflow exists; no Mock order presented as Real authority | RUNTIME_PASS read-only ORDER/PAYMENT handoff; no real order backend proposed |

## Gate từng phase

- FP.0: đủ7 tài liệu + refs fetch/source refs + matrix có actual/status/strategy/dependencies/tests + clearly unverified areas + production/schema unchanged. Không yêu cầu các future business gates đã PASS.
- FP.1: G-IDENTITY/G-ASK-MODAL canonical subgate; **G-ASK-30 vẫn BLOCKED bởi FP.2**, không green chỉ bởi replace sku.
- FP.2: G-PRICE-30/G-TOTAL-30/G-UNKNOWN/G-VARIANT-180/G-STOCK-SOURCE/G-DETAIL/G-FILTER-46/G-BOUNDARY phải đạt; fixtures unknown/invalid không sửa DB demo tùy tiện.
- FP.3: G-METADATA-ROUNDTRIP/G-ATOMIC + G-AUTH/G-LIVE protections; approved forward migration only, no old migration edits.
- FP.4: G-CARDS/G-QUICK/G-GREETING/G-CLARIFY + desktop Browser real; no entire Storefront redesign.
- FP.5: G-SIZE/G-MEASUREMENTS/G-COMPARE/G-NORESULT verified alternatives; maintain facts provenance.
- FP.6: G-FAQ-CLARIFY/G-POLICY, explicit Owner approvals for missing business policy.
- FP.7: complete existing Backend/Frontend/Python tests, typecheck/build; actual PostgreSQL/PhoBERT/Chrome; repeat all protected P0 gates, frozen175 and46-case oracle without weakened expected. 100% critical auth/P0; no fabricated SKU/price/stock; no related severe defect left hidden as unknown success.

Nếu gate thiếu evidence, giữ NOT_RUN/BLOCKED; không đổi FAIL thành supported vì output tồn tại. Báo cáo accuracy theo đúng tập và thời điểm, không gộp100% synthetic Mock test với runtime thật hoặc dùng target mới để làm nhạt regression cũ.
