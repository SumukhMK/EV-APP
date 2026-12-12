package com.evrental.scan;

import com.evrental.scan.ScanResult.ChassisCandidate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds chassis numbers (and, on an RC, the registration number) in the lines
 * OCR read off a chassis plate or a registration certificate.
 *
 * <p>Stamped plates read badly: OCR splits the number where the stamping is
 * uneven, glues a border mark onto it, and confuses 0 with O. So every run of
 * adjacent words on a line that adds up to 17 characters is a candidate, and
 * so is every 17-character window of a longer run (ranked below exact runs), cleaned the same way a typed number
 * is ({@link ChassisNumber}). On an RC the number sits after a "Chassis No"
 * label, and that one is trusted first. The clerk picks from at most three,
 * with the photo beside them, so every candidate is {@link Confidence#LOW}.
 */
public final class ChassisTextParser {

    /** At most this many candidates are offered; more is a guessing game, not a choice. */
    public static final int MAX_CANDIDATES = 3;

    private static final Pattern RC_LABEL =
            Pattern.compile("(?i)chassis\\s*(no|number)?\\.?\\s*[:\\-]?\\s*([A-Z0-9 ]{15,21})");

    /**
     * The "Regn. No" label and either plate format: the state series (KA 01 AB 1234)
     * or the Bharat series (22 BH 1234 AA). Parts may be split by a space, hyphen or dot.
     */
    private static final Pattern REGISTRATION = Pattern.compile(
            "(?i)\\breg(n|istration)?\\.?\\s*(no|number)?\\.?\\s*[:\\-]?\\s*("
                    + "\\d{2}[\\s\\-.]?BH[\\s\\-.]?\\d{4}[\\s\\-.]?[A-Z]{1,2}(?![A-Z0-9])"
                    + "|[A-Z]{2}[\\s\\-.]?\\d{1,2}[\\s\\-.]?[A-Z]{0,3}[\\s\\-.]?\\d{4}(?!\\d))");

    private static final Pattern PLATE_SEPARATORS = Pattern.compile("[\\s\\-.]");

    private static final Pattern NON_ALNUM = Pattern.compile("[^A-Za-z0-9]+");

    /**
     * A run of words is only a chassis number if it has at least this many
     * digits as read (before O/I/Q become digits). Words like
     * "GOVERNMENTOFINDIA" are 17 letters too, and the letter fixes would
     * otherwise turn them into something digit-shaped.
     */
    private static final int MIN_DIGITS = 4;

    /**
     * A window of a longer run must end in four digits as read, as a VIN's
     * serial does. Without it, a line of printed words that OCR turned
     * digit-heavy ("REG1STRAT10N CERT1F1CATE") yields a slice of itself.
     */
    private static final Pattern WINDOW_END = Pattern.compile("\\d{4}$");

    /**
     * Words printed around a number on an RC, compared as read. A run that
     * takes one in is the label glued onto the number, never the number. "No"
     * with the letter O is a label; a fragment "N0" with a zero may be the VIN.
     */
    private static final Set<String> LABEL_WORDS = Set.of(
            "CHASSIS", "NO", "NUMBER", "VIN", "FRAME", "ENGINE", "ENG", "MOTOR", "REGN", "REG",
            "REGISTRATION", "DATE", "OF", "OWNER", "NAME", "FUEL", "MAKER", "MODEL", "CLASS",
            "COLOUR", "COLOR", "VALID", "UPTO", "TAX");
    /** After one of these on a line, numbers belong to the engine until a chassis label. */
    private static final Set<String> ENGINE_WORDS = Set.of("ENGINE", "ENG", "MOTOR");
    private static final Set<String> CHASSIS_WORDS = Set.of("CHASSIS", "VIN", "FRAME");

    /**
     * Where a VIN's last characters sit. They are the serial and are digits
     * (ISO 3779), so a letter there is a misread: S for 5, B for 8, and so on.
     * Earlier positions may legally hold those letters and are left alone.
     */
    private static final int SERIAL_FROM = 14;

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
                    add(found, stripped.substring(0, ChassisNumber.LENGTH), true, Kind.EXACT);
                }
            }
            String[] tokens = words(line);
            boolean[] engine = engineZone(tokens);
            for (int i = 0; i < tokens.length; i++) {
                if (engine[i]) {
                    continue;
                }
                StringBuilder run = new StringBuilder();
                boolean label = false;
                for (int j = i; j < tokens.length && run.length() < ChassisNumber.LENGTH; j++) {
                    run.append(tokens[j]);
                    label |= isLabel(tokens[j]);
                }
                if (label) {
                    continue;
                }
                if (run.length() == ChassisNumber.LENGTH) {
                    add(found, run.toString(), false, Kind.EXACT);
                } else if (run.length() > ChassisNumber.LENGTH) {
                    // A stamped border or a neighbouring mark glued onto the
                    // number: every 17-character window, trusted less than an
                    // exact run.
                    for (int k = 0; k + ChassisNumber.LENGTH <= run.length(); k++) {
                        String window = run.substring(k, k + ChassisNumber.LENGTH);
                        if (WINDOW_END.matcher(window).find()) {
                            add(found, window, false, Kind.WINDOW);
                        }
                    }
                }
            }
        }
        for (int l = 0; l + 1 < lines.size(); l++) {
            wrapped(found, lines.get(l), lines.get(l + 1));
        }
        List<Found> ranked = found.stream()
                .sorted(Comparator.comparing((Found f) -> !f.labelled())
                        .thenComparing(Found::kind)
                        // A VIN opens with its region letter (ISO 3779; India is M), so of
                        // two windows the one starting with a letter is the likelier number.
                        .thenComparing(f -> f.kind() == Kind.WINDOW && !Character.isLetter(f.check().value().charAt(0)))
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
                return Optional.of(PLATE_SEPARATORS.matcher(m.group(3)).replaceAll("").toUpperCase(Locale.ROOT));
            }
        }
        return Optional.empty();
    }

    /**
     * A number OCR wrapped onto the next line: the end of {@code first} and the
     * start of {@code second} adding up to exactly 17 characters, ending in a
     * serial's four digits. Trusted least, after every run within one line.
     */
    private static void wrapped(List<Found> found, String first, String second) {
        if (first == null || second == null) {
            return;
        }
        String[] head = words(first);
        String[] tail = words(second);
        boolean[] engine = engineZone(head);
        for (int i = 0; i < head.length; i++) {
            if (engine[i]) {
                continue;
            }
            StringBuilder run = new StringBuilder();
            boolean label = false;
            for (int j = i; j < head.length; j++) {
                run.append(head[j]);
                label |= isLabel(head[j]);
            }
            if (label || run.length() >= ChassisNumber.LENGTH) {
                continue;
            }
            for (int j = 0; j < tail.length && run.length() < ChassisNumber.LENGTH; j++) {
                run.append(tail[j]);
                label |= isLabel(tail[j]);
            }
            if (!label && run.length() == ChassisNumber.LENGTH && WINDOW_END.matcher(run).find()) {
                add(found, run.toString(), false, Kind.WRAPPED);
            }
        }
    }

    private static String[] words(String line) {
        String stripped = line.strip();
        return stripped.isEmpty() ? new String[0] : NON_ALNUM.split(stripped);
    }

    private static boolean isLabel(String token) {
        return LABEL_WORDS.contains(token.toUpperCase(Locale.ROOT));
    }

    /** Which words of a line follow an engine label (until a chassis label): an engine number's, not a VIN's. */
    private static boolean[] engineZone(String[] tokens) {
        boolean[] zone = new boolean[tokens.length];
        boolean in = false;
        for (int i = 0; i < tokens.length; i++) {
            String t = tokens[i].toUpperCase(Locale.ROOT);
            if (ENGINE_WORDS.contains(t)) {
                in = true;
            } else if (CHASSIS_WORDS.contains(t)) {
                in = false;
            }
            zone[i] = in;
        }
        return zone;
    }

    /** Letters in a VIN's serial positions read as the digits they look like. */
    private static String fixSerial(String upper) {
        if (upper.length() != ChassisNumber.LENGTH) {
            return upper;
        }
        StringBuilder sb = new StringBuilder(upper);
        for (int k = SERIAL_FROM; k < sb.length(); k++) {
            char d = switch (sb.charAt(k)) {
                case 'S' -> '5';
                case 'B' -> '8';
                case 'Z' -> '2';
                case 'G' -> '6';
                case 'D' -> '0';
                default -> sb.charAt(k);
            };
            sb.setCharAt(k, d);
        }
        return sb.toString();
    }

    private static void add(List<Found> found, String raw, boolean labelled, Kind kind) {
        if (raw.chars().filter(Character::isDigit).count() < MIN_DIGITS) {
            return;
        }
        String upper = raw.toUpperCase(Locale.ROOT);
        String serialFixed = fixSerial(upper);
        ChassisCheck check = ChassisNumber.check(serialFixed);
        if (check.problems().contains(ChassisNumber.PROBLEM_LENGTH)
                || check.problems().contains(ChassisNumber.PROBLEM_CHARACTERS)) {
            return;
        }
        if (!serialFixed.equals(upper) && !check.problems().contains(ChassisNumber.PROBLEM_FIXED_LETTERS)) {
            List<String> problems = new ArrayList<>(check.problems());
            problems.add(0, ChassisNumber.PROBLEM_FIXED_LETTERS);
            check = new ChassisCheck(check.value(), true, List.copyOf(problems));
        }
        int fixes = 0;
        for (int k = 0; k < upper.length(); k++) {
            if (upper.charAt(k) != check.value().charAt(k)) {
                fixes++;
            }
        }
        found.add(new Found(check, labelled, kind, fixes));
    }

    /** How a reading was put together, most trusted first. */
    private enum Kind {
        /** Words on one line adding up to exactly 17 characters. */
        EXACT,
        /** A 17-character slice of a longer run on one line. */
        WINDOW,
        /** The end of one line and the start of the next. */
        WRAPPED
    }

    /** One reading, before ranking. {@code fixes} counts letters swapped for digits. */
    private record Found(ChassisCheck check, boolean labelled, Kind kind, int fixes) {}
}
