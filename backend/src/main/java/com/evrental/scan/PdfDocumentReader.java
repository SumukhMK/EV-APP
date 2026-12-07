package com.evrental.scan;

import java.awt.image.BufferedImage;
import java.io.IOException;
import javax.imageio.ImageIO;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * Reads an uploaded e-Aadhaar PDF into text and images.
 *
 * <p>Everything stays in memory (no temp files: a rider's card must not touch
 * disk). Failures carry a code only; the password is never put in a message.
 */
public final class PdfDocumentReader {

    /** An e-Aadhaar is one page, sometimes two; more is not an Aadhaar letter. */
    public static final int MAX_PAGES = 2;
    /** High enough for a dense Secure QR to survive rasterising. */
    public static final float RENDER_DPI = 300f;

    private static final int MAX_FORM_DEPTH = 3;

    /** Total pixels allowed across every embedded image of one PDF (two full-size images). */
    private static final long MAX_TOTAL_PIXELS = 2 * ImageLoader.MAX_PIXELS;
    /** Never render below this; a page too large for it is skipped. */
    private static final float MIN_RENDER_DPI = 72f;

    static {
        // ImageIO's disk cache would spool a JPEG inside the PDF to the temp dir.
        ImageIO.setUseCache(false);
    }

    private PdfDocumentReader() {}

    public static PdfContent read(byte[] bytes, String password)
            throws PdfPasswordException, UnsupportedDocumentException {
        try (PDDocument doc = open(bytes, password)) {
            if (doc.getNumberOfPages() > MAX_PAGES) {
                throw new UnsupportedDocumentException("PDF_TOO_MANY_PAGES");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            String text = stripper.getText(doc);
            List<BufferedImage> images = new ArrayList<>();
            for (PDPage page : doc.getPages()) {
                collectImages(page.getResources(), images, 0, new long[1]);
            }
            String pw = password;
            return new PdfContent(text, List.copyOf(images), () -> render(bytes, pw));
        } catch (IOException | RuntimeException e) {
            throw new UnsupportedDocumentException(UnsupportedDocumentException.UNSUPPORTED_FILE);
        }
    }

    private static PDDocument open(byte[] bytes, String password)
            throws PdfPasswordException, UnsupportedDocumentException {
        try {
            return Loader.loadPDF(new RandomAccessReadBuffer(bytes), password == null ? "" : password,
                    null, null, IOUtils.createMemoryOnlyStreamCache());
        } catch (InvalidPasswordException e) {
            throw new PdfPasswordException(password == null
                    ? PdfPasswordException.PDF_PASSWORD_REQUIRED
                    : PdfPasswordException.PDF_PASSWORD_WRONG);
        } catch (IOException | RuntimeException e) {
            throw new UnsupportedDocumentException(UnsupportedDocumentException.UNSUPPORTED_FILE);
        }
    }

    private static void collectImages(PDResources res, List<BufferedImage> out, int depth, long[] total)
            throws IOException, UnsupportedDocumentException {
        if (res == null) {
            return;
        }
        for (var name : res.getXObjectNames()) {
            PDXObject x = res.getXObject(name);
            if (x instanceof PDImageXObject img) {
                // Declared size first: a few bytes can claim 30000x30000 and exhaust the heap on decode.
                long px = (long) img.getWidth() * img.getHeight();
                total[0] += px;
                if (img.getWidth() <= 0 || img.getHeight() <= 0
                        || px > ImageLoader.MAX_PIXELS || total[0] > MAX_TOTAL_PIXELS) {
                    throw new UnsupportedDocumentException(UnsupportedDocumentException.IMAGE_TOO_LARGE);
                }
                out.add(img.getImage());
            } else if (x instanceof PDFormXObject form && depth < MAX_FORM_DEPTH) {
                collectImages(form.getResources(), out, depth + 1, total);
            }
        }
    }

    private static List<BufferedImage> render(byte[] bytes, String password) {
        try (PDDocument doc = open(bytes, password)) {
            PDFRenderer renderer = new PDFRenderer(doc);
            List<BufferedImage> pages = new ArrayList<>();
            for (int i = 0; i < doc.getNumberOfPages(); i++) {
                PDRectangle box = doc.getPage(i).getMediaBox();
                double areaPt = (double) box.getWidth() * box.getHeight();
                if (areaPt <= 0) {
                    continue;
                }
                // A crafted MediaBox at 300 DPI can be tens of thousands of pixels a side:
                // lower the DPI until the page fits the pixel cap, skip it if that is too coarse.
                double fit = Math.sqrt(ImageLoader.MAX_PIXELS / areaPt) * 72.0;
                float dpi = (float) Math.min(RENDER_DPI, fit);
                if (dpi < MIN_RENDER_DPI) {
                    continue;
                }
                pages.add(renderer.renderImageWithDPI(i, dpi, ImageType.RGB));
            }
            return pages;
        } catch (IOException | RuntimeException | PdfPasswordException | UnsupportedDocumentException e) {
            return List.of();
        }
    }
}
