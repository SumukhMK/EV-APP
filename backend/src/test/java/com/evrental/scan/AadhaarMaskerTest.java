package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;

import com.evrental.scan.ocr.OcrPage;
import com.evrental.scan.ocr.OcrWord;
import java.awt.Color;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AadhaarMaskerTest {

    private static final Rectangle W1 = new Rectangle(50, 100, 80, 30);
    private static final Rectangle W2 = new Rectangle(150, 100, 80, 30);
    private static final Rectangle W3 = new Rectangle(250, 100, 80, 30);

    private static BufferedImage white() {
        BufferedImage img = new BufferedImage(400, 300, BufferedImage.TYPE_INT_ARGB);
        var g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 400, 300);
        g.dispose();
        return img;
    }

    private static OcrPage page(String a, String b, String c) {
        return new OcrPage(List.of(new OcrWord(a, 90, W1, 0), new OcrWord(b, 90, W2, 0),
                new OcrWord(c, 90, W3, 0)));
    }

    /** Masks with no last 4 digits known from elsewhere. */
    private static Optional<BufferedImage> mask(BufferedImage img, OcrPage page, Optional<Rectangle> qr) {
        return AadhaarMasker.mask(img, page, qr, Optional.empty());
    }

    private static boolean black(BufferedImage img, int x, int y) {
        return (img.getRGB(x, y) & 0xFFFFFF) == 0;
    }

    @Test
    void blacksOutFirstTwoGroupsOnly() {
        BufferedImage in = white();
        BufferedImage out = mask(in, page("2345", "6789", "0124"), Optional.empty()).orElseThrow();

        assertThat(black(out, 90, 115)).isTrue();
        assertThat(black(out, 190, 115)).isTrue();
        assertThat(black(out, W1.x - 3, W1.y - 3)).isTrue();   // padding
        assertThat(black(out, 290, 115)).isFalse();
        assertThat(out.getType()).isEqualTo(BufferedImage.TYPE_INT_RGB);
    }

    @Test
    void doesNotModifyTheCallersImage() {
        BufferedImage in = white();
        mask(in, page("2345", "6789", "0124"), Optional.empty()).orElseThrow();
        assertThat(black(in, 90, 115)).isFalse();
    }

    @Test
    void emptyWhenNoValidNumber() {
        assertThat(mask(white(), page("2345", "6789", "0125"), Optional.empty())).isEmpty();
        assertThat(mask(white(), OcrPage.empty(), Optional.empty())).isEmpty();
    }

    @Test
    void numberSplitAcrossLinesIsNotMatched() {
        OcrPage p = new OcrPage(List.of(new OcrWord("2345", 90, W1, 0), new OcrWord("6789", 90, W2, 0),
                new OcrWord("0124", 90, W3, 1)));
        assertThat(mask(white(), p, Optional.empty())).isEmpty();
    }

    @Test
    void oldQrIsPaintedWithPadding() {
        Rectangle qr = new Rectangle(100, 180, 100, 100);
        BufferedImage out = mask(white(), page("2345", "6789", "0124"), Optional.of(qr))
                .orElseThrow();

        assertThat(black(out, 150, 230)).isTrue();
        // just outside the raw region, inside the 15% padding
        assertThat(black(out, 100 - 10, 230)).isTrue();
        assertThat(black(out, 150, 180 + 100 + 10)).isTrue();
        // beyond the padding (40 px, more than 15% of 100)
        assertThat(black(out, 100 - 45, 230)).isFalse();
    }

    @Test
    void regionsPastTheEdgeAreClamped() {
        Rectangle qr = new Rectangle(350, 250, 100, 100);
        BufferedImage out = mask(white(), page("2345", "6789", "0124"), Optional.of(qr))
                .orElseThrow();
        assertThat(black(out, 399, 299)).isTrue();
    }

    private static List<OcrWord> row(int line, int y, String a, String b, String c) {
        return List.of(new OcrWord(a, 90, new Rectangle(50, y, 80, 30), line),
                new OcrWord(b, 90, new Rectangle(150, y, 80, 30), line),
                new OcrWord(c, 90, new Rectangle(250, y, 80, 30), line));
    }

    private static OcrPage rows(List<OcrWord> first, List<OcrWord> second) {
        List<OcrWord> all = new java.util.ArrayList<>(first);
        all.addAll(second);
        return new OcrPage(all);
    }

    @Test
    void masksEveryValidCopy() {
        OcrPage p = rows(row(0, 20, "2345", "6789", "0124"), row(1, 200, "2345", "6789", "0124"));
        BufferedImage out = mask(white(), p, Optional.empty()).orElseThrow();
        for (int y : new int[] {35, 215}) {
            assertThat(black(out, 90, y)).isTrue();
            assertThat(black(out, 190, y)).isTrue();
            assertThat(black(out, 290, y)).isFalse();
        }
    }

    @Test
    void masksAMisreadSecondCopy() {
        OcrPage p = rows(row(0, 20, "2345", "6789", "0124"), row(1, 200, "2345", "6789", "0125"));
        BufferedImage out = mask(white(), p, Optional.empty()).orElseThrow();
        assertThat(black(out, 90, 215)).isTrue();
        assertThat(black(out, 190, 215)).isTrue();
    }

    @Test
    void masksACopyWithStuckPunctuationOrAMisreadDigit() {
        OcrPage p = rows(row(0, 20, "2345", "6789", "0124"), row(1, 200, "2345", "6789", "0124."));
        BufferedImage out = mask(white(), p, Optional.empty()).orElseThrow();
        assertThat(black(out, 90, 215)).isTrue();

        OcrPage q = rows(row(0, 20, "2345", "6789", "0124"), row(1, 200, "Z345", "6l89", "O124"));
        BufferedImage out2 = mask(white(), q, Optional.empty()).orElseThrow();
        assertThat(black(out2, 90, 215)).isTrue();
    }

    @Test
    void punctuatedValidCopyCountsAsValid() {
        OcrPage p = new OcrPage(row(0, 20, "2345", "6789", "0124."));
        assertThat(mask(white(), p, Optional.empty())).isPresent();
    }

    @Test
    void aMisreadCopyAloneDoesNotQualify() {
        assertThat(mask(white(), new OcrPage(row(0, 20, "2345", "6789", "0125")),
                Optional.empty())).isEmpty();
    }

    private static OcrPage line(int ln, int y, String... texts) {
        List<OcrWord> ws = new java.util.ArrayList<>();
        for (int k = 0; k < texts.length; k++) {
            ws.add(new OcrWord(texts[k], 90, new Rectangle(20 + k * 90, y, 80, 30), ln));
        }
        return new OcrPage(ws);
    }

    private static OcrPage join(OcrPage a, OcrPage b) {
        List<OcrWord> all = new java.util.ArrayList<>(a.words());
        all.addAll(b.words());
        return new OcrPage(all);
    }

    @Test
    void strayDigitsBeforeTheNumberDoNotHideIt() {
        OcrPage p = line(0, 20, "1990", "2345", "6789", "0124");
        BufferedImage out = mask(white(), p, Optional.empty()).orElseThrow();
        assertThat(black(out, 20 + 90 + 40, 35)).isTrue();      // 2345
        assertThat(black(out, 20 + 180 + 40, 35)).isTrue();     // 6789
        assertThat(black(out, 20 + 270 + 40, 35)).isFalse();    // 0124 stays
    }

    @Test
    void strayDigitsBeforeASecondCopyDoNotHideIt() {
        OcrPage p = join(line(0, 20, "1990", "2345", "6789", "0124"), line(1, 200, "2345", "6789", "0124"));
        BufferedImage out = mask(white(), p, Optional.empty()).orElseThrow();
        assertThat(black(out, 20 + 90 + 40, 35)).isTrue();
        assertThat(black(out, 20 + 180 + 40, 35)).isTrue();
        assertThat(black(out, 60, 215)).isTrue();
        assertThat(black(out, 150, 215)).isTrue();
    }

    @Test
    void gluedSecondCopyIsMasked() {
        OcrPage p = join(line(0, 20, "2345", "6789", "0124"), line(1, 200, "234567890125"));
        BufferedImage out = mask(white(), p, Optional.empty()).orElseThrow();
        assertThat(black(out, 60, 215)).isTrue();
    }

    @Test
    void splitFourPlusEightCopyIsMasked() {
        OcrPage p = join(line(0, 20, "2345", "6789", "0124"), line(1, 200, "2345", "67890124"));
        BufferedImage out = mask(white(), p, Optional.empty()).orElseThrow();
        assertThat(black(out, 60, 215)).isTrue();
        assertThat(black(out, 150, 215)).isTrue();
        OcrPage q = join(line(0, 20, "2345", "6789", "0124"), line(1, 200, "23456789", "0124"));
        BufferedImage out2 = mask(white(), q, Optional.empty()).orElseThrow();
        assertThat(black(out2, 60, 215)).isTrue();
        assertThat(black(out2, 150, 215)).isTrue();
    }

    @Test
    void aCardWhoseOnlyCopyIsGluedIsStillMasked() {
        BufferedImage out = mask(white(), line(0, 20, "234567890124"), Optional.empty())
                .orElseThrow();
        assertThat(black(out, 60, 35)).isTrue();
        assertThat(mask(white(), line(0, 20, "234567890125"), Optional.empty())).isEmpty();
    }

    @Test
    void aTinyQrRegionStillGetsTheMinimumPadding() {
        Rectangle qr = new Rectangle(200, 150, 0, 0);
        BufferedImage out = mask(white(), page("2345", "6789", "0124"), Optional.of(qr)).orElseThrow();
        assertThat(black(out, 200, 150)).isTrue();
        assertThat(black(out, 200 - 39, 150 - 39)).isTrue();
        assertThat(black(out, 200 + 39, 150 + 39)).isTrue();
        assertThat(black(out, 200 - 45, 150)).isFalse();
    }

    @Test
    void aLowConfidenceNumberIsStillMasked() {
        OcrPage p = new OcrPage(List.of(new OcrWord("2345", 12, W1, 0), new OcrWord("6789", 20, W2, 0),
                new OcrWord("0124", 25, W3, 0)));
        BufferedImage out = mask(white(), p, Optional.empty()).orElseThrow();
        assertThat(black(out, 90, 115)).isTrue();
        assertThat(black(out, 190, 115)).isTrue();
        assertThat(black(out, 290, 115)).isFalse();
    }

    @Test
    void aFourPlusFourCopyIsMaskedOnceTheCardIsProven() {
        OcrPage p = join(line(0, 20, "2345", "6789", "0124"), line(1, 200, "2345", "6789"));
        BufferedImage out = mask(white(), p, Optional.empty()).orElseThrow();
        assertThat(black(out, 60, 215)).isTrue();
        assertThat(black(out, 150, 215)).isTrue();
        // The proven copy still shows its last 4 digits.
        assertThat(black(out, 20 + 180 + 40, 35)).isFalse();
    }

    @Test
    void aFourPlusFourPairAloneProvesNothing() {
        assertThat(mask(white(), line(0, 20, "2345", "6789"), Optional.empty())).isEmpty();
    }

    @Test
    void theProvingNumberMustEndInTheLast4TheScanRead() {
        OcrPage p = line(0, 20, "2345", "6789", "0124");
        assertThat(AadhaarMasker.mask(white(), p, Optional.empty(), Optional.of("0124"))).isPresent();
        assertThat(AadhaarMasker.mask(white(), p, Optional.empty(), Optional.of("9999"))).isEmpty();
        // A stray valid 4+8 pair elsewhere on the card does not prove it either.
        assertThat(AadhaarMasker.mask(white(), line(0, 20, "2345", "67890124"), Optional.empty(),
                Optional.of("5555"))).isEmpty();
        assertThat(AadhaarMasker.mask(white(), line(0, 20, "234567890124"), Optional.empty(),
                Optional.of("0124"))).isPresent();
    }
}
