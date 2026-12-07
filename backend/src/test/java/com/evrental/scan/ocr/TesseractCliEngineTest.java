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
        assertThat(b.x).isBetween(original.x - 1, original.x + 1);
        assertThat(b.y).isBetween(original.y - 1, original.y + 1);
        assertThat(b.width).isBetween(original.width - 2, original.width + 2);
        assertThat(b.height).isBetween(original.height - 2, original.height + 2);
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
