package com.evrental.rider;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

/** One bad Aadhaar yields one message: the field's handler picks by name, so two would race. */
class AadhaarChecksumTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private int violations(String value) {
        return validator.validateValue(OnboardRiderRequest.class, "aadhaarNumber", value).size();
    }

    @Test
    void aWrongShapeIsOneViolation() {
        assertThat(violations("1234")).isEqualTo(1);
        assertThat(violations("23456789012x")).isEqualTo(1);
    }

    @Test
    void aBadCheckDigitIsOneViolation() {
        assertThat(violations("234567890125")).isEqualTo(1);
    }

    @Test
    void aValidNumberHasNone() {
        assertThat(violations("234567890124")).isZero();
    }
}
