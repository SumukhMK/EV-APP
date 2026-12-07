package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;

import com.evrental.scan.ScanResult.ChassisCandidate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChassisTextParserTest {

    @Test
    void anRcLabelIsReadFirstAndFixed() {
        List<String> lines = List.of("Chassis No: MD2A11CZ5OWC12345", "Regn. No: KA01AB1234");

        List<ChassisCandidate> c = ChassisTextParser.candidates(lines);

        assertThat(c).isNotEmpty();
        assertThat(c.get(0).value()).isEqualTo("MD2A11CZ50WC12345");
        assertThat(c.get(0).problems()).containsExactly(ChassisNumber.PROBLEM_FIXED_LETTERS);
        assertThat(c.get(0).confidence()).isEqualTo(Confidence.LOW);
        assertThat(ChassisTextParser.registration(lines)).contains("KA01AB1234");
    }

    @Test
    void aNumberSplitByOcrIsJoined() {
        List<ChassisCandidate> c = ChassisTextParser.candidates(List.of("MD2A11 CZ5PWC12345"));

        assertThat(c).extracting(ChassisCandidate::value).first().isEqualTo("MD2A11CZ5PWC12345");
        assertThat(c.get(0).problems()).isEmpty();
    }

    @Test
    void noiseGivesNothing() {
        List<String> lines = List.of("GOVERNMENT OF INDIA", "Form 23", "smudge ~~ 12", "", "Registration Certificate");

        assertThat(ChassisTextParser.candidates(lines)).isEmpty();
        assertThat(ChassisTextParser.registration(lines)).isEmpty();
    }

    @Test
    void aCleanReadingOutranksOneThatNeededFixes() {
        List<ChassisCandidate> c = ChassisTextParser.candidates(
                List.of("MD2A11CZ5OWC1234O", "MD2A11CZ5OWC12345", "MD2A11CZ5PWC12345"));

        assertThat(c).extracting(ChassisCandidate::value)
                .containsExactly("MD2A11CZ5PWC12345", "MD2A11CZ50WC12345", "MD2A11CZ50WC12340");
    }

    @Test
    void sameValueTwiceIsOfferedOnceAndAtMostThree() {
        List<ChassisCandidate> c = ChassisTextParser.candidates(List.of(
                "MD2A11CZ5PWC12345", "MD2A11CZ5PWC12345",
                "MD2A11CZ5PWC12346", "MD2A11CZ5PWC12347", "MD2A11CZ5PWC12348"));

        assertThat(c).extracting(ChassisCandidate::value)
                .containsExactly("MD2A11CZ5PWC12345", "MD2A11CZ5PWC12346", "MD2A11CZ5PWC12347");
    }

    @Test
    void registrationWithSpacesIsJoined() {
        assertThat(ChassisTextParser.registration(List.of("Registration Number : ka 01 ab 1234")))
                .contains("KA01AB1234");
    }

    @Test
    void nullLinesAreTolerated() {
        assertThat(ChassisTextParser.candidates(null)).isEmpty();
        assertThat(ChassisTextParser.registration(null)).isEmpty();
    }

    @Test
    void aMarkGluedBeforeTheNumberStillFindsIt() {
        List<ChassisCandidate> c = ChassisTextParser.candidates(List.of("1MD2A11CZ5PWC12345"));

        assertThat(c).extracting(ChassisCandidate::value).contains("MD2A11CZ5PWC12345");
        assertThat(c).hasSizeLessThanOrEqualTo(ChassisTextParser.MAX_CANDIDATES);
    }

    @Test
    void aMarkGluedAfterTheNumberStillFindsIt() {
        List<ChassisCandidate> c = ChassisTextParser.candidates(List.of("MD2A11CZ5PWC12345X"));

        assertThat(c).extracting(ChassisCandidate::value).first().isEqualTo("MD2A11CZ5PWC12345");
    }

    @Test
    void anExactRunOutranksAWindowOfALongerOne() {
        List<ChassisCandidate> c = ChassisTextParser.candidates(
                List.of("ZMD2A11CZ5PWC12346", "MD2A11CZ5PWC12345"));

        assertThat(c.get(0).value()).isEqualTo("MD2A11CZ5PWC12345");
    }

    @Test
    void printedWordsReadAsDigitsGiveNoWindow() {
        assertThat(ChassisTextParser.candidates(List.of("REG1STRAT10N CERT1F1CATE"))).isEmpty();
    }
}
