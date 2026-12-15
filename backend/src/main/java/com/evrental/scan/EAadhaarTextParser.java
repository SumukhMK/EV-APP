package com.evrental.scan;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pulls the printed fields out of an e-Aadhaar's text.
 *
 * <p>The text is a hint, not proof: only the Secure QR is signed. The parser
 * is therefore forgiving about layout but strict about the number, which must
 * pass the Verhoeff check and must not be the first twelve digits of the
 * sixteen-digit VID printed beside it.
 */
public final class EAadhaarTextParser {

    /**
     * Twelve digits in groups of four, not the head of a VID and not the tail of one.
     * The guard looks only along the same line, and only for another group of exactly
     * four digits, so a pincode on the line above or below cannot hide the number.
     */
    private static final Pattern NUMBER =
            Pattern.compile("(?<!\\b\\d{4}[ \\t])\\b(\\d{4})[ \\t](\\d{4})[ \\t](\\d{4})\\b(?![ \\t]\\d{4}\\b)");
    /** Case and spacing vary on photos ("xxxx  xxxx 1234"); only the last four digits are kept. */
    private static final Pattern MASKED = Pattern.compile("(?i)X{4}\\s*X{4}\\s*(\\d{4})\\b");
    /**
     * "DOB" in any case, OCR's "D0B", or "Date of Birth"; the date's parts may be
     * split by a slash, a hyphen or a dot.
     */
    private static final Pattern DOB = Pattern.compile(
            "(?i)\\b(D[O0]B|Date\\s+of\\s+Birth)\\s*[:/]?\\s*(\\d{2})[/\\-.](\\d{2})[/\\-.](\\d{4})");
    private static final Pattern GENDER =
            Pattern.compile("^\\s*(?:[^\\n]*/\\s*)?(MALE|FEMALE|TRANSGENDER)\\s*$",
                    Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);
    private static final Pattern ADDRESS =
            Pattern.compile("Address\\s*:\\s*(.*?\\b\\d{6})\\b", Pattern.DOTALL);
    /** Letters, spaces, dots for initials, and the apostrophe and hyphen of names like D'Souza or Mary-Ann. */
    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z .'\\-]*");
    /**
     * Stray marks OCR leaves at a line's ends. A trailing dot is kept: it
     * ends an initial ("Ravi K.").
     */
    private static final Pattern EDGE_NOISE = Pattern.compile("^[\\s,.;:|_\\-]+|[\\s,;:|_\\-]+$");
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);

    private EAadhaarTextParser() {}

    public static EAadhaarText parse(String text) {
        String t = text == null ? "" : text;

        String full = null;
        Matcher n = NUMBER.matcher(t);
        while (n.find()) {
            String digits = n.group(1) + n.group(2) + n.group(3);
            if (AadhaarNumber.isValid(digits)) {
                full = digits;
                break;
            }
        }
        boolean masked = false;
        String last4 = null;
        if (full != null) {
            last4 = AadhaarNumber.last4(full);
        } else {
            Matcher m = MASKED.matcher(t);
            if (m.find()) {
                masked = true;
                last4 = m.group(1);
            }
        }

        LocalDate dob = null;
        String name = null;
        Matcher d = DOB.matcher(t);
        if (d.find()) {
            try {
                dob = LocalDate.parse(d.group(2) + "/" + d.group(3) + "/" + d.group(4), DATE);
            } catch (DateTimeParseException ignored) {
                // an unreadable date is simply not pre-filled
            }
            name = lineBefore(t, d.start());
        }

        Matcher g = GENDER.matcher(t);
        String gender = g.find() ? g.group(1).toUpperCase(Locale.ROOT) : null;

        Matcher a = ADDRESS.matcher(t);
        String address = a.find() ? a.group(1).replaceAll("\\s+", " ").trim() : null;

        return new EAadhaarText(name, dob, gender, address, full, last4, masked);
    }

    private static final Pattern NOT_A_NAME = Pattern.compile(
            "(?i)government of india|(S|D|W|C)/O\\b.*|unique identification.*");

    /**
     * The nearest Latin-only line above the one containing {@code pos}. Bilingual cards
     * print the regional-script name first, so non-Latin lines are skipped; the
     * "Government of India" banner and care-of lines are never a name.
     *
     * <p>A printed name starts with a capital. A letters-only line that does not is
     * what English OCR makes of a Hindi label ("ufaa ar"), so it is passed over.
     */
    static String lineBefore(String t, int pos) {
        int end = t.lastIndexOf('\n', pos - 1);
        int guard = 0;
        while (end > 0 && guard++ < 6) {
            int start = t.lastIndexOf('\n', end - 1);
            String line = EDGE_NOISE.matcher(t.substring(start + 1, end)).replaceAll("");
            if (!line.isEmpty() && NAME.matcher(line).matches()) {
                if (NOT_A_NAME.matcher(line).matches()) {
                    return null;
                }
                if (Character.isUpperCase(line.charAt(0))) {
                    return line;
                }
            }
            end = start;
        }
        return null;
    }
}
