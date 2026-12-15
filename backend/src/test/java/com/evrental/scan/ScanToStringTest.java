package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;

import com.evrental.scan.AadhaarQrData.QrKind;
import com.evrental.scan.AadhaarQrData.SignatureStatus;
import com.evrental.scan.ScanResult.ChassisCandidate;
import com.evrental.scan.ScanResult.ScanField;
import com.evrental.scan.ScanResult.ScanWarning;
import com.evrental.scan.ocr.OcrPage;
import com.evrental.scan.ocr.OcrWord;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A record's default {@code toString()} prints every component, and a record
 * ends up in a log line the moment someone writes {@code log.debug("{}", r)}.
 * The ones carrying what was read off a card print names and counts only (C25).
 */
class ScanToStringTest {

    private static final String NUMBER = "234567890124";

    @Test
    void aParseRequestPrintsNoneOfItsQrTextOrLines() {
        String qr = SecureQrFixtures.v2(SecureQrFixtures.KEY, 0);
        String s = new ParseRequest(qr, List.of("Ravi Kumar", "2345 6789 0124"), "QR").toString();

        assertThat(s).doesNotContainPattern("\\d{4}").doesNotContain("Ravi");
        assertThat(s).contains("deviceSource=QR");
        assertThat(new ParseRequest(null, null, "anything 1234").toString()).doesNotContain("1234");
    }

    @Test
    void aScanResultPrintsFieldNamesButNoValues() {
        Map<String, ScanField> fields = new LinkedHashMap<>();
        fields.put("name", new ScanField("Ravi Kumar", Confidence.HIGH, ScanSource.SECURE_QR));
        fields.put("aadhaarNumber", new ScanField(NUMBER, Confidence.LOW, ScanSource.OCR));
        fields.put("address", new ScanField("12/3 4th Cross Bengaluru 560027", Confidence.HIGH,
                ScanSource.SECURE_QR));
        ScanResult r = new ScanResult(null, ScanKind.AADHAAR, ScanSource.OCR, SignatureStatus.VERIFIED, fields,
                List.of(new ChassisCandidate("MD2A11CZ50WC12345", Confidence.LOW, List.of())),
                List.of(new ScanWarning("READ_FROM_PHOTO", null, "Read from the photo.")));

        String s = r.toString();

        assertThat(s).contains("name", "aadhaarNumber", "address", "READ_FROM_PHOTO");
        assertThat(s).doesNotContain("Ravi", NUMBER, "0124", "560027", "MD2A11CZ50WC12345");
        assertThat(fields.get("name").toString()).doesNotContain("Ravi");
    }

    @Test
    void decodedCardRecordsPrintNoHolderData() {
        AadhaarQrData qr = new AadhaarQrData(QrKind.OLD_XML, SignatureStatus.NOT_SIGNED, "Ravi Kumar",
                LocalDate.of(1994, 3, 15), 1994, "M", "S/O Suresh", "12/3", "4th Cross", "Near Tank", "Hebbal",
                "Bengaluru", "RT Nagar", "North", "Bengaluru Urban", "Karnataka", "560027", "0124", NUMBER);
        EAadhaarText text = new EAadhaarText("Ravi Kumar", LocalDate.of(1994, 3, 15), "MALE", "Bengaluru 560027",
                NUMBER, "0124", false);
        PdfContent pdf = new PdfContent("Ravi Kumar " + NUMBER, List.of(new BufferedImage(1, 1, 1)));
        QrFinder.QrHit hit = new QrFinder.QrHit(NUMBER, new Rectangle(1, 2, 3, 4));
        OcrPage page = new OcrPage(List.of(new OcrWord(NUMBER, 90, new Rectangle(), 0)));
        ChassisCheck chassis = new ChassisCheck("MD2A11CZ50WC12345", false, List.of());

        for (Object o : List.of(qr, text, pdf, hit, page, page.words().get(0), chassis)) {
            assertThat(o.toString()).doesNotContain("Ravi", NUMBER, "0124", "1994", "560027", "MD2A11");
        }
    }
}
