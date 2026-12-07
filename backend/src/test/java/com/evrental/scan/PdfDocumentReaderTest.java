package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.security.KeyPair;
import java.util.List;
import org.junit.jupiter.api.Test;

class PdfDocumentReaderTest {

    private static final List<String> LINES = List.of("Ravi Kumar", "DOB: 15/03/1994", "MALE");

    @Test
    void readsTextAndFindsTheEmbeddedQr() throws Exception {
        KeyPair key = SecureQrFixtures.newKey();
        String payload = SecureQrFixtures.v2(key, 0);
        BufferedImage qr = QrImages.qr(payload, 6);
        byte[] pdf = PdfFixtures.pdf(LINES, qr, null, 1);

        PdfContent c = PdfDocumentReader.read(pdf, null);

        assertThat(c.text()).contains("Ravi Kumar").contains("15/03/1994");
        assertThat(c.embeddedImages()).hasSize(1);
        assertThat(QrFinder.find(c.embeddedImages().get(0))).isPresent();
        assertThat(QrFinder.find(c.embeddedImages().get(0)).get().text()).isEqualTo(payload);
    }

    @Test
    void lockedWithoutPasswordAsksForOne() {
        byte[] pdf = PdfFixtures.pdf(LINES, null, "RAVI1994", 1);
        assertThatThrownBy(() -> PdfDocumentReader.read(pdf, null))
                .isInstanceOf(PdfPasswordException.class)
                .hasMessage("PDF_PASSWORD_REQUIRED");
    }

    @Test
    void wrongPasswordIsRejectedWithoutEchoingIt() {
        byte[] pdf = PdfFixtures.pdf(LINES, null, "RAVI1994", 1);
        assertThatThrownBy(() -> PdfDocumentReader.read(pdf, "WRONG123"))
                .isInstanceOf(PdfPasswordException.class)
                .hasMessage("PDF_PASSWORD_WRONG")
                .satisfies(e -> assertThat(String.valueOf(e.getMessage())).doesNotContain("WRONG123"));
    }

    @Test
    void rightPasswordReadsTheText() throws Exception {
        byte[] pdf = PdfFixtures.pdf(LINES, null, "RAVI1994", 1);
        assertThat(PdfDocumentReader.read(pdf, "RAVI1994").text()).contains("Ravi Kumar");
    }

    @Test
    void threePagesAreRefused() {
        byte[] pdf = PdfFixtures.pdf(LINES, null, null, 3);
        assertThatThrownBy(() -> PdfDocumentReader.read(pdf, null))
                .isInstanceOf(UnsupportedDocumentException.class)
                .hasMessage("PDF_TOO_MANY_PAGES");
    }

    @Test
    void garbageIsUnsupported() {
        assertThatThrownBy(() -> PdfDocumentReader.read("%PDF-1.4 nope".getBytes(), null))
                .isInstanceOf(UnsupportedDocumentException.class)
                .hasMessage("UNSUPPORTED_FILE");
    }

    @Test
    void anImageDeclaringAHugeSizeIsRefusedWithoutDecoding() {
        byte[] pdf = PdfFixtures.pdfWithDeclaredImage(30000, 30000);
        assertThatThrownBy(() -> PdfDocumentReader.read(pdf, null))
                .isInstanceOf(UnsupportedDocumentException.class)
                .hasMessage("IMAGE_TOO_LARGE");
    }

    @Test
    void aJpegWhoseHeaderIsHugeButDictionarySmallIsRefused() {
        byte[] pdf = PdfFixtures.pdfWithLyingJpeg(30000, 30000);
        assertThatThrownBy(() -> PdfDocumentReader.read(pdf, null))
                .isInstanceOf(UnsupportedDocumentException.class)
                .hasMessage("IMAGE_TOO_LARGE");
    }

    @Test
    void aHugeSoftMaskIsRefused() {
        byte[] pdf = PdfFixtures.pdfWithHugeSoftMask(30000, 30000);
        assertThatThrownBy(() -> PdfDocumentReader.read(pdf, null))
                .isInstanceOf(UnsupportedDocumentException.class)
                .hasMessage("IMAGE_TOO_LARGE");
    }

    @Test
    void imagesOnDifferentPagesShareOneBudget() {
        byte[] pdf = PdfFixtures.pdfWithDeclaredImagesOnPages(6000, 6000, 2);
        assertThatThrownBy(() -> PdfDocumentReader.read(pdf, null))
                .isInstanceOf(UnsupportedDocumentException.class)
                .hasMessage("IMAGE_TOO_LARGE");
    }

    @Test
    void anImageWhoseSizeCannotBeReadIsSkippedAndTheTextStillReads() throws Exception {
        byte[] pdf = PdfFixtures.pdfWithTextAndJpxImage(LINES);
        PdfContent c = PdfDocumentReader.read(pdf, null);
        assertThat(c.text()).contains("Ravi Kumar");
        assertThat(c.embeddedImages()).isEmpty();
    }
}
