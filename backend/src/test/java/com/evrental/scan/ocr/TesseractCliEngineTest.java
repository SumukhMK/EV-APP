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
