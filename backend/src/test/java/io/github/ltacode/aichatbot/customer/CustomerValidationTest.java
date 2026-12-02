package io.github.ltacode.aichatbot.customer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;

class CustomerValidationTest {
    private static final CustomerAuthService SERVICE=new CustomerAuthService(null);
    @ParameterizedTest @ValueSource(strings={"admin@example.test","ab","name with space","Nguyễn","a"})
    void usernameCannotCollideWithEmailNamespace(String username) {
        assertThatThrownBy(()->SERVICE.register("Khách kiểm thử",username,"valid@example.test","Password123","Password123"))
                .isInstanceOfSatisfying(CustomerAuthService.Invalid.class,e->assertThat(e.field).isEqualTo("username"));
    }
    @ParameterizedTest @ValueSource(strings={"","not-an-email","a@","a@-domain.test","a@domain..test"})
    void invalidEmailsFailBeforeDatabase(String email) {
        assertThatThrownBy(()->SERVICE.register("Khách kiểm thử","valid.name",email,"Password123","Password123"))
                .isInstanceOfSatisfying(CustomerAuthService.Invalid.class,e->assertThat(e.field).isEqualTo("email"));
    }
    @Test void passwordIsNotTrimmedAndBcryptByteLimitIsEnforced() {
        assertThat(CustomerAuthService.validPassword(" 123456 ")).isTrue();
        assertThat(CustomerAuthService.validPassword("a".repeat(72))).isTrue();
        assertThat(CustomerAuthService.validPassword("a".repeat(73))).isFalse();
        assertThat(CustomerAuthService.validPassword("á".repeat(37))).isFalse();
        assertThat(CustomerAuthService.validPassword("1234567")).isFalse();
        assertThat(CustomerAuthService.validPassword("Password\u0000value")).isFalse();
    }
    @Test void missingNameAndPasswordConfirmationHaveFieldErrors() {
        assertThatThrownBy(()->SERVICE.register(" ","valid.name","valid@example.test","Password123","Password123"))
                .isInstanceOfSatisfying(CustomerAuthService.Invalid.class,e->assertThat(e.field).isEqualTo("fullName"));
        assertThatThrownBy(()->SERVICE.register("Khách","valid.name","valid@example.test","Password123","wrong"))
                .isInstanceOfSatisfying(CustomerAuthService.Invalid.class,e->assertThat(e.field).isEqualTo("confirmPassword"));
    }
    @Test void identifiersHaveOneCanonicalForm() {
        assertThat(CustomerAuthService.canonical("  AN.QA ")).isEqualTo("an.qa");
        assertThat(CustomerAuthService.canonical("  An@Example.Test ")).isEqualTo("an@example.test");
    }
}
