package com.evrental.scan;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import javax.imageio.ImageIO;

/** Builds QR images and awkward uploads for the file-intake tests. */
public final class QrImages {

    private QrImages() {
    }

    /** The text as a QR with {@code modulePx} pixels per module and a four-module quiet zone. */
    public static BufferedImage qr(String text, int modulePx) {
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, Map.of(
                    EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.L,
                    EncodeHintType.CHARACTER_SET, "ISO-8859-1",
                    EncodeHintType.MARGIN, 4));
            int n = m.getWidth();
            BufferedImage img = new BufferedImage(n * modulePx, n * modulePx, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < img.getHeight(); y++) {
                for (int x = 0; x < img.getWidth(); x++) {
                    img.setRGB(x, y, m.get(x / modulePx, y / modulePx) ? 0x000000 : 0xFFFFFF);
                }
            }
            return img;
        } catch (WriterException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A white card of the given size with the image placed at (x, y). */
    public static BufferedImage onCard(BufferedImage img, int cardW, int cardH, int x, int y) {
        BufferedImage card = new BufferedImage(cardW, cardH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = card.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, cardW, cardH);
        g.drawImage(img, x, y, null);
        g.dispose();
        return card;
    }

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

    static BufferedImage scale(BufferedImage src, double factor) {
        int w = (int) Math.round(src.getWidth() * factor);
        int h = (int) Math.round(src.getHeight() * factor);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    /** Repeated box blur, {@code radius} pixels each pass. */
    static BufferedImage blur(BufferedImage src, int radius, int passes) {
        BufferedImage cur = src;
        for (int p = 0; p < passes; p++) {
            cur = boxBlur(cur, radius);
        }
        return cur;
    }

    private static BufferedImage boxBlur(BufferedImage src, int r) {
        int w = src.getWidth();
        int h = src.getHeight();
        BufferedImage tmp = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                tmp.setRGB(x, y, average(src, x, y, r, 0));
            }
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out.setRGB(x, y, average(tmp, x, y, 0, r));
            }
        }
        return out;
    }

    private static int average(BufferedImage img, int x, int y, int rx, int ry) {
        long sum = 0;
        int n = 0;
        for (int j = Math.max(0, y - ry); j <= Math.min(img.getHeight() - 1, y + ry); j++) {
            for (int i = Math.max(0, x - rx); i <= Math.min(img.getWidth() - 1, x + rx); i++) {
                sum += img.getRGB(i, j) & 0xFF;
                n++;
            }
        }
        int v = (int) (sum / n);
        return (v << 16) | (v << 8) | v;
    }

    /** A noisy grey-ish picture with no code in it. */
    public static BufferedImage noise(int w, int h, long seed) {
        java.util.Random rnd = new java.util.Random(seed);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int v = 100 + rnd.nextInt(80);
                img.setRGB(x, y, (v << 16) | (v << 8) | v);
            }
        }
        return img;
    }

    public static byte[] png(BufferedImage img) {
        return encode(img, "png");
    }

    static byte[] jpeg(BufferedImage img) {
        return encode(img, "jpg");
    }

    private static byte[] encode(BufferedImage img, String format) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, format, out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The JPEG with an EXIF APP1 segment carrying the given orientation spliced in after SOI. */
    static byte[] withExifOrientation(byte[] jpeg, int orientation) {
        byte[] exif = {
            'E', 'x', 'i', 'f', 0, 0,
            'M', 'M', 0, 0x2A, 0, 0, 0, 8,          // TIFF header, big endian, IFD0 at 8
            0, 1,                                    // one entry
            0x01, 0x12, 0, 3, 0, 0, 0, 1,            // Orientation, SHORT, count 1
            0, (byte) orientation, 0, 0,             // value
            0, 0, 0, 0                               // no next IFD
        };
        int len = exif.length + 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2);
        out.write(0xFF);
        out.write(0xE1);
        out.write(len >> 8);
        out.write(len & 0xFF);
        out.write(exif, 0, exif.length);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    /** PNG signature plus an IHDR chunk declaring the size; nothing after it, so nothing can be decoded. */
    static byte[] pngHeaderOnly(int width, int height) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] sig = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        out.write(sig, 0, sig.length);
        byte[] ihdr = new byte[13];
        putInt(ihdr, 0, width);
        putInt(ihdr, 4, height);
        ihdr[8] = 8;   // bit depth
        ihdr[9] = 2;   // RGB
        byte[] type = {'I', 'H', 'D', 'R'};
        out.write(0); out.write(0); out.write(0); out.write(13);
        out.write(type, 0, 4);
        out.write(ihdr, 0, 13);
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(type);
        crc.update(ihdr);
        long c = crc.getValue();
        out.write((int) (c >> 24)); out.write((int) (c >> 16)); out.write((int) (c >> 8)); out.write((int) c);
        return out.toByteArray();
    }

    private static void putInt(byte[] b, int at, int v) {
        b[at] = (byte) (v >> 24);
        b[at + 1] = (byte) (v >> 16);
        b[at + 2] = (byte) (v >> 8);
        b[at + 3] = (byte) v;
    }
}
