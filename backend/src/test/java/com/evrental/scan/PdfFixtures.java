package com.evrental.scan;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/** Builds small PDFs for the e-Aadhaar reader tests. */
public final class PdfFixtures {

    private PdfFixtures() {
    }

    /** One text line per entry on the first page, an optional image below, an optional user password. */
    public static byte[] pdf(List<String> lines, BufferedImage image, String password, int pages) {
        try (PDDocument doc = new PDDocument()) {
            for (int p = 0; p < pages; p++) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    if (p == 0) {
                        cs.beginText();
                        cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        cs.setLeading(16);
                        cs.newLineAtOffset(50, 780);
                        for (String line : lines) {
                            cs.showText(line);
                            cs.newLine();
                        }
                        cs.endText();
                        if (image != null) {
                            PDImageXObject x = LosslessFactory.createFromImage(doc, image);
                            cs.drawImage(x, 50, 300, 300, 300);
                        }
                    }
                }
            }
            if (password != null) {
                StandardProtectionPolicy policy =
                        new StandardProtectionPolicy(password + "-owner", password, new AccessPermission());
                policy.setEncryptionKeyLength(128);
                doc.protect(policy);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** An image XObject whose dictionary declares {@code w x h} over a few real bytes; never decoded. */
    static byte[] pdfWithDeclaredImage(int w, int h) {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            PDImageXObject x = LosslessFactory.createFromImage(doc,
                    new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB));
            x.getCOSObject().setInt(org.apache.pdfbox.cos.COSName.WIDTH, w);
            x.getCOSObject().setInt(org.apache.pdfbox.cos.COSName.HEIGHT, h);
            page.setResources(new org.apache.pdfbox.pdmodel.PDResources());
            page.getResources().add(x);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A real 8x8 JPEG whose SOF0 header is patched to claim {@code w x h}. */
    static byte[] lyingJpeg(int w, int h) {
        byte[] jpeg = QrImages.jpeg(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB));
        for (int i = 0; i < jpeg.length - 9; i++) {
            if ((jpeg[i] & 0xFF) == 0xFF && (jpeg[i + 1] & 0xFF) == 0xC0) {
                jpeg[i + 5] = (byte) (h >> 8);
                jpeg[i + 6] = (byte) h;
                jpeg[i + 7] = (byte) (w >> 8);
                jpeg[i + 8] = (byte) w;
                break;
            }
        }
        return jpeg;
    }

    /** zlib-compressed bytes, as FlateDecode expects. */
    static byte[] deflate(byte[] data) {
        java.util.zip.Deflater d = new java.util.zip.Deflater();
        d.setInput(data);
        d.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        while (!d.finished()) {
            out.write(buf, 0, d.deflate(buf));
        }
        d.end();
        return out.toByteArray();
    }

    /**
     * Text plus one image XObject over {@code raw} bytes, tagged with {@code filter} (a name or an
     * array), declaring {@code w x h} RGB at 8 bits, with optional DecodeParms.
     */
    static byte[] pdfWithTextAndRawImage(List<String> lines, org.apache.pdfbox.cos.COSBase filter, byte[] raw,
            int w, int h, org.apache.pdfbox.cos.COSDictionary decodeParms) {
        return pdfWithTextAndRawImage(lines, filter, raw, w, h, decodeParms, null);
    }

    /** As above, with the image's /ColorSpace replaced by {@code colorSpace} when not null. */
    static byte[] pdfWithTextAndRawImage(List<String> lines, org.apache.pdfbox.cos.COSBase filter, byte[] raw,
            int w, int h, org.apache.pdfbox.cos.COSDictionary decodeParms, org.apache.pdfbox.cos.COSBase colorSpace) {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.setLeading(16);
                cs.newLineAtOffset(50, 780);
                for (String line : lines) {
                    cs.showText(line);
                    cs.newLine();
                }
                cs.endText();
            }
            PDImageXObject x = new PDImageXObject(doc, new java.io.ByteArrayInputStream(raw), filter, w, h, 8,
                    org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB.INSTANCE);
            if (decodeParms != null) {
                x.getCOSObject().setItem(org.apache.pdfbox.cos.COSName.DECODE_PARMS, decodeParms);
            }
            if (colorSpace != null) {
                x.getCOSObject().setItem(org.apache.pdfbox.cos.COSName.COLORSPACE, colorSpace);
            }
            page.setResources(new org.apache.pdfbox.pdmodel.PDResources());
            page.getResources().add(x);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A real small JPEG whose SOF0 header is patched to claim {@code w x h}; the dictionary says 10x10. */
    static byte[] pdfWithLyingJpeg(int w, int h) {
        byte[] jpeg = lyingJpeg(w, h);
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            PDImageXObject x = org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromByteArray(doc,
                    QrImages.jpeg(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB)));
            // Replace the stream bytes with the patched header, keep the small dictionary.
            try (java.io.OutputStream o = x.getCOSObject().createRawOutputStream()) {
                o.write(jpeg);
            }
            x.getCOSObject().setInt(org.apache.pdfbox.cos.COSName.WIDTH, 10);
            x.getCOSObject().setInt(org.apache.pdfbox.cos.COSName.HEIGHT, 10);
            page.setResources(new org.apache.pdfbox.pdmodel.PDResources());
            page.getResources().add(x);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A small image whose SMask declares {@code w x h}. */
    static byte[] pdfWithHugeSoftMask(int w, int h) {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            BufferedImage small = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
            PDImageXObject x = LosslessFactory.createFromImage(doc, small);
            PDImageXObject mask = LosslessFactory.createFromImage(doc, small);
            mask.getCOSObject().setInt(org.apache.pdfbox.cos.COSName.WIDTH, w);
            mask.getCOSObject().setInt(org.apache.pdfbox.cos.COSName.HEIGHT, h);
            x.getCOSObject().setItem(org.apache.pdfbox.cos.COSName.SMASK, mask);
            page.setResources(new org.apache.pdfbox.pdmodel.PDResources());
            page.getResources().add(x);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** One image declaring {@code w x h} on each of {@code pages} pages. */
    static byte[] pdfWithDeclaredImagesOnPages(int w, int h, int pages) {
        try (PDDocument doc = new PDDocument()) {
            for (int i = 0; i < pages; i++) {
                PDPage page = new PDPage(PDRectangle.A4);
                doc.addPage(page);
                PDImageXObject x = LosslessFactory.createFromImage(doc,
                        new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB));
                x.getCOSObject().setInt(org.apache.pdfbox.cos.COSName.WIDTH, w);
                x.getCOSObject().setInt(org.apache.pdfbox.cos.COSName.HEIGHT, h);
                page.setResources(new org.apache.pdfbox.pdmodel.PDResources());
                page.getResources().add(x);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Text plus an image tagged JPXDecode over bytes no reader can open. */
    static byte[] pdfWithTextAndJpxImage(List<String> lines) {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.setLeading(16);
                cs.newLineAtOffset(50, 780);
                for (String line : lines) {
                    cs.showText(line);
                    cs.newLine();
                }
                cs.endText();
            }
            PDImageXObject x = new PDImageXObject(doc,
                    new java.io.ByteArrayInputStream(new byte[] {1, 2, 3, 4}),
                    org.apache.pdfbox.cos.COSName.JPX_DECODE, 10, 10, 8,
                    org.apache.pdfbox.pdmodel.graphics.color.PDDeviceRGB.INSTANCE);
            page.setResources(new org.apache.pdfbox.pdmodel.PDResources());
            page.getResources().add(x);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
