package com.evrental.scan;

/**
 * The rules an Aadhaar number must satisfy before it is worth storing.
 *
 * <p>A 12-digit string that merely looks right is not enough: UIDAI appends a
 * Verhoeff check digit and never issues numbers starting 0 or 1. Checking both
 * catches the typo or misread digit at the counter, where it can still be
 * fixed, instead of after the rider has left.
 */
public final class AadhaarNumber {

    /** Verhoeff multiplication table. */
    private static final int[][] D = {
        {0, 1, 2, 3, 4, 5, 6, 7, 8, 9},
        {1, 2, 3, 4, 0, 6, 7, 8, 9, 5},
        {2, 3, 4, 0, 1, 7, 8, 9, 5, 6},
        {3, 4, 0, 1, 2, 8, 9, 5, 6, 7},
        {4, 0, 1, 2, 3, 9, 5, 6, 7, 8},
        {5, 9, 8, 7, 6, 0, 4, 3, 2, 1},
        {6, 5, 9, 8, 7, 1, 0, 4, 3, 2},
        {7, 6, 5, 9, 8, 2, 1, 0, 4, 3},
        {8, 7, 6, 5, 9, 3, 2, 1, 0, 4},
        {9, 8, 7, 6, 5, 4, 3, 2, 1, 0}
    };

    /** Verhoeff permutation table. */
    private static final int[][] P = {
        {0, 1, 2, 3, 4, 5, 6, 7, 8, 9},
        {1, 5, 7, 6, 2, 8, 3, 0, 9, 4},
        {5, 8, 0, 3, 7, 9, 6, 1, 4, 2},
        {8, 9, 1, 6, 0, 4, 3, 5, 2, 7},
        {9, 4, 5, 3, 1, 2, 6, 8, 7, 0},
        {4, 2, 8, 6, 5, 7, 3, 9, 0, 1},
        {2, 7, 9, 3, 8, 0, 6, 4, 1, 5},
        {7, 0, 4, 6, 9, 1, 3, 2, 5, 8}
    };

    private AadhaarNumber() {}

    /** Twelve digits, first digit 2-9, Verhoeff check digit correct. */
    public static boolean isValid(String digits) {
        return digits != null
                && digits.length() == 12
                && isAsciiDigits(digits)
                && digits.charAt(0) >= '2'
                && verhoeffOk(digits);
    }

    /** True when the Verhoeff checksum over all digits (check digit included) is zero. */
    public static boolean verhoeffOk(String digits) {
        if (digits == null || digits.isEmpty() || !isAsciiDigits(digits)) {
            return false;
        }
        int c = 0;
        int n = digits.length();
        for (int i = 0; i < n; i++) {
            int digit = digits.charAt(n - 1 - i) - '0';
            c = D[c][P[i % 8][digit]];
        }
        return c == 0;
    }

    /** The last four digits, the only part safe to show or log. */
    public static String last4(String digits) {
        return digits.length() <= 4 ? digits : digits.substring(digits.length() - 4);
    }

    /** Drops everything that is not a digit, so "2345 6789 0124" reads as typed on the card. */
    public static String digitsOnly(String raw) {
        return raw == null ? "" : raw.replaceAll("\\D", "");
    }

    private static boolean isAsciiDigits(String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
    }
}
