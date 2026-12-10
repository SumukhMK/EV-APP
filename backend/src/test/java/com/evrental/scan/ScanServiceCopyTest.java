package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evrental.common.AadhaarCipher;
import com.evrental.payment.BillingClock;
import com.evrental.scan.ScanResult.ScanWarning;
import com.evrental.scan.ocr.OcrEngine;
import com.evrental.scan.ocr.OcrMode;
import com.evrental.scan.ocr.OcrPage;
import com.evrental.scan.ocr.OcrWord;
import com.evrental.scan.store.DocumentStore;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.net.URL;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * What {@link ScanService} keeps, and refuses, without a database or a
 * bucket: the scan log and the store are recording stand-ins, so the cases a
 * real database rarely produces (a scan row that takes no key) are direct.
 */
class ScanServiceCopyTest {

    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static byte[] cardWithQr;
    private static byte[] cardWithoutQr;

    /** Records every store call; {@code put} succeeds. */
    private static final class RecordingStore implements DocumentStore {
        final List<String> puts = new ArrayList<>();
        final List<String> deletes = new ArrayList<>();

        @Override
        public boolean enabled() {
            return true;
        }

        @Override
        public void put(String key, byte[] jpeg) {
            puts.add(key);
        }

        @Override
        public URL presignedGet(String key, Duration ttl) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void delete(String key) {
            deletes.add(key);
        }
    }

    /** A scan log that records nothing and answers setObjectKey as told. */
    private static final class StubLog extends ScanLog {
        final boolean keyTaken;

        StubLog(boolean keyTaken) {
            super(null);
            this.keyTaken = keyTaken;
        }

        @Override
        public UUID record(UUID tenantId, UUID userId, ScanResult r, String aadhaarLast4, long durationMs) {
            return UUID.randomUUID();
        }

        @Override
        public boolean setObjectKey(UUID tenantId, UUID scanId, String objectKey) {
            return keyTaken;
        }
    }

    @BeforeAll
    static void cards() {
        cardWithQr = QrImages.png(QrImages.onCard(
                QrImages.qr(SecureQrFixtures.v2(SecureQrFixtures.KEY, 0), 7), 2000, 1300, 300, 10));
        cardWithoutQr = QrImages.png(QrImages.noise(600, 400, 7));
    }

    private static OcrEngine ocr(String... groups) {
        return new OcrEngine() {
            @Override
            public boolean enabled() {
                return true;
            }

            @Override
            public OcrPage read(BufferedImage img, OcrMode mode) {
                List<OcrWord> words = new ArrayList<>();
                for (int i = 0; i < groups.length; i++) {
                    words.add(new OcrWord(groups[i], 90, new Rectangle(1000 + i * 100, 1100, 80, 30), 0));
                }
                return new OcrPage(words);
            }
        };
    }

    private static ScanService service(ScanLog log, OcrEngine ocr, DocumentStore store) {
        return new ScanService(new SecureQrVerifier(List.of(SecureQrFixtures.KEY.getPublic())), log,
                new BillingClock(), new AadhaarCipher(Base64.getEncoder().encodeToString(new byte[32])),
                new ChassisMakerCheck(null), ocr, store);
    }

    private static List<String> notKept(ScanResult r) {
        return r.warnings().stream().filter(w -> ScanService.COPY_NOT_KEPT.equals(w.code()))
                .map(ScanWarning::message).toList();
    }

    /** A valid number (Verhoeff) whose last 4 digits are not the fixture QR's 0124. */
    private static String validNumberNotEndingIn0124() {
        for (int d = 0; d <= 9; d++) {
            String n = "34567890123" + d;
            if (AadhaarNumber.isValid(n)) {
                return n;
            }
        }
        throw new IllegalStateException("no check digit fits");
    }

    @Test
    void aCopyWhoseKeyNoScanTookIsDeletedAndReported() throws Exception {
        RecordingStore store = new RecordingStore();
        ScanResult r = service(new StubLog(false), ocr("2345", "6789", "0124"), store)
                .scanAadhaarFile(cardWithQr, null, true, TENANT, USER);

        assertThat(store.puts).hasSize(1);
        assertThat(store.deletes).containsExactlyElementsOf(store.puts);
        assertThat(notKept(r)).containsExactly(ScanService.MSG_COPY_NOT_SAVED);
    }

