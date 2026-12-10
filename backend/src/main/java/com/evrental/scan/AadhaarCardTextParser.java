package com.evrental.scan;

import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the printed lines of an Aadhaar card photo, from the server's OCR or a
 * phone's.
 *
 * <p>The number, date, gender and address rules are {@link EAadhaarTextParser}'s,
 * so a card and an e-Aadhaar PDF agree on what a valid number looks like. This
 * class only adds what a photo needs: it drops letters in other scripts (OCR turns
 * Devanagari into noise that would otherwise look like a name), falls back to
 * the "Year of Birth" printed on older cards, and recovers what OCR's misreads
 * hide from the PDF's stricter rules: a number with its gaps lost or a digit read
 * as a letter, a gender on the date's line, an address with no colon or a split PIN.
 */
public final class AadhaarCardTextParser {

    private static final Pattern YOB = Pattern.compile(
            "(?i)\\b(?:Year\\s+of\\s+Birth|Y[O0]B)\\s*[:/]?\\s*(\\d{4})\\b");

    /** The oldest year of birth taken as real; anything earlier is a misread. */
    private static final int MIN_BIRTH_YEAR = 1900;

    private static final Pattern LEADING_SEPARATORS = Pattern.compile("^[\\s/|\\-]+");

    /** The line that carries the date of birth, where a gender is sometimes printed too. */
    private static final Pattern BIRTH_LINE = Pattern.compile(
            "(?i)\\b(D[O0]B|Date\\s+of\\s+Birth|Year\\s+of\\s+Birth|Y[O0]B)\\b");
    private static final Pattern GENDER_WORD = Pattern.compile("(?i)\\b(MALE|FEMALE|TRANSGENDER)\\b");

    /**
     * An address with no colon after its label, or a PIN read as "560 001".
     * The PIN never starts with 0, which keeps the Aadhaar number's groups out.
     */
    private static final Pattern LOOSE_ADDRESS = Pattern.compile(
            "(?is)\\bAddress\\b\\s*:?\\s*(.*?)\\b([1-9]\\d{2})\\s?(\\d{3})\\b");

    private static final Pattern VID_LABEL = Pattern.compile("(?i)\\bVID\\b");
    /** Marks OCR leaves at a word's ends, so "0124." still reads as a group of digits. */
    private static final Pattern TOKEN_EDGES = Pattern.compile("^[^0-9A-Za-z|!]+|[^0-9A-Za-z|!]+$");

    private AadhaarCardTextParser() {}

    public static EAadhaarText parse(List<String> lines) {
        List<String> latin = new ArrayList<>();
        if (lines != null) {
            for (String l : lines) {
                String kept = l == null ? "" : LEADING_SEPARATORS.matcher(latinOnly(l)).replaceFirst("").strip();
                if (!kept.isEmpty()) {
                    latin.add(kept);
                }
            }
        }
        String text = String.join("\n", latin);
        EAadhaarText base = EAadhaarTextParser.parse(text);

        String name = base.name();
        LocalDate dob = base.dateOfBirth();
        boolean yearOnly = false;
        if (dob == null) {
            Matcher y = YOB.matcher(text);
            if (y.find()) {
                int year = Integer.parseInt(y.group(1));
                if (year >= MIN_BIRTH_YEAR && year <= Year.now().getValue()) {
                    // Only the year is printed; January 1st is the placeholder the clerk corrects.
                    dob = LocalDate.of(year, 1, 1);
                    yearOnly = true;
                    if (name == null) {
                        name = EAadhaarTextParser.lineBefore(text, y.start());
                    }
                }
            }
        }

        String full = base.aadhaarFull();
        String last4 = base.aadhaarLast4();
        boolean masked = base.masked();
        if (full == null) {
            String read = numberFromLines(latin);
            if (read != null) {
                full = read;
                last4 = AadhaarNumber.last4(read);
                masked = false;
            }
        }

        String gender = base.gender() != null ? base.gender() : genderOnBirthLine(latin);
        String address = base.address() != null ? base.address() : looseAddress(text);

        return new EAadhaarText(name, dob, gender, address, full, last4, masked, yearOnly);
    }

    /**
     * A twelve-digit number from one line, its groups glued or spread and its
     * look-alike letters read as the digits they stand for (O as 0, l as 1, S
     * as 5). Only a word that is at least half real digits is read this way,
     * so a name never turns into a number. The Verhoeff check rejects every
     * single wrong digit, so a misread fixed the wrong way is never taken; a
     * line naming a VID is skipped, and a sixteen-digit run is a VID.
     */
    static String numberFromLines(List<String> lines) {
        for (String line : lines) {
            if (VID_LABEL.matcher(line).find()) {
                continue;
            }
            StringBuilder run = new StringBuilder();
            for (String word : line.split("\\s+")) {
                String core = TOKEN_EDGES.matcher(word).replaceAll("");
                String digits = asDigits(core);
                if (digits != null) {
                    run.append(digits);
                    continue;
                }
                if (isNumber(run)) {
                    return run.toString();
                }
                run.setLength(0);
            }
            if (isNumber(run)) {
                return run.toString();
            }
        }
        return null;
    }

    private static boolean isNumber(CharSequence run) {
        return run.length() == 12 && AadhaarNumber.isValid(run.toString());
    }

    /** The word as digits, or null when it is not mostly digits or holds a letter with no digit look-alike. */
    private static String asDigits(String word) {
        if (word.isEmpty()) {
            return null;
        }
        int real = 0;
        StringBuilder out = new StringBuilder(word.length());
        for (int i = 0; i < word.length(); i++) {
            char ch = word.charAt(i);
            char d = switch (ch) {
                case 'O', 'o', 'D', 'Q' -> '0';
                case 'I', 'l', 'i', '|', '!' -> '1';
                case 'S', 's' -> '5';
                case 'B' -> '8';
                case 'Z', 'z' -> '2';
                default -> ch;
            };
            if (d < '0' || d > '9') {
                return null;
            }
            if (ch == d) {
                real++;
            }
            out.append(d);
        }
        return real * 2 >= word.length() ? out.toString() : null;
    }

    private static String genderOnBirthLine(List<String> lines) {
        for (String line : lines) {
            if (BIRTH_LINE.matcher(line).find()) {
                Matcher g = GENDER_WORD.matcher(line);
                if (g.find()) {
                    return g.group(1).toUpperCase(java.util.Locale.ROOT);
                }
            }
        }
        return null;
    }

    private static String looseAddress(String text) {
        Matcher a = LOOSE_ADDRESS.matcher(text);
        if (!a.find()) {
            return null;
        }
        String body = a.group(1).replaceAll("\\s+", " ").trim();
        String pin = a.group(2) + a.group(3);
        return body.isEmpty() ? pin : body + " " + pin;
    }

    /**
     * Cards print each label in two scripts on one line ("जन्म तिथि / DOB: ..."). The
     * other script's letters are dropped and the Latin part kept; a line that was
     * only another script is left empty and skipped.
     */
    private static String latinOnly(String line) {
        StringBuilder sb = new StringBuilder(line.length());
        line.codePoints().filter(c -> {
                    Character.UnicodeScript sc = Character.UnicodeScript.of(c);
                    return sc == Character.UnicodeScript.LATIN || sc == Character.UnicodeScript.COMMON;
                })
                .forEach(sb::appendCodePoint);
        return sb.toString();
    }
}
