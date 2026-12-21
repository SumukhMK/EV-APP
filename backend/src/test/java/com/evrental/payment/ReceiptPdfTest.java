package com.evrental.payment;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.assertj.core.api.Assertions.assertThat;

class ReceiptPdfTest {
    private static CollectionResponses.Payment payment(PaymentMethod method, String name, String reference) {
        return new CollectionResponses.Payment(UUID.randomUUID(), "RCPT-2026-123456", "R01", name,
                null, 75000, method, reference, Instant.parse("2026-12-14T20:00:00Z"), null,
                null, null, null, null, false, null);
    }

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

    @ParameterizedTest
    @EnumSource(PaymentMethod.class)
    void approvedDesignKeepsPaymentDetailsSearchableAndUsesTheActualMethod(PaymentMethod method) throws Exception {
        var receipt = ReceiptPdf.render(payment(method, "ಸಂಜಯ Sanjay", "UPI-123"));
        try (var document = Loader.loadPDF(receipt.bytes())) {
            String text = new PDFTextStripper().getText(document);
            assertThat(document.getNumberOfPages()).isEqualTo(1);
            assertThat(text).contains("PAYMENT RECEIPT", "Payment successful", "₹750",
                    "Receipt number: RCPT-2026-123456", "Rider: ಸಂಜಯ Sanjay",
                    "Payment date: 15 Dec 2026", "Reference: UPI-123", "Payment received");
            assertThat(text).contains(switch (method) {
                case CASH -> "Paid in cash";
                case UPI -> "Paid via UPI";
                case BANK_TRANSFER -> "Paid by bank transfer";
            });
            var image = new org.apache.pdfbox.rendering.PDFRenderer(document).renderImageWithDPI(0, 72);
            var mint = new java.awt.Color(image.getRGB(200, 66));
            assertThat(mint.getGreen()).isGreaterThan(mint.getRed() + 30);
            var card = new java.awt.Color(image.getRGB(45, 140));
            assertThat(card.getRed()).isGreaterThan(245);
        }
    }

    @Test
    void longUnicodeNamesAndReferencesGrowThePageWithoutLosingDetails() throws Exception {
        String name = "ವಿಜಯ संजय ".repeat(15).strip();
        String reference = "BANK<&>\\-".repeat(11);
        var receipt = ReceiptPdf.render(payment(PaymentMethod.BANK_TRANSFER, name, reference));
        try (var document = Loader.loadPDF(receipt.bytes())) {
            assertThat(document.getNumberOfPages()).isEqualTo(1);
            assertThat(document.getPage(0).getMediaBox().getHeight()).isGreaterThan(550);
            assertThat(new PDFTextStripper().getText(document)).contains(name, reference, "Payment received");
            assertThat(new org.apache.pdfbox.rendering.PDFRenderer(document).renderImage(0).getHeight()).isGreaterThan(550);
        }
    }

    @Test
    void cashReceiptOmitsBlankReferenceAndReprintsAreIdentical() throws Exception {
        var payment = payment(PaymentMethod.CASH, "Nabam Tada", "  \t ");
        var receipt = ReceiptPdf.render(payment);
        assertThat(ReceiptPdf.render(payment).bytes()).isEqualTo(receipt.bytes());
        try (var document = Loader.loadPDF(receipt.bytes())) {
            assertThat(new PDFTextStripper().getText(document)).contains("Payment method: Cash").doesNotContain("Reference:");
            assertThat(document.getPage(0).getMediaBox().getHeight()).isEqualTo(550);
        }
    }
}
