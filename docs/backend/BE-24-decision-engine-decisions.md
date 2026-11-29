# BE-24 — Decision Engine theo rule

## Căn cứ và baseline

Roadmap BE-24 yêu cầu kết quả `AUTO_REPLY`, `CLARIFY` hoặc `HANDOFF` với reasonCode, kiểm hard rules trước confidence và lập bảng kiểm thử. BR-01 cấm suy đoán trạng thái đơn, vận đơn và hoàn tiền riêng. BR-02 yêu cầu whitelist, threshold và dữ liệu đủ. BR-03/04 ưu tiên chuyển người khi có yêu cầu hỗ trợ hoặc thiếu nguồn xác minh. BR-05 và BR-CT-04 giữ guard trạng thái hội thoại. BR-CT-01/02/03 giữ nguyên điều kiện FAQ, slot và override độc lập với score.

Baseline BE-23 `a045455bed4190421f87e310c3c9e91423b6245f`. BE-CR-01 chuyển architecture sang PhoBERT nhưng chưa duyệt threshold. Mẫu greeting trong realtime contract chỉ minh họa giao thức. SRS, roadmap và canonical seed chưa có câu greeting được duyệt.

## Chính sách đã duyệt

| Chủ đề | Policy BE-24 | Căn cứ hoặc giới hạn |
| --- | --- | --- |
| Threshold | `AI_CONFIDENCE_THRESHOLD` mặc định demo `0.80`, so chính xác bằng BigDecimal với `score >= T`. Startup fail nếu threshold rỗng, sai hoặc ngoài `(0,1]`. ML confidence vẫn nhận `[0,1]`. | Ngưỡng demo đã duyệt. Chưa có calibration thực nghiệm. |
| Whitelist | GREETING, PRODUCT_INFO, PRODUCT_COMPARISON, PRODUCT_RECOMMENDATION, SHIPPING_INFO và RETURN_REFUND khi đủ evidence. | PAYMENT_INFO, PROMOTION, ORDER_STATUS, COMPLAINT và FALLBACK không được tự trả lời. |
| Greeting | “Xin chào! Tôi là trợ lý tư vấn sản phẩm và hỗ trợ khách hàng. Tôi có thể giúp gì cho bạn?” | Evidence tĩnh đã duyệt, chỉ trả khi qua safety và threshold. |
| Thứ tự | BE-20 guard hội thoại, human request, complaint, personal case, ML validity, intent/score và evidence. | Guard hội thoại suppress job. BE-25 cần recheck dưới row lock trước BOT persist. |
| Clarify | Score thấp, thiếu slot, kết quả candidate, ambiguity, nhiều FAQ topic hoặc valid FALLBACK. | Các trường hợp khách có thể cung cấp thông tin để giải quyết. |
| Handoff | Thiếu nguồn có thẩm quyền, product/FAQ vắng mặt, constraint unsupported như tai nghe hoặc màu, facts bắt buộc nhưng unknown, template hỏng và ML/DB failure. | Lỗi hệ thống và thiếu nguồn có reasonCode riêng. |
| Facts | Info/comparison cần identity exact và facts được hỏi rõ. Comparison phải đủ tham chiếu và khác UUID. Recommendation giữ tập đã lọc, truncation và các facts được yêu cầu. | Price/stock NULL là unknown. Stock 0 là fact hợp lệ. |
| Human phrase | Dùng các cụm yêu cầu trực tiếp như “cho tôi gặp nhân viên”, “muốn nói chuyện với người thật” và “chuyển tôi sang tư vấn viên”. | Cặp dấu trích dẫn đầy đủ được che khi kiểm cue. Phủ định rõ làm cue không kích hoạt. Grammar có phạm vi cố định. |
| Provider | Truyền CUSTOMER text đã commit từ worker BE-20. Nhận `DecisionResult` typed, giữ trong cùng job và chỉ truyền enum vào BE-19. | Giữ một lần tính kể cả retry persist. BE-25 có thể dùng cùng kết quả trước khi job kết thúc. |

## Bảng quyết định rút gọn và traceability

