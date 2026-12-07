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
final class PdfFixtures {

    private PdfFixtures() {
    }

    /** One text line per entry on the first page, an optional image below, an optional user password. */
    static byte[] pdf(List<String> lines, BufferedImage image, String password, int pages) {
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

    /** A blank one-page PDF with the given MediaBox in points. */
    static byte[] pdfWithMediaBox(float wPt, float hPt) {
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage(new PDRectangle(wPt, hPt)));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
