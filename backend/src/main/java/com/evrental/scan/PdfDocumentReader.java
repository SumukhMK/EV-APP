package com.evrental.scan;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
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
                collectImages(page.getResources(), images, 0);
            }
            String pw = password;
            return new PdfContent(text, List.copyOf(images), () -> render(bytes, pw));
        } catch (IOException e) {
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

    private static void collectImages(PDResources res, List<BufferedImage> out, int depth) throws IOException {
        if (res == null) {
            return;
        }
        for (var name : res.getXObjectNames()) {
            PDXObject x = res.getXObject(name);
            if (x instanceof PDImageXObject img) {
                out.add(img.getImage());
            } else if (x instanceof PDFormXObject form && depth < MAX_FORM_DEPTH) {
                collectImages(form.getResources(), out, depth + 1);
            }
        }
    }

    private static List<BufferedImage> render(byte[] bytes, String password) {
        try (PDDocument doc = open(bytes, password)) {
            PDFRenderer renderer = new PDFRenderer(doc);
            List<BufferedImage> pages = new ArrayList<>();
            for (int i = 0; i < doc.getNumberOfPages(); i++) {
                pages.add(renderer.renderImageWithDPI(i, RENDER_DPI, ImageType.RGB));
            }
            return pages;
        } catch (IOException | PdfPasswordException | UnsupportedDocumentException e) {
            return List.of();
        }
    }
}
