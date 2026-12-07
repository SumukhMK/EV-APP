package com.evrental.scan;

import com.evrental.scan.ScanResult.ChassisCandidate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds chassis numbers (and, on an RC, the registration number) in the lines
 * OCR read off a chassis plate or a registration certificate.
 *
 * <p>Stamped plates read badly: OCR splits the number where the stamping is
 * uneven and confuses 0 with O. So every run of adjacent words on a line that
 * adds up to 17 characters is a candidate, cleaned the same way a typed number
 * is ({@link ChassisNumber}). On an RC the number sits after a "Chassis No"
 * label, and that one is trusted first. The clerk picks from at most three,
 * with the photo beside them, so every candidate is {@link Confidence#LOW}.
 */
public final class ChassisTextParser {

    /** At most this many candidates are offered; more is a guessing game, not a choice. */
    public static final int MAX_CANDIDATES = 3;

    private static final Pattern RC_LABEL =
            Pattern.compile("(?i)chassis\\s*(no|number)?\\.?\\s*[:\\-]?\\s*([A-Z0-9 ]{15,21})");

    private static final Pattern REGISTRATION = Pattern.compile(
            "(?i)reg(n|istration)?\\.?\\s*(no|number)?\\.?\\s*[:\\-]?\\s*([A-Z]{2}\\s?\\d{1,2}\\s?[A-Z]{0,3}\\s?\\d{4})");

    private static final Pattern NON_ALNUM = Pattern.compile("[^A-Za-z0-9]+");

    /**
     * A run of words is only a chassis number if it has at least this many
     * digits as read (before O/I/Q become digits). Words like
     * "GOVERNMENTOFINDIA" are 17 letters too, and the letter fixes would
     * otherwise turn them into something digit-shaped.
     */
    private static final int MIN_DIGITS = 4;

    private ChassisTextParser() {}

    /** Best first, distinct, at most {@link #MAX_CANDIDATES}; empty when nothing looks like one. */
    public static List<ChassisCandidate> candidates(List<String> lines) {
        List<Found> found = new ArrayList<>();
        if (lines == null) {
            return List.of();
        }
        for (String line : lines) {
            if (line == null) {
                continue;
            }
            Matcher m = RC_LABEL.matcher(line);
            if (m.find()) {
                String stripped = NON_ALNUM.matcher(m.group(2)).replaceAll("");
                // The label's run is greedy and may take the start of the next word.
                if (stripped.length() >= ChassisNumber.LENGTH) {
                    add(found, stripped.substring(0, ChassisNumber.LENGTH), true);
                }
            }
            String[] tokens = NON_ALNUM.split(line.strip());
            for (int i = 0; i < tokens.length; i++) {
                StringBuilder run = new StringBuilder();
                for (int j = i; j < tokens.length && run.length() < ChassisNumber.LENGTH; j++) {
                    run.append(tokens[j]);
                }
                if (run.length() == ChassisNumber.LENGTH) {
                    add(found, run.toString(), false);
                }
            }
        }
        List<Found> ranked = found.stream()
                .sorted(Comparator.comparing((Found f) -> !f.labelled())
                        .thenComparing(f -> !f.check().problems().isEmpty())
                        .thenComparingInt(Found::fixes))
                .toList();
        List<ChassisCandidate> out = new ArrayList<>();
        for (Found f : ranked) {
            if (out.size() == MAX_CANDIDATES) {
                break;
            }
            if (out.stream().noneMatch(c -> c.value().equals(f.check().value()))) {
                out.add(new ChassisCandidate(f.check().value(), Confidence.LOW, f.check().problems()));
            }
        }
        return List.copyOf(out);
    }

    /** The registration number printed after an RC's "Regn. No" label, spaces dropped. */
    public static Optional<String> registration(List<String> lines) {
        if (lines == null) {
            return Optional.empty();
        }
        for (String line : lines) {
            if (line == null) {
                continue;
            }
            Matcher m = REGISTRATION.matcher(line);
            if (m.find()) {
                return Optional.of(m.group(3).replace(" ", "").toUpperCase(Locale.ROOT));
            }
        }
        return Optional.empty();
    }

    private static void add(List<Found> found, String raw, boolean labelled) {
        if (raw.chars().filter(Character::isDigit).count() < MIN_DIGITS) {
            return;
        }
        ChassisCheck check = ChassisNumber.check(raw);
        if (check.problems().contains(ChassisNumber.PROBLEM_LENGTH)
                || check.problems().contains(ChassisNumber.PROBLEM_CHARACTERS)) {
            return;
        }
        String upper = raw.toUpperCase(Locale.ROOT);
        int fixes = 0;
        for (int k = 0; k < upper.length(); k++) {
            if (upper.charAt(k) != check.value().charAt(k)) {
                fixes++;
            }
        }
        found.add(new Found(check, labelled, fixes));
    }

    /** One reading, before ranking. {@code fixes} counts letters swapped for digits. */
    private record Found(ChassisCheck check, boolean labelled, int fixes) {}
}