    @Test
    void aCopyIsKeptWhenTheScanTakesItsKey() throws Exception {
        RecordingStore store = new RecordingStore();
        ScanResult r = service(new StubLog(true), ocr("2345", "6789", "0124"), store)
                .scanAadhaarFile(cardWithQr, null, true, TENANT, USER);

        assertThat(store.puts).containsExactly(TENANT + "/scans/" + r.scanId() + ".jpg");
        assertThat(store.deletes).isEmpty();
        assertThat(notKept(r)).isEmpty();
    }

    @Test
    void aPhotoWithNoQrKeepsNoCopyEvenWhenTheNumberWasFound() throws Exception {
        RecordingStore store = new RecordingStore();
        ScanResult r = service(new StubLog(true), ocr("2345", "6789", "0124"), store)
                .scanAadhaarFile(cardWithoutQr, null, true, TENANT, USER);

        assertThat(store.puts).isEmpty();
        assertThat(notKept(r)).containsExactly(ScanService.MSG_COPY_NOT_MASKED);
    }

    @Test
    void aNumberNotEndingInTheQrsLast4DoesNotProveTheCard() throws Exception {
        String other = validNumberNotEndingIn0124();
        RecordingStore store = new RecordingStore();
        ScanResult r = service(new StubLog(true),
                ocr(other.substring(0, 4), other.substring(4, 8), other.substring(8)), store)
                .scanAadhaarFile(cardWithQr, null, true, TENANT, USER);

        assertThat(r.source()).isEqualTo(ScanSource.SECURE_QR);
        assertThat(store.puts).isEmpty();
        assertThat(notKept(r)).containsExactly(ScanService.MSG_COPY_NOT_MASKED);
    }

    @Test
    void anUploadOverTheImageCapIsRefusedByWhatItIs() {
        ScanService scans = service(new StubLog(true), ocr(), new RecordingStore());
        byte[] jpeg = new byte[ScanService.MAX_IMAGE_BYTES + 1];
        jpeg[0] = (byte) 0xFF;
        jpeg[1] = (byte) 0xD8;
        jpeg[2] = (byte) 0xFF;
        byte[] pdf = Arrays.copyOf("%PDF-1.7".getBytes(), ScanService.MAX_IMAGE_BYTES + 1);

        assertThatThrownBy(() -> scans.scanAadhaarFile(jpeg, null, false, TENANT, USER))
                .isInstanceOf(UnsupportedDocumentException.class).hasMessage("IMAGE_TOO_LARGE");
        assertThatThrownBy(() -> scans.scanAadhaarFile(pdf, null, false, TENANT, USER))
                .isInstanceOf(UnsupportedDocumentException.class).hasMessage("PDF_TOO_LARGE");
        assertThatThrownBy(() -> scans.scanChassisFile(pdf, null, TENANT, USER))
                .isInstanceOf(UnsupportedDocumentException.class).hasMessage("PHOTO_ONLY");
    }

    @Test
    void anEndlessUploadIsReadNoFurtherThanTheCap() throws Exception {
        AtomicBoolean opened = new AtomicBoolean();
        ScanService scans = service(new StubLog(true), ocr(), new RecordingStore());
        ScanService.Upload endless = () -> {
            opened.set(true);
            // A JPEG start, then bytes for ever.
            return new java.io.InputStream() {
                private final int[] start = {0xFF, 0xD8, 0xFF};
                private long at;

                @Override
                public int read() {
                    return at < start.length ? start[(int) at++] : 0;
                }
            };
        };

        assertThatThrownBy(() -> scans.scanAadhaarFile(endless, null, false, TENANT, USER))
                .isInstanceOf(UnsupportedDocumentException.class).hasMessage("IMAGE_TOO_LARGE");
        assertThat(opened).isTrue();
    }

    @Test
    void aChassisPdfOrNonImageIsAskedForAPhoto() {
        ScanService scans = service(new StubLog(true), ocr(), new RecordingStore());
        byte[] pdf = "%PDF-1.7\n%%EOF".getBytes();
        byte[] text = "hello".getBytes();

        assertThatThrownBy(() -> scans.scanChassisFile(pdf, null, TENANT, USER))
                .isInstanceOf(UnsupportedDocumentException.class).hasMessage("PHOTO_ONLY");
        assertThatThrownBy(() -> scans.scanChassisFile(text, null, TENANT, USER))
                .isInstanceOf(UnsupportedDocumentException.class).hasMessage("PHOTO_ONLY");
    }
}
