package com.evrental.scan.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

class TesseractCliEngineTest {

    @Test
    void noEngineIsDisabledAndReadsNothing() {
        NoOcrEngine engine = new NoOcrEngine();
        assertThat(engine.enabled()).isFalse();
        assertThat(engine.read(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), OcrMode.CARD).words())
                .isEmpty();
    }

    @Test
    void upscaleIsBoundedForAThinStrip() throws Exception {
        BufferedImage strip = new BufferedImage(3000, 30, BufferedImage.TYPE_INT_RGB);
        BufferedImage out = javax.imageio.ImageIO.read(
                new java.io.ByteArrayInputStream(TesseractCliEngine.prepare(strip)));
        assertThat(out.getWidth()).isLessThanOrEqualTo(com.evrental.scan.ImageLoader.MAX_EDGE);
        assertThat(out.getHeight()).isLessThanOrEqualTo(com.evrental.scan.ImageLoader.MAX_EDGE);
    }

    @Test
    void boxesAreMappedBackToTheCallersImage() {
        // A 700x140 card is upscaled to 5000x1000 before OCR (x7.14, capped by MAX_EDGE).
        BufferedImage img = new BufferedImage(700, 140, BufferedImage.TYPE_INT_RGB);
        int[] size = TesseractCliEngine.preparedSize(img);
        assertThat(size[1]).isGreaterThan(img.getHeight());
        double sx = (double) size[0] / img.getWidth();
        java.awt.Rectangle original = new java.awt.Rectangle(100, 40, 120, 30);
        java.awt.Rectangle prepared = new java.awt.Rectangle((int) (original.x * sx),
                (int) (original.y * sx), (int) (original.width * sx), (int) (original.height * sx));
        OcrPage page = new OcrPage(java.util.List.of(new OcrWord("1234", 90, prepared, 0)));

        OcrPage mapped = TesseractCliEngine.toSourceCoordinates(page, size[0], size[1],
                img.getWidth(), img.getHeight());

        java.awt.Rectangle b = mapped.words().get(0).box();
        assertThat(b.contains(original)).isTrue();
        assertThat(b.width).isLessThanOrEqualTo(original.width + 3);
        assertThat(b.height).isLessThanOrEqualTo(original.height + 3);
    }

    @Test
    void boxMappingHandlesDifferentHorizontalAndVerticalScales() {
        // prepared 1000x500 for a 400x100 source: sx 0.4, sy 0.2
        OcrPage page = new OcrPage(java.util.List.of(
                new OcrWord("1234", 90, new java.awt.Rectangle(251, 103, 202, 51), 0)));

        java.awt.Rectangle b = TesseractCliEngine.toSourceCoordinates(page, 1000, 500, 400, 100)
                .words().get(0).box();

        // exact source box is x 100.4..181.2, y 20.6..30.8; rounding must be outward
        assertThat(b.contains(new java.awt.geom.Rectangle2D.Double(100.4, 20.6, 80.8, 10.2))).isTrue();
        assertThat(b.x).isEqualTo(100);
        assertThat(b.y).isEqualTo(20);
        assertThat(b.width).isEqualTo(82);
        assertThat(b.height).isEqualTo(11);
    }

    @Test
    void readsPrintedDate() {
        assumeTrue(TesseractCliEngine.available(), "tesseract is not installed");
        BufferedImage img = new BufferedImage(700, 140, BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 700, 140);
        g.setColor(Color.BLACK);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 48));
        g.drawString("DOB: 15/03/1994", 30, 85);
        g.dispose();

        OcrPage page = new TesseractCliEngine().read(img, OcrMode.CARD);

        assertThat(page.lines()).anyMatch(l -> l.contains("15/03/1994"));
    }
}
