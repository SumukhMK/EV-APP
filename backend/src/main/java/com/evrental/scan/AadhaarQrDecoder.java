package com.evrental.scan;

import com.evrental.scan.AadhaarQrData.QrKind;
import com.evrental.scan.AadhaarQrData.SignatureStatus;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/**
 * Turns the text read from an Aadhaar QR code into card data.
 *
 * <p>Two layouts are in circulation. Cards printed since 2019 carry UIDAI's
 * Secure QR: a gzipped, RSA-signed byte string written out as one long decimal
 * number, in a V1 layout or a V2 layout that adds the last four mobile digits.
 * Older cards carry a plain XML element with no signature at all, which is why
 * the result says whether UIDAI vouches for it.
 *
 * <p>The QR comes from a photo anyone can hand over, so everything here assumes
 * hostile input: the inflated size is capped against zip bombs, the XML parser
 * refuses DTDs so an entity cannot read server files, and nothing from the
 * text goes into an exception message.
 */
public class AadhaarQrDecoder {

    /** Text fields before the photo in a V1 Secure QR: indicator through vtc. */
    public static final int V1_TEXT_FIELDS = 16;
    /** V2 adds the "V2" marker in front and the last four mobile digits after vtc. */
    public static final int V2_TEXT_FIELDS = 18;
    /** RSA-2048 signature at the very end of a Secure QR. */
    public static final int SIGNATURE_BYTES = 256;
    /** A real Secure QR inflates to a few KB; anything past this is not a card. */
    public static final int MAX_INFLATED_BYTES = 65_536;
    /** The densest QR holds 7,089 digits; well beyond that is not a card either. */
    public static final int MAX_TEXT_CHARS = 16_384;

    private static final byte DELIMITER = (byte) 0xFF;
    private static final String OLD_XML_ROOT = "PrintLetterBarcodeData";
    private static final String MALFORMED_PROLOG = "</?xml";
    private static final List<DateTimeFormatter> DOB_FORMATS = List.of(
            strict("dd-MM-uuuu"), strict("dd/MM/uuuu"), strict("uuuu-MM-dd"));

    private final SecureQrVerifier verifier;

    public AadhaarQrDecoder(SecureQrVerifier verifier) {
        this.verifier = verifier;
    }

    public AadhaarQrData decode(String qrText) throws QrDecodeException {
        if (qrText == null || qrText.isBlank()) {
            throw new QrDecodeException(QrDecodeException.NOT_AADHAAR_QR);
        }
        String text = qrText.strip();
        if (text.length() > MAX_TEXT_CHARS) {
            throw new QrDecodeException(QrDecodeException.QR_TOO_LARGE);
        }
        if (text.startsWith(MALFORMED_PROLOG)) {
            // Some old cards were printed with "</?xml" for "<?xml"; the rest is fine.
            text = "<?xml" + text.substring(MALFORMED_PROLOG.length());
        }
        if (text.startsWith("<")) {
            return decodeOldXml(text);
        }
        if (isAsciiDigits(text)) {
            return decodeSecure(text);
        }
        throw new QrDecodeException(QrDecodeException.NOT_AADHAAR_QR);
    }

    // ---- Secure QR -------------------------------------------------------

