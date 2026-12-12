package com.evrental.scan;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.ResultPoint;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Finds and reads the QR code in a card photo.
 *
 * <p>A Secure QR is one of the densest codes in use (up to version 40), and a
 * phone photo rarely hands the reader a clean one. So it tries the picture as
 * it is, then a contrast-stretched copy, then slightly larger and smaller
 * copies, then the centre, then the picture turned a quarter. A photo with no
 * readable code gives an empty result, not an error: the caller falls back to
 * reading the printed text.
 */
public final class QrFinder {

    /** Where the code sits in the original picture, and the text it carries. */
    public record QrHit(String text, Rectangle region) {
        /** No text: it is the card's QR payload (C25). */
        @Override
        public String toString() {
            return "QrHit[text=" + (text == null ? 0 : text.length()) + " chars, region=" + region + "]";
        }
    }

    private QrFinder() {
    }

    public static Optional<QrHit> find(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        // The copies are built only when an earlier attempt failed: a 3000 x 2000
        // photo costs about 24 MB per copy, and most scans succeed first time.
        Optional<QrHit> hit = attempt(img, 1.0, 0, 0);
        if (hit.isEmpty()) {
            hit = attempt(stretchContrast(img), 1.0, 0, 0);
        }
        if (hit.isEmpty()) {
            hit = attempt(scale(img, 1.5), 1.5, 0, 0);
        }
        if (hit.isEmpty()) {
            hit = attempt(scale(img, 0.75), 0.75, 0, 0);
        }
        if (hit.isEmpty()) {
            int cropX = (int) Math.round(w * 0.15);
            int cropY = (int) Math.round(h * 0.15);
            if (w - 2 * cropX > 0 && h - 2 * cropY > 0) {
                hit = attempt(img.getSubimage(cropX, cropY, w - 2 * cropX, h - 2 * cropY), 1.0, cropX, cropY);
            }
        }
        if (hit.isEmpty()) {
            // Last resort: ZXing misses a small share of even perfect codes in
            // one orientation and reads them in another. A point (x, y) of the
            // clockwise-turned copy is (y, h - 1 - x) in the original, so the
            // region the masker blacks out is still where the code is printed.
            hit = attempt(rotate90(img), p -> new double[] {p.getY(), h - 1 - p.getX()});
        }
        return hit;
    }

    /** One decode try. {@code scale}, {@code dx}, {@code dy} map its points back to the original. */
    private static Optional<QrHit> attempt(BufferedImage image, double scale, int dx, int dy) {
        return attempt(image, p -> new double[] {p.getX() / scale + dx, p.getY() / scale + dy});
    }

    /** One decode try; {@code toOriginal} maps a found point to the original image's coordinates. */
    private static Optional<QrHit> attempt(BufferedImage image, Function<ResultPoint, double[]> toOriginal) {
        LuminanceSource source = new BufferedImageLuminanceSource(image);
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, List.of(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.CHARACTER_SET, "ISO-8859-1");
        try {
            Result result = new QRCodeReader().decode(bitmap, hints);
            return Optional.of(new QrHit(result.getText(), region(result.getResultPoints(), toOriginal)));
        } catch (ReaderException | RuntimeException e) {
            // ZXing can throw unchecked on odd images; this attempt yields nothing, the next still runs.
            return Optional.empty();
        }
    }

    private static Rectangle region(ResultPoint[] points, Function<ResultPoint, double[]> toOriginal) {
        if (points == null || points.length == 0) {
            return new Rectangle();
        }
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (ResultPoint p : points) {
            double[] o = toOriginal.apply(p);
            double x = o[0];
            double y = o[1];
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
        }
        return new Rectangle((int) Math.floor(minX), (int) Math.floor(minY),
                (int) Math.ceil(maxX - minX), (int) Math.ceil(maxY - minY));
    }

    /** The image turned a quarter clockwise: source (x, y) lands at (h - 1 - y, x). */
    static BufferedImage rotate90(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage out = new BufferedImage(h, w, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out.setRGB(h - 1 - y, x, src.getRGB(x, y));
            }
        }
        return out;
    }

    private static BufferedImage scale(BufferedImage src, double factor) {
        int w = Math.max(1, (int) Math.round(src.getWidth() * factor));
        int h = Math.max(1, (int) Math.round(src.getHeight() * factor));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(src, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    /** Greyscale, then spread the used brightness range over 0-255 so a washed-out photo gains contrast. */
    private static BufferedImage stretchContrast(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int[] grey = new int[w * h];
        int min = 255;
        int max = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = src.getRGB(x, y);
                int g = (int) Math.round(0.299 * ((rgb >> 16) & 0xFF) + 0.587 * ((rgb >> 8) & 0xFF)
                        + 0.114 * (rgb & 0xFF));
                grey[y * w + x] = g;
                min = Math.min(min, g);
                max = Math.max(max, g);
            }
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int range = Math.max(1, max - min);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int v = (grey[y * w + x] - min) * 255 / range;
                out.setRGB(x, y, (v << 16) | (v << 8) | v);
            }
        }
        return out;
    }
}
