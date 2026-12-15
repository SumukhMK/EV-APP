package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AadhaarNumberTest {

    @Test
    void acceptsValidNumbers() {
        assertThat(AadhaarNumber.isValid("234567890124")).isTrue();
        assertThat(AadhaarNumber.isValid("498765432102")).isTrue();
        assertThat(AadhaarNumber.isValid("987654321096")).isTrue();
        assertThat(AadhaarNumber.isValid("876543210988")).isTrue();
    }

    @Test
    void rejectsOneDigitOff() {
        assertThat(AadhaarNumber.isValid("234567890125")).isFalse();
    }

    @Test
    void rejectsLeadingZeroOrOne() {
        assertThat(AadhaarNumber.isValid("034567890128")).isFalse();
        assertThat(AadhaarNumber.isValid("134567890129")).isFalse();
    }

    @Test
    void rejectsWrongLengthAndNonDigits() {
        assertThat(AadhaarNumber.isValid("23456789012")).isFalse();
        assertThat(AadhaarNumber.isValid("23456789012x")).isFalse();
        assertThat(AadhaarNumber.isValid(null)).isFalse();
    }

    @Test
    void digitsOnlyStripsSpaces() {
        assertThat(AadhaarNumber.digitsOnly("2345 6789 0124")).isEqualTo("234567890124");
    }

    @Test
    void last4() {
        assertThat(AadhaarNumber.last4("234567890124")).isEqualTo("0124");
    }
}