Đọc theo thứ tự từ trên xuống. Khi điều kiện đã kết thúc quyết định, các điều kiện sau đó chưa được đánh giá. Sau khi lấy evidence, áp D08–D11 theo outcome, facts thiếu và dữ liệu xác minh.

| Rule | Requirement | Điều kiện | Action và reason | Test |
| --- | --- | --- | --- | --- |
| D00 | BR-05, BR-CT-04 | Hội thoại hết đủ điều kiện BOT_ACTIVE | BE-20 suppress trước provider hoặc trước BE-19 | `stateChangeAfterInferenceSuppressesDecisionAndPrediction`, `stateChangeDuringDecisionSuppressesPredictionAudit` |
| D01 | BR-03, BR-CT-03 | Có yêu cầu gặp người thật | HANDOFF · `HUMAN_SUPPORT_REQUESTED` | `safetyPrecedenceDoesNotDependOnConfidence`, `humanOverrideAndLowConfidenceNeverLoadFacts` |
| D02 | BR-03, BR-CT-03 | COMPLAINT hoặc cue khiếu nại | HANDOFF · `COMPLAINT_DETECTED` | `safetyPrecedenceDoesNotDependOnConfidence` |
| D03 | BR-01, BR-CT-03 | Đơn hàng, thanh toán hoặc hoàn tiền cá nhân | HANDOFF · `PERSONAL_CASE` | `safetyPrecedenceDoesNotDependOnConfidence` |
| D04 | FR-05, BR-02 | Input sai hoặc analysis vắng mặt/không hợp lệ | CLARIFY · `INVALID_INPUT`. HANDOFF · `ML_FAILURE` hoặc `INVALID_ML_ANALYSIS` | `safetyIsCheckedBeforeMissingOrInvalidAnalysisAndNormalizesVietnamese`, `rawTextAndEvidenceRemainBoundedAndImmutable` |
| D05 | BR-02 | Nhãn hợp lệ nhưng thiếu path được duyệt | HANDOFF · `UNSUPPORTED_INTENT` | `handlesAllElevenIntentsExplicitly` |
| D06 | BR-02 | FALLBACK hợp lệ | CLARIFY · `MODEL_FALLBACK` | `thresholdDoesNotHideUnsupportedIntentOrValidFallbackAndPreservesApprovedGreeting` |
| D07 | BR-02 | Intent whitelist, score dưới threshold | CLARIFY · `LOW_CONFIDENCE` | `DecisionThresholdTest`, default config và low-score test |
| D08 | FR-07, BR-CT-02 | Thiếu slot, sai criteria có thể sửa, candidate/ambiguous, comparison partial hoặc duplicate | CLARIFY · reason theo outcome | `productLookupOutcomesUseDecisionTable`, comparison test |
| D09 | FR-07, BR-03/04 | Criteria unsupported, no match, fact bắt buộc unknown hoặc lỗi database | HANDOFF · reason riêng theo nguyên nhân | Test tai nghe qua service thật, NULL price/stock, unsupported specification, DB failure |
| D10 | FR-08, BR-CT-01 | FAQ thiếu nội dung, unusable hoặc lỗi DB. Nếu topic chưa rõ hoặc nhiều topic thì cần làm rõ. | HANDOFF khi thiếu nguồn/lỗi, CLARIFY khi cần chọn topic | `faqOutcomesUseDecisionTable`, test phí và thiếu thời lượng |
| D11 | FR-07/08, BR-02 | Qua các gate, evidence đủ và đúng loại | AUTO_REPLY · `APPROVED_GREETING`, `VERIFIED_PRODUCT_FACTS` hoặc `VERIFIED_FAQ_TEMPLATE` | Greeting đúng template, exact product facts, recommendation và FAQ fixture |

COMPLAINT luôn đi qua D02 khi chưa có override D01. FALLBACK đi trước threshold. Phủ định rõ và câu trích dẫn không khớp human override, nhưng nhãn COMPLAINT vẫn qua rule riêng. Lỗi DB không thành no-match. Nếu cùng thiếu giá và stock đã hỏi, reason ưu tiên giá và evidence giữ cả hai trường thiếu.

## Evidence sản phẩm và FAQ

