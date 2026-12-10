package com.evrental.scan;

import static org.assertj.core.api.Assertions.assertThat;

import com.evrental.scan.ScanResult.ChassisCandidate;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Regression corpus for the text parsers: lines as OCR hands them over, and
 * the fields that should come out. The cases live in
 * {@code src/test/resources/scan/golden/}, one JSON array per document kind.
 *
 * <p>Each case is either {@code pass} or {@code known_gap}. A {@code pass}
 * case must produce every expected field. A {@code known_gap} case records a
 * reading the parser gets wrong today and must <em>still</em> get wrong: when
 * a change fixes it, this test fails until the case is marked {@code pass},
 * so a fix is recorded and can never quietly regress again.
 *
 * <p>Only the keys listed under {@code expect} are checked; a {@code null}
 * value means the field must not be read. All data is invented: the Aadhaar
 * numbers merely pass the Verhoeff check.
 *
 * <p>Aadhaar keys: name, dateOfBirth (ISO), gender, address, aadhaarFull,
 * aadhaarLast4, masked, dobYearOnly. Chassis keys: top (the first candidate),
 * candidates (the whole list, in order), registration.
 */
class OcrGoldenCorpusTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @TestFactory
    Stream<DynamicTest> aadhaarCardLines() throws IOException {
        return cases("aadhaar-card-lines.json", lines -> {
            EAadhaarText t = AadhaarCardTextParser.parse(lines);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("name", t.name());
            out.put("dateOfBirth", t.dateOfBirth() == null ? null : t.dateOfBirth().toString());
            out.put("gender", t.gender());
            out.put("address", t.address());
            out.put("aadhaarFull", t.aadhaarFull());
            out.put("aadhaarLast4", t.aadhaarLast4());
            out.put("masked", t.masked());
            out.put("dobYearOnly", t.dobYearOnly());
            return out;
        });
    }

    @TestFactory
    Stream<DynamicTest> chassisLines() throws IOException {
        return cases("chassis-lines.json", lines -> {
            List<String> values = ChassisTextParser.candidates(lines).stream().map(ChassisCandidate::value).toList();
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("top", values.isEmpty() ? null : values.get(0));
            out.put("candidates", values);
            out.put("registration", ChassisTextParser.registration(lines).orElse(null));
            return out;
        });
    }

    private static Stream<DynamicTest> cases(String file, Function<List<String>, Map<String, Object>> parse)
            throws IOException {
        JsonNode all;
        try (InputStream in = OcrGoldenCorpusTest.class.getResourceAsStream("/scan/golden/" + file)) {
            assertThat(in).as(file).isNotNull();
            all = JSON.readTree(in);
        }
        List<DynamicTest> tests = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            JsonNode c = all.get(i);
            String id = c.get("id").asString();
            String status = c.get("status").asString();
            assertThat(status).as(id + " status").isIn("pass", "known_gap");
            List<String> lines = strings(c.get("lines"));
            JsonNode expect = c.get("expect");
            tests.add(DynamicTest.dynamicTest("[" + status + "] " + id, () -> {
                List<String> misses = misses(expect, parse.apply(lines));
                if (status.equals("pass")) {
                    assertThat(misses).as(id + " should read as expected").isEmpty();
                } else {
                    assertThat(misses)
                            .as(id + " is marked known_gap but now reads as expected: mark it pass")
                            .isNotEmpty();
                }
            }));
        }
        return tests.stream();
    }

    /** One line per expected key whose actual value differs. */
    private static List<String> misses(JsonNode expect, Map<String, Object> actual) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, JsonNode> e : expect.properties()) {
            assertThat(actual).as("unknown expect key").containsKey(e.getKey());
            Object want = value(e.getValue());
            Object got = actual.get(e.getKey());
            if (!Objects.equals(want, got)) {
                out.add(e.getKey() + ": expected " + want + " but read " + got);
            }
        }
        return out;
    }

    private static Object value(JsonNode n) {
        if (n == null || n.isNull()) {
            return null;
        }
        if (n.isBoolean()) {
            return n.asBoolean();
        }
        if (n.isArray()) {
            return strings(n);
        }
        return n.asString();
    }

    private static List<String> strings(JsonNode arr) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < arr.size(); i++) {
            out.add(arr.get(i).asString());
        }
        return out;
    }
}
