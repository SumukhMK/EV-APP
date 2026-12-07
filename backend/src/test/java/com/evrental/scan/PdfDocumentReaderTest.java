package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.security.KeyPair;
import java.util.List;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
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

    @Test
    void aJpegThatIsNotTheLastFilterIsSkippedWithoutDecoding() throws Exception {
        // PDFBox would run DCT at the header's 30000x30000; the header check only reaches a last-position DCT.
        COSArray chain = new COSArray(List.of(COSName.DCT_DECODE, COSName.FLATE_DECODE));
        byte[] pdf = PdfFixtures.pdfWithTextAndRawImage(LINES, chain, PdfFixtures.lyingJpeg(30000, 30000),
                10, 10, null);
        PdfContent c = PdfDocumentReader.read(pdf, null);
        assertThat(c.text()).contains("Ravi Kumar");
        assertThat(c.embeddedImages()).isEmpty();
    }

    @Test
    void aJpegBehindFlateIsStillHeaderChecked() {
        COSArray chain = new COSArray(List.of(COSName.FLATE_DECODE, COSName.DCT_DECODE));
        byte[] raw = PdfFixtures.deflate(PdfFixtures.lyingJpeg(30000, 30000));
        byte[] pdf = PdfFixtures.pdfWithTextAndRawImage(LINES, chain, raw, 10, 10, null);
        assertThatThrownBy(() -> PdfDocumentReader.read(pdf, null))
                .isInstanceOf(UnsupportedDocumentException.class)
                .hasMessage("IMAGE_TOO_LARGE");
    }

    @Test
    void aCcittImageSizedByDecodeParmsIsSkipped() throws Exception {
        // CCITT decodes Columns x Rows from DecodeParms, not the dictionary's 10x10.
        COSDictionary parms = new COSDictionary();
        parms.setInt(COSName.COLUMNS, 40_000);
        parms.setInt(COSName.ROWS, 40_000);
        parms.setInt(COSName.K, -1);
        byte[] pdf = PdfFixtures.pdfWithTextAndRawImage(LINES, COSName.CCITTFAX_DECODE, new byte[] {0, 0, 0, 0},
                10, 10, parms);
        PdfContent c = PdfDocumentReader.read(pdf, null);
        assertThat(c.text()).contains("Ravi Kumar");
        assertThat(c.embeddedImages()).isEmpty();
    }

    @Test
    void aFlatePredictorWiderThanTheImageIsSkipped() throws Exception {
        // The predictor allocates a row of Columns x Colors x BitsPerComponent before reading any data.
        COSDictionary parms = new COSDictionary();
        parms.setInt(COSName.PREDICTOR, 12);
        parms.setInt(COSName.COLUMNS, 50_000_000);
        parms.setInt(COSName.COLORS, 3);
        byte[] raw = PdfFixtures.deflate(new byte[10 * 31]);
        byte[] pdf = PdfFixtures.pdfWithTextAndRawImage(LINES, COSName.FLATE_DECODE, raw, 10, 10, parms);
        PdfContent c = PdfDocumentReader.read(pdf, null);
        assertThat(c.text()).contains("Ravi Kumar");
        assertThat(c.embeddedImages()).isEmpty();
    }

    @Test
    void aFlateImageWithACorruptBodyDoesNotRejectThePdf() throws Exception {
        // PDFBox tolerates a broken zlib stream (warns, pads the raster), so this image may come back
        // blank; what matters is that the text is still read and nothing is thrown.
        byte[] garbage = "this is not a zlib stream at all, just bytes".getBytes();
        byte[] pdf = PdfFixtures.pdfWithTextAndRawImage(LINES, COSName.FLATE_DECODE, garbage, 10, 10, null);
        PdfContent c = PdfDocumentReader.read(pdf, null);
        assertThat(c.text()).contains("Ravi Kumar");
        assertThat(c.embeddedImages()).hasSizeLessThanOrEqualTo(1);
    }

    @Test
    void anImageWithAMalformedColourSpaceIsSkippedAndTheTextStillReads() throws Exception {
        byte[] raw = PdfFixtures.deflate(new byte[10 * 10 * 3]);
        byte[] pdf = PdfFixtures.pdfWithTextAndRawImage(LINES, COSName.FLATE_DECODE, raw, 10, 10, null,
                COSName.getPDFName("NoSuchSpace"));
        PdfContent c = PdfDocumentReader.read(pdf, null);
        assertThat(c.text()).contains("Ravi Kumar");
        assertThat(c.embeddedImages()).isEmpty();
    }

    @Test
    void aPdfOverThreeMegabytesIsRefusedBeforeParsing() {
        byte[] big = new byte[3 * 1024 * 1024 + 1];
        System.arraycopy("%PDF-1.4\n".getBytes(), 0, big, 0, 9);
        assertThatThrownBy(() -> PdfDocumentReader.read(big, null))
                .isInstanceOf(UnsupportedDocumentException.class)
                .hasMessage("PDF_TOO_LARGE");
    }
}
