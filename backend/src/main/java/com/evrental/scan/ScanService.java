package com.evrental.scan;

import com.evrental.common.AadhaarCipher;
import com.evrental.common.ConflictException;
import com.evrental.common.NotFoundException;
import com.evrental.common.ValidationException;
import com.evrental.payment.BillingClock;
import com.evrental.scan.ScanResult.ChassisCandidate;
import com.evrental.vehicle.CreateVehicleRequest;
import com.evrental.scan.ScanResult.ScanWarning;
import com.evrental.scan.AadhaarQrData.QrKind;
import com.evrental.scan.QrFinder.QrHit;
import com.evrental.scan.ScanResult.ScanField;
import com.evrental.scan.ocr.OcrEngine;
import com.evrental.scan.ocr.OcrMode;
import com.evrental.scan.ocr.OcrPage;
import com.evrental.scan.store.DocumentStore;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger LOG = LoggerFactory.getLogger(ScanService.class);

    /**
     * How many file scans may run at once. A decoded phone photo is tens of
     * megabytes and the QR search makes scaled copies of it, so two at a time
     * bounds the server; a third waits {@link #SLOT_WAIT} and is then told to
     * come back.
     */
    private static final Semaphore SLOTS = new Semaphore(2);
    private static final Duration SLOT_WAIT = Duration.ofSeconds(5);

    /**
     * The most an uploaded photo may weigh. A 12 MP phone JPEG is 3-6 MB; the
     * multipart limit (10 MB, for the bulk import) is the outer bound, this
     * the scan's own. A PDF is held to {@link PdfDocumentReader#MAX_PDF_BYTES}.
     */
    public static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;

    /**
     * An upload's bytes, opened only once a parse slot is held, so a queue of
     * waiting requests does not each hold a copy of its file in memory.
     */
    @FunctionalInterface
    public interface Upload {
        InputStream open() throws IOException;

        static Upload of(byte[] bytes) {
            return () -> new ByteArrayInputStream(bytes);
        }
    }

    private final AadhaarQrDecoder decoder;
    private final ScanLog log;
    private final BillingClock clock;
    private final AadhaarCipher cipher;
    private final ChassisMakerCheck makerCheck;
    private final OcrEngine ocr;
    private final DocumentStore store;

    public ScanService(SecureQrVerifier verifier, ScanLog log, BillingClock clock,
                       AadhaarCipher cipher, ChassisMakerCheck makerCheck, OcrEngine ocr,
                       DocumentStore store) {
        this.ocr = ocr;
        this.store = store;
        this.decoder = new AadhaarQrDecoder(verifier);
        this.log = log;
        this.clock = clock;
        this.cipher = cipher;
        this.makerCheck = makerCheck;
    }

    public static final String MSG_LAST4_MISMATCH = "The number doesn't match the QR's last 4 digits.";
    private static final int MAX_CANDIDATES = 3;

    /**
     * Typed text is one line; device OCR may send several. Each line is cleaned
     * and only 17-character results are offered (at most three), because a
     * shorter one is a fragment, not a chassis number. The top candidate is
     * also put in {@code fields.chassisNumber} so the form pre-fills the same
     * way as for an Aadhaar scan and the log records that a number was found.
     * Typed text logs source NONE: the column has no "typed" value and the
     * clerk, not a scanner, produced it.
     *
     * @param model the vehicle model on the form, for the maker-prefix check
     */
    public ScanResult parseChassis(ParseRequest req, String model, UUID tenantId, UUID userId) {
        long start = System.nanoTime();
        boolean ocr = req != null && "OCR".equals(req.deviceSource());
        ScanSource source = ocr ? ScanSource.DEVICE_OCR : ScanSource.NONE;
        // Text a phone's recogniser read is OCR like any other: LOW, as for a device-read Aadhaar.
        Confidence confidence = ocr ? Confidence.LOW : Confidence.HIGH;
        List<ChassisCandidate> candidates = new ArrayList<>();
        List<String> lines = req == null || req.textLines() == null ? List.of() : req.textLines();
        for (String line : lines) {
            if (candidates.size() == MAX_CANDIDATES) {
                break;
            }
            if (line == null) {
                continue;
            }
            ChassisCheck c = ChassisNumber.check(line);
            if (c.value().length() == ChassisNumber.LENGTH
                    && candidates.stream().noneMatch(x -> x.value().equals(c.value()))) {
                candidates.add(new ChassisCandidate(c.value(), confidence, c.problems()));
            }
        }
        Map<String, ScanField> fields = new LinkedHashMap<>();
        List<ScanWarning> warnings = new ArrayList<>();
        if (!candidates.isEmpty()) {
            String top = candidates.get(0).value();
            fields.put("chassisNumber", new ScanField(top, confidence, source));
            makerCheck.expectedPrefix(usableModel(model))
                    .flatMap(wmi -> makerWarning(top, model, wmi))
                    .ifPresent(warnings::add);
        }
        ScanResult r = new ScanResult(null, ScanKind.CHASSIS, source, null, fields, candidates, warnings);
        return logged(r, tenantId, userId, start);
    }

    /** An over-long model is not one the fleet has; skip the lookup rather than query with it. */
    private static String usableModel(String model) {
        return model != null && model.length() > CreateVehicleRequest.MODEL_MAX ? null : model;
    }

    private static Optional<ScanWarning> makerWarning(String chassis, String model, String wmi) {
        if (chassis.startsWith(wmi)) {
            return Optional.empty();
        }
        return Optional.of(new ScanWarning("MAKER_PREFIX_DIFFERS", "chassisNumber",
                "Other " + model.trim() + " bikes in this fleet start with " + wmi
                        + ". Check the first 3 characters."));
    }

    public static final String MSG_OCR_OFF = "Reading photos is switched off. Type the number.";
    public static final String MSG_CHASSIS_NOT_FOUND =
            "No chassis number could be read. Try a sharper photo, or type it.";
    public static final String MSG_CHASSIS_FROM_PHOTO = "Read from the photo \u2014 compare it with the plate.";

    /**
     * A photo of the chassis plate or of the RC. The plate pass reads only the
     * characters a VIN may hold; when it finds no 17-character run (an RC is a
     * printed page, not a plate) the sparse pass reads everything, which also
     * catches the RC's "Chassis No" and "Regn. No" labels. Each pass is a
     * Tesseract run of a second or two, so the second only runs when needed.
     *
     * <p>{@code TenantFilter} skips this path: no pooled connection is held
     * while the photo uploads and OCR runs. The maker-prefix lookup and the
     * log insert each open their own short transaction under the tenant.
     *
     * @param model the vehicle model on the form, for the maker-prefix check
     */
    public ScanResult scanChassisFile(byte[] bytes, String model, UUID tenantId, UUID userId)
            throws UnsupportedDocumentException, IOException {
        return scanChassisFile(Upload.of(bytes), model, tenantId, userId);
    }

    /**
     * As {@link #scanChassisFile(byte[], String, UUID, UUID)}, reading the
     * upload only once a slot is held. Only photos: a PDF, or a file that is
     * not a JPEG or PNG, is refused with {@code PHOTO_ONLY}.
     */
    public ScanResult scanChassisFile(Upload file, String model, UUID tenantId, UUID userId)
            throws UnsupportedDocumentException, IOException {
        long start = System.nanoTime();
        if (!ocr.enabled()) {
            ScanResult off = new ScanResult(null, ScanKind.CHASSIS, ScanSource.NONE, null, Map.of(), List.of(),
                    List.of(new ScanWarning("OCR_OFF", null, MSG_OCR_OFF)));
            return logged(off, tenantId, userId, start);
        }
        ScanResult r;
        acquire();
        try {
            BufferedImage img = photoOnly(file);
            List<String> lines = ocr.read(img, OcrMode.CHASSIS).lines();
            List<ChassisCandidate> candidates = ChassisTextParser.candidates(lines);
            Optional<String> registration = Optional.empty();
            if (candidates.isEmpty()) {
                List<String> sparse = ocr.read(img, OcrMode.SPARSE).lines();
                candidates = ChassisTextParser.candidates(sparse);
                registration = ChassisTextParser.registration(sparse);
            }
            r = fromPhoto(candidates, registration);
        } finally {
            SLOTS.release();
        }
        if (!r.chassisCandidates().isEmpty()) {
            String top = r.chassisCandidates().get(0).value();
            Optional<ScanWarning> maker = Optional.ofNullable(usableModel(model))
                    .flatMap(m -> makerCheck.expectedPrefix(tenantId, m))
                    .flatMap(wmi -> makerWarning(top, model, wmi));
            if (maker.isPresent()) {
                List<ScanWarning> w = new ArrayList<>(r.warnings());
                w.add(maker.get());
                r = new ScanResult(null, r.kind(), r.source(), null, r.fields(), r.chassisCandidates(), w);
            }
        }
        return logged(r, tenantId, userId, start);
    }

    /** The upload as an image; anything but a readable JPEG or PNG is {@code PHOTO_ONLY}. */
    private static BufferedImage photoOnly(Upload file) throws UnsupportedDocumentException, IOException {
        try {
            byte[] bytes = readBounded(file, false);
            if (DocumentSniffer.sniff(bytes) == DocumentType.PDF) {
                throw new UnsupportedDocumentException(UnsupportedDocumentException.PHOTO_ONLY);
            }
            return ImageLoader.load(bytes);
        } catch (UnsupportedDocumentException e) {
            if (UnsupportedDocumentException.UNSUPPORTED_FILE.equals(e.code())) {
                throw new UnsupportedDocumentException(UnsupportedDocumentException.PHOTO_ONLY);
            }
            throw e;
        }
    }

    /**
     * At most {@link #MAX_IMAGE_BYTES} of the upload. One byte more is read
     * to tell "exactly the cap" from "over it"; an oversized file is named by
     * what it starts as, so the refusal reads right for a PDF.
     *
     * @param pdfAllowed false where only photos are taken: an oversized PDF
     *     is then {@code PHOTO_ONLY}, not "this PDF is too large"
     */
    static byte[] readBounded(Upload file, boolean pdfAllowed) throws UnsupportedDocumentException, IOException {
        byte[] bytes;
        try (InputStream in = file.open()) {
            bytes = in.readNBytes(MAX_IMAGE_BYTES + 1);
        }
        if (bytes.length <= MAX_IMAGE_BYTES) {
            return bytes;
        }
        if (DocumentSniffer.sniff(bytes) == DocumentType.PDF) {
            throw new UnsupportedDocumentException(pdfAllowed
                    ? UnsupportedDocumentException.PDF_TOO_LARGE : UnsupportedDocumentException.PHOTO_ONLY);
        }
        throw new UnsupportedDocumentException(UnsupportedDocumentException.IMAGE_TOO_LARGE);
    }

    private static ScanResult fromPhoto(List<ChassisCandidate> candidates, Optional<String> registration) {
        Map<String, ScanField> fields = new LinkedHashMap<>();
        List<ScanWarning> warnings = new ArrayList<>();
        if (!candidates.isEmpty()) {
            fields.put("chassisNumber", new ScanField(candidates.get(0).value(), Confidence.LOW, ScanSource.OCR));
        }
        registration.ifPresent(reg ->
                fields.put("registrationNumber", new ScanField(reg, Confidence.LOW, ScanSource.OCR)));
        if (fields.isEmpty()) {
            warnings.add(new ScanWarning("CHASSIS_NOT_FOUND", "chassisNumber", MSG_CHASSIS_NOT_FOUND));
            return new ScanResult(null, ScanKind.CHASSIS, ScanSource.NONE, null, fields, List.of(), warnings);
        }
        warnings.add(new ScanWarning("READ_FROM_PHOTO", null, MSG_CHASSIS_FROM_PHOTO));
        return new ScanResult(null, ScanKind.CHASSIS, ScanSource.OCR, null, fields, candidates, warnings);
    }

    /** Names only, from the known keys: the column must never become free text. Order kept, repeats dropped. */
    private static List<String> editedFields(List<String> given) {
        if (given == null) {
            return List.of();
        }
        for (String f : given) {
            if (f == null || !ScanFields.KEYS.contains(f)) {
                throw new ValidationException("editedFields", "Unknown field in editedFields.");
            }
        }
        return given.stream().distinct().toList();
    }

    /**
     * Ties a scan to the saved rider or vehicle (named by its public code)
     * and records which fields staff edited. A scan or record from another tenant is invisible under RLS and
     * reads as not found. For an Aadhaar scan the saved number must end in the
     * digits the QR carried: a clerk who retyped a different card's number
     * after scanning this one is caught here, and the scan stays unconfirmed.
     */
    public void confirm(UUID scanId, ConfirmScanRequest req) {
        ScanLog.ScanRow scan = log.find(scanId).orElseThrow(() -> NotFoundException.of("Scan", scanId));
        if (req == null || (req.riderId() == null) == (req.vehicleId() == null)) {
            throw new ValidationException("riderId", "Give either a rider or a vehicle.");
        }
        String code = req.riderId() != null ? req.riderId() : req.vehicleId();
        if (code.length() > ConfirmScanRequest.CODE_MAX) {
            throw new ValidationException(req.riderId() != null ? "riderId" : "vehicleId", "That id is too long.");
        }
        List<String> edited = editedFields(req.editedFields());
        if ((scan.kind() == ScanKind.AADHAAR) != (req.riderId() != null)) {
            throw new ValidationException("riderId", "This scan does not match that record.");
        }
        if (scan.confirmed()) {
            throw new ConflictException("This scan was already confirmed.");
        }
        UUID riderId = null;
        UUID vehicleId = null;
        if (req.riderId() != null) {
            ScanLog.RiderRef rider = log.riderByCode(req.riderId())
                    .orElseThrow(() -> NotFoundException.of("Rider", req.riderId()));
            if (scan.aadhaarLast4() != null
                    && !scan.aadhaarLast4().equals(AadhaarNumber.last4(cipher.decrypt(rider.aadhaarEncrypted())))) {
                throw new ConflictException(MSG_LAST4_MISMATCH, "aadhaarNumber");
            }
            riderId = rider.id();
        } else {
            vehicleId = log.vehicleIdByCode(req.vehicleId())
                    .orElseThrow(() -> NotFoundException.of("Vehicle", req.vehicleId()));
        }
        if (!log.confirm(scanId, riderId, vehicleId, edited)) {
            throw new ConflictException("This scan was already confirmed.");
        }
    }

    public static final String MSG_COPY_OFF = "Keeping copies is switched off.";
    public static final String MSG_COPY_PHOTOS_ONLY = "Copies are kept only for photos of the card.";
    public static final String MSG_COPY_NOT_MASKED = "We couldn't hide the number, so no copy was kept.";
    public static final String MSG_COPY_NOT_SAVED = "The copy couldn't be saved, so none was kept.";
    public static final String COPY_NOT_KEPT = "COPY_NOT_KEPT";
    /** How long a link to a stored copy works. */
    public static final Duration COPY_LINK_TTL = Duration.ofMinutes(5);

    /**
     * @param keepCopy also store a masked copy of the photo. Only a masked
     *     image is ever stored (C26): when the number can't be found to hide,
     *     or the upload is a PDF (there is no rendered page to mask), the scan
     *     still answers and carries a {@code COPY_NOT_KEPT} warning instead.
     */
    public ScanResult scanAadhaarFile(byte[] bytes, String password, boolean keepCopy, UUID tenantId, UUID userId)
            throws UnsupportedDocumentException, PdfPasswordException, IOException {
        return scanAadhaarFile(Upload.of(bytes), password, keepCopy, tenantId, userId);
    }

    /** As the {@code byte[]} form, reading the upload only once a slot is held. */
    public ScanResult scanAadhaarFile(Upload file, String password, boolean keepCopy, UUID tenantId, UUID userId)
            throws UnsupportedDocumentException, PdfPasswordException, IOException {
        if (keepCopy && !store.enabled()) {
            throw new ValidationException("keepCopy", MSG_COPY_OFF);
        }
        ScanResult r;
        MaskedCopy copy = null;
        acquire();
        try {
            long start = System.nanoTime();
            byte[] bytes = readBounded(file, true);
            FileRead read = readFile(bytes, password == null || password.isBlank() ? null : password);
            if (keepCopy) {
                copy = maskedCopy(read);
            }
            r = logged(read.result(), tenantId, userId, start);
        } finally {
            SLOTS.release();
        }
        // Outside the slot and outside any transaction: the upload to the
        // store is network I/O, and neither a parse slot nor a pooled
        // connection should wait on it.
        return copy == null ? r : keep(r, copy, tenantId);
    }

    /** A masked JPEG ready to store, or why there is none. */
    private record MaskedCopy(byte[] jpeg, ScanWarning notKept) {
        static MaskedCopy not(String message) {
            return new MaskedCopy(null, new ScanWarning(COPY_NOT_KEPT, null, message));
        }
    }

    /**
     * Masks the exact image that was scanned: the masker needs OCR boxes in
     * its coordinates, so a scan the QR answered (no OCR yet) is read once
     * more here. Every failure gives no copy rather than an unmasked one.
     *
     * <p>A photo where no QR was found keeps nothing: an old-format QR holds
     * the whole number, and one the finder missed would be stored readable.
     * The number that proves the card must end in the last 4 digits the scan
     * read, when it read them.
     */
    private MaskedCopy maskedCopy(FileRead read) {
        if (read.image() == null) {
            return MaskedCopy.not(MSG_COPY_PHOTOS_ONLY);
        }
        if (read.qr().isEmpty() || !ocr.enabled()) {
            return MaskedCopy.not(MSG_COPY_NOT_MASKED);
        }
        try {
            OcrPage page = read.cardPage() != null ? read.cardPage() : ocr.read(read.image(), OcrMode.CARD);
            Optional<BufferedImage> masked = AadhaarMasker.mask(read.image(), page,
                    read.qr().map(QrHit::region), Optional.ofNullable(last4(read.result())));
            if (masked.isEmpty()) {
                return MaskedCopy.not(MSG_COPY_NOT_MASKED);
            }
            return new MaskedCopy(jpeg(masked.get()), null);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Masking a kept copy failed: {}", e.getClass().getSimpleName());
            return MaskedCopy.not(MSG_COPY_NOT_MASKED);
        }
    }

    private static byte[] jpeg(BufferedImage rgb) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(rgb, "jpg", out)) {
            throw new IOException("No JPEG writer");
        }
        return out.toByteArray();
    }

    /**
     * Stores the copy as {@code {tenantId}/scans/{scanId}.jpg} and records the
     * key on the scan. A store that is down costs the copy, not the scan.
     */
    private ScanResult keep(ScanResult r, MaskedCopy copy, UUID tenantId) {
        if (copy.notKept() != null) {
            return r.withWarning(copy.notKept());
        }
        String key = tenantId + "/scans/" + r.scanId() + ".jpg";
        try {
            store.put(key, copy.jpeg());
        } catch (RuntimeException e) {
            LOG.warn("Storing a masked copy failed: {}", e.getClass().getSimpleName());
            return r.withWarning(new ScanWarning(COPY_NOT_KEPT, null, MSG_COPY_NOT_SAVED));
        }
        boolean recorded;
        try {
            recorded = log.setObjectKey(tenantId, r.scanId(), key);
            if (!recorded) {
                LOG.warn("Recording a masked copy updated no scan row");
            }
        } catch (RuntimeException e) {
            LOG.warn("Recording a masked copy failed: {}", e.getClass().getSimpleName());
            recorded = false;
        }
        if (!recorded) {
            // Nothing points at the object, so neither a viewer nor the sweep would find it.
            deleteQuietly(key);
            return r.withWarning(new ScanWarning(COPY_NOT_KEPT, null, MSG_COPY_NOT_SAVED));
        }
        return r;
    }

    private void deleteQuietly(String key) {
        try {
            store.delete(key);
        } catch (RuntimeException e) {
            LOG.warn("Removing an unrecorded copy failed: {}", e.getClass().getSimpleName());
        }
    }

    /**
     * A short-lived link to the rider's stored copy (rider named by code), and
     * a {@code document_access} row saying who asked (C29). Not found when
     * the rider is another tenant's (RLS), or has no confirmed scan with a
     * copy. The link is never logged.
     */
    public URL copyLink(String riderCode, UUID actorId) {
        if (!store.enabled()) {
            throw NotFoundException.of("Aadhaar copy for rider", riderCode);
        }
        ScanLog.StoredCopy copy = log.copyForRider(riderCode)
                .orElseThrow(() -> NotFoundException.of("Aadhaar copy for rider", riderCode));
        log.recordAccess(copy, actorId);
        return store.presignedGet(copy.objectKey(), COPY_LINK_TTL);
    }

    /** A card has a few dozen printed lines; more than this is not a card. */
    private static final int MAX_TEXT_LINES = 100;
    private static final int MAX_LINE_CHARS = 300;

    /**
     * The QR text a phone decoded, or else the lines its text recogniser read
     * off the card. Lines are bounded before parsing; nothing readable in them
     * comes back as "no QR found".
     */
    public ScanResult parseAadhaar(ParseRequest req, UUID tenantId, UUID userId) {
        long start = System.nanoTime();
        ScanResult r;
        if (req != null && req.qrText() != null && !req.qrText().isBlank()) {
            r = fromQr(req.qrText(), ScanSource.DEVICE_QR);
        } else if (req != null && req.textLines() != null && !req.textLines().isEmpty()) {
            List<String> lines = req.textLines().stream().filter(l -> l != null).limit(MAX_TEXT_LINES)
                    .map(l -> l.length() > MAX_LINE_CHARS ? l.substring(0, MAX_LINE_CHARS) : l).toList();
            r = fromCardLines(lines, ScanSource.DEVICE_OCR).orElseGet(() -> AadhaarFieldMapper.none("QR_NOT_FOUND"));
        } else {
            r = AadhaarFieldMapper.none("QR_NOT_FOUND");
        }
        return logged(r, tenantId, userId, start);
    }

    /**
     * What one upload gave: the result, and for a photo the image as scanned
     * (EXIF-turned, uncropped), where its QR was, and the card OCR pass if
     * one ran, so a kept copy is masked in the same coordinates.
     *
     * @param image null for a PDF
     * @param cardPage null unless OCR read the card
     */
    private record FileRead(ScanResult result, BufferedImage image, Optional<QrHit> qr, OcrPage cardPage) {}

    private FileRead readFile(byte[] bytes, String password)
            throws UnsupportedDocumentException, PdfPasswordException {
        DocumentType type = DocumentSniffer.sniff(bytes);
        if (type == DocumentType.PDF) {
            return new FileRead(readPdf(bytes, password), null, Optional.empty(), null);
        }
        BufferedImage img = ImageLoader.load(bytes);
        Optional<QrHit> hit = findQr(img);
        ScanResult qr = hit.isEmpty() ? AadhaarFieldMapper.none("QR_NOT_FOUND") : fromQr(hit.get().text(), null);
        if (qr.source() != ScanSource.NONE || !ocr.enabled()) {
            return new FileRead(qr, img, hit, null);
        }
        // No QR, or one that would not decode: read the printed text instead.
        OcrPage page = ocr.read(img, OcrMode.CARD);
        return new FileRead(fromCardLines(page.lines(), ScanSource.OCR).orElse(qr), img, hit, page);
    }

    /** Empty when the lines held nothing a card would print. */
    private Optional<ScanResult> fromCardLines(List<String> lines, ScanSource source) {
        ScanResult r = AadhaarFieldMapper.fromCardText(AadhaarCardTextParser.parse(lines), source, today());
        return r.fields().isEmpty() ? Optional.empty() : Optional.of(r);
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