Product rule nhận đúng kết quả của BE-21/22. Candidate substring hoặc identity mơ hồ cần xác nhận. Info và comparison chỉ tự trả lời nếu có facts khách hỏi, như giá, stock, RAM/storage, connection và accessory type. Các cụm hỏi rõ như “RAM bao nhiêu?” hoặc “bộ nhớ trong là bao nhiêu?” được BE-21 phân biệt với bộ lọc chưa có giá trị. Cụm RAM mơ hồ vẫn được giữ làm unsupported. Thiếu fact được hỏi chặn trả lời, trong khi fact tùy chọn NULL giữ nguyên. Tập recommendation có thể chứa nhiều sản phẩm và metadata `truncated`. Grammar chỉ nhận một số cụm đã kiểm. Yêu cầu xếp hạng mơ hồ trả `UNCLEAR_REQUESTED_FACTS`, thông số nhận ra nhưng chưa có nguồn như CPU trả `UNSUPPORTED_CRITERIA`.

FAQ phải có đúng một evidence active theo contract BE-23, nhất quán intent/subtopic và template usable. BE-24 dùng lại kiểm tra template của BE-23. No active `SHIPPING_TIME` ở catalog canonical dẫn tới HANDOFF. `MULTIPLE_TOPICS` cần chọn topic. `SUBTOPIC_NOT_RECOGNIZED` và ambiguity cần hỏi rõ. `UNSUPPORTED_SUBTOPIC` do matcher xác định thiếu chính sách ngoài phạm vi như refund trả HANDOFF. Ca phí đạt threshold giữ nguyên nội dung nguồn tổng hợp. Không render hoặc chạy template ở BE-24.

## AiDecisionProvider và phạm vi runtime

`decide(String customerText, MlAnalysis analysis)` trả immutable `DecisionResult`. BE-20 đã có UUID trong job. Provider chỉ nhận text đã commit và analysis. Từ guard trước provider đến guard trước BE-19, job giữ nguyên analysis và cả decision result qua mỗi persistence retry. BE-19 nhận `result.decision()` cùng analysis gốc, bảo toàn enum, intent, confidence, registry và idempotency. BE-19 vẫn kiểm score biểu diễn chính xác ở `NUMERIC(6,5)` trước khi ghi. Không lưu reasonCode hay raw NER. Evidence chỉ sống trong job, vì vậy BE-25 cần lấy kết quả trước khi job kết thúc và tự kiểm BOT_ACTIVE dưới row lock trước khi ghi BOT.

Real provider được đăng ký cho local/test ngoài profile migration. `AI_PROCESSING_ENABLED` vẫn mặc định false. Fixture BE-20 dùng `@Primary` thuộc test configuration. Bounded executor, per-message reservation, post-commit dispatch, ACK, budgets, allowlists và eligible rechecks giữ nguyên. Khi lỗi ML xảy ra trước khi có analysis, BE-20 xử lý theo retry/failure hiện tại. Pure policy của BE-24 trả HANDOFF cho ML unavailable. Thực thi policy này trên runtime thuộc BE-26.

## Kiểm chứng

Chạy `mvnw.cmd -o -B -ntp verify` từ Backend trên Java 21.0.10, Maven 3.9.12. Pure tests kiểm decision table, cấu hình, named facts và precedence. Composition dùng `SlotExtractor`, `ProductLookupService` và `FaqMatchingService` thật với JDBC/repository doubles, cộng test BE-20 cho immutable result qua retry và suppress sau đổi state. Chứng cứ nằm dưới `backend/target/be24-final/`. PostgreSQL integration, live PhoBERT, handoff/BOT thực thi và runtime fallback nằm ngoài bằng chứng BE-24.

## AI Usage Log

Codex đối chiếu SRS, roadmap, BE-01, BE-CR-01 và hợp đồng BE-18 đến BE-23. Backend Owner duyệt whitelist, threshold, greeting, policy quyết định và contract provider. Codex triển khai pure rules, composition và test, sửa nhận diện câu hỏi RAM rõ tại ranh giới BE-21, rồi đối chiếu regression và phạm vi Git. Technical self-review kiểm precedence, provenance, precision, diagnostics và state guard.
