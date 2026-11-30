# BE-42 — Kiểm thử nghiệp vụ Backend

**Quality Gate 2 · VERIFIED.** Baseline `4597d69dc61b9710eb07b3441e918181c44e58e3`. Project Owner duyệt bổ sung test và tài liệu cho AC-01 đến AC-08. BE-42 giữ nguyên hành vi production và dùng policy BE-21–26 cùng auth-state contract làm căn cứ.

## Ma trận quy tắc và bằng chứng

| AC và rule | Rủi ro được kiểm | Test và kết quả |
| --- | --- | --- |
| AC-01 · T-05–T-10, T-13, T-18, BR-CT-04 | Handoff lặp tạo audit dư, claim ghi đè assignee, hoặc BOT chen sau chuyển state. | **PASS.** `InternalHandoffServiceTest`, `StaffClaimServiceTest` và `BotReplyPersistenceTest` kiểm service thực thi. Tái sử dụng `CustomerMessageServiceTest` cho CLOSED/replay và `AiProcessingServiceTest` cho state đổi khi inference. |
| AC-02 · BR-01–04, BE-24 D04–D11 | Score cao lấn át slot, evidence hoặc whitelist. | **PASS.** `DecisionEngineTest` kiểm 11 intent, ambiguity và outcome lookup. `DecisionThresholdTest` xác nhận ngưỡng `0.80` bằng BigDecimal, với dưới ngưỡng bị chặn và bằng/trên ngưỡng được đi tiếp. Composition kiểm score cao vẫn cần product reference. |
| AC-03 · BR-CT-02, BE-21 | Trộn category hoặc bỏ ràng buộc của khách. | **PASS.** `SlotExtractorTest`, `SlotInputTest` và `PriceExpressionsTest` giữ Unicode, SKU, NER lặp, giá và tiêu chí unsupported. “Tai nghe Bluetooth dưới 300k” giữ category tai nghe, Bluetooth và điều kiện giá `< 300.000 VND`. |
| AC-04 · BR-CT-01, BE-23 | Dùng FAQ nhầm subtopic, tự chọn trong dữ liệu mơ hồ hoặc dùng bản inactive. | **PASS.** `FaqMatchingServiceTest` kiểm exact key, kết quả vắng, chuẩn hóa, ambiguity, template lỗi và `CATALOG_INCONSISTENCY`. Query chỉ lấy active. Lọc inactive thật có bằng chứng lịch sử `FaqMatchingIT`. Policy exact key hiện hành không có ngưỡng điểm FAQ riêng hoặc tie-break. |
| AC-05 · BR-04, BE-25/26 | Bịa giá, tồn, thuộc tính hoặc sinh BOT cho handoff. | **PASS.** `BotReplyRendererTest` kiểm câu trả lời sản phẩm, FAQ nguyên văn, clarification và handoff không có content. `DecisionEngineTest` và `DecisionProviderCompositionTest` kiểm giá/tồn `NULL` chặn auto-reply khi được hỏi. Tồn `0` là dữ liệu đã ghi nhận. |
| AC-06 · BR-03, BR-05, BR-CT-03/04 | Đọc knowledge base sau override hoặc ghi BOT khi callback đã mất quyền. | **PASS.** Bảng quyết định bên dưới kiểm bỏ qua FAQ/catalog, pre-ML handoff và chặn trước khi cấp sequence hoặc publish. |
| AC-07 · BR-CT-06, BE-26 | Analysis lỗi sinh prediction hoặc làm sai kết quả cho CUSTOMER đã commit. | **PASS.** `DecisionEngineTest` kiểm thiếu intent/confidence. `AiProcessingServiceTest` giữ retry và terminal handoff. `MlHttpClientTest` trong default verify dùng stub loopback. Bằng chứng PostgreSQL BE-26 giữ CUSTOMER và ACK đã thành công khi ML lỗi. |
| AC-08 · Regression | Test phụ thuộc thứ tự, mạng ngoài hoặc fixture dùng chung. | **PASS.** Ca mới dùng fixture độc lập, mock collaborator, parameterized test theo cùng quy tắc và chờ có giới hạn trong worker. Focused và default verify đều đạt. |

## Chuyển trạng thái và quyết định ưu tiên

