package io.github.ltacode.aichatbot.slot;

import io.github.ltacode.aichatbot.ml.MlAnalysis;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Entity;
import io.github.ltacode.aichatbot.ml.MlAnalysis.Intent;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Category;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Criterion;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Issue;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Price;
import io.github.ltacode.aichatbot.slot.SlotExtractionResult.Status;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType.COLOR;
import static io.github.ltacode.aichatbot.ml.MlAnalysis.EntityType.PRODUCT;
import static io.github.ltacode.aichatbot.slot.SlotExtractionResult.Comparison.LT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeout;

class SlotExtractorTest {
    @Test
    void splitsOnlyExactCategoryColorPhraseFromMergedRealNer() {
        var result = extractor.extract("Tìm áo thun đen size L dưới 300k",
                analysis(Intent.PRODUCT_RECOMMENDATION, new Entity(PRODUCT, "áo thun đen")));
        assertThat(result.productTerms()).isEmpty();
        assertThat(result.fashion().category()).isEqualTo("ao_thun");
        assertThat(result.fashion().color()).isEqualTo("đen");
        assertThat(result.fashion().size()).isEqualTo("L");
        assertThat(result.prices()).containsExactly(new SlotExtractionResult.Price(
                SlotExtractionResult.Comparison.LT, new BigDecimal("300000.00")));
        assertThat(result.issues()).isEmpty();
    }

    @Test
    void doesNotGuessColorForArbitraryProductNamesOrColorAlternatives() {
        var name = extractor.extract("Áo thun nam Regular Logo size L",
                analysis(Intent.PRODUCT_INFO, new Entity(PRODUCT, "Áo thun nam Regular Logo")));
        assertThat(name.productTerms()).containsExactly("áo thun nam regular logo");
        assertThat(name.fashion().color()).isNull();
        for (String text : List.of("Áo thun đen hoặc trắng size L", "Không lấy áo thun đen size L",
                "Áo thun đen và trắng size L", "Áo thun đen/trắng size L")) {
            assertThat(recommended(text).issues()).contains(Issue.AMBIGUOUS_FASHION_CRITERIA);
        }
    }

    private final SlotExtractor extractor = new SlotExtractor();

    @Test
    void headphoneExampleKeepsTheRequestedTypeInsteadOfRetrievingABluetoothMouse() {
        String text = "tai nghe Bluetooth dưới 300k";
        var product = new Entity(PRODUCT, "tai nghe");
        var analysis = analysis(Intent.PRODUCT_RECOMMENDATION, product);

        var result = extractor.extract(text, analysis);

        assertThat(result.customerText()).isEqualTo(text);
        assertThat(result.mentions()).singleElement().satisfies(mention -> {
            assertThat(mention.original()).isEqualTo("tai nghe");
            assertThat(mention.supportedByText()).isTrue();
        });
        assertThat(result.categories()).isEmpty();
        assertThat(result.productTerms()).isEmpty();
        assertThat(result.skus()).isEmpty();
        assertThat(result.attributes().accessoryTypes()).isEmpty();
        assertThat(result.attributes().connections()).containsExactly("Bluetooth");
        assertThat(result.prices()).containsExactly(new Price(LT, new BigDecimal("300000.00")));
        assertThat(result.unresolved()).containsExactly(new SlotExtractionResult.RequestedCriterion(Criterion.CATEGORY, "tai nghe"));
        assertThat(result.issues()).containsExactly(Issue.UNKNOWN_CATEGORY);
        assertThat(result.issues().getFirst().status()).isEqualTo(Status.UNSUPPORTED);
        assertThat(analysis.entities()).containsExactly(product);
        assertThat(result.toString()).doesNotContain(text, "tai nghe", "Bluetooth");
        System.out.println("BE21 HEADPHONE PASS | unsupported headphone criterion retained | Bluetooth | LT 300000.00 VND | no substitution");
    }

    @ParameterizedTest
    @CsvSource({"điện thoại,PHONE,dien_thoai", "MÁY TÍNH XÁCH TAY,LAPTOP,laptop",
            "PC,DESKTOP,may_tinh_de_ban", "máy tính bảng,TABLET,may_tinh_bang",
            "màn hình,MONITOR,man_hinh", "phu_kien,ACCESSORY,phu_kien"})
    void resolvesOnlyCatalogBackedCategoryValues(String input, Category expected, String catalogValue) {
        var result = recommended(input);
        assertThat(result.categories()).containsExactly(expected);
        assertThat(expected.catalogValue()).isEqualTo(catalogValue);
        assertThat(result.issues()).isEmpty();
    }

