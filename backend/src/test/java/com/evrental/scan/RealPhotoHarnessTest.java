package com.evrental.scan;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.evrental.ScanTestBase;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Measures the scanner against real photos, through the real {@link ScanService}
 * (OCR runs only if {@code SCAN_OCR_ENGINE=tesseract} is also set). Skipped unless the environment
 * variable {@code SCAN_SAMPLES_DIR} names a directory; it never fails the build.
 *
 * <h2>Collecting samples</h2>
 * Keep them <b>outside the repository</b> and never commit them. Use only
 * photos whose owner consented to the test and whose Aadhaar number is already
 * masked (first 8 digits covered) so the folder holds nothing a leak could
 * misuse; chassis plates and RCs carry no such restriction beyond consent.
 *
 * <h2>Layout</h2>
 * One directory, flat. Each {@code *.jpg}, {@code *.jpeg}, {@code *.png} or
 * {@code *.pdf} has a sibling with the same base name and {@code .expected.json}
 * (card1.jpg next to card1.expected.json), a JSON object of form field name to
 * expected value, for example
 * {@code {"name": "Ravi Kumar", "dateOfBirth": "1994-03-15", "aadhaarLast4": "9012"}}
 * or {@code {"chassisNumber": "MD2A14AZ5NWL12345"}}. Field names are the ones in
 * {@link ScanFields}. Files without an expected file are ignored.
 *
 * <p>The sample is scanned as a chassis plate or RC when its expected file has
 * a {@code chassisNumber} or a {@code registrationNumber} key (either one), and
 * as an Aadhaar card otherwise.
 *
 * <h2>Output</h2>
 * Per field, how many samples hit and the rate, and how many samples could not
 * be processed at all. Values, expected or read, are never printed, nor is any
 * exception message: CI logs must not carry document content.
 */
@EnabledIfEnvironmentVariable(named = "SCAN_SAMPLES_DIR", matches = ".+")
class RealPhotoHarnessTest extends ScanTestBase {

    @Autowired
    private ScanService scans;

    private static final List<String> EXTENSIONS = List.of(".jpg", ".jpeg", ".png", ".pdf");

    @Test
    void reportsPerFieldHitRate() throws IOException {
        String dir = System.getenv("SCAN_SAMPLES_DIR");
        assumeTrue(dir != null && !dir.isBlank(), "SCAN_SAMPLES_DIR is not set");
        Path root = Path.of(dir);
        assumeTrue(Files.isDirectory(root), "SCAN_SAMPLES_DIR is not a directory");

        ObjectMapper json = new ObjectMapper();
        Map<String, int[]> hits = new TreeMap<>();
        int samples = 0;
        int errors = 0;
        try (Stream<Path> files = Files.list(root)) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                String ext = EXTENSIONS.stream().filter(name::endsWith).findFirst().orElse(null);
                if (ext == null) {
                    continue;
                }
                Path expectedFile = file.resolveSibling(
                        file.getFileName().toString().substring(0, name.length() - ext.length()) + ".expected.json");
                if (!Files.isRegularFile(expectedFile)) {
                    continue;
                }
                samples++;
                // One unreadable sample (bad JSON, unreadable file, a scan
                // that throws) is counted, never printed, and the run goes on.
                try {
                    JsonNode expected = json.readTree(Files.readString(expectedFile));
                    boolean chassis = expected.has("chassisNumber") || expected.has("registrationNumber");
                    Map<String, String> actual = scan(Files.readAllBytes(file), chassis);
                    for (Map.Entry<String, JsonNode> e : expected.properties()) {
                        int[] counts = hits.computeIfAbsent(e.getKey(), k -> new int[2]);
                        counts[1]++;
                        if (e.getValue().asString().equals(actual.get(e.getKey()))) {
                            counts[0]++;
                        }
                    }
                } catch (Exception e) {
                    errors++;
                }
            }
        }
        System.out.println("Real-photo scan accuracy over " + samples + " samples (" + errors
                + " could not be processed)");
        hits.forEach((field, c) -> System.out.printf(Locale.ROOT, "  %-18s %d/%d  %.0f%%%n",
                field, c[0], c[1], 100.0 * c[0] / c[1]));
    }

    /**
     * Field name to the value the scanner read. A scan that throws counts as
     * a sample that could not be processed; its message is never printed.
     */
    private Map<String, String> scan(byte[] bytes, boolean chassis) throws Exception {
        UUID user = superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT id FROM users WHERE email = ?", UUID.class, ADMIN_EMAIL));
        ScanResult r = chassis
                ? scans.scanChassisFile(bytes, null, TENANT, user)
                : scans.scanAadhaarFile(bytes, null, false, TENANT, user);
        Map<String, String> out = new TreeMap<>();
        r.fields().forEach((k, f) -> out.put(k, f.value()));
        if (chassis && !r.chassisCandidates().isEmpty()) {
            out.put("chassisNumber", r.chassisCandidates().get(0).value());
        }
        return out;
    }
}
