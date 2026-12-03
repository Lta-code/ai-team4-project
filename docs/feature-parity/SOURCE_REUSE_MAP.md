# Source reuse map

Reference Frontend `77fedb5771c4199062a425eaa1aeded64f3b8453`; Backend `bf58bec14c120cd7fb37720eefd16504bbe401d9`; current5f17781. Source hiện tại đã chứa phần lớn Tri Anh UI. Không copy lại toàn nhánh và ghi đè Auth/Staff/Live Chat/hotfix.

## Blob comparison từ refs vừa fetch

| Path | Reference blob | Current blob | Quyết định |
| --- | --- | --- | --- |
| frontend/src/components/storefront/ProductCard.tsx | `52922ccae6` | `52922ccae6` | REUSE — identical |
| frontend/src/components/storefront/ProductCatalog.tsx | `2acdb9248e` | `2acdb9248e` | REUSE — identical |
| frontend/src/components/ChatWidget.tsx | `5e88a3c5a6` | `0405f61a71` | ADAPT/RETAIN_CURRENT — đã có tích hợp mới |
| frontend/src/components/storefront/ProductDetailModal.tsx | `a8ff5cdf28` | `6fa7921374` | ADAPT/RETAIN_CURRENT — đã có tích hợp mới |
| frontend/src/services/mockBackendService.ts | `489c2d3de6` | `7792475dd2` | ADAPT/RETAIN_CURRENT — đã có tích hợp mới |
| frontend/src/mocks/productsClothing.json | `bf98acb1e7` | `bf98acb1e7` | REUSE — identical |
| frontend/src/mocks/seedData.ts | `02fb138f96` | `02fb138f96` | REUSE — identical |
| frontend/src/types/contracts.ts | `8219d6da1a` | `8aa9a84a4e` | ADAPT/RETAIN_CURRENT — đã có tích hợp mới |

## Bản đồ quyết định

| Thành phần | Strategy | Evidence và lý do |
| --- | --- | --- |
| ProductCard, ProductCatalog, catalog search/category UI | REUSE | Blobs identical. 5f17781:frontend/src/components/storefront/ProductCard.tsx:16; 5f17781:frontend/src/hooks/useCatalog.ts:131. Giữ bố cục và callback surface |
| ProductDetailModal | ADAPT | Current đã disable color/size hết hàng; giữ thay đổi này. 5f17781:frontend/src/components/storefront/ProductDetailModal.tsx:207; callback variant identity cần bổ sung nhỏ |
| ChatWidget product cards/FAQ container/QR buttons | ADAPT | 5f17781:frontend/src/components/ChatWidget.tsx:1110; 5f17781:frontend/src/components/ChatWidget.tsx:1426. Dùng dữ liệu verified, thêm variant/detail support, không redesign storefront |
| Mock replyKind inference | REJECT | 77fedb5:frontend/src/services/chatApiClient.ts:93: QR→CLARIFY làm welcome/order sai loại; regex FAQ text chỉ giữ trong Mock adapter nếu cần, không dùng làm Real contract |
| Real catalog mapper, handler Ask | ADAPT | 5f17781:frontend/src/services/realChatApiClient.ts:75; 5f17781:frontend/src/apps/StorefrontApp.tsx:82. Legacy provenance, null/zero và variant price cần tách đúng domain |
| Backend semantic/lookup/price parser | RETAIN_CURRENT | 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/decision/FashionSemanticResolver.java:47; 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/product/ProductLookupService.java:52; 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/product/ProductPriceBounds.java:14. Dùng đúng DB alias/name, AND variant, strict/inclusive money; không thay bằng heuristic Mock |
| Backend rich facts và inventory aggregation | REIMPLEMENT | 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/decision/ProductFactRequest.java:9; 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/decision/DecisionEngine.java:177; 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/product/FashionProductFacts.java:13. Mở rộng typed facts có kiểm tra, không parse final answer hoặc dùng React authority |
| Structured metadata builder và persistence | REIMPLEMENT | 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/message/BotReplyPersistence.java:35; 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/message/CustomerMessageResponse.java:6; 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/message/MessageHistoryService.java:63. Thêm nhỏ trên transaction hiện hành, không tạo chatbot/service mới |
| Auth/Ownership/RBAC/queue/Claim/WS/dedup | RETAIN_CURRENT | 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/customer/CustomerAuthService.java:113; 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/staff/StaffSecurityConfiguration.java:63; 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/realtime/MessageCreatedPublisher.java:51; hotfix evidence giữ nguyên |
| Mock QA simulator | REUSE | 5f17781:frontend/src/components/qa/QaSimulatorDrawer.tsx:50: controls disabled trong Real. Giữ chế độ QA explicit, không coi fake modelVersion/confidence là AI thật |
| Mock filter/fallback/popularity | REJECT | 77fedb5:frontend/src/services/mockBackendService.ts:1001; 77fedb5:frontend/src/services/mockBackendService.ts:1025. Independent color-size, <= cho dưới, arbitrary alternatives/best-selling thiếu facts |
| Mock order lookup hoặc localStorage security | REJECT | 77fedb5:frontend/src/services/mockBackendService.ts:959; 5f17781:frontend/src/services/orderApiClient.ts:18. Demo commerce không phải Real authorized order workflow |
| Chính sách FAQ | RETAIN_CURRENT + ADAPT UX | 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/faq/FaqMatchingService.java:39; active Backend/approved policy là authority. Chỉ tái sử dụng cách chọn topic, không copy policy Mock |
| Size fit | ADAPT | 5f17781:backend/scripts/seed/fashion/fashion_demo.py:213; 5f17781:backend/src/main/java/io/github/ltacode/aichatbot/product/FashionProductFacts.java:13. Thông báo đúng chart demo/provenance, không quảng bá chart hãng hay fit guarantee |
| Dialogue memory/real order/popularity stats | DEFER | Chưa có contract/data/approval. Không thêm RAG/LLM/retrain hoặc analytics để đạt parity |

