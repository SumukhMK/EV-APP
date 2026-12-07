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

    private static boolean black(BufferedImage img, int x, int y) {
        return (img.getRGB(x, y) & 0xFFFFFF) == 0;
    }

    @Test
    void blacksOutFirstTwoGroupsOnly() {
        BufferedImage in = white();
        BufferedImage out = AadhaarMasker.mask(in, page("2345", "6789", "0124"), Optional.empty()).orElseThrow();

        assertThat(black(out, 90, 115)).isTrue();
        assertThat(black(out, 190, 115)).isTrue();
        assertThat(black(out, W1.x - 3, W1.y - 3)).isTrue();   // padding
        assertThat(black(out, 290, 115)).isFalse();
        assertThat(out.getType()).isEqualTo(BufferedImage.TYPE_INT_RGB);
    }

    @Test
    void doesNotModifyTheCallersImage() {
        BufferedImage in = white();
        AadhaarMasker.mask(in, page("2345", "6789", "0124"), Optional.empty()).orElseThrow();
        assertThat(black(in, 90, 115)).isFalse();
    }

    @Test
    void emptyWhenNoValidNumber() {
        assertThat(AadhaarMasker.mask(white(), page("2345", "6789", "0125"), Optional.empty())).isEmpty();
        assertThat(AadhaarMasker.mask(white(), OcrPage.empty(), Optional.empty())).isEmpty();
    }

    @Test
    void numberSplitAcrossLinesIsNotMatched() {
        OcrPage p = new OcrPage(List.of(new OcrWord("2345", 90, W1, 0), new OcrWord("6789", 90, W2, 0),
                new OcrWord("0124", 90, W3, 1)));
        assertThat(AadhaarMasker.mask(white(), p, Optional.empty())).isEmpty();
    }

    @Test
    void oldQrIsPaintedWithPadding() {
        Rectangle qr = new Rectangle(100, 180, 100, 100);
        BufferedImage out = AadhaarMasker.mask(white(), page("2345", "6789", "0124"), Optional.of(qr))
                .orElseThrow();

        assertThat(black(out, 150, 230)).isTrue();
        // just outside the raw region, inside the 15% padding
        assertThat(black(out, 100 - 10, 230)).isTrue();
        assertThat(black(out, 150, 180 + 100 + 10)).isTrue();
        // beyond the padding
        assertThat(black(out, 100 - 20, 230)).isFalse();
    }

    @Test
    void regionsPastTheEdgeAreClamped() {
        Rectangle qr = new Rectangle(350, 250, 100, 100);
        BufferedImage out = AadhaarMasker.mask(white(), page("2345", "6789", "0124"), Optional.of(qr))
                .orElseThrow();
        assertThat(black(out, 399, 299)).isTrue();
    }
}
