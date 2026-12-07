package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evrental.scan.AadhaarQrData.QrKind;
import com.evrental.scan.AadhaarQrData.SignatureStatus;
import java.security.KeyPair;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AadhaarQrDecoderTest {

    private static KeyPair key;
    private static KeyPair otherKey;
    private static AadhaarQrDecoder decoder;

    @BeforeAll
    static void keys() {
        key = SecureQrFixtures.KEY;
        otherKey = SecureQrFixtures.keyFromSeed(SecureQrFixtures.OTHER_KEY_SEED);
        decoder = new AadhaarQrDecoder(new SecureQrVerifier(List.of(key.getPublic())));
    }

    @Test
    void decodesSignedV2() throws Exception {
        AadhaarQrData d = decoder.decode(SecureQrFixtures.v2(key, 0));

        assertThat(d.kind()).isEqualTo(QrKind.SECURE_V2);
        assertThat(d.signature()).isEqualTo(SignatureStatus.VERIFIED);
        assertCommonFields(d);
    }

    @Test
    void decodesV1() throws Exception {
        AadhaarQrData d = decoder.decode(SecureQrFixtures.v1(key));

        assertThat(d.kind()).isEqualTo(QrKind.SECURE_V1);
        assertThat(d.signature()).isEqualTo(SignatureStatus.VERIFIED);
        assertCommonFields(d);
    }

    @Test
    void fixtureFieldCountsMatchTheDecoder() {
        assertThat(SecureQrFixtures.textFields(null, 0)).hasSize(AadhaarQrDecoder.V1_TEXT_FIELDS);
        assertThat(SecureQrFixtures.textFields("V2", 0)).hasSize(AadhaarQrDecoder.V2_TEXT_FIELDS);
    }

    @Test
    void wrongKeyIsNotVerifiedButStillDecodes() throws Exception {
        AadhaarQrDecoder other = new AadhaarQrDecoder(new SecureQrVerifier(List.of(otherKey.getPublic())));

        AadhaarQrData d = other.decode(SecureQrFixtures.v2(key, 0));

        assertThat(d.signature()).isEqualTo(SignatureStatus.NOT_VERIFIED);
        assertThat(d.name()).isEqualTo("Ravi Kumar");
    }

    @Test
    void noKeysAtAllIsNotVerified() throws Exception {
        AadhaarQrDecoder none = new AadhaarQrDecoder(new SecureQrVerifier(List.of()));

        assertThat(none.decode(SecureQrFixtures.v2(key, 0)).signature())
                .isEqualTo(SignatureStatus.NOT_VERIFIED);
    }

    @Test
    void classpathVerifierLoadsAndNeverVouchesForATestKey() throws Exception {
        AadhaarQrDecoder real = new AadhaarQrDecoder(SecureQrVerifier.fromClasspath());

        AadhaarQrData d = real.decode(SecureQrFixtures.v2(key, 0));

        assertThat(d.signature()).isEqualTo(SignatureStatus.NOT_VERIFIED);
        assertThat(d.name()).isEqualTo("Ravi Kumar");
    }

    @Test
    void tamperedByteIsNotVerified() throws Exception {
        AadhaarQrData d = decoder.decode(SecureQrFixtures.tamperedV2(key));

        assertThat(d.signature()).isEqualTo(SignatureStatus.NOT_VERIFIED);
        assertThat(d.name()).isEqualTo("Savi Kumar");
    }

    @Test
    void handlesEmailAndMobileHashes() throws Exception {
        for (int indicator = 1; indicator <= 3; indicator++) {
            AadhaarQrData d = decoder.decode(SecureQrFixtures.v2(key, indicator));

            assertThat(d.signature()).as("indicator %d", indicator).isEqualTo(SignatureStatus.VERIFIED);
            assertThat(d.vtc()).isEqualTo(SecureQrFixtures.VTC);
        }
    }

    @Test
    void decodesOldXml() throws Exception {
        AadhaarQrData d = decoder.decode(SecureQrFixtures.oldXml("234567890124"));

        assertThat(d.kind()).isEqualTo(QrKind.OLD_XML);
        assertThat(d.signature()).isEqualTo(SignatureStatus.NOT_SIGNED);
        assertThat(d.aadhaarFull()).isEqualTo("234567890124");
        assertThat(d.aadhaarLast4()).isEqualTo("0124");
        assertThat(d.yearOfBirth()).isEqualTo(1994);
        assertThat(d.dateOfBirth()).isEqualTo(LocalDate.of(1994, 3, 15));
        assertThat(d.name()).isEqualTo("Ravi Kumar");
        assertThat(d.gender()).isEqualTo("M");
        assertThat(d.landmark()).isEqualTo("Near Water Tank");
        assertThat(d.postOffice()).isEqualTo("RT Nagar PO");
        assertThat(d.location()).isEqualTo("Hebbal Layout");
        assertThat(d.pincode()).isEqualTo("560027");
    }

    @Test
    void oldXmlWithMalformedPrologDecodes() throws Exception {
        String printed = SecureQrFixtures.oldXml("234567890124").replaceFirst("^<\\?xml", "</?xml");
        assertThat(printed).startsWith("</?xml");

        AadhaarQrData d = decoder.decode(printed);

        assertThat(d.kind()).isEqualTo(QrKind.OLD_XML);
        assertThat(d.aadhaarLast4()).isEqualTo("0124");
    }

    @Test
    void oldXmlWithMaskedUidKeepsOnlyLast4() throws Exception {
        AadhaarQrData d = decoder.decode(SecureQrFixtures.oldXml("xxxxxxxx0124"));

        assertThat(d.aadhaarFull()).isNull();
        assertThat(d.aadhaarLast4()).isEqualTo("0124");
    }

    @Test
    void oldXmlWithDoctypeIsRejected() {
        String xxe = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>"
                + "<PrintLetterBarcodeData uid=\"234567890124\" name=\"&e;\"/>";

        assertCode(xxe, "NOT_AADHAAR_QR");
    }

    @Test
    void otherXmlIsNotAadhaar() {
        assertCode("<note to=\"x\"/>", "NOT_AADHAAR_QR");
    }

    @Test
    void unknownVersionIsReported() {
        assertCode(SecureQrFixtures.secure("V3", 0, key), "UNSUPPORTED_QR_VERSION");
    }

    @Test
    void gzipBombIsRefused() {
        assertCode(SecureQrFixtures.gzipBomb(), "QR_TOO_LARGE");
    }

    @Test
    void randomTextIsNotAadhaar() {
        assertCode("hello", "NOT_AADHAAR_QR");
        assertCode("12345", "NOT_AADHAAR_QR");
        assertCode("", "NOT_AADHAAR_QR");
        assertCode(null, "NOT_AADHAAR_QR");
    }

    @Test
    void exceptionMessageCarriesNoQrText() {
        assertThatThrownBy(() -> decoder.decode("hello Ravi"))
                .isInstanceOf(QrDecodeException.class)
                .hasMessage("NOT_AADHAAR_QR");
    }

    private static void assertCommonFields(AadhaarQrData d) {
        assertThat(d.name()).isEqualTo("Ravi Kumar");
        assertThat(d.dateOfBirth()).isEqualTo(LocalDate.of(1994, 3, 15));
        assertThat(d.yearOfBirth()).isEqualTo(1994);
        assertThat(d.gender()).isEqualTo("M");
        assertThat(d.careOf()).isEqualTo("S/O Suresh Kumar");
        assertThat(d.district()).isEqualTo("Bengaluru Urban");
        assertThat(d.landmark()).isEqualTo("Near Water Tank");
        assertThat(d.house()).isEqualTo("12/3");
        assertThat(d.location()).isEqualTo("Hebbal Layout");
        assertThat(d.pincode()).isEqualTo("560027");
        assertThat(d.postOffice()).isEqualTo("RT Nagar PO");
        assertThat(d.state()).isEqualTo("Karnataka");
        assertThat(d.street()).isEqualTo("4th Cross");
        assertThat(d.subDistrict()).isEqualTo("Bengaluru North");
        assertThat(d.vtc()).isEqualTo(SecureQrFixtures.VTC);
        assertThat(d.aadhaarLast4()).isEqualTo("0124");
        assertThat(d.aadhaarFull()).isNull();
    }

    private static void assertCode(String text, String code) {
        assertThatThrownBy(() -> decoder.decode(text))
                .isInstanceOfSatisfying(QrDecodeException.class, e -> assertThat(e.code()).isEqualTo(code));
    }
}
