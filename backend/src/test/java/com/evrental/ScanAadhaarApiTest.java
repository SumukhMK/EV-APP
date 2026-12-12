package com.evrental;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evrental.scan.PdfFixtures;
import com.evrental.scan.QrImages;
import com.evrental.scan.SecureQrFixtures;
import com.evrental.scan.SecureQrVerifier;
import com.evrental.scan.ocr.OcrBusyException;
import com.evrental.scan.ocr.OcrEngine;
import com.evrental.scan.ocr.OcrMode;
import com.evrental.scan.ocr.OcrPage;
import com.evrental.scan.ocr.OcrWord;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import org.junit.jupiter.api.AfterEach;
import java.security.KeyPair;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockPart;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

/**
 * The Aadhaar scan endpoints end to end: upload, decode, log, and what the
 * log must never hold. The QR fixtures are signed with a key made here, so
 * the verifier the app uses trusts that key instead of UIDAI's.
 */
class ScanAadhaarApiTest extends ScanTestBase {

    private static final KeyPair KEY = SecureQrFixtures.KEY;
    static final String QR_TEXT = SecureQrFixtures.v2(KEY, 0);
    private static final List<String> PDF_LINES = List.of(
            "Ravi Kumar", "DOB: 15/03/1994", "MALE", "2345 6789 0124");

    /**
     * Whether a database transaction was open when the last QR signature was
     * checked. Signature checking happens mid-parse, so this shows whether
     * parsing holds a pooled connection.
     */
    private static final AtomicReference<Boolean> TX_DURING_PARSE = new AtomicReference<>();

    /**
     * What the stub OCR engine does; null means OCR is off, as in a default
     * deployment. Shared with {@link ScanChassisApiTest}, which uses this
     * class's configuration so both run in one Spring context.
     */
    static final AtomicReference<java.util.function.Supplier<OcrPage>> OCR = new AtomicReference<>();

    /** The modes the stub was asked to read with, in order. */
    static final List<OcrMode> OCR_MODES = java.util.Collections.synchronizedList(new ArrayList<>());

    /** Whether a database transaction was open during the last OCR read. */
    static final AtomicReference<Boolean> TX_DURING_OCR = new AtomicReference<>();