    @Test
    void retainsDifferentCategoryReferencesAndUnknownExplicitCategory() {
        var multiple = recommended("laptop và máy tính bảng");
        assertThat(multiple.categories()).containsExactly(Category.LAPTOP, Category.TABLET);
        assertThat(multiple.issues()).containsExactly(Issue.MULTIPLE_CATEGORIES);
        var unknown = recommended("Danh mục: máy giặt giá dưới 2 triệu");
        assertThat(unknown.categories()).isEmpty();
        assertThat(unknown.unresolved()).contains(new SlotExtractionResult.RequestedCriterion(Criterion.CATEGORY, "máy giặt"));
        assertThat(unknown.issues()).contains(Issue.UNKNOWN_CATEGORY);
        assertThat(recommended("ultralaptop và test_laptop").categories()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"chuột Bluetooth,Chuột,Bluetooth", "bàn phím USB có dây,Bàn phím,USB có dây",
            "hub USB-C sang HDMI,Hub,USB-C sang HDMI"})
    void resolvesExactSeedAccessoryAndConnectionValues(String text, String accessory, String connection) {
        var result = recommended(text);
        assertThat(result.categories()).containsExactly(Category.ACCESSORY);
        assertThat(result.attributes().accessoryTypes()).containsExactly(accessory);
        assertThat(result.attributes().connections()).containsExactly(connection);
        assertThat(result.issues()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"RAM 8 GB,8,0", "16GB RAM,16,0", "SSD 512GB,0,512",
            "bộ nhớ trong 256 GB,0,256", "lưu trữ 128 GB,0,128"})
    void extractsPositiveTypedRamAndStorageCriteria(String text, int ram, int storage) {
        var result = recommended(text);
        assertThat(result.attributes().ramGb()).containsExactlyElementsOf(ram == 0 ? List.of() : List.of(ram));
        assertThat(result.attributes().storageGb()).containsExactlyElementsOf(storage == 0 ? List.of() : List.of(storage));
        assertThat(result.issues()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"RAM 0GB,INVALID_ATTRIBUTE_VALUE", "RAM -2GB,INVALID_ATTRIBUTE_VALUE",
            "'RAM 3,5 GB',INVALID_ATTRIBUTE_VALUE", "RAM 2147483648GB,INVALID_ATTRIBUTE_VALUE",
            "SSD 1TB,ATTRIBUTE_NOT_SUPPORTED", "256GB,MEMORY_KIND_UNCLEAR", "RAM 16GB trở lên,ATTRIBUTE_NOT_SUPPORTED",
            "thuộc tính: chống sốc,ATTRIBUTE_NOT_SUPPORTED", "màn hình 6.7 inch,ATTRIBUTE_NOT_SUPPORTED"})
    void retainsUnsupportedInvalidOrAmbiguousAttributes(String text, Issue expected) {
        var result = recommended(text);
        assertThat(result.attributes().ramGb()).isEmpty();
        assertThat(result.attributes().storageGb()).isEmpty();
        assertThat(result.issues()).contains(expected);
        assertThat(result.unresolved()).anySatisfy(value -> assertThat(value.criterion()).isEqualTo(Criterion.ATTRIBUTE));
        assertThat(result.categories()).isEmpty();
    }

    @Test
    void preservesConflictingAttributesAndDoesNotTurnNegationIntoAPositiveFilter() {
        var ambiguous = recommended("RAM 8GB và RAM 16GB");
        assertThat(ambiguous.attributes().ramGb()).containsExactly(8, 16);
        assertThat(ambiguous.issues()).contains(Issue.MULTIPLE_ATTRIBUTE_VALUES);
        var negated = recommended("chuột không dùng Bluetooth");
        assertThat(negated.attributes().connections()).isEmpty();
        assertThat(negated.issues()).contains(Issue.QUALIFIED_CATALOG_CRITERIA);
        var alternate = recommended("laptop hoặc điện thoại");
        assertThat(alternate.categories()).isEmpty();
        assertThat(alternate.unresolved()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"sku: rt-pk-001", "(RT-PK-001)", "mã RT-PK-001"})
    void extractsCompleteCanonicalSkuCandidateWithoutCatalogLookup(String text) {
        var result = extractor.extract(text, analysis(Intent.PRODUCT_INFO));
        assertThat(result.skus()).containsExactly("RT-PK-001");
        assertThat(result.productTerms()).isEmpty();
        assertThat(result.issues()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"sku: 256GB", "RT-XX-001", "RT-DT-12", "sku: RT-DT-0001", "RT-DT-001-X"})
    void rejectsInvalidSkuCandidatesAndKeepsMissingProductSeparate(String text) {
        var result = extractor.extract(text, analysis(Intent.PRODUCT_INFO));
        assertThat(result.skus()).isEmpty();
        assertThat(result.issues()).contains(Issue.INVALID_SKU, Issue.PRODUCT_REQUIRED);
        assertThat(result.unresolved()).anyMatch(value -> value.criterion() == Criterion.SKU);
    }

