package com.evrental.scan.ocr;

import java.awt.image.BufferedImage;

/** The default: this deployment reads QR codes and PDF text only. */
public class NoOcrEngine implements OcrEngine {

    @Override
    public boolean enabled() {
        return false;
    }

    @Override
    public OcrPage read(BufferedImage img, OcrMode mode) {
        return OcrPage.empty();
    }
}
