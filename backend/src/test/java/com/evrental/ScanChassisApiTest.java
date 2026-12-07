package com.evrental;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Typed or device-read chassis text: cleaned, flagged, logged, and checked against the fleet's makers. */
class ScanChassisApiTest extends ScanTestBase {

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
    void deviceOcrIsMediumAndLogged() throws Exception {
        parse("{\"textLines\":[\"MD2A11CZ50WC12345\",\"short\"],\"deviceSource\":\"OCR\"}", null)
                .andExpect(jsonPath("$.source").value("DEVICE_OCR"))
                .andExpect(jsonPath("$.chassisCandidates.length()").value(1))
                .andExpect(jsonPath("$.chassisCandidates[0].confidence").value("MEDIUM"));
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
}
