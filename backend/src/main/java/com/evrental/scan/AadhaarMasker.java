package com.evrental.scan;

import com.evrental.scan.ocr.OcrPage;
import com.evrental.scan.ocr.OcrWord;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Blacks out the first 8 digits of the Aadhaar number (and an old-format QR)
 * on a copy of the card photo, so a stored copy never shows a readable number
 * (UIDAI rule C26). Only the last 4 digits stay visible.
 */
public final class AadhaarMasker {

    /** Pixels added around each masked number group. */
    static final int PADDING = 4;
    /** Share of the QR's size added on every side: the decoded area can be tighter than the printed code. */
    static final double QR_PADDING = 0.15;

    private AadhaarMasker() {
    }

    /**
     * @param img the caller's image; never modified
     * @param page OCR words with boxes in {@code img}'s pixel coordinates
     * @param oldQrRegion where an old-format QR (holds the full number) was found
     * @return a masked RGB copy, or empty when no valid number was found
     */
    public static Optional<BufferedImage> mask(BufferedImage img, OcrPage page, Optional<Rectangle> oldQrRegion) {
        List<Rectangle> boxes = numberBoxes(page);
        if (boxes.isEmpty()) {
            return Optional.empty();
        }
        BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, out.getWidth(), out.getHeight());
            g.drawImage(img, 0, 0, null);
            g.setColor(Color.BLACK);
            for (Rectangle r : boxes) {
                paint(g, out, pad(r, PADDING, PADDING));
            }
            oldQrRegion.ifPresent(r -> paint(g, out,
                    pad(r, (int) Math.ceil(r.width * QR_PADDING), (int) Math.ceil(r.height * QR_PADDING))));
        } finally {
            g.dispose();
        }
        return Optional.of(out);
    }

    /**
     * The first two words of every run of three digit-like words on one line,
     * provided at least one run is a valid number. A card often prints the
     * number twice; a copy OCR misread would fail the check yet stay readable,
     * so every lookalike run is masked once a real one proves the card is an
     * Aadhaar. Over-masking is harmless, under-masking breaks C26.
     */
    private static List<Rectangle> numberBoxes(OcrPage page) {
        List<OcrWord> words = page.words();
        List<Rectangle> boxes = new ArrayList<>();
        boolean anyValid = false;
        for (int i = 0; i + 2 < words.size(); i++) {
            OcrWord a = words.get(i);
            OcrWord b = words.get(i + 1);
            OcrWord c = words.get(i + 2);
            if (a.line() != b.line() || b.line() != c.line()
                    || !digitLike(a.text()) || !digitLike(b.text()) || !digitLike(c.text())) {
                continue;
            }
            boxes.add(a.box());
            boxes.add(b.box());
            anyValid |= AadhaarNumber.isValid(alnum(a.text()) + alnum(b.text()) + alnum(c.text()));
            i += 2;
        }
        return anyValid ? boxes : List.of();
    }

    private static String alnum(String s) {
        return s.replaceAll("[^\\p{Alnum}]", "");
    }

    /** Four characters once punctuation is stripped, at least three of them digits or common digit misreads. */
    private static boolean digitLike(String text) {
        String t = alnum(text);
        if (t.length() != 4) {
            return false;
        }
        int digits = 0;
        for (char ch : t.toCharArray()) {
            if ((ch >= '0' && ch <= '9') || "OoIil".indexOf(ch) >= 0) {
                digits++;
            }
        }
        return digits >= 3;
    }

    private static Rectangle pad(Rectangle r, int dx, int dy) {
        return new Rectangle(r.x - dx, r.y - dy, r.width + 2 * dx, r.height + 2 * dy);
    }

    private static void paint(Graphics2D g, BufferedImage img, Rectangle r) {
        Rectangle clipped = r.intersection(new Rectangle(0, 0, img.getWidth(), img.getHeight()));
        if (!clipped.isEmpty()) {
            g.fillRect(clipped.x, clipped.y, clipped.width, clipped.height);
        }
    }
}
