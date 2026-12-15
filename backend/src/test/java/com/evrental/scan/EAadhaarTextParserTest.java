package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class EAadhaarTextParserTest {

    private static final String SAMPLE = "Ravi Kumar\nDOB: 15/03/1994\nMALE\n2345 6789 0124\n"
            + "VID : 9134 5678 9012 3456\n"
            + "Address: S/O Ramesh, 12 MG Road, Bengaluru, Karnataka - 560027";

    @Test
    void parsesAFullCard() {
        EAadhaarText t = EAadhaarTextParser.parse(SAMPLE);
        assertThat(t.name()).isEqualTo("Ravi Kumar");
        assertThat(t.dateOfBirth()).isEqualTo(LocalDate.of(1994, 3, 15));
        assertThat(t.gender()).isEqualTo("MALE");
        assertThat(t.aadhaarFull()).isEqualTo("234567890124");
        assertThat(t.aadhaarLast4()).isEqualTo("0124");
        assertThat(t.masked()).isFalse();
        assertThat(t.address()).startsWith("S/O Ramesh").endsWith("560027");
    }

    @Test
    void neverTakesTheVidForTheAadhaarNumber() {
        EAadhaarText t = EAadhaarTextParser.parse("DOB: 15/03/1994\nVID : 2345 6789 0124 3456");
        assertThat(t.aadhaarFull()).isNull();
    }

    @Test
    void readsAMaskedNumber() {
        EAadhaarText t = EAadhaarTextParser.parse("Ravi Kumar\nDOB: 15/03/1994\nXXXX XXXX 0124");
        assertThat(t.masked()).isTrue();
        assertThat(t.aadhaarLast4()).isEqualTo("0124");
        assertThat(t.aadhaarFull()).isNull();
    }

    @Test
    void rejectsANumberFailingVerhoeff() {
        EAadhaarText t = EAadhaarTextParser.parse("2345 6789 0125");
        assertThat(t.aadhaarFull()).isNull();
        assertThat(t.masked()).isFalse();
    }

    @Test
    void toleratesAnEmptyText() {
        EAadhaarText t = EAadhaarTextParser.parse("");
        assertThat(t.name()).isNull();
        assertThat(t.dateOfBirth()).isNull();
        assertThat(t.aadhaarFull()).isNull();
    }

    @Test
    void ignoresAnImpossibleDate() {
        assertThat(EAadhaarTextParser.parse("DOB: 31/02/1994").dateOfBirth()).isNull();
    }

    @Test
    void aPincodeOnTheLineBeforeDoesNotHideTheNumber() {
        assertThat(EAadhaarTextParser.parse("Bengaluru - 560027\n2345 6789 0124").aadhaarFull())
                .isEqualTo("234567890124");
    }

    @Test
    void aPincodeOnTheLineAfterDoesNotHideTheNumber() {
        assertThat(EAadhaarTextParser.parse("2345 6789 0124\n560027").aadhaarFull())
                .isEqualTo("234567890124");
    }

    @Test
    void aSixDigitTokenOnTheSameLineDoesNotHideTheNumber() {
        assertThat(EAadhaarTextParser.parse("560027 2345 6789 0124").aadhaarFull())
                .isEqualTo("234567890124");
    }

    @Test
    void aVidOnTheSameLineIsStillExcluded() {
        assertThat(EAadhaarTextParser.parse("VID: 2345 6789 0124 3456").aadhaarFull()).isNull();
        assertThat(EAadhaarTextParser.parse("VID: 9134 2345 6789 0124").aadhaarFull()).isNull();
    }

    @Test
    void skipsARegionalScriptNameLine() {
        EAadhaarText t = EAadhaarTextParser.parse(
                "Government of India\n\u0930\u0935\u093f \u0915\u0941\u092e\u093e\u0930\nRavi Kumar\nDOB: 15/03/1994");
        assertThat(t.name()).isEqualTo("Ravi Kumar");
    }

    @Test
    void readsABilingualGenderLineAndIgnoresStrayWords() {
        assertThat(EAadhaarTextParser.parse("\u092a\u0941\u0930\u0941\u0937 / MALE").gender()).isEqualTo("MALE");
        assertThat(EAadhaarTextParser.parse("Address: Female Hostel Road").gender()).isNull();
    }
}