    private AadhaarQrData decodeSecure(String digits) throws QrDecodeException {
        byte[] data = inflate(toBytes(digits));

        int firstEnd = indexOf(data, DELIMITER, 0);
        if (firstEnd < 0) {
            throw new QrDecodeException(QrDecodeException.NOT_AADHAAR_QR);
        }
        String first = latin1(data, 0, firstEnd);
        QrKind kind;
        int fieldCount;
        if ("V2".equals(first)) {
            kind = QrKind.SECURE_V2;
            fieldCount = V2_TEXT_FIELDS;
        } else if (first.matches("V\\d+")) {
            throw new QrDecodeException(QrDecodeException.UNSUPPORTED_QR_VERSION);
        } else if (first.matches("[0-3]")) {
            kind = QrKind.SECURE_V1;
            fieldCount = V1_TEXT_FIELDS;
        } else {
            throw new QrDecodeException(QrDecodeException.NOT_AADHAAR_QR);
        }

        // Count delimiters rather than split: the photo, hashes and signature
        // after the text are binary and contain 0xFF bytes of their own.
        List<String> fields = new ArrayList<>(fieldCount);
        int start = 0;
        for (int i = 0; i < fieldCount; i++) {
            int end = indexOf(data, DELIMITER, start);
            if (end < 0) {
                throw new QrDecodeException(QrDecodeException.NOT_AADHAAR_QR);
            }
            fields.add(latin1(data, start, end));
            start = end + 1;
        }
        if (data.length - start < SIGNATURE_BYTES) {
            throw new QrDecodeException(QrDecodeException.NOT_AADHAAR_QR);
        }

        // From here on, V1 and V2 share indices: V2 just has the marker in front.
        int o = kind == QrKind.SECURE_V2 ? 1 : 0;
        if (!fields.get(o).matches("[0-3]")) {
            throw new QrDecodeException(QrDecodeException.NOT_AADHAAR_QR);
        }

        int signedLength = data.length - SIGNATURE_BYTES;
        boolean verified = verifier.verify(
                Arrays.copyOfRange(data, 0, signedLength),
                Arrays.copyOfRange(data, signedLength, data.length));

        String referenceId = fields.get(o + 1);
        String dob = fields.get(o + 3);
        LocalDate dateOfBirth = parseDob(dob);
        return new AadhaarQrData(
                kind,
                verified ? SignatureStatus.VERIFIED : SignatureStatus.NOT_VERIFIED,
                blankToNull(fields.get(o + 2)),
                dateOfBirth,
                yearOf(dateOfBirth, dob),
                gender(fields.get(o + 4)),
                blankToNull(fields.get(o + 5)),
                blankToNull(fields.get(o + 8)),
                blankToNull(fields.get(o + 13)),
                blankToNull(fields.get(o + 7)),
                blankToNull(fields.get(o + 9)),
                blankToNull(fields.get(o + 15)),
                blankToNull(fields.get(o + 11)),
                blankToNull(fields.get(o + 14)),
                blankToNull(fields.get(o + 6)),
                blankToNull(fields.get(o + 12)),
                blankToNull(fields.get(o + 10)),
                leadingLast4(referenceId),
                null);
    }

