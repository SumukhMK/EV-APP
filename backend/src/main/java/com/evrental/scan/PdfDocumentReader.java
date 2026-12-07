package com.evrental.scan;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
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

    /** Real e-Aadhaar PDFs are a few hundred KB; 3 MB leaves room and bounds the parse. */
    public static final int MAX_PDF_BYTES = 3 * 1024 * 1024;

    /**
     * Filters whose output size follows from the image dictionary's /Width and /Height. Codecs that
     * size themselves from their own header or DecodeParms (CCITT Columns/Rows, JBIG2, JPX) are not
     * here: their decode is unbounded by anything checked. Abbreviated names are inline-image only
     * and are not accepted.
     */
    private static final Set<COSName> PASS_THROUGH_FILTERS = Set.of(COSName.FLATE_DECODE, COSName.LZW_DECODE,
            COSName.ASCII85_DECODE, COSName.ASCII_HEX_DECODE, COSName.RUN_LENGTH_DECODE);

    /** Total pixels allowed across every embedded image of one PDF (one full-size image, however it is split). */
    private static final long MAX_TOTAL_PIXELS = ImageLoader.MAX_PIXELS;

    static {
        // ImageIO's disk cache would spool a JPEG inside the PDF to the temp dir.
        ImageIO.setUseCache(false);
    }

    private PdfDocumentReader() {}

    public static PdfContent read(byte[] bytes, String password)
            throws PdfPasswordException, UnsupportedDocumentException {
        if (bytes.length > MAX_PDF_BYTES) {
            throw new UnsupportedDocumentException(UnsupportedDocumentException.PDF_TOO_LARGE);
        }
        try (PDDocument doc = open(bytes, password)) {
            if (doc.getNumberOfPages() > MAX_PAGES) {
                throw new UnsupportedDocumentException(UnsupportedDocumentException.PDF_TOO_MANY_PAGES);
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
            PDXObject x;
            try {
                x = res.getXObject(name);
            } catch (IOException | RuntimeException e) {
                continue; // one malformed entry does not hide the rest of the document
            }
            if (x instanceof PDImageXObject img) {
                addImage(img, out, total);
            } else if (x instanceof PDFormXObject form && depth < MAX_FORM_DEPTH) {
                collectImages(form.getResources(), out, depth + 1, total);
            }
        }
    }

    /**
     * Decodes one image if its size, mask included, is known and fits. A few bytes can claim
     * 30000x30000 and exhaust the heap on decode, so size comes first. An image that cannot be
     * sized or decoded is skipped, not fatal: the holder photo is often JPX and the text layer
     * must still be read. Only a provably oversized image rejects the document.
     */
    private static void addImage(PDImageXObject img, List<BufferedImage> out, long[] total)
            throws UnsupportedDocumentException {
        PDImageXObject soft;
        PDImageXObject mask;
        try {
            soft = img.getSoftMask();
            mask = img.getMask();
        } catch (IOException | RuntimeException e) {
            return;
        }
        boolean ok = check(img, total);
        ok &= check(soft, total);
        ok &= check(mask, total);
        if (!ok) {
            return;
        }
        try {
            out.add(img.getImage());
        } catch (IOException | RuntimeException e) {
            // corrupt body or malformed entry: skip this image only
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
        COSStream stream = img.getCOSObject();
        List<COSName> filters = filters(stream);
        if (filters == null || !boundedPredictors(stream, img.getWidth())) {
            return false;
        }
        long w = img.getWidth();
        long h = img.getHeight();
        if (!filters.isEmpty() && COSName.DCT_DECODE.equals(filters.get(filters.size() - 1))) {
            // JPEG decodes at the size in its own header, whatever the dictionary says.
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

    /**
     * The filter chain if every filter is a pass-through, optionally followed by one DCTDecode as
     * the last filter; null otherwise. DCT anywhere else would decode at its header's size before
     * any check could read that header.
     */
    private static List<COSName> filters(COSStream stream) {
        COSBase f = stream.getDictionaryObject(COSName.FILTER);
        List<COSName> chain = new ArrayList<>();
        if (f instanceof COSName n) {
            chain.add(n);
        } else if (f instanceof COSArray arr) {
            for (int i = 0; i < arr.size(); i++) {
                if (!(arr.getObject(i) instanceof COSName n)) {
                    return null;
                }
                chain.add(n);
            }
        } else if (f != null) {
            return null;
        }
        for (int i = 0; i < chain.size(); i++) {
            COSName n = chain.get(i);
            boolean lastDct = i == chain.size() - 1 && COSName.DCT_DECODE.equals(n);
            if (!lastDct && !PASS_THROUGH_FILTERS.contains(n)) {
                return null;
            }
        }
        return chain;
    }

    /**
     * Flate and LZW predictors allocate a row of Columns x Colors x BitsPerComponent before
     * reading any data, so a row wider than the image itself is refused.
     */
    private static boolean boundedPredictors(COSStream stream, int width) {
        COSBase p = stream.getDictionaryObject(COSName.DECODE_PARMS);
        if (p instanceof COSArray arr) {
            for (int i = 0; i < arr.size(); i++) {
                if (arr.getObject(i) instanceof COSDictionary d && !boundedPredictor(d, width)) {
                    return false;
                }
            }
            return true;
        }
        return !(p instanceof COSDictionary d) || boundedPredictor(d, width);
    }

    private static boolean boundedPredictor(COSDictionary d, int width) {
        if (d.getInt(COSName.PREDICTOR, 1) <= 1) {
            return true;
        }
        int columns = d.getInt(COSName.COLUMNS, 1);
        int colors = d.getInt(COSName.COLORS, 1);
        int bits = d.getInt(COSName.BITS_PER_COMPONENT, 8);
        return columns >= 1 && columns <= width && colors >= 1 && colors <= 4 && bits >= 1 && bits <= 16;
    }

    /** Width and height from the still-encoded JPEG header; no pixels are allocated. */
    private static int[] headerSize(PDImageXObject img) {
        try (InputStream raw = img.getStream().createInputStream(List.of(COSName.DCT_DECODE.getName()));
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
