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
    /**
     * The least padding on each side of the QR: a region the finder gave as a
     * point or a sliver would otherwise get almost none.
     */
    static final int QR_MIN_PADDING = 40;

    private AadhaarMasker() {
    }

    /**
     * @param img the caller's image; never modified
     * @param page OCR words with boxes in {@code img}'s pixel coordinates,
     *     every word however unsure
     * @param oldQrRegion where an old-format QR (holds the full number) was found
     * @param last4 the last 4 digits the scan read (QR, OCR or PDF), when it
     *     read them: only a number ending in them proves the card
     * @return a masked RGB copy, or empty when no valid number was found
     */
    public static Optional<BufferedImage> mask(BufferedImage img, OcrPage page, Optional<Rectangle> oldQrRegion,
                                               Optional<String> last4) {
        List<Rectangle> boxes = numberBoxes(page, last4);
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
            oldQrRegion.ifPresent(r -> paint(g, out, pad(r,
                    Math.max(QR_MIN_PADDING, (int) Math.ceil(r.width * QR_PADDING)),
                    Math.max(QR_MIN_PADDING, (int) Math.ceil(r.height * QR_PADDING)))));
        } finally {
            g.dispose();
        }
        return Optional.of(out);
    }

    /**
     * What to black out, once at least one candidate is a valid number. A card
     * often prints the number twice; a copy OCR misread would fail the check
     * yet stay readable, so every lookalike is masked once a real one proves
     * the card is an Aadhaar. Over-masking is harmless, under-masking breaks
     * C26. Candidates, all sliding one word at a time so a stray digit group
     * before the number cannot swallow part of it:
     * <ul>
     * <li>three digit-like 4-char words on a line: the first two are masked;
     * <li>one digit-like 12-char word (digits glued): the whole word;
     * <li>a 4+8 or 8+4 pair on a line: both words;
     * <li>a 4+4 pair on a line that does not continue an earlier 4-char group
     *     (a copy whose last group OCR lost): both words. A pair that does
     *     continue one is the second and third group, already handled, and
     *     its third group is the 4 digits that stay visible.
     * </ul>
     * A glued form that passes the check also counts as the proof. When the
     * scan read the last 4 digits elsewhere, the proving number must end in
     * them: a stray 12 digits pass the check about one time in ten.
     */
    private static List<Rectangle> numberBoxes(OcrPage page, Optional<String> last4) {
        List<OcrWord> words = page.words();
        List<Rectangle> boxes = new ArrayList<>();
        boolean anyValid = false;
        for (int i = 0; i < words.size(); i++) {
            OcrWord a = words.get(i);
            String ta = alnum(a.text());
            if (digitLike(ta, 12)) {
                boxes.add(a.box());
                anyValid |= proves(ta, last4);
            }
            if (i + 1 < words.size() && words.get(i + 1).line() == a.line()) {
                OcrWord b = words.get(i + 1);
                String tb = alnum(b.text());
                if ((digitLike(ta, 4) && digitLike(tb, 8)) || (digitLike(ta, 8) && digitLike(tb, 4))) {
                    boxes.add(a.box());
                    boxes.add(b.box());
                    anyValid |= proves(ta + tb, last4);
                }
                boolean continuesGroup = i > 0 && words.get(i - 1).line() == a.line()
                        && digitLike(alnum(words.get(i - 1).text()), 4);
                if (digitLike(ta, 4) && digitLike(tb, 4) && !continuesGroup) {
                    boxes.add(a.box());
                    boxes.add(b.box());
                }
                if (i + 2 < words.size() && words.get(i + 2).line() == a.line()) {
                    OcrWord c = words.get(i + 2);
                    String tc = alnum(c.text());
                    if (digitLike(ta, 4) && digitLike(tb, 4) && digitLike(tc, 4)) {
                        boxes.add(a.box());
                        boxes.add(b.box());
                        anyValid |= proves(ta + tb + tc, last4);
                    }
                }
            }
        }
        return anyValid ? boxes : List.of();
    }

    private static boolean proves(String number, Optional<String> last4) {
        return AadhaarNumber.isValid(number) && last4.map(number::endsWith).orElse(true);
    }

    private static String alnum(String s) {
        return s.replaceAll("[^\\p{Alnum}]", "");
    }

    /** Exactly {@code len} characters (punctuation already stripped), at least three quarters digits or common misreads. */
    private static boolean digitLike(String t, int len) {
        if (t.length() != len) {
            return false;
        }
        int digits = 0;
        for (char ch : t.toCharArray()) {
            if ((ch >= '0' && ch <= '9') || "OoIil".indexOf(ch) >= 0) {
                digits++;
            }
        }
        return digits * 4 >= len * 3;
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
