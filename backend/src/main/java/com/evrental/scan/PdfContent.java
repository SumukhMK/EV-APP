package com.evrental.scan;

import java.awt.image.BufferedImage;
import java.util.List;

/**
 * What the scan takes out of an uploaded PDF: its text layer and the images
 * embedded in it. Pages are never rendered; see {@link PdfDocumentReader}.
 */
public record PdfContent(String text, List<BufferedImage> embeddedImages) {

    /** Sizes only: the text is the e-Aadhaar's (C25). */
    @Override
    public String toString() {
        return "PdfContent[text=" + (text == null ? 0 : text.length()) + " chars, embeddedImages="
                + (embeddedImages == null ? 0 : embeddedImages.size()) + "]";
    }
}
