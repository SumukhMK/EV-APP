package com.evrental.scan;

import java.awt.image.BufferedImage;
import java.util.List;

/**
 * What the scan takes out of an uploaded PDF: its text layer and the images
 * embedded in it. Pages are never rendered; see {@link PdfDocumentReader}.
 */
public record PdfContent(String text, List<BufferedImage> embeddedImages) {
}
