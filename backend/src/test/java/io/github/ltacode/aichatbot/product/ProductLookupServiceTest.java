package io.github.ltacode.aichatbot.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.product.ProductCatalogQuery.Rows;
import io.github.ltacode.aichatbot.product.ProductLookupResult.Match;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Attributes;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Category;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Criterion;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Price;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.RequestedCriterion;
import io.github.ltacode.aichatbot.slot.SlotExtractor;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static io.github.ltacode.aichatbot.product.ProductLookupResult.Outcome.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ProductLookupServiceTest {
    @Test
    void ambiguousFashionAliasNeverChoosesOneOfTwoExactProducts() {
        transaction();
        var first=product("FP-001");
        var second=product("FP-002");
        when(catalog.find(any(),isNull(),eq("mẫu trùng"))).thenReturn(rows(true,first,second));
        var result=service.lookup(Intent.PRODUCT_INFO,simple(List.of("mẫu trùng"),List.of()));
        assertThat(result.outcome()).isEqualTo(AMBIGUOUS_IDENTITY);
        assertThat(result.references().getFirst().exactIdentity()).isFalse();
    }

    @Test
    void recommendationFiltersStockOnSameColorSizeWithoutBroadeningPrice() {
        var jdbc = mock(JdbcClient.class);
        var statement = mock(JdbcClient.StatementSpec.class, RETURNS_DEEP_STUBS);
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.params(anyMap())).thenReturn(statement);
        when(statement.query(ArgumentMatchers.<RowMapper<Object>>any()).list()).thenReturn(List.of());
        var criteria = ProductLookupCriteria.from(new SlotExtractor().extract("Áo thun đen size L dưới 300k",
                synthetic(Intent.PRODUCT_RECOMMENDATION, new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, "Áo thun đen"))), true);
        new ProductCatalogQuery(jdbc).find(criteria, null, null);
        var sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).sql(sql.capture());
        assertThat(sql.getValue()).contains("v.entry -> 'stock_qty' > '0'::jsonb", "p.price <= :high",
                "v.entry -> 'size' = s.entry -> 'code'", "v.entry -> 'color' = to_jsonb(CAST(:fashionColor AS text))");
        verify(statement).params(ArgumentMatchers.<Map<String, ?>>argThat(params -> "đen".equals(params.get("fashionColor"))
                && "L".equals(params.get("fashionSize")) && new BigDecimal("299999.00").equals(params.get("high"))));
    }

    static final Attributes EMPTY_ATTRIBUTES = new Attributes(List.of(), List.of(), List.of(), List.of());
    private final ProductCatalogQuery catalog = mock(ProductCatalogQuery.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final ProductLookupService service = new ProductLookupService(catalog, transactions);

    @Test
    void unsupportedHeadphoneDoesNotOpenTransactionOrQueryBluetoothMouseCandidates() {
        String text = "tai nghe Bluetooth dưới 300k";
        var slots = new SlotExtractor().extract(text, synthetic(Intent.PRODUCT_RECOMMENDATION,
                new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, "tai nghe")));
        var result = service.lookup(Intent.PRODUCT_RECOMMENDATION, slots);
        assertThat(result.outcome()).isEqualTo(UNSUPPORTED_CRITERIA);
        assertThat(result.issues()).containsExactly(Issue.UNKNOWN_CATEGORY);
        assertThat(result.unresolved()).containsExactly(new RequestedCriterion(Criterion.CATEGORY, "tai nghe"));
        assertThat(result.products()).isEmpty();
        verifyNoInteractions(catalog, transactions);
    }

    @Test
    void unsupportedColorAndUnknownAttributeCannotBroadenTheSearch() {
        String text = "điện thoại màu đen dưới 5 triệu";
        var color = new SlotExtractor().extract(text, synthetic(Intent.PRODUCT_RECOMMENDATION,
                new MlAnalysis.Entity(MlAnalysis.EntityType.COLOR, "đen")));
        var attribute = slots(List.of(), List.of(), List.of(Category.PHONE), EMPTY_ATTRIBUTES, List.of(),
                List.of(new RequestedCriterion(Criterion.ATTRIBUTE, "unknown->SQL")), List.of());
        assertThat(service.lookup(Intent.PRODUCT_RECOMMENDATION, color).outcome()).isEqualTo(UNSUPPORTED_CRITERIA);
        assertThat(service.lookup(Intent.PRODUCT_RECOMMENDATION, attribute).outcome()).isEqualTo(UNSUPPORTED_CRITERIA);
        verifyNoInteractions(catalog, transactions);
    }

    @ParameterizedTest
    @CsvSource({"PRICE_WITHOUT_OPERATOR,AMBIGUOUS_CRITERIA", "AMBIGUOUS_PRICE_SEPARATOR,AMBIGUOUS_CRITERIA",
            "MULTIPLE_CATEGORIES,AMBIGUOUS_CRITERIA", "MULTIPLE_ATTRIBUTE_VALUES,AMBIGUOUS_CRITERIA",
            "OVERLAPPING_PRODUCT_REFERENCES,AMBIGUOUS_CRITERIA", "INVALID_SKU,INVALID_CRITERIA",
            "CONTRADICTORY_PRICE_BOUNDS,INVALID_CRITERIA", "PRODUCT_REQUIRED,INCOMPLETE_CRITERIA"})
    void preservesBlockingIssueWithoutTouchingTheDatabase(Issue issue, ProductLookupResult.Outcome expected) {
        var slots = slots(List.of("example"), List.of(), List.of(), EMPTY_ATTRIBUTES, List.of(), List.of(), List.of(issue));
        var result = service.lookup(Intent.PRODUCT_INFO, slots);
        assertThat(result.outcome()).isEqualTo(expected);
        assertThat(result.issues()).containsExactly(issue);
        verifyNoInteractions(catalog, transactions);
    }

    @Test
    void malformedLimitsUnsupportedValuesAndEmptyInputsFailBeforeQuery() {
        var invalid = List.of(
                simple(List.of(), List.of("RT-ZZ-001")),
                simple(List.of("x".repeat(256)), List.of()),
                simple(List.of("a\0b"), List.of()),
                simple(IntStream.range(0, 6).mapToObj(i -> "model " + i).toList(), List.of()),
                slots(List.of(), List.of(), List.of(), new Attributes(List.of(), List.of("injected"), List.of(), List.of()),
                        List.of(), List.of(), List.of()),
                slots(List.of(), List.of(), List.of(), new Attributes(List.of(), List.of(), List.of(-8), List.of()),
                        List.of(), List.of(), List.of()),
                slots(List.of(), List.of(), List.of(), EMPTY_ATTRIBUTES,
                        List.of(new Price(Comparison.LT, new BigDecimal("1.001"))), List.of(), List.of()));
        for (var input : invalid) {
            assertThat(service.lookup(Intent.PRODUCT_RECOMMENDATION, input).outcome()).isEqualTo(INVALID_CRITERIA);
        }
        assertThat(service.lookup(Intent.PRODUCT_RECOMMENDATION, simple(List.of(), List.of())).outcome())
                .isEqualTo(INCOMPLETE_CRITERIA);
        assertThat(service.lookup(Intent.GREETING, simple(List.of("model"), List.of())).outcome())
                .isEqualTo(INVALID_CRITERIA);
        verifyNoInteractions(catalog, transactions);
    }

    @Test
    void unaffiliatedExplicitSkuNeverTriggersANameFallback() {
        transaction();
        when(catalog.find(any(), eq("RT-DT-003"), isNull())).thenReturn(rows(false));
        var result = service.lookup(Intent.PRODUCT_INFO, simple(List.of("other model"), List.of("RT-DT-003")));
        assertThat(result.outcome()).isEqualTo(NOT_FOUND);
        assertThat(result.references()).extracting(ProductLookupResult.ReferenceResult::match)
                .containsExactly(Match.NOT_FOUND, Match.NOT_EVALUATED);
        verify(catalog).find(any(), eq("RT-DT-003"), isNull());
        verifyNoMoreInteractions(catalog);
    }

    @Test
    void uniqueLiteralCandidateDoesNotEstablishExactIdentity() {
        transaction();
        var product = product("RT-DT-003");
        when(catalog.find(any(), isNull(), eq("example"))).thenReturn(rows(false, product));
        var result = service.lookup(Intent.PRODUCT_INFO, simple(List.of("example"), List.of()));
        assertThat(result.outcome()).isEqualTo(CANDIDATE_MATCH);
        assertThat(result.references().getFirst().exactIdentity()).isFalse();
        assertThat(result.products()).containsExactly(product);
    }

    @Test
    void missingOneComparisonReferenceCanOnlyReturnPartial() {
        transaction();
        var product = product("RT-DT-003");
        when(catalog.find(any(), isNull(), eq("known"))).thenReturn(rows(true, product));
        var input = slots(List.of("known"), List.of(), List.of(), EMPTY_ATTRIBUTES, List.of(), List.of(),
                List.of(Issue.COMPARISON_CANDIDATE_REQUIRED));
        var result = service.lookup(Intent.PRODUCT_COMPARISON, input);
        assertThat(result.outcome()).isEqualTo(PARTIAL_COMPARISON);
        assertThat(result.products()).isEmpty();
        assertThat(result.issues()).containsExactly(Issue.COMPARISON_CANDIDATE_REQUIRED);
        assertThat(result.references().getFirst().exactIdentity()).isTrue();
    }

    @Test
    void productCriteriaDeduplicateNamesAndSkuEvidenceBeforeQueries() {
        var input = simple(List.of(" Model  17 ", "MODEL 17", "rt-dt-003"), List.of("RT-DT-003"));
        var refs = ProductLookupCriteria.from(input).references();
        assertThat(refs).extracting(ProductLookupResult.Reference::value).containsExactly("RT-DT-003", "model 17");
    }

    @Test
    void databaseReadFailureIsSanitizedAndIsDifferentFromNoRows() {
        transaction();
        when(catalog.find(any(), isNull(), eq("example")))
                .thenThrow(new DataAccessResourceFailureException("private SQL and payload"));
        var result = service.lookup(Intent.PRODUCT_INFO, simple(List.of("example"), List.of()));
        assertThat(result.outcome()).isEqualTo(DATABASE_FAILURE);
        assertThat(result.toString()).doesNotContain("private SQL", "payload", "example");
    }

    @Test
    void transactionAcquisitionFailureAlsoReturnsDatabaseFailure() {
        when(transactions.getTransaction(any())).thenThrow(new CannotCreateTransactionException("private connection detail"));
        assertThat(service.lookup(Intent.PRODUCT_INFO, simple(List.of("example"), List.of())).outcome())
                .isEqualTo(DATABASE_FAILURE);
        verifyNoInteractions(catalog);
    }

    @Test
    void passesExactSkuAndTypedFashionFiltersToCatalog() {
        transaction();
        var slots = new SlotExtractor().extract("FP-001 màu đen size L dưới 300k",
                synthetic(Intent.PRODUCT_INFO, new MlAnalysis.Entity(MlAnalysis.EntityType.COLOR, "đen")));
        var criteria = ProductLookupCriteria.from(slots);
        var product = product("FP-001");
        when(catalog.find(eq(criteria), eq("FP-001"), isNull())).thenReturn(rows(true, product));
        assertThat(service.lookup(Intent.PRODUCT_INFO, slots).outcome()).isEqualTo(RESOLVED);
        assertThat(criteria.fashion().color()).isEqualTo("đen");
        assertThat(criteria.fashion().size()).isEqualTo("L");
        assertThat(criteria.price().upper().vnd()).isEqualByComparingTo("299999");
        assertThat(criteria.price().upper().comparison()).isEqualTo(SlotExtractionResult.Comparison.LTE);
        verify(catalog).find(criteria, "FP-001", null);
    }

    @Test
    void doesNotQueryWhenFashionMeasurementsAreIncomplete() {
        var slots = new SlotExtractor().extract("áo thun cao 170 cm", synthetic(Intent.PRODUCT_RECOMMENDATION));
        assertThat(service.lookup(Intent.PRODUCT_RECOMMENDATION, slots).outcome()).isEqualTo(INCOMPLETE_CRITERIA);
        verifyNoInteractions(catalog, transactions);
    }

    @Test
    void fashionQueryBindsFiltersBeforeLimitAndCorrelatesSizeAndVariant() {
        var jdbc = mock(JdbcClient.class);
        var statement = mock(JdbcClient.StatementSpec.class, RETURNS_DEEP_STUBS);
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.params(anyMap())).thenReturn(statement);
        when(statement.query(ArgumentMatchers.<RowMapper<Object>>any()).list()).thenReturn(List.of());
        var criteria = ProductLookupCriteria.from(new SlotExtractor().extract(
                "áo thun màu đen size L dưới 250k, cao 175 cm nặng 70 kg",
                synthetic(Intent.PRODUCT_RECOMMENDATION, new MlAnalysis.Entity(MlAnalysis.EntityType.COLOR, "đen"))));
        new ProductCatalogQuery(jdbc).find(criteria, null, null);
        var sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).sql(sql.capture());
        assertThat(sql.getValue()).containsSubsequence("AS s(entry)", ":fashionHeight", ":fashionWeight",
                "AS v(entry)", "v.entry -> 'size' = s.entry -> 'code'", "p.price <= :high", "LIMIT :limit");
        verify(statement).params(Map.of("fashionCategory", "ao_thun", "fashionColor", "đen",
                "fashionSize", "L", "fashionHeight", criteria.fashion().heightCm(),
                "fashionWeight", criteria.fashion().weightKg(), "high", criteria.price().upper().vnd(), "limit", 21));
    }

    @Test
    void recognizesAllVerifiedDatasetAliasesAndSkusAtTheLookupBoundary() throws Exception {
        var dataset = new ObjectMapper().readTree(Path.of("scripts", "seed", "fashion", "fashion-demo-v1.0.0.json").toFile());
        var source = dataset.path("source");
        assertThat(source.path("aliases")).hasSize(60);
        assertThat(source.path("products")).hasSize(30);
        var extractor = new SlotExtractor();
        for (var aliasRow : source.path("aliases")) {
            String alias = aliasRow.path("alias").asText();
            String input = Normalizer.normalize(alias.toUpperCase(Locale.ROOT), Normalizer.Form.NFD).replace(" ", "\u00a0  ");
            var synthetic = synthetic(Intent.PRODUCT_INFO, new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, input));
            var slots = extractor.extract("Giá " + input + " là bao nhiêu?", synthetic);
            assertThat(slots.issues()).as(alias).isEmpty();
            assertThat(slots.fashion().category()).as(alias).isNull();
            assertThat(ProductLookupCriteria.from(slots).references())
                    .extracting(ProductLookupResult.Reference::value).containsExactly(alias);
        }
        for (var p : source.path("products")) {
            String sku = "FP-" + p.path("product_id").asText().substring(1);
            var slots = extractor.extract("Giá " + sku + " là bao nhiêu?", synthetic(Intent.PRODUCT_INFO));
            assertThat(slots.issues()).as(sku).isEmpty();
            assertThat(ProductLookupCriteria.from(slots).references())
                    .extracting(ProductLookupResult.Reference::value).containsExactly(sku);
        }
    }

    @Test
    void usesExactAliasWithCanonicalNamePriorityAndFiltersBeforeLimit() {
        var jdbc = mock(JdbcClient.class);
        var statement = mock(JdbcClient.StatementSpec.class, RETURNS_DEEP_STUBS);
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.params(anyMap())).thenReturn(statement);
        when(statement.query(ArgumentMatchers.<RowMapper<Object>>any()).list()).thenReturn(List.of());
        var slots = new SlotExtractor().extract("Áo polo: tee polo dưới 250k",
                synthetic(Intent.PRODUCT_INFO, new MlAnalysis.Entity(MlAnalysis.EntityType.PRODUCT, "tee polo")));
        var criteria = ProductLookupCriteria.from(slots);
        var reference = criteria.references().getFirst().value();
        new ProductCatalogQuery(jdbc).find(criteria, null, reference);
        var query = ArgumentCaptor.forClass(String.class);
        verify(jdbc).sql(query.capture());
        assertThat(query.getValue()).contains("p.attributes_json -> 'source' -> 'aliases'", "jsonb_array_elements",
                        "a.entry ->> 'alias'", "n.is_active IS TRUE", "n.name")
                .containsSubsequence("p.is_active IS TRUE", "p.category = :fashionCategory", "p.price <= :high",
                        "ORDER BY exact_name DESC", "LIMIT :limit");
        verify(statement).params(org.mockito.ArgumentMatchers.<Map<String, ?>>argThat(params ->
                reference.equals(params.get("name")) && "ao_polo".equals(params.get("fashionCategory"))));
    }

    @Test
    void returnsAmbiguousIdentityForTwoEligibleExactAliasRows() {
        transaction();
        when(catalog.find(any(), isNull(), eq("tee boxy"))).thenReturn(rows(true, product("FP-002"), product("FP-900")));
        var result = service.lookup(Intent.PRODUCT_INFO, simple(List.of("tee boxy"), List.of()));
        assertThat(result.outcome()).isEqualTo(AMBIGUOUS_IDENTITY);
        assertThat(result.references().getFirst().exactIdentity()).isFalse();
    }

    @Test
    void publicAndAdminDemoBrowseFashionWithoutChangingAliasLookupRules() {
        var jdbc = mock(JdbcClient.class, RETURNS_DEEP_STUBS);
        var repository = new ProductCatalogQuery(jdbc);
        repository.browse(new ProductCatalogService.Filters("hoodie zip aa", null, null, null), 2, 0);
        repository.browseAdmin("hoodie zip aa", null, null, 2, 0);
        var query = ArgumentCaptor.forClass(String.class);
        verify(jdbc, org.mockito.Mockito.times(2)).sql(query.capture());
        assertThat(query.getAllValues()).allSatisfy(sql -> assertThat(sql)
                .contains("p.sku LIKE 'FP-%'", "catalog_source").doesNotContain("'aliases'", "exact_name"));
    }

    private void transaction() {
        when(transactions.getTransaction(any())).thenAnswer(call -> {
            TransactionDefinition definition = call.getArgument(0);
            assertThat(definition.isReadOnly()).isTrue();
            assertThat(definition.getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_REPEATABLE_READ);
            assertThat(definition.getTimeout()).isEqualTo(5);
            return new SimpleTransactionStatus();
        });
    }

    static SlotExtractionResult simple(List<String> names, List<String> skus) {
        return slots(names, skus, List.of(), EMPTY_ATTRIBUTES, List.of(), List.of(), List.of());
    }

    static SlotExtractionResult slots(List<String> names, List<String> skus, List<Category> categories,
                                      Attributes attributes, List<Price> prices, List<RequestedCriterion> unresolved,
                                      List<Issue> issues) {
        return new SlotExtractionResult("Synthetic BE-22 fixture", List.of(), names, skus, categories, attributes,
                prices, unresolved, issues);
    }

    static MlAnalysis synthetic(Intent intent, MlAnalysis.Entity... entities) {
        return new MlAnalysis(intent, new BigDecimal("0.85"), "synthetic-be22", List.of(entities));
    }

    private static ProductFacts product(String sku) {
        return new ProductFacts(UUID.randomUUID(), sku, "Example Product", null, null, null,
                new ProductFacts.Attributes(null, null, null, null));
    }

    private static Rows rows(boolean exact, ProductFacts... products) {
        return new Rows(List.of(products), false, exact);
    }
}
