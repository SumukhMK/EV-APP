package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ChassisNumberTest {

    @Test
    void normalizesAndFixesLetters() {
        var c = ChassisNumber.check(" md2a-11cz5owc12345 ");
        assertThat(c.value()).isEqualTo("MD2A11CZ50WC12345");
        assertThat(c.changed()).isTrue();
        assertThat(c.problems()).containsExactly("FIXED_LETTERS");
    }

    @Test
    void cleanVinHasNoProblems() {
        assertThat(ChassisNumber.check("MD2A11CZ5PWC12345").problems()).isEmpty();
    }

    @Test
    void flagsLength() {
        assertThat(ChassisNumber.check("MD2A11").problems()).contains("LENGTH");
    }

    @Test
    void flagsOddCharacters() {
        assertThat(ChassisNumber.check("MD2A11CZ5PWC1234#").problems()).contains("CHARACTERS");
    }
}
