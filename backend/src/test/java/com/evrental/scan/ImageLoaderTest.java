package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

class ImageLoaderTest {

    @Test
    void subsamplesSoTheLongEdgeIsAtMost3000() throws Exception {
        BufferedImage big = new BufferedImage(6000, 4000, BufferedImage.TYPE_BYTE_GRAY);
        BufferedImage loaded = ImageLoader.load(QrImages.png(big));
        assertThat(Math.max(loaded.getWidth(), loaded.getHeight())).isEqualTo(3000);
        assertThat(loaded.getHeight()).isEqualTo(2000);
    }

    @Test
    void leavesASmallImageAlone() throws Exception {
        BufferedImage loaded = ImageLoader.load(QrImages.png(new BufferedImage(800, 500, BufferedImage.TYPE_INT_RGB)));
        assertThat(loaded.getWidth()).isEqualTo(800);
        assertThat(loaded.getHeight()).isEqualTo(500);
    }

    @Test
    void refusesAnImageTooBigBeforeDecodingIt() {
        byte[] header = QrImages.pngHeaderOnly(9000, 9000);
        assertThatThrownBy(() -> ImageLoader.load(header))
                .isInstanceOfSatisfying(UnsupportedDocumentException.class,
                        e -> assertThat(e.code()).isEqualTo("IMAGE_TOO_LARGE"));
    }

    @Test
    void appliesExifOrientationSix() throws Exception {
        byte[] jpeg = QrImages.jpeg(new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB));
        BufferedImage loaded = ImageLoader.load(QrImages.withExifOrientation(jpeg, 6));
        assertThat(loaded.getWidth()).isEqualTo(200);
        assertThat(loaded.getHeight()).isEqualTo(300);
    }

    @Test
    void rejectsBytesThatAreNotAnImage() {
        assertThatThrownBy(() -> ImageLoader.load("not an image".getBytes()))
                .isInstanceOfSatisfying(UnsupportedDocumentException.class,
                        e -> assertThat(e.code()).isEqualTo("UNSUPPORTED_FILE"));
    }

    /** A 4 x 2 image with one white pixel at (0, 0) and the rest black. */
    private static int[] markerAfter(int orientation) {
        BufferedImage src = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
        src.setRGB(0, 0, 0xFFFFFF);
        BufferedImage out = ImageLoader.applyOrientation(src, orientation);
        for (int y = 0; y < out.getHeight(); y++) {
            for (int x = 0; x < out.getWidth(); x++) {
                if ((out.getRGB(x, y) & 0xFFFFFF) == 0xFFFFFF) {
                    return new int[] {x, y, out.getWidth(), out.getHeight()};
                }
            }
        }
        throw new AssertionError("marker lost");
    }

    @Test
    void orientationMovesTheTopLeftPixelToTheRightCorner() {
        assertThat(markerAfter(3)).containsExactly(3, 1, 4, 2);   // rotated 180
        assertThat(markerAfter(6)).containsExactly(1, 0, 2, 4);   // rotated 90 clockwise
        assertThat(markerAfter(8)).containsExactly(0, 3, 2, 4);   // rotated 90 counter-clockwise
    }
}
