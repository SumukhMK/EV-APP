package com.evrental.scan;

import com.evrental.payment.BillingClock;
import com.evrental.scan.AadhaarQrData.QrKind;
import com.evrental.scan.QrFinder.QrHit;
import com.evrental.scan.ScanResult.ScanField;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Service;

/**
 * Reads an Aadhaar card, from an upload or from what a phone already decoded,
 * and logs that it did.
 *
 * <p>Nothing read from a document is logged or put into an exception: the
 * building blocks throw codes only, and this class keeps it that way.
 */
@Service
public class ScanService {

    /**
     * How many file scans may run at once. A decoded phone photo is tens of
     * megabytes and the QR search makes scaled copies of it, so two at a time
     * bounds the server; a third waits {@link #SLOT_WAIT} and is then told to
     * come back.
     */
    private static final Semaphore SLOTS = new Semaphore(2);
    private static final Duration SLOT_WAIT = Duration.ofSeconds(5);

    private final AadhaarQrDecoder decoder;
    private final ScanLog log;
    private final BillingClock clock;

    public ScanService(SecureQrVerifier verifier, ScanLog log, BillingClock clock) {
        this.decoder = new AadhaarQrDecoder(verifier);
        this.log = log;
        this.clock = clock;
    }

    public ScanResult scanAadhaarFile(byte[] bytes, String password, UUID tenantId, UUID userId)
            throws UnsupportedDocumentException, PdfPasswordException {
        acquire();
        try {
            long start = System.nanoTime();
            ScanResult r = readFile(bytes, password == null || password.isBlank() ? null : password);
            return logged(r, tenantId, userId, start);
        } finally {
            SLOTS.release();
        }
    }

    /**
     * Phase 1 reads only the QR text. Printed lines need the text parser the
     * OCR phase adds, so until then they come back as "no QR found".
     */
    public ScanResult parseAadhaar(ParseRequest req, UUID tenantId, UUID userId) {
        long start = System.nanoTime();
        ScanResult r;
        if (req == null || req.qrText() == null || req.qrText().isBlank()) {
            r = AadhaarFieldMapper.none("QR_NOT_FOUND");
        } else {
            r = fromQr(req.qrText(), ScanSource.DEVICE_QR);
        }
        return logged(r, tenantId, userId, start);
    }

    private ScanResult readFile(byte[] bytes, String password)
            throws UnsupportedDocumentException, PdfPasswordException {
        DocumentType type = DocumentSniffer.sniff(bytes);
        if (type == DocumentType.PDF) {
            return readPdf(bytes, password);
        }
        Optional<QrHit> hit = findQr(ImageLoader.load(bytes));
        return hit.isEmpty() ? AadhaarFieldMapper.none("QR_NOT_FOUND") : fromQr(hit.get().text(), null);
    }

    /**
     * The e-Aadhaar PDF carries the Secure QR as an embedded image and the
     * full number in its text. The QR wins per field; the text fills the
     * number the QR lacks, or everything when the QR is missing or unreadable.
     */
    private ScanResult readPdf(byte[] bytes, String password)
            throws UnsupportedDocumentException, PdfPasswordException {
        PdfContent pdf = PdfDocumentReader.read(bytes, password);
        ScanResult fromText = AadhaarFieldMapper.fromPdfText(EAadhaarTextParser.parse(pdf.text()), today());
        boolean textHasFields = !fromText.fields().isEmpty();

        Optional<QrHit> hit = Optional.empty();
        for (BufferedImage img : pdf.embeddedImages()) {
            hit = findQr(img);
            if (hit.isPresent()) {
                break;
            }
        }
        if (hit.isEmpty()) {
            return textHasFields ? fromText : AadhaarFieldMapper.none("QR_NOT_FOUND");
        }
        ScanResult fromQr = fromQr(hit.get().text(), null);
        if (fromQr.source() == ScanSource.NONE) {
            return textHasFields ? fromText : fromQr;
        }
        return textHasFields ? AadhaarFieldMapper.merge(fromQr, fromText) : fromQr;
    }

    /**
     * @param source {@link ScanSource#DEVICE_QR} for text a phone decoded; null
     *     for a QR read from a file, whose source follows the QR's layout
     */
    private ScanResult fromQr(String text, ScanSource source) {
        try {
            AadhaarQrData d = decoder.decode(text);
            ScanSource s = source != null ? source
                    : d.kind() == QrKind.OLD_XML ? ScanSource.OLD_QR : ScanSource.SECURE_QR;
            return AadhaarFieldMapper.fromQr(d, s, today());
        } catch (QrDecodeException e) {
            return AadhaarFieldMapper.none(e.code());
        }
    }

    /**
     * The QR search's image helpers can throw on shapes nobody has tested; a
     * picture they choke on is treated as one without a code, so the scan
     * still falls back to the text instead of failing the request.
     */
    private static Optional<QrHit> findQr(BufferedImage img) {
        try {
            return QrFinder.find(img);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private ScanResult logged(ScanResult r, UUID tenantId, UUID userId, long startNanos) {
        long ms = (System.nanoTime() - startNanos) / 1_000_000;
        UUID id = log.record(tenantId, userId, r, last4(r), ms);
        return r.withScanId(id);
    }

    private static String last4(ScanResult r) {
        ScanField l = r.fields().get("aadhaarLast4");
        if (l != null) {
            return l.value();
        }
        ScanField n = r.fields().get("aadhaarNumber");
        return n == null ? null : AadhaarNumber.last4(n.value());
    }

    private LocalDate today() {
        return clock.today();
    }

    private static void acquire() {
        try {
            if (!SLOTS.tryAcquire(SLOT_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new ScanBusyException();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ScanBusyException();
        }
    }
}
