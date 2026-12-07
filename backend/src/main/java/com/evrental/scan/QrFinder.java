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

/**
 * Finds and reads the QR code in a card photo.
 *
 * <p>A Secure QR is one of the densest codes in use (up to version 40), and a
 * phone photo rarely hands the reader a clean one. So it tries the picture as
 * it is, then a contrast-stretched copy, then slightly larger and smaller
 * copies, then the centre. A photo with no readable code gives an empty result,
 * not an error: the caller falls back to reading the printed text.
 */
public final class QrFinder {

    /** Where the code sits in the original picture, and the text it carries. */
    public record QrHit(String text, Rectangle region) {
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
        return hit;
    }

    /** One decode try. {@code scale}, {@code dx}, {@code dy} map its points back to the original. */
    private static Optional<QrHit> attempt(BufferedImage image, double scale, int dx, int dy) {
        LuminanceSource source = new BufferedImageLuminanceSource(image);
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, List.of(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.CHARACTER_SET, "ISO-8859-1");
        try {
            Result result = new QRCodeReader().decode(bitmap, hints);
            return Optional.of(new QrHit(result.getText(), region(result.getResultPoints(), scale, dx, dy)));
        } catch (ReaderException | RuntimeException e) {
            // ZXing can throw unchecked on odd images; this attempt yields nothing, the next still runs.
            return Optional.empty();
        }
    }

    private static Rectangle region(ResultPoint[] points, double scale, int dx, int dy) {
        if (points == null || points.length == 0) {
            return new Rectangle();
        }
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (ResultPoint p : points) {
            double x = p.getX() / scale + dx;
            double y = p.getY() / scale + dy;
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
        }
        return new Rectangle((int) Math.floor(minX), (int) Math.floor(minY),
                (int) Math.ceil(maxX - minX), (int) Math.ceil(maxY - minY));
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
