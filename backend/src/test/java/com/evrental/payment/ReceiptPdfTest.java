package com.evrental.payment;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ReceiptPdfTest {
    @Test
    void receiptHasACompletePageAndValidObjectAndImageOffsets() throws Exception {
        var payment = new CollectionResponses.Payment(UUID.randomUUID(), "RCPT-2026-123456", "R01",
                "ಸಂಜಯ Sanjay", null, 75000, PaymentMethod.UPI, "UPI-123", Instant.EPOCH, null,
                null, null, null, null, false, null);
        var receipt = ReceiptPdf.render(payment);
        assertThat(receipt.filename()).isEqualTo("RCPT-2026-123456.pdf");
        String pdf = new String(receipt.bytes(), StandardCharsets.US_ASCII);
        assertThat(pdf).startsWith("%PDF-1.4").contains("%%EOF").doesNotContain("@");
        String[] offsets = pdf.substring(pdf.indexOf("\nxref\n") + 1).split("\n");
        for (int i = 1; i <= 5; i++) {
            int offset = Integer.parseInt(offsets[i + 2].substring(0, 10));
            assertThat(pdf.substring(offset)).startsWith(i + " 0 obj");
        }
        assertThat(Integer.parseInt(pdf.split("startxref\n")[1].split("\n")[0])).isEqualTo(pdf.indexOf("\nxref\n") + 1);
        String image = pdf.substring(pdf.indexOf("\nstream\n") + 8, pdf.indexOf(">\nendstream"));
        var decoded = ImageIO.read(new ByteArrayInputStream(HexFormat.of().parseHex(image)));
        assertThat(decoded.getWidth()).isEqualTo(1200);
        assertThat(decoded.getHeight()).isEqualTo(1650);
    }
}
