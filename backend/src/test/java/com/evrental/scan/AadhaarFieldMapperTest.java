package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;

import com.evrental.scan.AadhaarQrData.QrKind;
import com.evrental.scan.AadhaarQrData.SignatureStatus;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class AadhaarFieldMapperTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    private static AadhaarQrData qr(QrKind kind, SignatureStatus sig, LocalDate dob, String gender,
            String vtc, String district, String last4, String full) {
        return new AadhaarQrData(kind, sig, "Asha Rao", dob, null, gender, "C/O Rao", "12", "MG Road",
                null, null, vtc, null, null, district, "Karnataka", "560001", last4, full);
    }

    private static AadhaarQrData v2(SignatureStatus sig, LocalDate dob, String gender) {
        return qr(QrKind.SECURE_V2, sig, dob, gender, "Bengaluru", "Bengaluru South", "0124", null);
    }

    private static boolean hasWarning(ScanResult r, String code) {
        return r.warnings().stream().anyMatch(w -> w.code().equals(code));
    }

    @Test
    void verifiedV2GivesFiveHighFieldsAndNumberWarning() {
        ScanResult r = AadhaarFieldMapper.fromQr(v2(SignatureStatus.VERIFIED, LocalDate.of(1990, 1, 1), "F"),
                ScanSource.SECURE_QR, TODAY);
        assertThat(r.fields().keySet()).containsExactly(
                "name", "dateOfBirth", "gender", "permanentAddress", "aadhaarLast4");
        assertThat(r.fields().values()).allMatch(f -> f.confidence() == Confidence.HIGH);
        assertThat(r.fields().get("gender").value()).isEqualTo("FEMALE");
        assertThat(r.signature()).isEqualTo(SignatureStatus.VERIFIED);
        assertThat(hasWarning(r, "AADHAAR_NUMBER_NOT_IN_QR")).isTrue();
        assertThat(hasWarning(r, "SIGNATURE_NOT_VERIFIED")).isFalse();
    }

    @Test
    void notVerifiedIsMediumWithWarning() {
        ScanResult r = AadhaarFieldMapper.fromQr(v2(SignatureStatus.NOT_VERIFIED, LocalDate.of(1990, 1, 1), "M"),
                ScanSource.SECURE_QR, TODAY);
        assertThat(r.fields().values()).allMatch(f -> f.confidence() == Confidence.MEDIUM);
        assertThat(hasWarning(r, "SIGNATURE_NOT_VERIFIED")).isTrue();
    }

    @Test
    void oldXmlCarriesFullNumberAtMedium() {
        AadhaarQrData d = qr(QrKind.OLD_XML, SignatureStatus.NOT_SIGNED, LocalDate.of(1990, 1, 1), "M",
                "Bengaluru", "Bengaluru", null, "234567890124");
        ScanResult r = AadhaarFieldMapper.fromQr(d, ScanSource.OLD_QR, TODAY);
        assertThat(r.fields().get("aadhaarNumber").confidence()).isEqualTo(Confidence.MEDIUM);
        assertThat(r.fields().get("aadhaarNumber").value()).isEqualTo("234567890124");
        assertThat(hasWarning(r, "AADHAAR_NUMBER_NOT_IN_QR")).isFalse();
    }

    @Test
    void addressCollapsesConsecutiveDuplicates() {
        AadhaarQrData d = qr(QrKind.SECURE_V2, SignatureStatus.VERIFIED, LocalDate.of(1990, 1, 1), "M",
                "Bengaluru", "Bengaluru", "0124", null);
        ScanResult r = AadhaarFieldMapper.fromQr(d, ScanSource.SECURE_QR, TODAY);
        assertThat(r.fields().get("permanentAddress").value())
                .isEqualTo("C/O Rao, 12, MG Road, Bengaluru, Karnataka 560001");
    }

    @Test
    void longAddressIsCutToTwoHundred() {
        AadhaarQrData d = qr(QrKind.SECURE_V2, SignatureStatus.VERIFIED, LocalDate.of(1990, 1, 1), "M",
                "x".repeat(250), "Bengaluru", "0124", null);
        ScanResult r = AadhaarFieldMapper.fromQr(d, ScanSource.SECURE_QR, TODAY);
        assertThat(r.fields().get("permanentAddress").value()).hasSize(200);
    }

    @Test
    void ageSeventeenWarns() {
        ScanResult r = AadhaarFieldMapper.fromQr(
                v2(SignatureStatus.VERIFIED, TODAY.minusYears(18).plusDays(1), "M"), ScanSource.SECURE_QR, TODAY);
        assertThat(hasWarning(r, "AGE_OUT_OF_RANGE")).isTrue();
        ScanResult ok = AadhaarFieldMapper.fromQr(
                v2(SignatureStatus.VERIFIED, TODAY.minusYears(18), "M"), ScanSource.SECURE_QR, TODAY);
        assertThat(hasWarning(ok, "AGE_OUT_OF_RANGE")).isFalse();
    }

    @Test
    void genderTMapsToTransgender() {
        ScanResult r = AadhaarFieldMapper.fromQr(v2(SignatureStatus.VERIFIED, LocalDate.of(1990, 1, 1), "T"),
                ScanSource.SECURE_QR, TODAY);
        assertThat(r.fields().get("gender").value()).isEqualTo("TRANSGENDER");
    }

    private static ScanResult pdf(String full) {
        return AadhaarFieldMapper.fromPdfText(new EAadhaarText("Asha Rao", LocalDate.of(1990, 1, 1), "FEMALE",
                "12 MG Road", full, AadhaarNumber.last4(full), false), TODAY);
    }

    private static ScanResult qrResult() {
        return AadhaarFieldMapper.fromQr(v2(SignatureStatus.VERIFIED, LocalDate.of(1990, 1, 1), "F"),
                ScanSource.SECURE_QR, TODAY);
    }

    @Test
    void pdfNumberConfidenceFollowsChecksum() {
        assertThat(pdf("234567890124").fields().get("aadhaarNumber").confidence()).isEqualTo(Confidence.HIGH);
        assertThat(pdf("234567890125").fields().get("aadhaarNumber").confidence()).isEqualTo(Confidence.MEDIUM);
    }

    @Test
    void mergeFillsNumberWhenLast4Agrees() {
        ScanResult m = AadhaarFieldMapper.merge(qrResult(), pdf("234567890124"));
        assertThat(m.fields().get("aadhaarNumber").value()).isEqualTo("234567890124");
        assertThat(m.fields().get("name").source()).isEqualTo(ScanSource.SECURE_QR);
        assertThat(hasWarning(m, "AADHAAR_NUMBER_NOT_IN_QR")).isFalse();
        assertThat(m.signature()).isEqualTo(SignatureStatus.VERIFIED);
    }

    @Test
    void mergeRejectsNumberWhenLast4Differs() {
        ScanResult m = AadhaarFieldMapper.merge(qrResult(), pdf("498765432102"));
        assertThat(m.fields()).doesNotContainKey("aadhaarNumber");
        assertThat(hasWarning(m, "AADHAAR_LAST4_MISMATCH")).isTrue();
    }

    @Test
    void noneCarriesTheExactMessage() {
        ScanResult r = AadhaarFieldMapper.none("QR_NOT_FOUND");
        assertThat(r.source()).isEqualTo(ScanSource.NONE);
        assertThat(r.fields()).isEmpty();
        assertThat(r.warnings().get(0).message()).startsWith("No QR code found.");
    }

    @Test
    void noneWordsEveryCodeAndNeverThrows() {
        assertThat(AadhaarFieldMapper.none("NOT_AADHAAR_QR").warnings().get(0).message())
                .isEqualTo("This QR code isn't from an Aadhaar card. Scan the QR on the Aadhaar.");
        assertThat(AadhaarFieldMapper.none("QR_TOO_LARGE").warnings().get(0).message())
                .isEqualTo("This QR code couldn't be read. Type the details.");
        ScanResult r = AadhaarFieldMapper.none("SOMETHING_NEW");
        assertThat(r.warnings().get(0).code()).isEqualTo("SOMETHING_NEW");
        assertThat(r.warnings().get(0).field()).isNull();
        assertThat(r.warnings().get(0).message()).isEqualTo("This QR code couldn't be read. Type the details.");
    }

    @Test
    void maskedPdfLast4MismatchWarns() {
        ScanResult masked = AadhaarFieldMapper.fromPdfText(new EAadhaarText("Asha Rao",
                LocalDate.of(1990, 1, 1), "FEMALE", "12 MG Road", null, "9999", true), TODAY);
        ScanResult m = AadhaarFieldMapper.merge(qrResult(), masked);
        assertThat(hasWarning(m, "AADHAAR_LAST4_MISMATCH")).isTrue();
        assertThat(m.fields()).doesNotContainKey("aadhaarNumber");
    }

    @Test
    void mismatchFillsNothingFromPdf() {
        AadhaarQrData noAddress = new AadhaarQrData(QrKind.SECURE_V2, SignatureStatus.VERIFIED, "Asha Rao",
                LocalDate.of(1990, 1, 1), null, "F", null, null, null, null, null, null, null, null, null,
                null, null, "0124", null);
        ScanResult q = AadhaarFieldMapper.fromQr(noAddress, ScanSource.SECURE_QR, TODAY);
        ScanResult m = AadhaarFieldMapper.merge(q, pdf("498765432102"));
        assertThat(hasWarning(m, "AADHAAR_LAST4_MISMATCH")).isTrue();
        assertThat(m.fields()).doesNotContainKey("permanentAddress");
    }

    @Test
    void oldXmlIsNeverFlaggedSignatureNotVerified() {
        AadhaarQrData d = qr(QrKind.OLD_XML, SignatureStatus.NOT_SIGNED, LocalDate.of(1990, 1, 1), "M",
                "Bengaluru", "Bengaluru", null, "234567890124");
        assertThat(hasWarning(AadhaarFieldMapper.fromQr(d, ScanSource.OLD_QR, TODAY),
                "SIGNATURE_NOT_VERIFIED")).isFalse();
    }
}