Reference Backend đã có các service/table/query nền tảng; current bổ sung semantics, identity và hotfix. Không quay lại CR-04 namespace filter ẩn fashion ở Public/Admin, không thay lớp security mới bằng bản reference cũ. Có source không đồng nghĩa runtime PASS: xem CSV và audit results.

## Inventory test source đã khảo sát

Đọc nội dung/khai báo test để lập inventory; xem sâu các suite về widget/catalog, facts, semantic, lookup, renderer, message persistence/history, auth/RBAC/WS, queue/claim và FAQ. FP.0 chạy7 Backend classes182 cases, 5 Frontend files22 cases (2 diagnostic), 1 collector148 traces. Số expanded test runtime không được tính từ tên method. 105 file committed hiện hữu được inventory; diagnostic tạm làm tổng106 lúc khảo sát và đã xóa. Full execution106 không được tuyên bố.

- `backend/src/test/java/io/github/ltacode/aichatbot/ApplicationContextTest.java` (3 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/LocalFoundationContextTest.java` (2 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/ai/AiProcessingIT.java` (12 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/ai/AiProcessingServiceTest.java` (18 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/ai/BotReplyIT.java` (23 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/ai/GuestHandoffIT.java` (23 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/ai/MlFallbackIT.java` (23 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/customer/CustomerAuthControllerTest.java` (13 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/customer/CustomerLoginTest.java` (3 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/customer/CustomerValidationTest.java` (5 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/database/AdminKnowledgeConsistencyIT.java` (14 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/database/DatabaseConfigurationTest.java` (2 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/database/DemoSeedIT.java` (29 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/database/FlywayMigrationIT.java` (18 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/database/JpaRepositoryIT.java` (39 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/database/PostgreSqlConnectionIT.java` (11 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/database/PostgreSqlIntegrityIT.java` (27 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/decision/BotReplyRendererTest.java` (11 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/decision/DecisionEngineTest.java` (18 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/decision/DecisionProviderCompositionTest.java` (15 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/decision/DecisionThresholdTest.java` (2 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/decision/PhobertBusinessPolicyTest.java` (3 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/decision/SemanticResolutionTest.java` (10 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/faq/AdminFaqControllerTest.java` (8 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/faq/AdminFaqIT.java` (16 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/faq/FaqMatchingIT.java` (12 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/faq/FaqMatchingServiceTest.java` (16 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/handoff/GuestHandoffControllerTest.java` (10 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/handoff/InternalHandoffServiceTest.java` (6 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/health/HealthEndpointTest.java` (4 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/message/BotReplyPersistenceTest.java` (1 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/message/CustomerMessageControllerTest.java` (13 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/message/CustomerMessageIT.java` (20 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/message/CustomerMessageServiceTest.java` (10 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/message/MessageHistoryControllerTest.java` (8 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/message/MessageHistoryIT.java` (11 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/message/MessageHistoryServiceTest.java` (6 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/message/StaffReplyControllerTest.java` (10 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/ml/MlClientConfigurationTest.java` (5 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/ml/MlHttpClientTest.java` (22 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/prediction/PredictionPersistenceIT.java` (15 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/prediction/PredictionPersistenceServiceTest.java` (12 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/product/AdminProductControllerTest.java` (9 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/product/AdminProductIT.java` (15 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/product/AiAuditRuntimeIT.java` (1 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/product/FashionCatalogIT.java` (9 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/product/FashionDemoLookupIT.java` (8 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/product/FashionProductFactsTest.java` (3 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/product/PhobertBusinessRuntimeIT.java` (1 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/product/ProductCatalogControllerTest.java` (5 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/product/ProductCatalogIT.java` (9 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/product/ProductLookupIT.java` (15 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/product/ProductLookupServiceTest.java` (19 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/product/ProductPriceBoundsTest.java` (6 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/realtime/ChatStompInterceptorTest.java` (3 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/realtime/ChatWebSocketIT.java` (21 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/realtime/CustomerSocketOwnershipTest.java` (1 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/realtime/MessageCreatedIT.java` (28 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/realtime/RealtimeSecurityLoadIT.java` (12 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/realtime/ReconnectBackfillIT.java` (24 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/realtime/SecurityTransportSmokeTest.java` (13 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/realtime/StaffQueueNotificationTest.java` (4 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/session/GuestConversationIT.java` (12 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/session/GuestSessionControllerTest.java` (6 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/session/GuestSessionIT.java` (7 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/session/GuestTokenServiceTest.java` (17 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/slot/PriceExpressionsTest.java` (6 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/slot/SlotExtractorTest.java` (29 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/slot/SlotInputTest.java` (9 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/staff/StaffAuthIT.java` (15 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/staff/StaffClaimControllerTest.java` (4 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/staff/StaffClaimIT.java` (24 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/staff/StaffClaimServiceTest.java` (4 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/staff/StaffCredentialPolicyTest.java` (8 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/staff/StaffHistoryControllerTest.java` (5 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/staff/StaffLoginControllerTest.java` (9 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/staff/StaffQueueControllerTest.java` (6 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/staff/StaffQueueIT.java` (14 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/staff/StaffReplyIT.java` (27 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/staff/UnifiedStaffLoginTest.java` (3 tên test/helper trích; không phải expanded parameterized count)
- `backend/src/test/java/io/github/ltacode/aichatbot/web/GuestConversationInterceptorTest.java` (6 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/apps/InternalPortal.test.tsx` (5 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/apps/StaffWorkspace.test.tsx` (7 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/components/ChatWidget.test.tsx` (10 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/components/staff/StaffOrders.test.tsx` (4 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/components/storefront/ProductCatalog.test.tsx` (5 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/customer/CustomerAuth.test.tsx` (6 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/customer/CustomerAuthPage.test.tsx` (5 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/hooks/useStaffQueue.test.tsx` (13 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/services/customerAuthApi.test.ts` (5 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/services/realChatApiClient.test.ts` (3 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/services/staffApiClient.test.ts` (11 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/services/stompClient.test.ts` (1 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/__tests__/chatSendAndRetry.test.tsx` (6 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/__tests__/dualWebIsolation.test.tsx` (3 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/__tests__/ecommerceFlow.test.tsx` (4 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/__tests__/editorialFlow.test.tsx` (2 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/__tests__/errorHandling.test.tsx` (6 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/__tests__/fashionRealCatalog.test.tsx` (3 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/__tests__/guestHandoff.test.tsx` (6 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/__tests__/guestSessionStability.test.tsx` (1 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/__tests__/liveChatPolling.test.tsx` (3 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/__tests__/reconnectBackfill.test.tsx` (5 tên test/helper trích; không phải expanded parameterized count)
- `frontend/src/__tests__/staffQueueAndRbac.test.tsx` (7 tên test/helper trích; không phải expanded parameterized count)
- `ai/test_integration_contract.py` (6 tên test/helper trích; không phải expanded parameterized count)

Không xóa hoặc làm yếu test cũ. Synthetic probes chỉ nằm trong file test tạm, log tại target/fp0; không giữ thêm test/production code trong working diff của FP.0.
