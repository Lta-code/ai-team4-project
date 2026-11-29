package io.github.ltacode.aichatbot.faq;

import io.github.ltacode.aichatbot.intent.IntentCode;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static io.github.ltacode.aichatbot.faq.FaqMatchResult.Outcome.*;
import static io.github.ltacode.aichatbot.faq.FaqSubtopic.*;
import static io.github.ltacode.aichatbot.intent.IntentCode.RETURN_POLICY;
import static io.github.ltacode.aichatbot.intent.IntentCode.SHIPPING_POLICY;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.ORDER_STATUS;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.RETURN_REFUND;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.Intent.SHIPPING_INFO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=validate", "chatbot.ai-processing.enabled=false"
})
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FaqMatchingIT {
    private static final String DATABASE = "ai_chatbot_be23_it";
    private static final String URL = "jdbc:postgresql://127.0.0.1:5432/" + DATABASE;
    private static final String APP = DATABASE + "_app";
    private static final String FIXTURE = DATABASE + "_fixture";
    private static final String INSERT = """
            INSERT INTO public.faqs(intent_code,subtopic,question,answer_template,is_active)
            VALUES (?,?,?,?,?)
            """;
    private static final String FEE = "  [Synthetic fee] O'Brien, 100% & <text>\nLine two.  ";
    private static final String SCHEDULE = "[Synthetic time-slot selection]";
    private static final String TIME = "[Synthetic delivery duration verification]";
    private static final String RETURNS = "[Synthetic general return policy only]";
    private static final String DURATION_QUESTION = "Bao lâu thì nhận được hàng?";

    @Autowired private FaqMatchingService service;
    @Autowired private DataSource source;
    private JdbcTemplate runtime;
    private JdbcTemplate fixture;
    private String expectedFingerprint;

    @DynamicPropertySource
    static void guardTarget(DynamicPropertyRegistry registry) {
        if (!URL.equals(System.getenv("DB_URL")) || !APP.equals(System.getenv("DB_USERNAME"))
                || !FIXTURE.equals(System.getenv("BE23_FIXTURE_USERNAME"))) {
            throw new IllegalStateException("Use the approved BE-23 disposable database and roles");
        }
        registry.add("spring.datasource.url", () -> URL);
        registry.add("spring.datasource.username", () -> APP);
        registry.add("spring.datasource.password", () -> System.getenv("DB_PASSWORD"));
    }

    @BeforeAll
    void insertIsolatedSyntheticFixtures() {
        runtime = new JdbcTemplate(source);
        fixture = new JdbcTemplate(new DriverManagerDataSource(URL, FIXTURE,
                Objects.requireNonNull(System.getenv("BE23_FIXTURE_PASSWORD"), "Fixture credential required")));
        checkIdentity(runtime, APP);
        checkIdentity(fixture, FIXTURE);
        assertThat(runtime.queryForObject("SELECT count(id) FROM public.faqs", Integer.class)).isZero();

        insert(SHIPPING_POLICY, SHIPPING_FEE, FEE, true);
        insert(SHIPPING_POLICY, SHIPPING_FEE, "[Synthetic inactive fee history]", false);
        insert(SHIPPING_POLICY, SHIPPING_TIME, "[Synthetic inactive duration history]", false);
        insert(SHIPPING_POLICY, SHIPPING_SCHEDULE, SCHEDULE, true);
        insert(SHIPPING_POLICY, SHIPPING_MULTIPLE_ITEMS, "[Synthetic inactive shipping consolidation]", false);
        insert(IntentCode.OTHER, SHIPPING_FEE, "[Synthetic wrong intent with identical subtopic]", true);
        insert(RETURN_POLICY, RETURN_CONDITIONS, RETURNS, true);
        insert(RETURN_POLICY, MISSING_ACCESSORY, "[Synthetic unresolved] {{product_name}}", true);
        insert(RETURN_POLICY, EXCHANGE_WRONG_VARIANT, "[Synthetic expression] ${unresolved}", true);
        insert(RETURN_POLICY, INSPECT_ON_DELIVERY, "\t\n", true);
        assertThat(runtime.queryForObject("SELECT count(id) FROM public.faqs", Integer.class)).isEqualTo(10);
        expectedFingerprint = fingerprint();
        System.out.println("BE23 FIXTURES PASS | 10 base synthetic FAQ rows | runtime and fixture targets verified");
    }

    @AfterAll
    void lookupLeftSyntheticContentUnchanged() {
        if (expectedFingerprint != null) {
            assertThat(fingerprint()).isEqualTo(expectedFingerprint);
            System.out.println("BE23 DATA POSTFLIGHT PASS | FAQ fingerprint matches last approved fixture insertion");
        }
    }

    @Test
    void feeUsesOnlyActiveMappedExactKeyAndPreservesStoredContent() {
        var fee = service.match("Phí ship bao nhiêu?", SHIPPING_INFO);
        assertEvidence(fee, SHIPPING_POLICY, SHIPPING_FEE, FEE);
        UUID expected = runtime.queryForObject("""
                SELECT id FROM public.faqs
                WHERE intent_code='SHIPPING_POLICY' AND subtopic='SHIPPING_FEE' AND is_active IS TRUE
                """, UUID.class);
        assertThat(fee.evidence().id()).isEqualTo(expected);
        assertThat(fee.toString()).doesNotContain("Synthetic fee", "O'Brien");
        assertEvidence(service.match("Phí vận chuyển là bao nhiêu?", SHIPPING_INFO), SHIPPING_POLICY, SHIPPING_FEE, FEE);
        assertEvidence(service.match("Giao hàng có mất phí không?", SHIPPING_INFO), SHIPPING_POLICY, SHIPPING_FEE, FEE);
        System.out.println("BE23 FEE PASS | active mapped exact key | inactive history and other intent ignored | original template");
    }

    @Test
    void durationDoesNotFallBackToFeeOrScheduleBeforeActiveTimeFixtureIsInserted() {
        var missing = service.match(DURATION_QUESTION, SHIPPING_INFO);
        assertThat(missing.outcome()).isEqualTo(FAQ_NOT_AVAILABLE);
        assertThat(missing.candidates()).containsExactly(SHIPPING_TIME);
        assertThat(missing.evidence()).isNull();
        assertEvidence(service.match("Phí ship bao nhiêu?", SHIPPING_INFO), SHIPPING_POLICY, SHIPPING_FEE, FEE);
        assertEvidence(service.match("Tôi có thể chọn giờ giao hàng không?", SHIPPING_INFO),
                SHIPPING_POLICY, SHIPPING_SCHEDULE, SCHEDULE);
        System.out.println("BE23 MISSING TIME PASS | inactive duration only | fee and schedule available | no substitution");

        assertThat(fingerprint()).isEqualTo(expectedFingerprint);
        insert(SHIPPING_POLICY, SHIPPING_TIME, TIME, true);
        expectedFingerprint = fingerprint();
        assertEvidence(service.match(DURATION_QUESTION, SHIPPING_INFO), SHIPPING_POLICY, SHIPPING_TIME, TIME);
        assertEvidence(service.match("Mất mấy ngày giao hàng?", SHIPPING_INFO), SHIPPING_POLICY, SHIPPING_TIME, TIME);
        assertEvidence(service.match("Thời gian giao hàng là bao lâu?", SHIPPING_INFO), SHIPPING_POLICY, SHIPPING_TIME, TIME);
        System.out.println("BE23 TIME PASS | active synthetic duration row retrieved only after insertion | template preserved");
    }

    @Test
    void scheduleDoesNotResolveDurationAndInactiveConsolidationRemainsUnavailable() {
        assertEvidence(service.match("Tôi có thể chọn khung giờ giao không?", SHIPPING_INFO),
                SHIPPING_POLICY, SHIPPING_SCHEDULE, SCHEDULE);
        var inactive = service.match("Mua nhiều món thì có giao cùng một lần không?", SHIPPING_INFO);
        assertThat(inactive.outcome()).isEqualTo(FAQ_NOT_AVAILABLE);
        assertThat(inactive.candidates()).containsExactly(SHIPPING_MULTIPLE_ITEMS);
        assertThat(inactive.evidence()).isNull();
        System.out.println("BE23 SCHEDULE PASS | explicit time-slot selection only | inactive consolidation unavailable");
    }

    @Test
    void multipleTopicsAndPersonalContextNeverSelectGeneralFaq() {
        var multi = service.match("Phí ship bao nhiêu và bao lâu nhận hàng?", SHIPPING_INFO);
        assertThat(multi.outcome()).isEqualTo(MULTIPLE_TOPICS);
        assertThat(multi.candidates()).containsExactly(SHIPPING_FEE, SHIPPING_TIME);
        assertThat(multi.evidence()).isNull();
        var personal = service.match("Đơn hàng của tôi đang ở đâu? Phí ship bao nhiêu?", SHIPPING_INFO);
        assertThat(personal.outcome()).isEqualTo(PERSONAL_CASE);
        assertThat(personal.evidence()).isNull();
        assertThat(service.match("Đơn hàng của tôi đang ở đâu?", ORDER_STATUS).mappedIntent()).isNull();
        assertThat(service.match("Tôi chưa được hoàn tiền", RETURN_REFUND).outcome()).isEqualTo(PERSONAL_CASE);
        System.out.println("BE23 CONTEXT PASS | multi-topic retained | no general FAQ for a personal tracking or refund case");
    }

    @Test
    void returnPoliciesUseActualSubtopicsAndValidateTemplatesAsPlainText() {
        assertEvidence(service.match("Shop có chính sách đổi trả không?", RETURN_REFUND),
                RETURN_POLICY, RETURN_CONDITIONS, RETURNS);
        assertThat(service.match("Shop có chính sách hoàn tiền không?", RETURN_REFUND).outcome())
                .isEqualTo(UNSUPPORTED_SUBTOPIC);
        for (String question : new String[]{"Mở hộp thấy thiếu phụ kiện thì làm gì?",
                "Tôi nhận nhầm màu hoặc cấu hình thì xử lý thế nào?",
                "Nhận hàng điện tử thì nên kiểm tra những gì trước?"}) {
            var result = service.match(question, RETURN_REFUND);
            assertThat(result.outcome()).isEqualTo(UNUSABLE_TEMPLATE);
            assertThat(result.evidence()).isNull();
        }
        System.out.println("BE23 TEMPLATE PASS | static original returned | whitespace/placeholder/expression fixtures rejected");
    }

    @Test
    void runtimeCannotWriteAndPostgresRejectsDuplicateActiveKey() throws SQLException {
        assertThatThrownBy(() -> insert(SHIPPING_POLICY, SHIPPING_FEE, "[Synthetic duplicate probe]", true))
                .isInstanceOf(DuplicateKeyException.class);
        try (var connection = source.getConnection()) {
            connection.setAutoCommit(false);
            try (var statement = connection.prepareStatement(INSERT)) {
                statement.setString(1, IntentCode.OTHER.name());
                statement.setString(2, "BE23_DENIED_PROBE");
                statement.setString(3, "[Synthetic permission probe question]");
                statement.setString(4, "[Synthetic permission probe template]");
                statement.setBoolean(5, false);
                assertThatThrownBy(statement::executeUpdate).isInstanceOfSatisfying(SQLException.class,
                        failure -> assertThat(failure.getSQLState()).isEqualTo("42501"));
            } finally {
                connection.rollback();
            }
        }
        System.out.println("BE23 PERMISSION PASS | runtime INSERT denied by PostgreSQL | active-key uniqueness enforced");
    }

    private void insert(IntentCode intent, FaqSubtopic topic, String template, boolean active) {
        fixture.update(INSERT, intent.name(), topic.name(), "[Synthetic question]", template, active);
    }

    private String fingerprint() {
        return runtime.queryForObject("""
                SELECT md5(string_agg(jsonb_build_array(id,intent_code,subtopic,answer_template,is_active)::text,
                    chr(10) ORDER BY id))
                FROM public.faqs
                """, String.class);
    }

    private static void checkIdentity(JdbcTemplate jdbc, String role) {
        assertThat(jdbc.queryForObject("""
                SELECT current_database() || '/' || current_user || '/' || session_user || '/' ||
                       host(inet_server_addr()) || ':' || inet_server_port()
                """, String.class)).isEqualTo(DATABASE + "/" + role + "/" + role + "/127.0.0.1:5432");
    }

    private static void assertEvidence(FaqMatchResult result, IntentCode intent, FaqSubtopic topic, String template) {
        assertThat(result.outcome()).isEqualTo(MATCHED);
        assertThat(result.mappedIntent()).isEqualTo(intent);
        assertThat(result.candidates()).containsExactly(topic);
        assertThat(result.evidence().id()).isNotNull();
        assertThat(result.evidence().intent()).isEqualTo(intent);
        assertThat(result.evidence().subtopic()).isEqualTo(topic);
        assertThat(result.evidence().answerTemplate()).isEqualTo(template);
    }
}