    static OcrPage page(List<String> lines) {
        List<OcrWord> words = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            words.add(new OcrWord(lines.get(i), 90, new Rectangle(0, i * 10, 10, 10), i));
        }
        return new OcrPage(words);
    }

    @AfterEach
    void ocrOff() {
        OCR.set(null);
        OCR_MODES.clear();
    }

    /** Also the configuration of {@link ScanChassisApiTest}: same classes, same cached context. */
    @TestConfiguration
    static class FixtureKey {
        @Bean
        @Primary
        OcrEngine stubOcr() {
            return new OcrEngine() {
                @Override
                public boolean enabled() {
                    return OCR.get() != null;
                }

                @Override
                public OcrPage read(BufferedImage img, OcrMode mode) {
                    OCR_MODES.add(mode);
                    TX_DURING_OCR.set(TransactionSynchronizationManager.isActualTransactionActive());
                    return OCR.get().get();
                }
            };
        }

        @Bean
        @Primary
        SecureQrVerifier fixtureVerifier() {
            return new SecureQrVerifier(List.of(KEY.getPublic())) {
                @Override
                public boolean verify(byte[] signed, byte[] signature) {
                    TX_DURING_PARSE.set(TransactionSynchronizationManager.isActualTransactionActive());
                    return super.verify(signed, signature);
                }
            };
        }
    }

    @Test
    void aFileScanHoldsNoTransactionWhileParsing() throws Exception {
        byte[] png = QrImages.png(QrImages.onCard(QrImages.qr(QR_TEXT, 7), 2000, 1300, 300, 10));
        TX_DURING_PARSE.set(null);

        mvc.perform(upload(tokenFor(STAFF_EMAIL), "card.png", png, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signature").value("VERIFIED"));

        assertThat(TX_DURING_PARSE.get()).isFalse();
        Integer rows = asTenant(TENANT, jdbc -> jdbc.queryForObject(
                "SELECT count(*) FROM document_scans", Integer.class));
        assertThat(rows).isEqualTo(1);
    }

    @Test
    void aPasswordInTheQueryStringIsIgnored() throws Exception {
        byte[] pdf = PdfFixtures.pdf(PDF_LINES, null, "RAVI1994", 1);

        mvc.perform(multipart("/api/v1/scans/aadhaar")
                        .file(new MockMultipartFile("file", "e.pdf", "application/pdf", pdf))
                        .queryParam("password", "RAVI1994")
                        .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.details.code").value("PDF_PASSWORD_REQUIRED"));
    }

    @Test
    void aBlankPasswordCountsAsNone() throws Exception {
        byte[] pdf = PdfFixtures.pdf(PDF_LINES, null, "RAVI1994", 1);

        mvc.perform(upload(tokenFor(STAFF_EMAIL), "e.pdf", pdf, "   "))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.details.code").value("PDF_PASSWORD_REQUIRED"));
    }

    @Test
    void aNonMultipartUploadAsksForAFile() throws Exception {
        mvc.perform(post("/api/v1/scans/aadhaar")
                        .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("file"))
                .andExpect(jsonPath("$.message").value("Choose a file to upload"));
    }

    @Test
    void aNullParseBodyFindsNothing() throws Exception {
        mvc.perform(post("/api/v1/scans/aadhaar/parse")
                        .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("null"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("NONE"))
                .andExpect(jsonPath("$.warnings[0].code").value("QR_NOT_FOUND"))
                .andExpect(jsonPath("$.scanId").isNotEmpty());
    }

    @Test
    void staffScansACardPhotoAndOnlyFieldNamesAreLogged() throws Exception {
        byte[] png = QrImages.png(QrImages.onCard(QrImages.qr(QR_TEXT, 7), 2000, 1300, 300, 10));

        mvc.perform(upload(tokenFor(STAFF_EMAIL), "card.png", png, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("AADHAAR"))
                .andExpect(jsonPath("$.source").value("SECURE_QR"))
                .andExpect(jsonPath("$.signature").value("VERIFIED"))
                .andExpect(jsonPath("$.fields.name.value").value(SecureQrFixtures.NAME))
                .andExpect(jsonPath("$.fields.aadhaarLast4.value").value("0124"))
                .andExpect(jsonPath("$.scanId").isNotEmpty());

        Map<String, Object> row = superAdmin(jdbc -> jdbc.queryForMap(
                "SELECT kind, source, signature, array_to_string(fields_found, ',') AS fields, aadhaar_last4 "
                        + "FROM document_scans WHERE tenant_id = ?", TENANT));
        assertThat(row.get("kind")).isEqualTo("AADHAAR");
        assertThat(row.get("source")).isEqualTo("SECURE_QR");
        assertThat(row.get("signature")).isEqualTo("VERIFIED");
        assertThat(((String) row.get("fields")).split(",")).contains("name");
        assertThat(row.get("aadhaar_last4")).isEqualTo("0124");
        Integer leaks = superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT count(*) FROM document_scans WHERE row_to_json(document_scans)::text ILIKE '%Ravi%'",
                Integer.class));
        assertThat(leaks).isZero();
    }

    @Test
    void anEAadhaarPdfMergesTheQrWithTheFullNumberFromItsText() throws Exception {
        byte[] pdf = PdfFixtures.pdf(PDF_LINES, QrImages.qr(QR_TEXT, 6), null, 1);

        mvc.perform(upload(tokenFor(ADMIN_EMAIL), "eaadhaar.pdf", pdf, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("SECURE_QR"))
                .andExpect(jsonPath("$.signature").value("VERIFIED"))
                .andExpect(jsonPath("$.fields.name.value").value(SecureQrFixtures.NAME))
                .andExpect(jsonPath("$.fields.aadhaarNumber.value").value("234567890124"));

        String last4 = superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT aadhaar_last4 FROM document_scans WHERE tenant_id = ?", String.class, TENANT));
        assertThat(last4).isEqualTo("0124");
    }

    @Test
    void aPdfWithNoQrStillReadsItsText() throws Exception {
        byte[] pdf = PdfFixtures.pdf(PDF_LINES, null, null, 1);

        mvc.perform(upload(tokenFor(STAFF_EMAIL), "eaadhaar.pdf", pdf, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("PDF_TEXT"))
                .andExpect(jsonPath("$.fields.aadhaarNumber.value").value("234567890124"));
    }

    @Test
    void aLockedPdfAsksForItsPasswordAndNeverEchoesIt() throws Exception {
        byte[] pdf = PdfFixtures.pdf(PDF_LINES, null, "RAVI1994", 1);
        String token = tokenFor(STAFF_EMAIL);

        mvc.perform(upload(token, "eaadhaar.pdf", pdf, null))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("password"))
                .andExpect(jsonPath("$.details.code").value("PDF_PASSWORD_REQUIRED"))
                .andExpect(jsonPath("$.message").value(
                        "This PDF is locked. Enter its password: first 4 letters of the name in capitals "
                                + "and the year of birth, e.g. RAVI1994."));

        MvcResult wrong = mvc.perform(upload(token, "eaadhaar.pdf", pdf, "KUMA1987"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("password"))
                .andExpect(jsonPath("$.details.code").value("PDF_PASSWORD_WRONG"))
                .andExpect(jsonPath("$.message").value("That password didn't open the PDF."))
                .andReturn();
        assertThat(wrong.getResponse().getContentAsString()).doesNotContain("KUMA1987");

        mvc.perform(upload(token, "eaadhaar.pdf", pdf, "RAVI1994"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("PDF_TEXT"));
    }

    @Test
    void heicPhotosAreRefusedWithAWayForward() throws Exception {
        byte[] heic = {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'h', 'e', 'i', 'c', 0, 0, 0, 0};

        mvc.perform(upload(tokenFor(STAFF_EMAIL), "IMG_0001.HEIC", heic, null))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("file"))
                .andExpect(jsonPath("$.details.code").value("HEIC_NOT_SUPPORTED"))
                .andExpect(jsonPath("$.message").value(
                        "This photo is in HEIC format. Take it as JPEG, or upload a screenshot."));
    }

    @Test
    void aPhotoWithNoQrComesBackEmptyWithAWarning() throws Exception {
        byte[] png = QrImages.png(QrImages.noise(600, 400, 7));

        mvc.perform(upload(tokenFor(STAFF_EMAIL), "blurry.png", png, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("NONE"))
                .andExpect(jsonPath("$.warnings[0].code").value("QR_NOT_FOUND"))
                .andExpect(jsonPath("$.scanId").isNotEmpty());
    }

    @Test
    void parseTakesQrTextReadOnTheDevice() throws Exception {
        String body = new ObjectMapper().writeValueAsString(Map.of("qrText", QR_TEXT, "deviceSource", "QR"));

        mvc.perform(post("/api/v1/scans/aadhaar/parse")
                        .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("DEVICE_QR"))
                .andExpect(jsonPath("$.signature").value("VERIFIED"))
                .andExpect(jsonPath("$.fields.name.value").value(SecureQrFixtures.NAME))
                .andExpect(jsonPath("$.fields.name.source").value("DEVICE_QR"))
                .andExpect(jsonPath("$.scanId").isNotEmpty());

        Integer rows = superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT count(*) FROM document_scans WHERE tenant_id = ? AND source = 'DEVICE_QR'",
                Integer.class, TENANT));
        assertThat(rows).isEqualTo(1);
    }

    @Test
    void parseWithTextLinesNothingReadableFindsNothing() throws Exception {
        mvc.perform(post("/api/v1/scans/aadhaar/parse")
                        .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"textLines\":[\"Ravi Kumar\"],\"deviceSource\":\"OCR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("NONE"))
                .andExpect(jsonPath("$.warnings[0].code").value("QR_NOT_FOUND"));
    }

    @Test
    void parseTakesCardLinesReadOnTheDevice() throws Exception {
        String body = new ObjectMapper().writeValueAsString(Map.of("deviceSource", "OCR", "textLines",
                CARD_LINES));

        mvc.perform(post("/api/v1/scans/aadhaar/parse")
                        .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("DEVICE_OCR"))
                .andExpect(jsonPath("$.fields.name.value").value("Ravi Kumar"))
                .andExpect(jsonPath("$.fields.name.confidence").value("LOW"))
                .andExpect(jsonPath("$.fields.aadhaarNumber.value").value("234567890124"))
                .andExpect(jsonPath("$.fields.aadhaarNumber.source").value("DEVICE_OCR"))
                .andExpect(jsonPath("$.warnings[0].code").value("READ_FROM_PHOTO"));
    }

    private static final List<String> CARD_LINES = List.of(
            "Government of India", "Ravi Kumar", "DOB: 15/03/1994", "MALE", "2345 6789 0124");

    @Test
    void aPhotoWithNoQrIsReadByOcrAtLowConfidence() throws Exception {
        OCR.set(() -> page(CARD_LINES));
        byte[] png = QrImages.png(QrImages.noise(600, 400, 7));

        mvc.perform(upload(tokenFor(STAFF_EMAIL), "card.png", png, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("OCR"))
                .andExpect(jsonPath("$.signature").doesNotExist())
                .andExpect(jsonPath("$.fields.name.value").value("Ravi Kumar"))
                .andExpect(jsonPath("$.fields.name.confidence").value("LOW"))
                .andExpect(jsonPath("$.fields.dateOfBirth.value").value("1994-03-15"))
                .andExpect(jsonPath("$.fields.dateOfBirth.confidence").value("LOW"))
                .andExpect(jsonPath("$.fields.gender.value").value("MALE"))
                .andExpect(jsonPath("$.fields.aadhaarNumber.value").value("234567890124"))
                .andExpect(jsonPath("$.fields.aadhaarNumber.confidence").value("LOW"))
                .andExpect(jsonPath("$.fields.aadhaarNumber.source").value("OCR"))
                .andExpect(jsonPath("$.warnings[?(@.code=='READ_FROM_PHOTO')].message")
                        .value("Read from the photo \u2014 check every field."));
    }

    @Test
    void ocrFindingNothingKeepsTheNoQrWarning() throws Exception {
        OCR.set(() -> page(List.of("smudge")));
        byte[] png = QrImages.png(QrImages.noise(600, 400, 7));

        mvc.perform(upload(tokenFor(STAFF_EMAIL), "card.png", png, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("NONE"))
                .andExpect(jsonPath("$.warnings[0].code").value("QR_NOT_FOUND"));
    }

    @Test
    void aBusyOcrEngineIsAskedToRetryLater() throws Exception {
        OCR.set(() -> {
            throw new OcrBusyException();
        });
        byte[] png = QrImages.png(QrImages.noise(600, 400, 7));

        mvc.perform(upload(tokenFor(STAFF_EMAIL), "card.png", png, null))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.field").value("file"));
    }

    /**
     * Two scans hold both slots (their OCR waits on a latch); a third waits
     * out its few seconds and is told to come back, before its file is read.
     */
    @Test
    void aThirdScanWhileTwoAreReadingIsAskedToRetryLater() throws Exception {
        java.util.concurrent.CountDownLatch inside = new java.util.concurrent.CountDownLatch(2);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        OCR.set(() -> {
            inside.countDown();
            try {
                release.await(30, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return page(List.of("smudge"));
        });
        byte[] png = QrImages.png(QrImages.noise(600, 400, 7));
        String token = tokenFor(STAFF_EMAIL);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            List<java.util.concurrent.Future<Integer>> holders = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                holders.add(pool.submit(() -> mvc.perform(upload(token, "card.png", png, null))
                        .andReturn().getResponse().getStatus()));
            }
            assertThat(inside.await(30, java.util.concurrent.TimeUnit.SECONDS)).isTrue();

            mvc.perform(upload(token, "card.png", png, null))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.field").value("file"))
                    .andExpect(jsonPath("$.message")
                            .value("Other documents are being read right now. Try again in a moment."));

            release.countDown();
            for (java.util.concurrent.Future<Integer> h : holders) {
                assertThat(h.get(30, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(200);
            }
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void aPhotoOverTheCapIsRefusedAsTooLargeAndAnOversizedPdfAsAPdf() throws Exception {
        byte[] jpeg = new byte[com.evrental.scan.ScanService.MAX_IMAGE_BYTES + 1];
        jpeg[0] = (byte) 0xFF;
        jpeg[1] = (byte) 0xD8;
        jpeg[2] = (byte) 0xFF;
        byte[] pdf = java.util.Arrays.copyOf("%PDF-1.7".getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                4 * 1024 * 1024);

        mvc.perform(upload(tokenFor(STAFF_EMAIL), "card.jpg", jpeg, null))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.details.code").value("IMAGE_TOO_LARGE"))
                .andExpect(jsonPath("$.message").value("This image is too large. Use a normal phone photo."));
        mvc.perform(upload(tokenFor(STAFF_EMAIL), "e.pdf", pdf, null))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.details.code").value("PDF_TOO_LARGE"));
    }

    @Test
    void serviceManagerIsRefusedAndAnonymousIsNotSignedIn() throws Exception {
        byte[] png = QrImages.png(QrImages.noise(60, 40, 1));
        String token = tokenFor(SERVICE_MANAGER_EMAIL);

        mvc.perform(upload(token, "card.png", png, null)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/scans/aadhaar/parse")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrText\":\"1\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/scans/capabilities").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        mvc.perform(multipart("/api/v1/scans/aadhaar")
                        .file(new MockMultipartFile("file", "card.png", "image/png", png)))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/scans/capabilities")).andExpect(status().isUnauthorized());
    }

    @Test
    void anotherTenantCannotSeeTheScanLog() throws Exception {
        mvc.perform(post("/api/v1/scans/aadhaar/parse")
                        .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qrText\":\"" + QR_TEXT + "\"}"))
                .andExpect(status().isOk());

        Integer own = asTenant(TENANT, jdbc -> jdbc.queryForObject(
                "SELECT count(*) FROM document_scans", Integer.class));
        Integer other = asTenant(OTHER_TENANT, jdbc -> jdbc.queryForObject(
                "SELECT count(*) FROM document_scans", Integer.class));
        assertThat(own).isEqualTo(1);
        assertThat(other).isZero();
    }

    @Test
    void capabilitiesSayWhatThisDeploymentCanDo() throws Exception {
        mvc.perform(get("/api/v1/scans/capabilities")
                        .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"ocr\":false,\"storage\":false}", true));
    }

    @Test
    void keepingACopyIsRefusedWhenStorageIsOff() throws Exception {
        byte[] png = QrImages.png(QrImages.onCard(QrImages.qr(QR_TEXT, 7), 2000, 1300, 300, 10));

        mvc.perform(upload(tokenFor(STAFF_EMAIL), "card.png", png, null)
                        .part(new MockPart("keepCopy", "true".getBytes(java.nio.charset.StandardCharsets.UTF_8))))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("keepCopy"))
                .andExpect(jsonPath("$.message").value("Keeping copies is switched off."));
        Integer rows = asTenant(TENANT, jdbc -> jdbc.queryForObject(
                "SELECT count(*) FROM document_scans", Integer.class));
        assertThat(rows).isZero();
    }

    private static MockMultipartHttpServletRequestBuilder upload(String token, String name, byte[] bytes,
                                                                 String password) {
        MockMultipartHttpServletRequestBuilder b = multipart("/api/v1/scans/aadhaar");
        b.file(new MockMultipartFile("file", name, "application/octet-stream", bytes));
        if (password != null) {
            b.part(new MockPart("password", password.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        }
        b.header("Authorization", "Bearer " + token);
        return b;
    }
}
