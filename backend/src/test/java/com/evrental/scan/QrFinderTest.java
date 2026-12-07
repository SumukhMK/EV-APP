package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.security.KeyPair;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class QrFinderTest {

    private static String payload;
    private static BufferedImage card;

    @BeforeAll
    static void build() {
        KeyPair key = SecureQrFixtures.KEY;
        payload = SecureQrFixtures.v2(key, 0);
        card = QrImages.onCard(QrImages.qr(payload, 7), 2000, 1300, 300, 10);
    }

    @Test
    void findsADenseQrOnACard() {
        Optional<QrFinder.QrHit> hit = QrFinder.find(card);
        assertThat(hit).isPresent();
        assertThat(hit.get().text()).isEqualTo(payload);
        assertThat(hit.get().region().x).isBetween(300, 700);
        assertThat(hit.get().region().width).isGreaterThan(300);
    }

    @Test
    void findsItWhenTheCardIsTurnedNinetyDegrees() {
        Optional<QrFinder.QrHit> hit = QrFinder.find(QrImages.rotate90(card));
        assertThat(hit).isPresent();
        assertThat(hit.get().text()).isEqualTo(payload);
    }

    /**
     * Seed 144 signs a QR that ZXing cannot read upright in any of the
     * earlier attempts (found by searching seeds), but reads once turned.
     * The region must still be where the code sits on the upright card,
     * because the masker blacks out exactly that.
     */
    @Test
    void readsACodeOnlyFoundTurnedAndMapsItsRegionBackToTheCard() {
        String text = SecureQrFixtures.v2(SecureQrFixtures.keyFromSeed(144), 0);
        BufferedImage qr = QrImages.qr(text, 7);
        BufferedImage upright = QrImages.onCard(qr, 2000, 1300, 300, 10);

        Optional<QrFinder.QrHit> hit = QrFinder.find(upright);

        assertThat(hit).isPresent();
        assertThat(hit.get().text()).isEqualTo(text);
        java.awt.Rectangle r = hit.get().region();
        // The finder points sit inside the printed code (quiet zone excluded).
        assertThat(r.x).isBetween(300, 300 + qr.getWidth() / 4);
        assertThat(r.y).isBetween(10, 10 + qr.getHeight() / 4);
        assertThat(r.x + r.width).isBetween(300 + qr.getWidth() * 3 / 4, 300 + qr.getWidth());
        assertThat(r.y + r.height).isBetween(10 + qr.getHeight() * 3 / 4, 10 + qr.getHeight());
    }

    @Test
    void findsItWhenTheCardIsSmall() {
        Optional<QrFinder.QrHit> hit = QrFinder.find(QrImages.scale(card, 0.4));
        assertThat(hit).isPresent();
        assertThat(hit.get().text()).isEqualTo(payload);
    }

    @Test
    void givesEmptyForAPhotoWithNoCode() {
        assertThat(QrFinder.find(QrImages.noise(1200, 800, 7))).isEmpty();
    }

    @Test
    void givesEmptyNotAnErrorForACodeBlurredBeyondReading() {
        BufferedImage blurred = QrImages.blur(QrImages.scale(card, 0.5), 6, 3);
        assertThat(QrFinder.find(blurred)).isEmpty();
    }

    @Test
    void oddShapedImagesGiveEmptyWithoutThrowing() {
        assertThat(QrFinder.find(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB))).isEmpty();
        assertThat(QrFinder.find(new BufferedImage(5000, 1, BufferedImage.TYPE_INT_RGB))).isEmpty();
        assertThat(QrFinder.find(new BufferedImage(1, 5000, BufferedImage.TYPE_BYTE_GRAY))).isEmpty();
    }
}
