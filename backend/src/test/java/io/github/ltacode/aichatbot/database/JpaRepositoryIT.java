package io.github.ltacode.aichatbot.database;

import io.github.ltacode.aichatbot.session.CustomerSession;
import io.github.ltacode.aichatbot.session.CustomerSessionRepository;
import io.github.ltacode.aichatbot.session.GuestTokenService;
import io.github.ltacode.aichatbot.staff.StaffUser;
import io.github.ltacode.aichatbot.staff.StaffUserRepository;
import io.github.ltacode.aichatbot.conversation.Conversation;
import io.github.ltacode.aichatbot.conversation.ConversationRepository;
import io.github.ltacode.aichatbot.message.Message;
import io.github.ltacode.aichatbot.message.MessageRepository;
import io.github.ltacode.aichatbot.model.ModelVersion;
import io.github.ltacode.aichatbot.model.ModelVersionRepository;
import io.github.ltacode.aichatbot.prediction.IntentPrediction;
import io.github.ltacode.aichatbot.prediction.IntentPredictionRepository;
import io.github.ltacode.aichatbot.product.Product;
import io.github.ltacode.aichatbot.product.ProductRepository;
import io.github.ltacode.aichatbot.faq.Faq;
import io.github.ltacode.aichatbot.faq.FaqRepository;
import io.github.ltacode.aichatbot.handoff.HandoffEvent;
import io.github.ltacode.aichatbot.handoff.HandoffEventRepository;
import io.github.ltacode.aichatbot.training.TrainingExample;
import io.github.ltacode.aichatbot.training.TrainingExampleRepository;
import io.github.ltacode.aichatbot.staff.StaffRole;
import io.github.ltacode.aichatbot.conversation.ConversationStatus;
import io.github.ltacode.aichatbot.message.SenderType;
import io.github.ltacode.aichatbot.intent.IntentCode;
import io.github.ltacode.aichatbot.prediction.StoredPredictionIntent;
import io.github.ltacode.aichatbot.prediction.PredictionDecision;
import io.github.ltacode.aichatbot.handoff.HandoffEventType;
import io.github.ltacode.aichatbot.training.DatasetSplit;
import io.github.ltacode.aichatbot.training.TrainingSourceType;
import io.github.ltacode.aichatbot.training.DatasetSplitConverter;
import io.github.ltacode.aichatbot.training.TrainingSourceTypeConverter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = "chatbot.guest.ttl=PT5M")
@ActiveProfiles("test")
@Transactional
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class JpaRepositoryIT {
    private static final Instant TIME = Instant.parse("2026-11-25T00:00:00.123456Z");
    private static final String HASH = "a".repeat(64);
    private static final List<Class<?>> ENTITIES = List.of(CustomerSession.class, StaffUser.class,
            Conversation.class, Message.class, ModelVersion.class, IntentPrediction.class,
            Product.class, Faq.class, HandoffEvent.class, TrainingExample.class);

    @Autowired private EntityManagerFactory factory;
    @PersistenceContext private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private Environment environment;
    @Autowired private ApplicationContext context;
    @Autowired private ObjectMapper mapper;
    @Autowired private CustomerSessionRepository customerSessions;
    @Autowired private GuestTokenService guestTokens;
    @Autowired private StaffUserRepository staffUsers;
    @Autowired private ConversationRepository conversations;
    @Autowired private MessageRepository messages;
    @Autowired private ModelVersionRepository modelVersions;
    @Autowired private IntentPredictionRepository intentPredictions;
    @Autowired private ProductRepository products;
    @Autowired private FaqRepository faqs;
    @Autowired private HandoffEventRepository handoffEvents;
    @Autowired private TrainingExampleRepository trainingExamples;

    private final Map<String, Long> initialRows = new LinkedHashMap<>();

    @BeforeAll
    void captureAuthorizedIsolatedBaseline() throws Exception {
        guardIdentity();
        JsonNode source = mapper.readTree(getClass().getResourceAsStream("/database/canonical-v1-manifest.json"));
        source.path("tables").fieldNames().forEachRemaining(table ->
                initialRows.put(table, jdbc.queryForObject("SELECT count(*) FROM public." + table, Long.class)));
        // Refuse an occupied fixture target; never reset or delete existing rows.
        assertThat(initialRows.values()).allMatch(count -> count == 0L);
    }

    @BeforeEach
    void guardEveryWriteTransaction() {
        guardIdentity();
    }

    private void guardIdentity() {
        assertThat(environment.getRequiredProperty("DB_URL"))
                .isEqualTo("jdbc:postgresql://127.0.0.1:5432/ai_chatbot_test");
        assertThat(environment.getRequiredProperty("DB_USERNAME")).isEqualTo("ai_chatbot_test_app");
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class)).isEqualTo("ai_chatbot_test");
        assertThat(jdbc.queryForObject("SELECT current_user", String.class)).isEqualTo("ai_chatbot_test_app");
    }

    @AfterTransaction
    void fixturesAreGoneAfterRollback() {
        initialRows.forEach((table, count) ->
                assertThat(jdbc.queryForObject("SELECT count(*) FROM public." + table, Long.class)).isEqualTo(count));
    }

    @Test
    void actualMetamodelHasTenEntitiesAndSeventyUniquePhysicalColumns() throws Exception {
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
        assertThat(factory.getProperties().get("hibernate.hbm2ddl.auto")).isEqualTo("validate");
        assertThat(environment.getProperty("spring.jpa.open-in-view")).isEqualTo("false");
        assertThat(factory.isOpen()).isTrue();
        assertThat(factory.getMetamodel().getEntities().stream().map(type -> type.getJavaType()).collect(Collectors.toSet()))
                .isEqualTo(java.util.Set.copyOf(ENTITIES));
        assertThat(context.getBeansOfType(JpaRepository.class)).hasSize(10);
        JsonNode source = mapper.readTree(getClass().getResourceAsStream("/database/canonical-v1-manifest.json"));
        int total = 0;
        for (Class<?> type : ENTITIES) {
            String table = type.getAnnotation(jakarta.persistence.Table.class).name();
            Map<String, Field> fields = new LinkedHashMap<>();
            for (Field field : type.getDeclaredFields()) {
                Column column = field.getAnnotation(Column.class);
                if (column != null) assertThat(fields.put(column.name(), field)).isNull();
            }
            JsonNode expected = source.path("tables").path(table).path("columns");
            assertThat(fields).hasSize(expected.size());
            for (JsonNode column : expected) {
                Field field = fields.get(column.path("name").asText());
                assertThat(field).isNotNull();
                assertThat(field.getAnnotation(Column.class).nullable()).isEqualTo(!column.path("notNull").asBoolean());
                String sqlType = column.path("type").asText();
                if (sqlType.equals("uuid")) assertThat(field.getType()).isEqualTo(UUID.class);
                if (sqlType.equals("timestamp with time zone")) assertThat(field.getType()).isEqualTo(Instant.class);
                if (sqlType.startsWith("numeric")) assertThat(field.getType()).isEqualTo(BigDecimal.class);
                if (sqlType.equals("jsonb")) assertThat(JsonNode.class.isAssignableFrom(field.getType())).isTrue();
            }
            total += fields.size();
        }
        assertThat(total).isEqualTo(70);
    }

    @Test
    void customerSessionRoundTripAndHashLookup() throws Exception {
        CustomerSession original = session();
        CustomerSession loaded = roundTrip(original, customerSessions);
        assertThat(loaded.getPublicTokenHash()).isEqualTo(original.getPublicTokenHash());
        assertThat(customerSessions.findByPublicTokenHash(original.getPublicTokenHash())).isPresent();
        assertThat(customerSessions.findByPublicTokenHash("f".repeat(64))).isEmpty();
    }

    @Test
    void guestTokenServiceValidatesPersistedDigestAndRejectsExpiredSession() throws Exception {
        var issued = guestTokens.issue();
        CustomerSession active = new CustomerSession();
        active.setPublicTokenHash(issued.tokenHash());
        active.setCreatedAt(issued.createdAt());
        active.setExpiresAt(issued.expiresAt());
        UUID activeId = customerSessions.saveAndFlush(active).getId();

        var expired = guestTokens.issue();
        CustomerSession past = new CustomerSession();
        past.setPublicTokenHash(expired.tokenHash());
        past.setCreatedAt(expired.createdAt().minusSeconds(301));
        past.setExpiresAt(expired.createdAt().minusSeconds(1));
        UUID pastId = customerSessions.saveAndFlush(past).getId();
        entityManager.clear();

        CustomerSession loaded = customerSessions.findById(activeId).orElseThrow();
        assertThat(loaded.getPublicTokenHash().equals(issued.tokenHash())).isTrue();
        assertThat(loaded.getCreatedAt()).isEqualTo(issued.createdAt());
        assertThat(loaded.getExpiresAt()).isEqualTo(issued.createdAt().plusSeconds(300));
        assertThat(mapper.writeValueAsString(loaded).contains(issued.rawToken())).isFalse();
        assertThat(customerSessions.findById(pastId)).isPresent();
        assertThat(guestTokens.validate(issued.rawToken())).contains(activeId);
        assertThat(guestTokens.validate(expired.rawToken())).isEmpty();
    }

    @Test
    void staffUserRoundTripAndCaseInsensitiveLookup() throws Exception {
        StaffUser original = staff();
        roundTrip(original, staffUsers);
        assertThat(staffUsers.findByEmailIgnoreCase(original.getEmail().toUpperCase(java.util.Locale.ROOT))).isPresent();
        assertThat(staffUsers.findByEmailIgnoreCase("absent@example.invalid")).isEmpty();
    }

    @Test
    void conversationRoundTripAndSessionScopedOrdering() throws Exception {
        CustomerSession session = customerSessions.saveAndFlush(session());
        Conversation first = conversation(session), second = conversation(session);
        second.setCreatedAt(TIME.plusSeconds(1)); second.setUpdatedAt(TIME.plusSeconds(1));
        conversations.saveAndFlush(second);
        Conversation loaded = roundTrip(first, conversations);
        assertThat(loaded.getAssignedStaffId()).isNull();
        assertThat(customerSessions.findById(loaded.getCustomerSessionId())).isPresent();
        assertThat(conversations.findByCustomerSessionIdOrderByCreatedAtAscIdAsc(session.getId()))
                .extracting(Conversation::getId).containsExactly(first.getId(), second.getId());
        assertThat(conversations.findByCustomerSessionIdOrderByCreatedAtAscIdAsc(UUID.randomUUID())).isEmpty();
    }

    @Test
    void messageRoundTripPreservesUnicodeHashReplyAndBigintHistoryOrder() throws Exception {
        Conversation conversation = savedConversation();
        Message first = message(conversation, 2L), earlier = message(conversation, 1L);
        messages.saveAndFlush(earlier);
        first.setRepliedToMessageId(earlier.getId());
        Message loaded = roundTrip(first, messages);
        assertThat(loaded.getContent()).isEqualTo("Tư vấn tai nghe — không đổi nội dung 🛒");
        assertThat(loaded.getRequestPayloadHash()).isEqualTo(HASH);
        assertThat(loaded.getRepliedToMessageId()).isEqualTo(earlier.getId());
        assertThat(messages.findByConversationIdAndClientMessageId(conversation.getId(), first.getClientMessageId())).isPresent();
        assertThat(messages.findByConversationIdAndClientMessageId(UUID.randomUUID(), first.getClientMessageId())).isEmpty();
        assertThat(messages.findByConversationIdAndSequenceNoGreaterThanOrderBySequenceNoAsc(conversation.getId(), 0L))
                .extracting(Message::getSequenceNo).containsExactly(1L, 2L);
        assertThat(messages.findByConversationIdAndSequenceNoGreaterThanOrderBySequenceNoAsc(conversation.getId(), 2L)).isEmpty();
    }

    @Test
    void modelVersionRoundTripAndOptionalActiveLookup() throws Exception {
        assertThat(modelVersions.findByActiveTrue()).isEmpty();
        ModelVersion active = model(); active.setActive(true);
        ModelVersion loaded = roundTrip(active, modelVersions);
        assertThat(loaded.getTrainingDatasetHash()).isNull();
        assertThat(modelVersions.findByActiveTrue()).map(ModelVersion::getId).contains(active.getId());
        assertThat(modelVersions.findByVersion(active.getVersion())).isPresent();
        assertThat(modelVersions.findByVersion("absent")).isEmpty();
    }

    @Test
    void predictionRoundTripAndMessageLookup() throws Exception {
        IntentPrediction original = prediction(new BigDecimal("0.87654"));
        IntentPrediction loaded = roundTrip(original, intentPredictions);
        assertThat(loaded.getConfidence()).isEqualByComparingTo("0.87654");
        assertThat(loaded.getConfidence().scale()).isEqualTo(5);
        assertThat(messages.findById(loaded.getMessageId())).isPresent();
        assertThat(modelVersions.findById(loaded.getModelVersionId())).isPresent();
        assertThat(intentPredictions.findByMessageId(original.getMessageId())).isPresent();
        assertThat(intentPredictions.findByMessageId(UUID.randomUUID())).isEmpty();
    }

    @Test
    void productRoundTripNumericJsonAndActiveQueries() throws Exception {
        Product original = product(); original.setPrice(new BigDecimal("1234567.89")); original.setStockQty(7);
        original.setAttributesJson(mapper.readTree("{\"loại\":\"Tai nghe\",\"nested\":{\"bluetooth\":true,\"count\":17}}"));
        Product inactive = product(); inactive.setActive(false); products.saveAndFlush(inactive);
        Product loaded = roundTrip(original, products);
        assertThat(loaded.getPrice().scale()).isEqualTo(2);
        assertThat(products.findBySku(original.getSku())).isPresent();
        assertThat(products.findBySkuAndActiveTrue(original.getSku())).isPresent();
        assertThat(products.findBySku(inactive.getSku())).isPresent();
        assertThat(products.findBySkuAndActiveTrue(inactive.getSku())).isEmpty();
        assertThat(products.findBySku("absent")).isEmpty();
        assertThat(products.findBySkuAndActiveTrue("absent")).isEmpty();
        assertThat(jdbc.queryForObject("SELECT pg_typeof(attributes_json)::text FROM products WHERE id=?", String.class, original.getId())).isEqualTo("jsonb");
        assertThat(jdbc.queryForObject("SELECT jsonb_typeof(attributes_json) FROM products WHERE id=?", String.class, original.getId())).isEqualTo("object");
    }

    @Test
    void faqRoundTripAndExactIntentSubtopicActiveLookup() throws Exception {
        Faq fee = faq(); fee.setSubtopic("FEE");
        Faq time = faq(); time.setSubtopic("TIME"); faqs.saveAndFlush(time);
        Faq inactive = faq(); inactive.setSubtopic("FEE"); inactive.setActive(false); faqs.saveAndFlush(inactive);
        roundTrip(fee, faqs);
        assertThat(faqs.findByIntentCodeAndSubtopicAndActiveTrue(IntentCode.SHIPPING_POLICY, "FEE"))
                .map(Faq::getId).contains(fee.getId());
        assertThat(faqs.findByIntentCodeAndSubtopicAndActiveTrue(IntentCode.SHIPPING_POLICY, "TIME"))
                .map(Faq::getId).contains(time.getId());
        assertThat(faqs.findByIntentCodeAndSubtopicAndActiveTrue(IntentCode.OTHER, "FEE")).isEmpty();
        assertThat(faqs.findByIntentCodeAndSubtopicAndActiveTrue(IntentCode.SHIPPING_POLICY, "ABSENT")).isEmpty();
    }

    @Test
    void handoffRoundTripNullableFieldsAndConversationOrdering() throws Exception {
        Conversation conversation = savedConversation();
        HandoffEvent first = handoff(conversation), second = handoff(conversation);
        second.setCreatedAt(TIME.plusSeconds(1)); handoffEvents.saveAndFlush(second);
        HandoffEvent loaded = roundTrip(first, handoffEvents);
        assertThat(loaded.getStaffUserId()).isNull(); assertThat(loaded.getReason()).isNull();
        assertThat(handoffEvents.findByConversationIdOrderByCreatedAtAscIdAsc(conversation.getId()))
                .extracting(HandoffEvent::getId).containsExactly(first.getId(), second.getId());
        assertThat(handoffEvents.findByConversationIdOrderByCreatedAtAscIdAsc(UUID.randomUUID())).isEmpty();
    }

    @Test
    void trainingRoundTripLowercaseAndDatasetScopedQuery() throws Exception {
        TrainingExample original = training();
        roundTrip(original, trainingExamples);
        assertThat(trainingExamples.findByDatasetVersionAndSplitOrderByIdAsc(original.getDatasetVersion(), DatasetSplit.TRAIN))
                .extracting(TrainingExample::getId).containsExactly(original.getId());
        assertThat(trainingExamples.findByDatasetVersionAndSplitOrderByIdAsc(original.getDatasetVersion(), DatasetSplit.TEST)).isEmpty();
        assertThat(trainingExamples.findByDatasetVersionAndSplitOrderByIdAsc("absent", DatasetSplit.TRAIN)).isEmpty();
        assertThat(stored("training_examples", "split", original.getId())).isEqualTo("train");
        assertThat(stored("training_examples", "source_type", original.getId())).isEqualTo("synthetic");
    }

    @Test
    void uuidGenerationUsesPersistForNewNullIdAndPreservesIdentityHashCode() throws Exception {
        Product product = product(); int hash = product.hashCode();
        assertThat(product.getId()).isNull();
        Product saved = products.save(product);
        assertThat(saved).isSameAs(product); assertThat(saved.getId()).isNotNull();
        assertThat(saved.hashCode()).isEqualTo(hash);
        entityManager.flush(); entityManager.clear();
        assertThat(products.findById(saved.getId())).isPresent();
        assertThat(jdbc.queryForObject("SELECT id FROM products WHERE id=?", UUID.class, saved.getId())).isEqualTo(saved.getId());
    }

    @Test
    void missingCreateAndUpdateTimestampsAreInitializedByApplicationLifecycle() throws Exception {
        Instant before = Instant.now().minusSeconds(1);
        Product product = new Product(); product.setSku(UUID.randomUUID().toString()); product.setName("Timestamp fixture");
        assertThat(product.getCreatedAt()).isNull();
        Product loaded = roundTrip(product, products);
        assertThat(loaded.getCreatedAt()).isBetween(before, Instant.now().plusSeconds(1));
        assertThat(loaded.getUpdatedAt()).isEqualTo(loaded.getCreatedAt());
    }

    @Test
    void instantRoundTripRetainsMomentAcrossNonUtcSessionAtMicrosecondPrecision() throws Exception {
        entityManager.createNativeQuery("SET LOCAL TIME ZONE 'America/New_York'").executeUpdate();
        assertThat(jdbc.queryForObject("SHOW timezone", String.class)).isEqualTo("America/New_York");
        Product product = product();
        product.setCreatedAt(Instant.parse("2026-11-25T00:00:00.123456100Z"));
        product.setUpdatedAt(TIME.plusSeconds(1));
        products.saveAndFlush(product); entityManager.clear();
        Product loaded = products.findById(product.getId()).orElseThrow();
        assertThat(loaded.getCreatedAt()).isEqualTo(TIME);
        assertThat(loaded.getUpdatedAt()).isEqualTo(TIME.plusSeconds(1));
    }

    @Test
    void springObjectMapperSerializesTestOnlyInstantPayloadAsUtc() throws Exception {
        assertThat(mapper.writeValueAsString(new TimePayload(TIME))).isEqualTo("{\"at\":\"" + TIME + "\"}");
    }

    @Test
    void nullPriceAndStockStayUnknownWhileZeroRemainsZero() throws Exception {
        Product unknown = roundTrip(product(), products);
        assertThat(unknown.getPrice()).isNull(); assertThat(unknown.getStockQty()).isNull();
        Product zero = product(); zero.setPrice(new BigDecimal("0.00")); zero.setStockQty(0);
        Product loaded = roundTrip(zero, products);
        assertThat(loaded.getPrice()).isEqualByComparingTo("0.00"); assertThat(loaded.getStockQty()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.00000", "1.00000"})
    void confidenceNumericBoundaryRoundTrip(String value) throws Exception {
        IntentPrediction loaded = roundTrip(prediction(new BigDecimal(value)), intentPredictions);
        assertThat(loaded.getConfidence()).isEqualByComparingTo(value); assertThat(loaded.getConfidence().scale()).isEqualTo(5);
    }

    @Test
    void selectedProductUpdatesUseOnlyAuthorizedColumnsAndReadBackFromDatabase() throws Exception {
        Product original = products.saveAndFlush(product()); UUID id = original.getId(); entityManager.clear();
        Product managed = products.findById(id).orElseThrow();
        managed.setPrice(new BigDecimal("12.34")); managed.setUpdatedAt(TIME.plusSeconds(1));
        managed.setAttributesJson(mapper.readTree("{\"màu\":\"xanh\",\"nested\":{\"ok\":true}}"));
        entityManager.flush(); entityManager.clear();
        Product loaded = products.findById(id).orElseThrow();
        assertThat(loaded.getPrice()).isEqualByComparingTo("12.34");
        assertThat(loaded.getUpdatedAt()).isEqualTo(TIME.plusSeconds(1));
        assertThat(loaded.getAttributesJson()).isEqualTo(mapper.readTree("{\"nested\":{\"ok\":true},\"màu\":\"xanh\"}"));
        loaded.setPrice(null); entityManager.flush(); entityManager.clear();
        assertThat(products.findById(id).orElseThrow().getPrice()).isNull();
    }

    @Test
    void missingRequiredFieldIsRejectedByActualDatabaseNotNullConstraint() {
        Product incomplete = new Product(); incomplete.setName("Missing SKU fixture");
        RuntimeException failure = assertThrows(RuntimeException.class, () -> products.saveAndFlush(incomplete));
        PSQLException postgres = findCause(failure, PSQLException.class);
        assertThat((Throwable) postgres).isNotNull();
        assertThat(postgres.getSQLState()).isEqualTo("23502");
        assertThat(postgres.getServerErrorMessage().getColumn()).isEqualTo("sku");
    }

    @Test
    void duplicateSkuFailsAtActualDatabaseUniqueConstraint() {
        Product first = product(); products.saveAndFlush(first);
        Product duplicate = product(); duplicate.setSku(first.getSku());
        databaseFailure(() -> products.saveAndFlush(duplicate), "23505", "products_sku_key");
    }

    @Test
    void jsonArrayRootIsRejectedAtActualDatabaseCheck() {
        Product product = product(); product.setAttributesJson(mapper.createArrayNode().add("invalid-root"));
        databaseFailure(() -> products.saveAndFlush(product), "23514", "ck_products_attributes");
    }

    @Test
    void crossConversationReplyIsRejectedThroughRepositoryAtCompositeForeignKey() {
        Conversation first = savedConversation(), second = savedConversation();
        Message parent = messages.saveAndFlush(message(first, 1L));
        Message reply = message(second, 1L); reply.setRepliedToMessageId(parent.getId());
        databaseFailure(() -> messages.saveAndFlush(reply), "23503", "fk_messages_reply_same_conversation");
    }

    @Test
    void lowercaseConvertersRejectUnknownStorageLabels() {
        assertThrows(IllegalArgumentException.class, () -> new DatasetSplitConverter().convertToEntityAttribute("TRAIN"));
        assertThrows(IllegalArgumentException.class, () -> new TrainingSourceTypeConverter().convertToEntityAttribute("SYNTHETIC"));
    }

    @Test
    void sensitiveFieldsAreAbsentFromDefaultToStringAndJacksonProperties() {
        CustomerSession session = session(); StaffUser user = staff(); Message message = new Message(); message.setRequestPayloadHash(HASH);
        assertThat(session.toString()).doesNotContain(session.getPublicTokenHash());
        assertThat(user.toString()).doesNotContain(user.getPasswordHash());
        assertThat(message.toString()).doesNotContain(HASH);
        assertThat(mapper.valueToTree(session).has("publicTokenHash")).isFalse();
        assertThat(mapper.valueToTree(user).has("passwordHash")).isFalse();
        assertThat(mapper.valueToTree(message).has("requestPayloadHash")).isFalse();
    }

    @ParameterizedTest @EnumSource(StaffRole.class)
    void staffRoleLabelsPersistExactly(StaffRole role) throws Exception {
        StaffUser user = staff(); user.setRole(role); roundTrip(user, staffUsers);
        assertThat(stored("staff_users", "role", user.getId())).isEqualTo(role.name());
    }

    @ParameterizedTest @EnumSource(ConversationStatus.class)
    void conversationStatusLabelsPersistWithValidAssignee(ConversationStatus status) throws Exception {
        Conversation conversation = conversation(customerSessions.saveAndFlush(session())); conversation.setStatus(status);
        if (status == ConversationStatus.AGENT_ACTIVE || status == ConversationStatus.CLOSED)
            conversation.setAssignedStaffId(staffUsers.saveAndFlush(staff()).getId());
        roundTrip(conversation, conversations);
        assertThat(stored("conversations", "status", conversation.getId())).isEqualTo(status.name());
    }

    @ParameterizedTest @EnumSource(SenderType.class)
    void senderLabelsPersistWithValidAttribution(SenderType sender) throws Exception {
        Message message = message(savedConversation(), 9_007_199_254_740_993L); message.setSenderType(sender);
        if (sender == SenderType.STAFF) message.setSenderStaffUserId(staffUsers.saveAndFlush(staff()).getId());
        roundTrip(message, messages);
        assertThat(stored("messages", "sender_type", message.getId())).isEqualTo(sender.name());
    }

    @ParameterizedTest @EnumSource(IntentCode.class)
    void sharedIntentLabelsPersistExactly(IntentCode intent) throws Exception {
        Faq faq = faq(); faq.setIntentCode(intent); roundTrip(faq, faqs);
        assertThat(stored("faqs", "intent_code", faq.getId())).isEqualTo(intent.name());
    }

    @ParameterizedTest @EnumSource(PredictionDecision.class)
    void predictionDecisionLabelsPersistExactly(PredictionDecision decision) throws Exception {
        IntentPrediction prediction = prediction(new BigDecimal("0.50000")); prediction.setDecision(decision);
        roundTrip(prediction, intentPredictions);
        assertThat(stored("intent_predictions", "decision", prediction.getId())).isEqualTo(decision.name());
    }

    @ParameterizedTest @EnumSource(HandoffEventType.class)
    void handoffLabelsPersistWithRequiredActors(HandoffEventType type) throws Exception {
        HandoffEvent event = handoff(savedConversation()); event.setEventType(type);
        if (type == HandoffEventType.CLAIMED || type == HandoffEventType.RETURNED)
            event.setStaffUserId(staffUsers.saveAndFlush(staff()).getId());
        roundTrip(event, handoffEvents);
        assertThat(stored("handoff_events", "event_type", event.getId())).isEqualTo(type.name());
    }

    @ParameterizedTest @EnumSource(DatasetSplit.class)
    void datasetSplitConverterWritesAndReadsLowercase(DatasetSplit split) throws Exception {
        TrainingExample example = training(); example.setSplit(split); roundTrip(example, trainingExamples);
        assertThat(stored("training_examples", "split", example.getId())).isEqualTo(split.name().toLowerCase(java.util.Locale.ROOT));
    }

    @ParameterizedTest @EnumSource(TrainingSourceType.class)
    void sourceTypeConverterWritesAndReadsLowercase(TrainingSourceType type) throws Exception {
        TrainingExample example = training(); example.setSourceType(type); example.setConsentVerified(type == TrainingSourceType.PERMITTED_REAL);
        roundTrip(example, trainingExamples);
        assertThat(stored("training_examples", "source_type", example.getId())).isEqualTo(type.name().toLowerCase(java.util.Locale.ROOT));
    }

    @Test
    void actualRuntimePrivilegesMatchApprovedTableAndColumnScope() {
        for (String table : initialRows.keySet()) {
            assertThat(jdbc.queryForObject("SELECT has_table_privilege(current_user,?,'SELECT') AND has_table_privilege(current_user,?,'INSERT')", Boolean.class, "public." + table, "public." + table)).isTrue();
            assertThat(jdbc.queryForObject("SELECT has_table_privilege(current_user,?,'UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER')", Boolean.class, "public." + table)).isFalse();
        }
        assertThat(jdbc.queryForObject("SELECT has_schema_privilege(current_user,'public','CREATE')", Boolean.class)).isFalse();
        assertThat(jdbc.queryForObject("SELECT has_table_privilege(current_user,'public.flyway_schema_history','SELECT,INSERT,UPDATE,DELETE,TRUNCATE')", Boolean.class)).isFalse();
        List<String> allowed = jdbc.queryForList("SELECT attname FROM pg_attribute WHERE attrelid='products'::regclass AND attnum>0 AND NOT attisdropped AND has_column_privilege(current_user,'products',attname,'UPDATE') ORDER BY attname", String.class);
        assertThat(allowed).containsExactly("attributes_json", "price", "updated_at");
    }

    private <T> T roundTrip(T entity, JpaRepository<T, UUID> repository) throws Exception {
        assertThat(factory.getPersistenceUnitUtil().getIdentifier(entity)).isNull();
        T saved = repository.save(entity); assertThat(saved).isSameAs(entity);
        UUID id = (UUID) factory.getPersistenceUnitUtil().getIdentifier(saved); assertThat(id).isNotNull();
        entityManager.flush(); entityManager.clear();
        T loaded = repository.findById(id).orElseThrow(); assertThat(loaded).isNotSameAs(entity);
        for (Field field : entity.getClass().getDeclaredFields()) {
            if (field.getAnnotation(Column.class) == null) continue;
            field.setAccessible(true);
            assertThat(field.get(loaded)).as(entity.getClass().getSimpleName() + "." + field.getName()).isEqualTo(field.get(entity));
        }
        return loaded;
    }

    private CustomerSession session() {
        CustomerSession entity = new CustomerSession(); entity.setPublicTokenHash(UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""));
        entity.setCreatedAt(TIME); entity.setExpiresAt(TIME.plusSeconds(3600)); return entity;
    }
    private StaffUser staff() {
        StaffUser entity = new StaffUser(); entity.setEmail("fixture-" + UUID.randomUUID() + "@example.invalid");
        entity.setPasswordHash("synthetic-non-login-hash"); entity.setRole(StaffRole.STAFF); entity.setCreatedAt(TIME); return entity;
    }
    private Conversation conversation(CustomerSession session) {
        Conversation entity = new Conversation(); entity.setCustomerSessionId(session.getId()); entity.setCreatedAt(TIME); entity.setUpdatedAt(TIME); return entity;
    }
    private Conversation savedConversation() { return conversations.saveAndFlush(conversation(customerSessions.saveAndFlush(session()))); }
    private Message message(Conversation conversation, Long sequence) {
        Message entity = new Message(); entity.setConversationId(conversation.getId()); entity.setClientMessageId(UUID.randomUUID()); entity.setSequenceNo(sequence);
        entity.setSenderType(SenderType.CUSTOMER); entity.setRequestPayloadHash(HASH); entity.setContent("Tư vấn tai nghe — không đổi nội dung 🛒"); entity.setCreatedAt(TIME); return entity;
    }
    private ModelVersion model() {
        ModelVersion entity = new ModelVersion(); entity.setVersion(UUID.randomUUID().toString()); entity.setCreatedAt(TIME); return entity;
    }
    private IntentPrediction prediction(BigDecimal confidence) {
        Message message = messages.saveAndFlush(message(savedConversation(), 1L));
        ModelVersion model = modelVersions.saveAndFlush(model());
        IntentPrediction entity = new IntentPrediction(); entity.setMessageId(message.getId()); entity.setModelVersionId(model.getId());
        entity.setIntentCode(StoredPredictionIntent.PRODUCT_INFO); entity.setDecision(PredictionDecision.AUTO_REPLY); entity.setConfidence(confidence); entity.setCreatedAt(TIME); return entity;
    }
    private Product product() {
        Product entity = new Product(); entity.setSku(UUID.randomUUID().toString()); entity.setName("Synthetic sản phẩm"); entity.setCreatedAt(TIME); entity.setUpdatedAt(TIME); return entity;
    }
    private Faq faq() {
        Faq entity = new Faq(); entity.setIntentCode(IntentCode.SHIPPING_POLICY); entity.setSubtopic(UUID.randomUUID().toString());
        entity.setQuestion("Câu hỏi tổng hợp?"); entity.setAnswerTemplate("Câu trả lời fixture"); entity.setUpdatedAt(TIME); return entity;
    }
    private HandoffEvent handoff(Conversation conversation) {
        HandoffEvent entity = new HandoffEvent(); entity.setConversationId(conversation.getId()); entity.setEventType(HandoffEventType.REQUESTED); entity.setCreatedAt(TIME); return entity;
    }
    private TrainingExample training() {
        TrainingExample entity = new TrainingExample(); entity.setText("Câu tổng hợp phục vụ mapping test"); entity.setIntentCode(IntentCode.OTHER);
        entity.setSplit(DatasetSplit.TRAIN); entity.setSourceType(TrainingSourceType.SYNTHETIC); entity.setDatasetVersion(UUID.randomUUID().toString()); return entity;
    }
    private String stored(String table, String column, UUID id) {
        return jdbc.queryForObject("SELECT " + column + " FROM public." + table + " WHERE id=?", String.class, id);
    }
    private void databaseFailure(Runnable operation, String state, String constraint) {
        RuntimeException failure = assertThrows(RuntimeException.class, operation::run);
        PSQLException postgres = findCause(failure, PSQLException.class); assertThat((Throwable) postgres).isNotNull();
        assertThat(postgres.getSQLState()).isEqualTo(state); assertThat(postgres.getServerErrorMessage().getConstraint()).isEqualTo(constraint);
        // No SQL after violation: Spring test transaction is rolled back before AfterTransaction.
    }
    private <T extends Throwable> T findCause(Throwable failure, Class<T> type) {
        for (Throwable current = failure; current != null; current = current.getCause()) if (type.isInstance(current)) return type.cast(current);
        return null;
    }
    private record TimePayload(Instant at) { }
}
