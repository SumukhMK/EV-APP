package com.evrental.scan;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Turns uploaded bytes into an upright image without trusting them.
 *
 * <p>A small PNG can declare 100000 x 100000 pixels, so the size is read from
 * the header first and the decode never starts for an oversized image. Big but
 * legitimate photos are subsampled while decoding, so a 12 MP photo is never
 * held at full size.
 */
public final class ImageLoader {

    /** Pixels above this are refused; a 48 MP phone photo is 48 million. */
    public static final long MAX_PIXELS = 40_000_000L;
    /** The long edge a card QR needs is well under this; more only costs memory. */
    public static final int MAX_EDGE = 3000;

    private ImageLoader() {
    }

    public static BufferedImage load(byte[] bytes) throws UnsupportedDocumentException {
        BufferedImage decoded;
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            // Memory cache, not ImageIO's default: that spools the rider's document to a temp file.
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new UnsupportedDocumentException(UnsupportedDocumentException.UNSUPPORTED_FILE);
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                long width = reader.getWidth(0);
                long height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width * height > MAX_PIXELS) {
                    throw new UnsupportedDocumentException(UnsupportedDocumentException.IMAGE_TOO_LARGE);
                }
                int step = (int) Math.max(1, (Math.max(width, height) + MAX_EDGE - 1) / MAX_EDGE);
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                decoded = reader.read(0, param);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            throw new UnsupportedDocumentException(UnsupportedDocumentException.UNSUPPORTED_FILE);
        }
        return applyOrientation(decoded, orientationOf(bytes));
    }

    private static int orientationOf(byte[] bytes) {
        try {
            Metadata metadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(bytes));
            ExifIFD0Directory dir = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
            if (dir != null && dir.containsTag(ExifIFD0Directory.TAG_ORIENTATION)) {
                return dir.getInt(ExifIFD0Directory.TAG_ORIENTATION);
            }
        } catch (Exception | StackOverflowError e) {
            // No readable EXIF: take the pixels as they are.
        }
        return 1;
    }

    /** Moves each pixel as the EXIF orientation value (1-8) says, giving an upright image. */
    static BufferedImage applyOrientation(BufferedImage src, int orientation) {
        if (orientation < 2 || orientation > 8) {
            return src;
        }
        int w = src.getWidth();
        int h = src.getHeight();
        boolean swap = orientation >= 5;
        BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int nx;
                int ny;
                switch (orientation) {
                    case 2 -> { nx = w - 1 - x; ny = y; }
                    case 3 -> { nx = w - 1 - x; ny = h - 1 - y; }
                    case 4 -> { nx = x; ny = h - 1 - y; }
                    case 5 -> { nx = y; ny = x; }
                    case 6 -> { nx = h - 1 - y; ny = x; }
                    case 7 -> { nx = h - 1 - y; ny = w - 1 - x; }
                    default -> { nx = y; ny = w - 1 - x; }
                }
                out.setRGB(nx, ny, src.getRGB(x, y));
            }
        }
        return out;
    }
}
