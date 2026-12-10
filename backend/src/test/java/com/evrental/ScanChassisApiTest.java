package com.evrental;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

import com.evrental.scan.QrImages;
import com.evrental.scan.ScanService;
import com.evrental.scan.ocr.OcrBusyException;
import com.evrental.scan.ocr.OcrMode;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Chassis numbers: typed or device-read text, and a photo of the plate or RC
 * read by the server's OCR (stubbed). Each is cleaned, flagged, logged, and
 * checked against the fleet's makers.
 *
 * <p>Runs on {@link ScanAadhaarApiTest}'s configuration, whose stub OCR engine
 * it drives, so the two share one Spring context instead of starting another.
 */
@ContextConfiguration(classes = ScanAadhaarApiTest.FixtureKey.class)
class ScanChassisApiTest extends ScanTestBase {

    @AfterEach
    void ocrOff() {
        ScanAadhaarApiTest.OCR.set(null);
        ScanAadhaarApiTest.OCR_MODES.clear();
    }

    private ResultActions upload(String model) throws Exception {
        var req = multipart("/api/v1/scans/chassis")
                .file(new MockMultipartFile("file", "plate.png", "image/png",
                        QrImages.png(QrImages.noise(600, 400, 3))))
                .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL));
        if (model != null) {
            req.param("model", model);
        }
        return mvc.perform(req);
    }

    private static final List<String> RC_LINES = List.of(
            "Registration Certificate", "Chassis No: MD2A11CZ5OWC12345", "Regn. No: KA01AB1234");

    private ResultActions parse(String body, String model) throws Exception {
        var req = post("/api/v1/scans/chassis/parse")
                .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL))
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (model != null) {
            req = req.param("model", model);
        }
        return mvc.perform(req);
    }

    private void bike(String registry, String chassis, String model) {
        superAdmin(jdbc -> jdbc.update("INSERT INTO vehicles (tenant_id, registry_id, chassis_number, make, model, "
                        + "battery_type, battery_vendor, hub, state, inducted_on) "
                        + "VALUES (?, ?, ?, 'Ather', ?, 'Yuma', 'Yuma', 'Koramangala', 'DEPLOYED', CURRENT_DATE)",
                TENANT, registry, chassis, model));
    }

    @Test
    void aTypedNumberIsCleanedAndFlagged() throws Exception {
        parse("{\"textLines\":[\"md2a11cz5owc12345\"]}", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("CHASSIS"))
                .andExpect(jsonPath("$.source").value("NONE"))
                .andExpect(jsonPath("$.chassisCandidates[0].value").value("MD2A11CZ50WC12345"))
                .andExpect(jsonPath("$.chassisCandidates[0].confidence").value("HIGH"))
                .andExpect(jsonPath("$.chassisCandidates[0].problems[0]").value("FIXED_LETTERS"))
                .andExpect(jsonPath("$.scanId").isNotEmpty());
    }

    @Test
    void deviceOcrIsLowAndLogged() throws Exception {
        parse("{\"textLines\":[\"MD2A11CZ50WC12345\",\"short\"],\"deviceSource\":\"OCR\"}", null)
                .andExpect(jsonPath("$.source").value("DEVICE_OCR"))
                .andExpect(jsonPath("$.chassisCandidates.length()").value(1))
                .andExpect(jsonPath("$.chassisCandidates[0].confidence").value("LOW"))
                .andExpect(jsonPath("$.fields.chassisNumber.confidence").value("LOW"));
        String kind = asTenant(TENANT, jdbc -> jdbc.queryForObject(
                "SELECT kind || '/' || source FROM document_scans", String.class));
        assertThat(kind).isEqualTo("CHASSIS/DEVICE_OCR");
    }

    @Test
    void aDifferentMakerPrefixIsWarned() throws Exception {
        bike("SCN001", "MD2A11CZ50WC00001", "Ather 450X");
        bike("SCN002", "MD2A11CZ50WC00002", "Ather 450X");
        parse("{\"textLines\":[\"ZZZA11CZ50WC12345\"]}", "Ather 450X")
                .andExpect(jsonPath("$.warnings[0].code").value("MAKER_PREFIX_DIFFERS"))
                .andExpect(jsonPath("$.warnings[0].field").value("chassisNumber"))
                .andExpect(jsonPath("$.warnings[0].message").value(
                        "Other Ather 450X bikes in this fleet start with MD2. Check the first 3 characters."));
        parse("{\"textLines\":[\"MD2A11CZ50WC12345\"]}", "Ather 450X")
                .andExpect(jsonPath("$.warnings.length()").value(0));
    }

    @Test
    void oneBikeIsNotEnoughToExpectAPrefix() throws Exception {
        bike("SCN001", "MD2A11CZ50WC00001", "Ather 450X");
        parse("{\"textLines\":[\"ZZZA11CZ50WC12345\"]}", "Ather 450X")
                .andExpect(jsonPath("$.warnings.length()").value(0));
    }

    @Test
    void nothingUsableGivesNoCandidates() throws Exception {
        parse("{\"textLines\":[]}", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chassisCandidates.length()").value(0));
    }

    @Test
    void anOverlongModelSkipsTheMakerCheck() throws Exception {
        String model = "X".repeat(61);
        parse("{\"textLines\":[\"ZZZA11CZ50WC12345\"]}", model)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings.length()").value(0));
    }

    @Test
    void aPlatePhotoOffersCandidatesAtLowConfidence() throws Exception {
        ScanAadhaarApiTest.OCR.set(() -> ScanAadhaarApiTest.page(List.of("MD2A11 CZ5PWC12345", "MD2A11CZ5PWC1234B")));

        upload(null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("CHASSIS"))
                .andExpect(jsonPath("$.source").value("OCR"))
                .andExpect(jsonPath("$.chassisCandidates[0].value").value("MD2A11CZ5PWC12345"))
                .andExpect(jsonPath("$.chassisCandidates[0].confidence").value("LOW"))
                .andExpect(jsonPath("$.fields.chassisNumber.value").value("MD2A11CZ5PWC12345"))
                .andExpect(jsonPath("$.fields.chassisNumber.confidence").value("LOW"))
                .andExpect(jsonPath("$.fields.chassisNumber.source").value("OCR"))
                .andExpect(jsonPath("$.scanId").isNotEmpty());

        assertThat(ScanAadhaarApiTest.OCR_MODES).containsExactly(OcrMode.CHASSIS);
        assertThat(ScanAadhaarApiTest.TX_DURING_OCR.get()).isFalse();
        String logged = asTenant(TENANT, jdbc -> jdbc.queryForObject(
                "SELECT kind || '/' || source || '/' || array_to_string(fields_found, ',') FROM document_scans",
                String.class));
        assertThat(logged).isEqualTo("CHASSIS/OCR/chassisNumber");
    }

    @Test
    void anRcFallsBackToTheSparsePassAndReadsTheRegistration() throws Exception {
        AtomicInteger call = new AtomicInteger();
        ScanAadhaarApiTest.OCR.set(() -> ScanAadhaarApiTest.page(
                call.getAndIncrement() == 0 ? List.of("REG1STRAT10N CERT1F1CATE") : RC_LINES));

        upload(null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chassisCandidates[0].value").value("MD2A11CZ50WC12345"))
                .andExpect(jsonPath("$.chassisCandidates[0].problems[0]").value("FIXED_LETTERS"))
                .andExpect(jsonPath("$.fields.registrationNumber.value").value("KA01AB1234"))
                .andExpect(jsonPath("$.fields.registrationNumber.confidence").value("LOW"));

        assertThat(ScanAadhaarApiTest.OCR_MODES).containsExactly(OcrMode.CHASSIS, OcrMode.SPARSE);
    }

    @Test
    void aPhotoIsCheckedAgainstTheFleetsMakerUnderTheCallersTenant() throws Exception {
        bike("SCN001", "ZZZA11CZ50WC00001", "Ather 450X");
        bike("SCN002", "ZZZA11CZ50WC00002", "Ather 450X");
        ScanAadhaarApiTest.OCR.set(() -> ScanAadhaarApiTest.page(List.of("MD2A11CZ5PWC12345")));

        upload("Ather 450X")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[?(@.code=='MAKER_PREFIX_DIFFERS')].message").value(
                        "Other Ather 450X bikes in this fleet start with ZZZ. Check the first 3 characters."));
    }

    @Test
    void nothingReadableSaysSo() throws Exception {
        ScanAadhaarApiTest.OCR.set(() -> ScanAadhaarApiTest.page(List.of("smudge")));

        upload(null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("NONE"))
                .andExpect(jsonPath("$.chassisCandidates.length()").value(0))
                .andExpect(jsonPath("$.warnings[0].code").value("CHASSIS_NOT_FOUND"));
    }

    @Test
    void ocrOffSaysTypeTheNumber() throws Exception {
        upload(null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("NONE"))
                .andExpect(jsonPath("$.warnings[0].code").value("OCR_OFF"))
                .andExpect(jsonPath("$.warnings[0].field").doesNotExist())
                .andExpect(jsonPath("$.warnings[0].message").value("Reading photos is switched off. Type the number."));
        assertThat(ScanAadhaarApiTest.OCR_MODES).isEmpty();
    }

    @Test
    void aBusyOcrEngineIsAskedToRetryLater() throws Exception {
        ScanAadhaarApiTest.OCR.set(() -> {
            throw new OcrBusyException();
        });

        upload(null).andExpect(status().isServiceUnavailable());
    }

    @Test
    void aPdfIsRefusedWithAskForAPhoto() throws Exception {
        ScanAadhaarApiTest.OCR.set(() -> ScanAadhaarApiTest.page(List.of("MD2A11CZ5PWC12345")));

        mvc.perform(multipart("/api/v1/scans/chassis")
                        .file(new MockMultipartFile("file", "rc.pdf", "application/pdf", "%PDF-1.4\n".getBytes()))
                        .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.details.code").value("PHOTO_ONLY"))
                .andExpect(jsonPath("$.message").value("Upload a photo (JPG or PNG)."));
        assertThat(ScanAadhaarApiTest.OCR_MODES).isEmpty();
    }

    @Test
    void aPhotoOverTheCapIsRefusedAsTooLarge() throws Exception {
        ScanAadhaarApiTest.OCR.set(() -> ScanAadhaarApiTest.page(List.of("MD2A11CZ5PWC12345")));
        byte[] big = new byte[ScanService.MAX_IMAGE_BYTES + 1];
        big[0] = (byte) 0xFF;
        big[1] = (byte) 0xD8;
        big[2] = (byte) 0xFF;

        mvc.perform(multipart("/api/v1/scans/chassis")
                        .file(new MockMultipartFile("file", "plate.jpg", "image/jpeg", big))
                        .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.details.code").value("IMAGE_TOO_LARGE"));
    }

    @Test
    void serviceManagerIsRefused() throws Exception {
        mvc.perform(multipart("/api/v1/scans/chassis")
                        .file(new MockMultipartFile("file", "plate.png", "image/png",
                                QrImages.png(QrImages.noise(60, 40, 1))))
                        .header("Authorization", "Bearer " + tokenFor(SERVICE_MANAGER_EMAIL)))
                .andExpect(status().isForbidden());
    }
}
