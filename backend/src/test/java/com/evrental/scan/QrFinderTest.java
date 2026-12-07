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
        KeyPair key = SecureQrFixtures.newKey();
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
