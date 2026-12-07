package com.evrental.scan.ocr;

import java.awt.Rectangle;

/**
 * One recognised word.
 *
 * @param conf Tesseract's 0-100 confidence
 * @param line index of the text line it belongs to, in reading order
 */
public record OcrWord(String text, int conf, Rectangle box, int line) {

    /** No text: it is document content (C25). */
    @Override
    public String toString() {
        return "OcrWord[conf=" + conf + ", line=" + line + "]";
    }
}
