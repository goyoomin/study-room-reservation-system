package com.studyroom.auth;

import static org.assertj.core.api.Assertions.*;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AuthPasswordPolicyTest {
    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private final AuthInputs inputs = new AuthInputs(FACTORY.getValidator());
    @AfterAll static void close() { FACTORY.close(); }

    @ParameterizedTest
    @ValueSource(strings = {"Abcdef12", "Abcdef!@", "abcdef1!", "ABCDEF1!", "Abcd12!@"})
    void signupAcceptsEightCodePointsWithAnyThreeKinds(String value) {
        assertThatCode(() -> inputs.password(value, true)).doesNotThrowAnyException();
        assertThatCode(() -> inputs.signupPassword(value, value)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abcdefghijkl", "ABCDEFGHIJKL", "123456789012", "!@#$%^&*()_+",
            "Abcdefghijkl", "abcdef123456", "ABCDEF123456", "abcdef!@#$%^", "ABCDEF!@#$%^", "123456!@#$%^"})
    void signupRejectsOneOrTwoKindsEvenIfLongEnough(String value) {
        assertInvalid(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Aa            ", "Aa가가가가가가가가가가가가", "Aa😀😀😀😀😀😀😀😀😀😀", "Aa\nabcdefghijkl"})
    void whitespaceAndNonAsciiDoNotCountAsAnotherKind(String value) {
        assertInvalid(value);
    }

    @Test void everyVisibleAsciiSymbolCountsWithoutRequiringAllFourKinds() {
        for (int c = 0x21; c <= 0x7e; c++) {
            if (Character.isLetterOrDigit(c)) continue;
            String value = "Abcdefg" + (char) c;
            assertThatCode(() -> inputs.signupPassword(value, value)).doesNotThrowAnyException();
        }
    }

    @Test void minimumUsesCodePointsInsteadOfUtf16Units() {
        assertInvalid("Abcd12!");
        assertInvalid("😀😀😀Aa1"); // UTF16은9지만 코드포인트는6이다.
        assertThatCode(() -> inputs.signupPassword("😀😀😀abcA1", "😀😀😀abcA1")).doesNotThrowAnyException();
    }

    @Test void utf8LimitIsPreservedAtExactly72Bytes() {
        String boundary = "가".repeat(23) + "Aa1";
        assertThat(boundary.getBytes(StandardCharsets.UTF_8)).hasSize(72);
        assertThatCode(() -> inputs.signupPassword(boundary, boundary)).doesNotThrowAnyException();
        assertInvalid(boundary + "a");
    }

    @Test void confirmationComparesTheOriginalWhitespace() {
        String value = " Abcdef12! ";
        assertThatCode(() -> inputs.signupPassword(value, value)).doesNotThrowAnyException();
        assertThatThrownBy(() -> inputs.signupPassword(value, value.strip()))
                .isInstanceOfSatisfying(AuthFailure.class, failure ->
                    assertThat(failure.fields()).extracting(AuthFailure.FieldError::field).containsExactly("passwordConfirmation"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "legacy-lowercase-password", "가가가가가가가가가가가가가가가가가가가가가가가가", " old password "})
    void existingLoginDoesNotEnforceNewSignupComplexity(String value) {
        assertThatCode(() -> inputs.password(value, false)).doesNotThrowAnyException();
    }

    @Test void nullEmptyAndOverByteLimitRemainInvalidForLogin() {
        for (String value : new String[]{null, "", "가".repeat(25)}) {
            assertThatThrownBy(() -> inputs.password(value, false)).isInstanceOf(AuthFailure.class);
        }
    }

    private void assertInvalid(String value) {
        assertThatThrownBy(() -> inputs.password(value, true))
                .isInstanceOfSatisfying(AuthFailure.class, failure -> {
                    assertThat(failure.code()).isEqualTo("VALIDATION_ERROR");
                    assertThat(failure.fields()).extracting(AuthFailure.FieldError::field).containsExactly("password");
                    assertThat(failure.getMessage()).doesNotContain(value);
                    assertThat(failure.fields().getFirst().message()).doesNotContain(value);
                });
    }
}
