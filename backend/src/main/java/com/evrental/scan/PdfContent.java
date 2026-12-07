package com.evrental.scan;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.function.Supplier;

/**
 * What the scan takes out of an uploaded PDF.
 *
 * <p>{@code renderedPages} is a supplier because rendering at 300 DPI is the
 * expensive step and is only needed when no embedded image held a QR code.
 * The supplier re-opens the PDF on demand, so no document stays open after
 * {@link PdfDocumentReader#read} returns.
 */
public record PdfContent(
        String text,
        List<BufferedImage> embeddedImages,
        Supplier<List<BufferedImage>> renderedPages) {
}
