package com.evrental.scan;

import com.evrental.scan.AadhaarQrData.QrKind;
import com.evrental.scan.AadhaarQrData.SignatureStatus;
import com.evrental.scan.ScanResult.ScanField;
import com.evrental.scan.ScanResult.ScanWarning;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns raw Aadhaar data into form fields with a confidence each, and the
 * warnings the clerk should see. Pure mapping: no I/O, no logging of values.
 */
public final class AadhaarFieldMapper {

    /** The rider form's address limit. */
    static final int ADDRESS_MAX = 200;
    private static final int MIN_AGE = 18;
    private static final int MAX_AGE = 70;

    private static final String MSG_NOT_IN_QR = "The QR only holds the last 4 digits. Type the full number.";
    private static final String MSG_SIGNATURE = "We couldn't confirm this QR is genuine. Check the details against the card.";
    private static final String MSG_AGE = "Age is under 18 or over 70 — check the date of birth.";
    private static final String MSG_NO_QR = "No QR code found. Try a sharper photo with the QR filling the frame, or type the details.";
    private static final String MSG_UNSUPPORTED = "This QR version isn't supported yet. Type the details.";
    private static final String MSG_FROM_PHOTO = "Read from the photo — check every field.";
    private static final String MSG_YEAR_ONLY = "Only the year of birth is on the card. Enter the full date.";
    private static final String MSG_MISMATCH = "The number doesn't match the QR's last 4 digits.";

    private static final String MSG_NOT_AADHAAR = "This QR code isn't from an Aadhaar card. Scan the QR on the Aadhaar.";
    /** Also the message for QR_TOO_LARGE and any code we have no wording for. */
    private static final String MSG_UNREADABLE = "This QR code couldn't be read. Type the details.";

    private AadhaarFieldMapper() {}

    public static ScanResult fromQr(AadhaarQrData d, ScanSource source, LocalDate today) {
        Map<String, ScanField> f = new LinkedHashMap<>();
        List<ScanWarning> w = new ArrayList<>();
        boolean verified = d.kind() != QrKind.OLD_XML && d.signature() == SignatureStatus.VERIFIED;
        Confidence c = verified ? Confidence.HIGH : Confidence.MEDIUM;

        put(f, "name", d.name(), c, source);
        if (d.dateOfBirth() != null) {
            put(f, "dateOfBirth", d.dateOfBirth().toString(), c, source);
            ageWarning(d.dateOfBirth(), today, w);
        }
        put(f, "gender", gender(d.gender()), c, source);
        put(f, "permanentAddress", address(d), c, source);
        if (!isBlank(d.aadhaarFull())) {
            put(f, "aadhaarNumber", d.aadhaarFull(), c, source);
        } else if (!isBlank(d.aadhaarLast4())) {
            put(f, "aadhaarLast4", d.aadhaarLast4(), c, source);
            w.add(new ScanWarning("AADHAAR_NUMBER_NOT_IN_QR", "aadhaarNumber", MSG_NOT_IN_QR));
        }
        if (!verified && d.kind() != QrKind.OLD_XML) {
            w.add(new ScanWarning("SIGNATURE_NOT_VERIFIED", null, MSG_SIGNATURE));
        }
        SignatureStatus sig = d.kind() == null ? null : d.signature();
        return new ScanResult(null, ScanKind.AADHAAR, source, sig, f, List.of(), w);
    }

    public static ScanResult fromPdfText(EAadhaarText t, LocalDate today) {
        Map<String, ScanField> f = new LinkedHashMap<>();
        List<ScanWarning> w = new ArrayList<>();
        ScanSource s = ScanSource.PDF_TEXT;
        put(f, "name", t.name(), Confidence.HIGH, s);
        if (t.dateOfBirth() != null) {
            put(f, "dateOfBirth", t.dateOfBirth().toString(), Confidence.HIGH, s);
            ageWarning(t.dateOfBirth(), today, w);
        }
        put(f, "gender", t.gender(), Confidence.HIGH, s);
        put(f, "permanentAddress", cut(t.address()), Confidence.MEDIUM, s);
        if (!isBlank(t.aadhaarFull())) {
            Confidence nc = AadhaarNumber.verhoeffOk(t.aadhaarFull()) ? Confidence.HIGH : Confidence.MEDIUM;
            put(f, "aadhaarNumber", t.aadhaarFull(), nc, s);
        } else if (!isBlank(t.aadhaarLast4())) {
            put(f, "aadhaarLast4", t.aadhaarLast4(), Confidence.HIGH, s);
        }
        return new ScanResult(null, ScanKind.AADHAAR, s, null, f, List.of(), w);
    }

