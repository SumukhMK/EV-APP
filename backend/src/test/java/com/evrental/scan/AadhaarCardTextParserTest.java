package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class AadhaarCardTextParserTest {

    @Test
    void readsTheFrontOfACard() {
        EAadhaarText t = AadhaarCardTextParser.parse(List.of(
                "भारत सरकार", "Government of India", "रवि कुमार", "Ravi Kumar",
                "जन्म तिथि / DOB: 15/03/1994", "पुरुष / Male",
                "2345 6789 0124", "VID : 9134 5678 9012 3456"));
        assertThat(t.name()).isEqualTo("Ravi Kumar");
        assertThat(t.dateOfBirth()).isEqualTo(LocalDate.of(1994, 3, 15));
        assertThat(t.gender()).isEqualTo("MALE");
        assertThat(t.aadhaarFull()).isEqualTo("234567890124");
    }

    @Test
    void aMixedCaseGenderWordIsRead() {
        EAadhaarText t = AadhaarCardTextParser.parse(List.of("Ravi Kumar", "DOB: 15/03/1994", "Female"));
        assertThat(t.gender()).isEqualTo("FEMALE");
    }

    @Test
    void yearOfBirthStandsInWhenThereIsNoDate() {
        EAadhaarText t = AadhaarCardTextParser.parse(List.of("Ravi Kumar", "Year of Birth : 1994", "MALE"));
        assertThat(t.name()).isEqualTo("Ravi Kumar");
        assertThat(t.dateOfBirth()).isEqualTo(LocalDate.of(1994, 1, 1));
        assertThat(t.dobYearOnly()).isTrue();
        ScanResult r = AadhaarFieldMapper.fromCardText(t, ScanSource.OCR, LocalDate.of(2026, 12, 7));
        assertThat(r.warnings()).anySatisfy(w -> {
            assertThat(w.code()).isEqualTo("DOB_YEAR_ONLY");
            assertThat(w.field()).isEqualTo("dateOfBirth");
            assertThat(w.message()).isEqualTo("Only the year of birth is on the card. Enter the full date.");
        });
    }

    @Test
    void aFullDateRaisesNoYearOnlyWarning() {
        EAadhaarText t = AadhaarCardTextParser.parse(List.of("Ravi Kumar", "DOB: 15/03/1994"));
        assertThat(t.dobYearOnly()).isFalse();
        assertThat(AadhaarFieldMapper.fromCardText(t, ScanSource.OCR, LocalDate.of(2026, 12, 7)).warnings())
                .noneMatch(w -> w.code().equals("DOB_YEAR_ONLY"));
    }

    @Test
    void aVidAloneIsNotTheNumber() {
        EAadhaarText t = AadhaarCardTextParser.parse(List.of(
                "Ravi Kumar", "DOB: 15/03/1994", "VID : 9134 5678 9012 3456"));
        assertThat(t.aadhaarFull()).isNull();
    }

    @Test
    void readsTheBackOfACard() {
        EAadhaarText t = AadhaarCardTextParser.parse(List.of(
                "पता:", "Address:", "S/O Ramesh, 12 MG Road,", "Shanthinagar, Bengaluru,", "Karnataka - 560027",
                "2345 6789 0124"));
        assertThat(t.address()).startsWith("S/O Ramesh").endsWith("560027");
    }

    @Test
    void aNumberFailingTheCheckIsNotTaken() {
        EAadhaarText t = AadhaarCardTextParser.parse(List.of("Ravi Kumar", "DOB: 15/03/1994", "2345 6789 0125"));
        assertThat(t.aadhaarFull()).isNull();
    }

    @Test
    void nothingReadableGivesAnEmptyResult() {
        EAadhaarText t = AadhaarCardTextParser.parse(null);
        assertThat(t.name()).isNull();
        assertThat(t.aadhaarFull()).isNull();
    }
}
