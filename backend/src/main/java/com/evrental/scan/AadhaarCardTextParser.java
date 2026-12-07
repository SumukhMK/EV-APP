package com.evrental.scan;

import java.time.LocalDate;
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
 * Devanagari into noise that would otherwise look like a name), and it falls back
 * to the "Year of Birth" printed on older cards.
 */
public final class AadhaarCardTextParser {

    private static final Pattern YOB = Pattern.compile("Year of Birth\\s*[:/]?\\s*(\\d{4})", Pattern.CASE_INSENSITIVE);

    private static final Pattern LEADING_SEPARATORS = Pattern.compile("^[\\s/|\\-]+");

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
        if (base.dateOfBirth() != null) {
            return base;
        }
        Matcher y = YOB.matcher(text);
        if (!y.find()) {
            return base;
        }
        // Only the year is printed; January 1st is the placeholder the clerk corrects.
        LocalDate dob = LocalDate.of(Integer.parseInt(y.group(1)), 1, 1);
        String name = base.name() != null ? base.name() : EAadhaarTextParser.lineBefore(text, y.start());
        return new EAadhaarText(name, dob, base.gender(), base.address(),
                base.aadhaarFull(), base.aadhaarLast4(), base.masked(), true);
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