    /**
     * Text read from a photo, by the server's OCR or a phone's: every field is a
     * guess, so every field is LOW and the clerk is told to check them all.
     */
    public static ScanResult fromCardText(EAadhaarText t, ScanSource s, LocalDate today) {
        Map<String, ScanField> f = new LinkedHashMap<>();
        List<ScanWarning> w = new ArrayList<>();
        put(f, "name", t.name(), Confidence.LOW, s);
        if (t.dateOfBirth() != null) {
            put(f, "dateOfBirth", t.dateOfBirth().toString(), Confidence.LOW, s);
            ageWarning(t.dateOfBirth(), today, w);
            if (t.dobYearOnly()) {
                w.add(new ScanWarning("DOB_YEAR_ONLY", "dateOfBirth", MSG_YEAR_ONLY));
            }
        }
        put(f, "gender", t.gender(), Confidence.LOW, s);
        put(f, "permanentAddress", cut(t.address()), Confidence.LOW, s);
        if (!isBlank(t.aadhaarFull())) {
            put(f, "aadhaarNumber", t.aadhaarFull(), Confidence.LOW, s);
        } else if (!isBlank(t.aadhaarLast4())) {
            put(f, "aadhaarLast4", t.aadhaarLast4(), Confidence.LOW, s);
        }
        w.add(new ScanWarning("READ_FROM_PHOTO", null, MSG_FROM_PHOTO));
        return new ScanResult(null, ScanKind.AADHAAR, s, null, f, List.of(), w);
    }

    /**
     * QR wins per field; the PDF supplies the full number the Secure QR lacks.
     * When both sides show last 4 digits and they differ, the documents
     * disagree on identity, so nothing is taken from the PDF.
     */
    public static ScanResult merge(ScanResult qr, ScanResult pdf) {
        Map<String, ScanField> f = new LinkedHashMap<>(qr.fields());
        List<ScanWarning> w = new ArrayList<>(qr.warnings());
        String qrLast4 = last4Of(qr);
        String pdfLast4 = last4Of(pdf);
        boolean mismatch = qrLast4 != null && pdfLast4 != null && !qrLast4.equals(pdfLast4);
        if (mismatch) {
            w.add(new ScanWarning("AADHAAR_LAST4_MISMATCH", "aadhaarNumber", MSG_MISMATCH));
        } else {
            pdf.fields().forEach(f::putIfAbsent);
            if (f.containsKey("aadhaarNumber")) {
                w.removeIf(x -> x.code().equals("AADHAAR_NUMBER_NOT_IN_QR"));
            }
            for (ScanWarning pw : pdf.warnings()) {
                if (w.stream().noneMatch(x -> x.code().equals(pw.code()))) {
                    w.add(pw);
                }
            }
        }
        return new ScanResult(null, ScanKind.AADHAAR, qr.source(), qr.signature(), f, List.of(), w);
    }

    private static String last4Of(ScanResult r) {
        ScanField n = r.fields().get("aadhaarNumber");
        if (n != null) {
            return AadhaarNumber.last4(n.value());
        }
        ScanField l = r.fields().get("aadhaarLast4");
        return l == null ? null : l.value();
    }

    public static ScanResult none(String warningCode) {
        String msg = switch (warningCode) {
            case "QR_NOT_FOUND" -> MSG_NO_QR;
            case "UNSUPPORTED_QR_VERSION" -> MSG_UNSUPPORTED;
            case "NOT_AADHAAR_QR" -> MSG_NOT_AADHAAR;
            default -> MSG_UNREADABLE;
        };
        return new ScanResult(null, ScanKind.AADHAAR, ScanSource.NONE, null,
                new LinkedHashMap<>(), List.of(), List.of(new ScanWarning(warningCode, null, msg)));
    }

    private static void ageWarning(LocalDate dob, LocalDate today, List<ScanWarning> w) {
        int age = Period.between(dob, today).getYears();
        if (age < MIN_AGE || age > MAX_AGE) {
            w.add(new ScanWarning("AGE_OUT_OF_RANGE", "dateOfBirth", MSG_AGE));
        }
    }

    private static String gender(String g) {
        if (g == null) {
            return null;
        }
        return switch (g.trim().toUpperCase(Locale.ROOT)) {
            case "M" -> "MALE";
            case "F" -> "FEMALE";
            case "T" -> "TRANSGENDER";
            default -> null;
        };
    }

    private static String address(AadhaarQrData d) {
        String[] parts = {d.careOf(), d.house(), d.street(), d.landmark(), d.location(),
            d.vtc(), d.postOffice(), d.subDistrict(), d.district(), d.state()};
        List<String> kept = new ArrayList<>();
        for (String p : parts) {
            if (isBlank(p)) {
                continue;
            }
            String t = p.trim();
            if (kept.isEmpty() || !kept.get(kept.size() - 1).equalsIgnoreCase(t)) {
                kept.add(t);
            }
        }
        String joined = String.join(", ", kept);
        if (!isBlank(d.pincode())) {
            joined = joined.isEmpty() ? d.pincode().trim() : joined + " " + d.pincode().trim();
        }
        return cut(joined);
    }

    private static String cut(String s) {
        if (s == null) {
            return null;
        }
        return s.length() > ADDRESS_MAX ? s.substring(0, ADDRESS_MAX) : s;
    }

    private static void put(Map<String, ScanField> f, String key, String v, Confidence c, ScanSource s) {
        if (!isBlank(v)) {
            f.put(key, new ScanField(v, c, s));
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
