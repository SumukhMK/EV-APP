package com.evrental.scan.ocr;

import java.awt.image.BufferedImage;

/** Reads printed text from an image. Swappable so a stronger engine can replace Tesseract. */
public interface OcrEngine {

    /** Whether this deployment can read text at all. */
    boolean enabled();

    /** Never returns null; an engine that cannot read returns an empty page. */
    OcrPage read(BufferedImage img, OcrMode mode) throws OcrBusyException;
}