    /** The decimal text as an unsigned big-endian number, sign byte dropped. */
    private static byte[] toBytes(String digits) {
        byte[] bytes = new BigInteger(digits).toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            return Arrays.copyOfRange(bytes, 1, bytes.length);
        }
        return bytes;
    }

    private static byte[] inflate(byte[] gz) throws QrDecodeException {
        if (gz.length < 2 || gz[0] != (byte) 0x1F || gz[1] != (byte) 0x8B) {
            throw new QrDecodeException(QrDecodeException.NOT_AADHAAR_QR);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(gz))) {
            int n;
            while ((n = in.read(buf)) > 0) {
                if (out.size() + n > MAX_INFLATED_BYTES) {
                    throw new QrDecodeException(QrDecodeException.QR_TOO_LARGE);
                }
                out.write(buf, 0, n);
            }
        } catch (IOException e) {
            throw new QrDecodeException(QrDecodeException.NOT_AADHAAR_QR);
        }
        return out.toByteArray();
    }

    /** The reference id starts with the last four Aadhaar digits, then a timestamp. */
    private static String leadingLast4(String referenceId) {
        if (referenceId.length() < 4) {
            return null;
        }
        String head = referenceId.substring(0, 4);
        return isAsciiDigits(head) ? head : null;
    }

    // ---- Old XML QR ------------------------------------------------------

    private AadhaarQrData decodeOldXml(String xml) throws QrDecodeException {
        Element e;
        try {
            DocumentBuilder builder = hardenedFactory().newDocumentBuilder();
            builder.setErrorHandler(SILENT);
            e = builder.parse(new InputSource(new StringReader(xml))).getDocumentElement();
        } catch (ParserConfigurationException | SAXException | IOException ex) {
            throw new QrDecodeException(QrDecodeException.NOT_AADHAAR_QR);
        }
        if (!OLD_XML_ROOT.equals(e.getTagName())) {
            throw new QrDecodeException(QrDecodeException.NOT_AADHAAR_QR);
        }

        String uid = AadhaarNumber.digitsOnly(e.getAttribute("uid"));
        String full = AadhaarNumber.isValid(uid) ? uid : null;
        String rawUid = e.getAttribute("uid").strip();
        // Masked prints ("xxxxxxxx0124") still give the last four.
        String last4 = full != null ? AadhaarNumber.last4(full)
                : rawUid.length() >= 4 && isAsciiDigits(rawUid.substring(rawUid.length() - 4))
                        ? rawUid.substring(rawUid.length() - 4) : null;

        String dob = e.getAttribute("dob");
        LocalDate dateOfBirth = parseDob(dob);
        Integer year = yearOf(dateOfBirth, dob);
        if (year == null) {
            year = yearOf(null, e.getAttribute("yob"));
        }
        return new AadhaarQrData(
                QrKind.OLD_XML,
                SignatureStatus.NOT_SIGNED,
                attr(e, "name"),
                dateOfBirth,
                year,
                gender(e.getAttribute("gender")),
                attr(e, "co"),
                attr(e, "house"),
                attr(e, "street"),
                attr(e, "lm"),
                attr(e, "loc"),
                attr(e, "vtc"),
                attr(e, "po"),
                attr(e, "subdist"),
                attr(e, "dist"),
                attr(e, "state"),
                attr(e, "pc"),
                last4,
                full);
    }

    /** No DTDs, no external entities, no XInclude: the card XML needs none of them. */
    private static DocumentBuilderFactory hardenedFactory() throws ParserConfigurationException {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setFeature("http://xml.org/sax/features/external-general-entities", false);
        f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        f.setXIncludeAware(false);
        f.setExpandEntityReferences(false);
        f.setNamespaceAware(false);
        return f;
    }

    /** The default handler prints parse errors to stderr; the text is personal data. */
    private static final ErrorHandler SILENT = new ErrorHandler() {
        @Override
        public void warning(SAXParseException e) {}

        @Override
        public void error(SAXParseException e) throws SAXException {
            throw e;
        }

        @Override
        public void fatalError(SAXParseException e) throws SAXException {
            throw e;
        }
    };

    private static String attr(Element e, String name) {
        return blankToNull(e.getAttribute(name));
    }

    // ---- shared ----------------------------------------------------------

    private static LocalDate parseDob(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.strip();
        for (DateTimeFormatter f : DOB_FORMATS) {
            try {
                return LocalDate.parse(s, f);
            } catch (DateTimeParseException ignored) {
                // try the next layout
            }
        }
        return null;
    }

    /** From the full date when there is one; some cards print only a year. */
    private static Integer yearOf(LocalDate dob, String raw) {
        if (dob != null) {
            return dob.getYear();
        }
        String s = raw == null ? "" : raw.strip();
        return s.length() == 4 && isAsciiDigits(s) ? Integer.valueOf(s) : null;
    }

    private static String gender(String raw) {
        if (raw == null) {
            return null;
        }
        return switch (raw.strip().toUpperCase(Locale.ROOT)) {
            case "M", "MALE" -> "M";
            case "F", "FEMALE" -> "F";
            case "T", "TRANSGENDER" -> "T";
            default -> null;
        };
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static String latin1(byte[] data, int from, int to) {
        return new String(data, from, to - from, StandardCharsets.ISO_8859_1);
    }

    private static int indexOf(byte[] data, byte b, int from) {
        for (int i = from; i < data.length; i++) {
            if (data[i] == b) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isAsciiDigits(String s) {
        if (s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
    }

    private static DateTimeFormatter strict(String pattern) {
        return DateTimeFormatter.ofPattern(pattern).withResolverStyle(ResolverStyle.STRICT);
    }
}
