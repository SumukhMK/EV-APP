package com.evrental.scan;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Cleans up a chassis number read from a photo or typed by hand.
 *
 * <p>A chassis number (VIN) is 17 characters and never uses the letters I, O
 * or Q, precisely because they are mistaken for 1 and 0. So when one turns up
 * it is a misread, and the fix is mechanical: I becomes 1, O and Q become 0.
 */
public final class ChassisNumber {

    public static final int LENGTH = 17;
    public static final String PROBLEM_LENGTH = "LENGTH";
    public static final String PROBLEM_CHARACTERS = "CHARACTERS";
    public static final String PROBLEM_FIXED_LETTERS = "FIXED_LETTERS";

    private ChassisNumber() {}

    /** Uppercase, drop spaces, hyphens and dots, and map the letters VINs never use. */
    public static String normalize(String raw) {
        return fixLetters(strip(raw));
    }

    /** The normalised value, whether it differs from the input, and what is still wrong with it. */
    public static ChassisCheck check(String raw) {
        String input = raw == null ? "" : raw;
        String stripped = strip(input);
        String value = fixLetters(stripped);
        List<String> problems = new ArrayList<>();
        if (!value.equals(stripped)) {
            problems.add(PROBLEM_FIXED_LETTERS);
        }
        if (value.length() != LENGTH) {
            problems.add(PROBLEM_LENGTH);
        }
        if (!value.matches("[A-Z0-9]*")) {
            problems.add(PROBLEM_CHARACTERS);
        }
        return new ChassisCheck(value, !value.equals(input), List.copyOf(problems));
    }

    private static String strip(String raw) {
        return raw == null ? "" : raw.toUpperCase(Locale.ROOT).replaceAll("[\\s\\-.]", "");
    }

    private static String fixLetters(String s) {
        return s.replace('O', '0').replace('Q', '0').replace('I', '1');
    }
}