| Fixture | Kết quả và side effect đã kiểm |
| --- | --- |
| Guest handoff với snapshot BOT_ACTIVE rồi WAITING_AGENT | Hai lần trả ACCEPTED. Yêu cầu chuyển WAITING_AGENT một lần và ghi đúng một audit REQUESTED với `GUEST_REQUEST`. Snapshot thứ hai mô phỏng trạng thái từ repository. |
| Handoff nội bộ với CUSTOMER hợp lệ trong BOT_ACTIVE | COMMITTED, một yêu cầu chuyển WAITING_AGENT và một REQUESTED với reason được truyền. |
| Guest handoff trong AGENT_ACTIVE hoặc CLOSED | INVALID_TRANSITION hoặc CLOSED. Không đổi state, không ghi audit hoặc message. |
| STAFF claim khi WAITING_AGENT và chưa gán | CLAIMED, kết quả AGENT_ACTIVE gán đúng STAFF, giữ sequence hiện có và ghi một CLAIMED. |
| Claim ngoài WAITING_AGENT hoặc snapshot WAITING_AGENT có assignee | CONFLICT. Không gọi JDBC ghi state hoặc lưu audit. |
| BOT callback thấy WAITING_AGENT, AGENT_ACTIVE hoặc CLOSED | STATE_SUPPRESSED. Sau khi đọc snapshot không gọi cập nhật sequence, ghi message hoặc phát event. |
| “Phí ship bao nhiêu?” với FAQ hợp lệ, score 0.99. Thêm “Cho tôi gặp nhân viên.” | Câu đối chứng AUTO_REPLY. Yêu cầu có người thật trả HANDOFF / HUMAN_SUPPORT_REQUESTED và không gọi thêm FAQ matcher. |
| SKU RT-LT-001 và score 0.79999 | CLARIFY / LOW_CONFIDENCE, không gọi catalog hoặc FAQ. |
| Câu hỏi giá thiếu sản phẩm và score 0.99 | CLARIFY / MISSING_REQUIRED_SLOT, không truy vấn catalog. |
| Worker nhận yêu cầu gặp nhân viên trực tiếp | Handoff với PRE_ML_HUMAN_SUPPORT_REQUESTED trước inference. Không gọi quyết định ML, persist prediction hoặc persist BOT. |
| Analysis thiếu intent hoặc confidence | HANDOFF / INVALID_ML_ANALYSIS và evidence rỗng. |
| Product có giá và tồn đều NULL, khách hỏi cả hai | HANDOFF / REQUIRED_PRICE_UNKNOWN, giữ cả PRICE và STOCK trong missing facts. Hỏi tồn riêng trả REQUIRED_STOCK_UNKNOWN. Renderer không sinh giá miễn phí hay tồn 0 từ NULL. |

[State contract](auth-state-contract.md) · [Decision Engine BE-24](BE-24-decision-engine-decisions.md) · [BOT reply BE-25](BE-25-bot-reply-decisions.md) · [Fallback BE-26](BE-26-ml-fallback-decisions.md)

## Kết quả thực thi

Chạy từ `backend/` bằng Java 21.0.10.

```powershell
$tests = 'InternalHandoffServiceTest,StaffClaimServiceTest,BotReplyPersistenceTest,DecisionProviderCompositionTest,DecisionEngineTest,DecisionThresholdTest,AiProcessingServiceTest,BotReplyRendererTest,SlotExtractorTest,SlotInputTest,PriceExpressionsTest,FaqMatchingServiceTest,ProductLookupServiceTest,CustomerMessageServiceTest'
.\mvnw.cmd -o -B -ntp "-Dtest=$tests" test
.\mvnw.cmd -o -B -ntp verify
```

| Lượt | Test | Failures | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: |
| Focused đầu · trước sửa setup test | 394 | 0 | 2 | 0 |
| Focused nghiệm thu · 14 suite | 394 | 0 | 0 | 0 |
| Default verify | 822 | 0 | 0 | 0 |

Hai lỗi lượt đầu là Mockito `UnfinishedStubbing` khi tạo fixture bên trong stubbing cho case handoff bị từ chối. Đã tách fixture ra trước lời gọi `when`. Lượt nghiệm thu có **822 test phân biệt, 1.216 lượt thực thi và 394 lượt lặp**. Tính cả lượt đầu có **1.610 lượt thực thi, 788 lượt lặp, 0 failures, 2 setup errors và 0 skipped**. Có **19 ca mới** trong bảy suite được thay đổi. Focused chạy 375 ca tái sử dụng và 19 ca mới.

| Minh chứng trong `backend/target/be42-final/` | Dòng |
| --- | --- |
| `java-version.log` | 1–3 |
| `focused-first-attempt.log` · lỗi fixture | 231, 245, 260–263 |
| `focused-tests.log` · suite nghiệp vụ và tổng | 87–132, 136–139 |
| `default-verify.log` · tổng và build | 540–549 |
| `test-counts.log` · đối chiếu test ID và lượt lặp | 1–4 |

**Giới hạn.** Repo chưa cấu hình JaCoCo. Bảng trên truy vết coverage theo yêu cầu và outcome. Mock xác minh quyết định và các lời gọi ghi dữ liệu. Transaction isolation, lock race, rollback thật, active FAQ và ACK sau commit dùng bằng chứng lịch sử BE-23/25/26/28/30. BE-42 không kết nối PostgreSQL hoặc PhoBERT live và không đo accuracy, precision, recall hoặc F1. [FAQ lịch sử](BE-23-faq-matching-decisions.md) · [Handoff lịch sử](BE-28-handoff-decisions.md) · [Claim lịch sử](BE-30-staff-claim-decisions.md)

**AI Usage Log.** Project Owner duyệt phạm vi test-only và tiêu chí kiểm. Codex rà rule, tái sử dụng suite, thêm test, sửa setup hai ca handoff và đối chiếu test ID từ Surefire. [AJBEF v1.0](https://app.notion.com/p/4266743b32188185ba1fce8f7c1d83c4) · [JUnit 5.12.2](https://docs.junit.org/5.12.2/user-guide/#writing-tests-parameterized-tests)