    @Test
    void preservesModelSuffixesPunctuationAndNfcWhileRepeatsRemainInOriginalOrder() {
        String name = Normalizer.normalize("Máy Nothing Phone (4a)+ - 256GB", Normalizer.Form.NFD);
        var p = new Entity(PRODUCT, name);
        var result = extractor.extract(name + " và " + name, analysis(Intent.PRODUCT_INFO, p, p));
        assertThat(result.productTerms()).containsExactly("máy nothing phone (4a)+ - 256gb");
        assertThat(result.mentions()).extracting(SlotExtractionResult.EntityMention::original).containsExactly(name, name);
        assertThat(result.skus()).isEmpty();
        assertThat(result.issues()).isEmpty();
    }

    @Test
    void keepsConflictingEntitiesVisibleWithoutUsingThemAsProductReferences() {
        var result = extractor.extract("abcx", analysis(Intent.PRODUCT_INFO,
                new Entity(PRODUCT, "abc"), new Entity(PRODUCT, "different model")));
        assertThat(result.mentions()).hasSize(2).noneMatch(SlotExtractionResult.EntityMention::supportedByText);
        assertThat(result.productTerms()).isEmpty();
        assertThat(result.issues()).containsExactly(Issue.ENTITY_NOT_IN_TEXT, Issue.PRODUCT_REQUIRED);
    }

    @Test
    void doesNotUseGenericOrDeicticEntityAsASpecificProduct() {
        var result = extractor.extract("Laptop mẫu này", analysis(Intent.PRODUCT_INFO,
                new Entity(PRODUCT, "Laptop"), new Entity(PRODUCT, "mẫu này")));
        assertThat(result.categories()).containsExactly(Category.LAPTOP);
        assertThat(result.productTerms()).isEmpty();
        assertThat(result.issues()).containsExactly(Issue.PRODUCT_REQUIRED);
    }

    @Test
    void preservesSpecificProductNameEvenWhenTheCategoryIsUnsupported() {
        var result = extractor.extract("Tai nghe Example X1+", analysis(Intent.PRODUCT_INFO,
                new Entity(PRODUCT, "Tai nghe Example X1+")));
        assertThat(result.productTerms()).containsExactly("tai nghe example x1+");
        assertThat(result.categories()).isEmpty();
        assertThat(result.issues()).containsExactly(Issue.UNKNOWN_CATEGORY);
    }

    @Test
    void retainsCapacityInAProductNameAndExtractsAnExplicitSeparateStorageRequest() {
        var result = extractor.extract("iPhone 17 256GB, bộ nhớ trong 512GB",
                analysis(Intent.PRODUCT_INFO, new Entity(PRODUCT, "iPhone 17 256GB")));
        assertThat(result.productTerms()).containsExactly("iphone 17 256gb");
        assertThat(result.attributes().storageGb()).containsExactly(512);
        assertThat(result.issues()).isEmpty();
    }

    @Test
    void comparisonRequiresIndependentReferencesAndDoesNotPickTheFirst() {
        var base = new Entity(PRODUCT, "iPhone 17");
        var pro = new Entity(PRODUCT, "iPhone 17 Pro");
        var paired = extractor.extract("iPhone 17 so với iPhone 17 Pro", analysis(Intent.PRODUCT_COMPARISON, base, pro));
        assertThat(paired.productTerms()).containsExactly("iphone 17", "iphone 17 pro");
        assertThat(paired.issues()).isEmpty();
        var nested = extractor.extract("iPhone 17 Pro và iPhone 17 Pro", analysis(Intent.PRODUCT_COMPARISON, base, pro, pro));
        assertThat(nested.productTerms()).containsExactly("iphone 17", "iphone 17 pro");
        assertThat(nested.issues()).containsExactly(Issue.OVERLAPPING_PRODUCT_REFERENCES, Issue.COMPARISON_CANDIDATE_REQUIRED);
        var repeated = extractor.extract("iPhone 17 và iPhone 17", analysis(Intent.PRODUCT_COMPARISON, base, base));
        assertThat(repeated.issues()).containsExactly(Issue.COMPARISON_CANDIDATE_REQUIRED);
        var mixed = extractor.extract("iPhone 17 và RT-DT-001", analysis(Intent.PRODUCT_COMPARISON, base));
        assertThat(mixed.issues()).doesNotContain(Issue.COMPARISON_CANDIDATE_REQUIRED);
        var info = extractor.extract("iPhone 17 và iPhone 17 Pro", analysis(Intent.PRODUCT_INFO, base, pro));
        assertThat(info.issues()).containsExactly(Issue.MULTIPLE_PRODUCT_REFERENCES);
    }

