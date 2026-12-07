package com.evrental.scan;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * Reads an uploaded e-Aadhaar PDF into text and images.
 *
 * <p>Everything stays in memory (no temp files: a rider's card must not touch
 * disk). Failures carry a code only; the password is never put in a message.
 *
 * <p>Pages are deliberately not rendered: rendering decodes images no pre-check
 * can reach (annotation appearances, patterns, Type3 glyphs), an unbounded
 * memory surface. An e-Aadhaar's QR is an embedded image and its number is in
 * the text layer, so the embedded images are all the scan needs.
 */
public final class PdfDocumentReader {

    /** An e-Aadhaar is one page, sometimes two; more is not an Aadhaar letter. */
    public static final int MAX_PAGES = 2;
    private static final int MAX_FORM_DEPTH = 3;

    /** Total pixels allowed across every embedded image of one PDF (one full-size image, however it is split). */
    private static final long MAX_TOTAL_PIXELS = ImageLoader.MAX_PIXELS;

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
            long[] total = new long[1];
            for (PDPage page : doc.getPages()) {
                collectImages(page.getResources(), images, 0, total);
            }
            return new PdfContent(text, List.copyOf(images));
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
                // Size first, mask included: a few bytes can claim 30000x30000 and exhaust the heap on decode.
                // An image whose real size cannot be read (JPEG 2000, damaged header) is skipped, not
                // fatal: the holder photo is often JPX and the text layer must still be read.
                PDImageXObject soft = img.getSoftMask();
                PDImageXObject mask = img.getMask();
                boolean ok = check(img, total);
                ok &= check(soft, total);
                ok &= check(mask, total);
                if (ok) {
                    out.add(img.getImage());
                }
            } else if (x instanceof PDFormXObject form && depth < MAX_FORM_DEPTH) {
                collectImages(form.getResources(), out, depth + 1, total);
            }
        }
    }

    /**
     * Refuses an image whose declared or real size would not fit and counts it towards the
     * document total. Returns false when the real size cannot be established, so the caller skips it.
     */
    private static boolean check(PDImageXObject img, long[] total) throws UnsupportedDocumentException {
        if (img == null) {
            return true;
        }
        long w = img.getWidth();
        long h = img.getHeight();
        if (endsWithImageCodec(img)) {
            // JPEG and JPEG 2000 decode at the size in the stream header, whatever the dictionary says.
            int[] real = headerSize(img);
            if (real == null) {
                return false;
            }
            w = Math.max(w, real[0]);
            h = Math.max(h, real[1]);
        }
        long px = w * h;
        total[0] += px;
        if (w <= 0 || h <= 0 || px > ImageLoader.MAX_PIXELS || total[0] > MAX_TOTAL_PIXELS) {
            throw new UnsupportedDocumentException(UnsupportedDocumentException.IMAGE_TOO_LARGE);
        }
        return true;
    }

    private static boolean endsWithImageCodec(PDImageXObject img) {
        List<COSName> filters = img.getStream().getFilters();
        if (filters == null || filters.isEmpty()) {
            return false;
        }
        COSName last = filters.get(filters.size() - 1);
        return COSName.DCT_DECODE.equals(last) || COSName.JPX_DECODE.equals(last);
    }

    /** Width and height from the still-encoded stream header; no pixels are allocated. */
    private static int[] headerSize(PDImageXObject img) {
        try (InputStream raw = img.getStream().createInputStream(
                        List.of(COSName.DCT_DECODE.getName(), COSName.JPX_DECODE.getName()));
                ImageInputStream in = new MemoryCacheImageInputStream(raw)) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                return new int[] {reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