    @Test
    void preservesColorNegationAlternativesAndUncertainAssociation() {
        var result = extractor.extract("iPhone 17 không màu đen hoặc trắng, so với Galaxy S26",
                analysis(Intent.PRODUCT_COMPARISON, new Entity(PRODUCT, "iPhone 17"), new Entity(COLOR, "đen"),
                        new Entity(COLOR, "trắng"), new Entity(PRODUCT, "Galaxy S26")));
        assertThat(result.mentions()).extracting(SlotExtractionResult.EntityMention::original)
                .containsExactly("iPhone 17", "đen", "trắng", "Galaxy S26");
        assertThat(result.issues()).containsExactly(Issue.COLOR_NEGATION_OR_ALTERNATIVE,
                Issue.COLOR_FILTER_NOT_IN_CATALOG, Issue.MULTIPLE_COLORS, Issue.PRODUCT_COLOR_ASSOCIATION);
        assertThat(result.unresolved()).allMatch(value -> value.criterion() == Criterion.COLOR);
        assertThat(result.attributes().connections()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = Intent.class, names = {"PRODUCT_INFO", "PRODUCT_RECOMMENDATION", "PRODUCT_COMPARISON"},
            mode = EnumSource.Mode.EXCLUDE)
    void imposesNoProductRequirementOnOtherIntents(Intent intent) {
        assertThat(extractor.extract("Xin chào", analysis(intent)).issues()).isEmpty();
    }

    @Test
    void emptyEntitiesCanUseTextCriteriaButStandaloneAmountIsNotAFilter() {
        assertThat(recommended("tối đa 300k").issues()).isEmpty();
        assertThat(recommended("Bluetooth").issues()).isEmpty();
        assertThat(recommended("300k").issues()).containsExactly(Issue.PRICE_WITHOUT_OPERATOR,
                Issue.RECOMMENDATION_REFERENCE_REQUIRED);
        assertThat(recommended("tư vấn giúp mình").issues()).containsExactly(Issue.RECOMMENDATION_REFERENCE_REQUIRED);
    }

    @Test
    void handlesMaximumTextRepeatedNumericTokensAndOversizedRejection() {
        String digits = "123 ".repeat(995) + "9".repeat(20);
        assertThat(digits).hasSize(4_000);
        assertTimeout(Duration.ofSeconds(3), () -> {
            assertThat(extractor.extract(digits, analysis(Intent.FALLBACK)).prices()).isEmpty();
            assertThat(extractor.extract("1.".repeat(1_997) + "1 vnd", analysis(Intent.FALLBACK)).issues())
                    .contains(Issue.INVALID_PRICE);
        });
        assertThatThrownBy(() -> recommended(digits + "0")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid slot customer text");
        assertThatThrownBy(() -> recommended("\u00a0")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void callsCanShareExtractorWithoutSharingRequestState() throws Exception {
        List<Callable<String>> calls = IntStream.range(0, 60).mapToObj(id -> (Callable<String>) () -> {
            String text = id % 2 == 0 ? "chuột Bluetooth dưới 300k" : "laptop RAM 16GB trên 2 triệu";
            var result = recommended(text);
            assertThat(result.issues()).isEmpty();
            return result.categories().getFirst().catalogValue();
        }).toList();
        try (var workers = Executors.newFixedThreadPool(4)) {
            var results = workers.invokeAll(calls, 10, TimeUnit.SECONDS);
            for (int i = 0; i < results.size(); i++) {
                assertThat(results.get(i).get()).isEqualTo(i % 2 == 0 ? "phu_kien" : "laptop");
            }
        }
    }

    @Test
    void extractsFashionCriteriaAlongsideExactPriceAndSkuWithoutChangingNer() {
        var result = extractor.extract("FP-001 màu đỏ size m dưới 250k, cao 170 cm nặng 65,5 kg",
                analysis(Intent.PRODUCT_INFO, new Entity(COLOR, "đỏ")));
        assertThat(result.skus()).containsExactly("FP-001");
        assertThat(result.fashion().color()).isEqualTo("đỏ");
        assertThat(result.fashion().size()).isEqualTo("M");
        assertThat(result.fashion().heightCm()).isEqualByComparingTo("170");
        assertThat(result.fashion().weightKg()).isEqualByComparingTo("65.5");
        assertThat(result.prices()).containsExactly(new Price(LT, new BigDecimal("250000.00")));
        assertThat(result.issues()).isEmpty();
        assertThat(result.mentions()).singleElement().satisfies(entity -> assertThat(entity.original()).isEqualTo("đỏ"));
    }

    @ParameterizedTest
    @CsvSource({"'áo thun cao 170 cm',FASHION_MEASUREMENTS_REQUIRED",
            "'áo thun cao 0 cm nặng 60 kg',INVALID_FASHION_CRITERIA",
            "'áo thun size M hoặc size L',AMBIGUOUS_FASHION_CRITERIA",
            "'áo thun màu đỏ',AMBIGUOUS_FASHION_CRITERIA",
            "'áo thun Bluetooth',MULTIPLE_CATEGORIES"})
    void preservesIncompleteAndAmbiguousFashionCriteria(String text, Issue issue) {
        assertThat(recommended(text).issues()).contains(issue);
    }

    @Test
    void fashionVocabularyDoesNotReinterpretElectronicsSizeOrColor() {
        var result = extractor.extract("laptop màu đen", analysis(Intent.PRODUCT_RECOMMENDATION,
                new Entity(COLOR, "đen")));
        assertThat(result.categories()).containsExactly(Category.LAPTOP);
        assertThat(result.fashion()).isEqualTo(FashionCriteria.NONE);
        assertThat(result.issues()).contains(Issue.COLOR_FILTER_NOT_IN_CATALOG);
    }

    @ParameterizedTest
    @CsvSource({"Áo thun,ao_thun", "Áo sơ mi,ao_so_mi", "Áo polo,ao_polo", "Áo khoác,ao_khoac",
            "Quần jeans,quan_jeans", "Quần kaki,quan_kaki", "Quần short,quan_short", "Váy,vay",
            "Đồ thể thao,do_the_thao", "Hoodie,hoodie"})
    void recognizesApprovedFashionCategoriesByLabelAndSlug(String label, String slug) {
        for (String term : List.of(label, slug)) {
            var result = extractor.extract("Danh mục " + term + " dưới 500k",
                    analysis(Intent.PRODUCT_RECOMMENDATION, new Entity(PRODUCT, term)));
            assertThat(result.fashion().requested()).isTrue();
            assertThat(result.fashion().category()).isEqualTo(slug);
            assertThat(result.fashion().valid()).isTrue();
            assertThat(result.productTerms()).isEmpty();
            assertThat(result.issues()).isEmpty();
            assertThat(result.unresolved()).isEmpty();
        }
    }

    @Test
    void leavesCategoryPhraseInsideP025ProductNameOutOfTheFilters() {
        String name = "Áo thun nam thể thao Promax-S1";
        var result = extractor.extract("Giá " + name + " là bao nhiêu?",
                analysis(Intent.PRODUCT_INFO, new Entity(PRODUCT, name)));
        assertThat(result.productTerms()).containsExactly("áo thun nam thể thao promax-s1");
        assertThat(result.fashion().requested()).isTrue();
        assertThat(result.fashion().category()).isNull();
        assertThat(result.issues()).isEmpty();
    }

    @Test
    void appliesAnIndependentCategoryAlongsideARecognizedProductName() {
        String name = "Áo thun nam thể thao Promax-S1";
        var result = extractor.extract("Danh mục đồ thể thao, giá " + name + " là bao nhiêu?",
                analysis(Intent.PRODUCT_INFO, new Entity(PRODUCT, name)));
        assertThat(result.fashion().category()).isEqualTo("do_the_thao");
        assertThat(result.issues()).isEmpty();
    }

    @Test
    void asksForClarificationWhenTwoIndependentFashionCategoriesAreRequested() {
        var result = recommended("Áo sơ mi hoặc áo polo dưới 500k");
        assertThat(result.fashion().category()).isNull();
        assertThat(result.issues()).contains(Issue.MULTIPLE_CATEGORIES, Issue.AMBIGUOUS_FASHION_CRITERIA);
    }

    private SlotExtractionResult recommended(String text) {
        return extractor.extract(text, analysis(Intent.PRODUCT_RECOMMENDATION));
    }

    static MlAnalysis analysis(Intent intent, Entity... entities) {
        return new MlAnalysis(intent, new BigDecimal("0.8"), "synthetic-be21", List.of(entities));
    }
}
