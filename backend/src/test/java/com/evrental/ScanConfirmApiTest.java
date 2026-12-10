package com.evrental;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evrental.common.AadhaarCipher;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/** The confirm step: what it records, and the checks that keep a wrong save from sticking. */
class ScanConfirmApiTest extends ScanTestBase {

    @Autowired
    private AadhaarCipher cipher;

    private UUID scan(UUID tenant, String kind, String last4) {
        return superAdmin(jdbc -> jdbc.queryForObject(
                "INSERT INTO document_scans (tenant_id, kind, source, fields_found, aadhaar_last4, duration_ms) "
                        + "VALUES (?, ?, 'SECURE_QR', ARRAY['name'], ?, 5) RETURNING id",
                UUID.class, tenant, kind, last4));
    }

    private UUID rider(UUID tenant, String aadhaar) {
        UUID id = UUID.randomUUID();
        superAdmin(jdbc -> jdbc.update("INSERT INTO riders (id, rider_code, tenant_id, name, phone, "
                        + "plan_amount_paise, deposit_held_paise, billing_day, payment_day, payment_mode, "
                        + "platform, onboarded_on, aadhaar_encrypted) "
                        + "VALUES (?, ?, ?, 'Ravi Kumar', '9000000001', 0, 0, 'MONDAY', 'MONDAY', 'UPI', "
                        + "'Swiggy', CURRENT_DATE, ?)",
                id, code(id), tenant, cipher.encrypt(aadhaar)));
        return id;
    }

    /** The rider code the API shows for this rider; confirm is called with it, as the web does. */
    private static String code(UUID riderId) {
        return "SCN" + riderId.toString().substring(0, 6);
    }

    private org.springframework.test.web.servlet.ResultActions confirm(String token, UUID scan, String body)
            throws Exception {
        return mvc.perform(post("/api/v1/scans/" + scan + "/confirm")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void confirmRecordsTheRiderAndWhatStaffEdited() throws Exception {
        UUID scan = scan(TENANT, "AADHAAR", "0124");
        UUID rider = rider(TENANT, "234567890124");

        confirm(tokenFor(STAFF_EMAIL), scan,
                "{\"riderId\":\"" + code(rider) + "\",\"editedFields\":[\"name\"]}")
                .andExpect(status().isNoContent());

        var row = superAdmin(jdbc -> jdbc.queryForMap(
                "SELECT rider_id, edited_fields::text AS edited, confirmed_at FROM document_scans WHERE id = ?",
                scan));
        assertThat(row.get("rider_id")).isEqualTo(rider);
        assertThat(row.get("edited")).isEqualTo("{name}");
        assertThat(row.get("confirmed_at")).isNotNull();
    }

    @Test
    void aSecondConfirmIsRefused() throws Exception {
        UUID scan = scan(TENANT, "AADHAAR", "0124");
        UUID rider = rider(TENANT, "234567890124");
        String body = "{\"riderId\":\"" + code(rider) + "\",\"editedFields\":[]}";
        String token = tokenFor(STAFF_EMAIL);
        confirm(token, scan, body).andExpect(status().isNoContent());
        confirm(token, scan, body).andExpect(status().isConflict());
    }

    @Test
    void aMismatchedLast4IsRefusedAndLeavesTheScanUnconfirmed() throws Exception {
        UUID scan = scan(TENANT, "AADHAAR", "0124");
        UUID rider = rider(TENANT, "498765432102");

        confirm(tokenFor(STAFF_EMAIL), scan, "{\"riderId\":\"" + code(rider) + "\",\"editedFields\":[]}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.field").value("aadhaarNumber"))
                .andExpect(jsonPath("$.message").value("The number doesn't match the QR's last 4 digits."));

        Object confirmedAt = superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT confirmed_at FROM document_scans WHERE id = ?", Object.class, scan));
        assertThat(confirmedAt).isNull();
    }

    @Test
    void anotherTenantsScanIsNotFound() throws Exception {
        UUID scan = scan(TENANT, "AADHAAR", "0124");
        UUID rival = rider(OTHER_TENANT, "234567890124");

        confirm(tokenFor(OTHER_FLEET_ADMIN_EMAIL), scan, "{\"riderId\":\"" + code(rival) + "\",\"editedFields\":[]}")
                .andExpect(status().isNotFound());
    }

    @Test
    void anotherTenantsRiderIsNotFound() throws Exception {
        UUID scan = scan(TENANT, "AADHAAR", "0124");
        UUID rival = rider(OTHER_TENANT, "234567890124");

        confirm(tokenFor(STAFF_EMAIL), scan, "{\"riderId\":\"" + code(rival) + "\",\"editedFields\":[]}")
                .andExpect(status().isNotFound());
    }

    @Test
    void exactlyOneOfRiderAndVehicleIsRequired() throws Exception {
        UUID scan = scan(TENANT, "AADHAAR", "0124");
        confirm(tokenFor(STAFF_EMAIL), scan, "{\"editedFields\":[]}").andExpect(status().isUnprocessableContent());
    }

    private String edited(UUID scan) {
        return superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT edited_fields::text FROM document_scans WHERE id = ?", String.class, scan));
    }

    @Test
    void anUnknownEditedFieldIsRefusedAndLeavesTheScanUnconfirmed() throws Exception {
        UUID scan = scan(TENANT, "AADHAAR", "0124");
        UUID rider = rider(TENANT, "234567890124");
        confirm(tokenFor(STAFF_EMAIL), scan,
                "{\"riderId\":\"" + code(rider) + "\",\"editedFields\":[\"name\",\"Ravi Kumar\"]}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("editedFields"))
                .andExpect(jsonPath("$.message").value("Unknown field in editedFields."));
        confirm(tokenFor(STAFF_EMAIL), scan,
                "{\"riderId\":\"" + code(rider) + "\",\"editedFields\":[null]}")
                .andExpect(status().isUnprocessableContent());
        Object confirmedAt = superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT confirmed_at FROM document_scans WHERE id = ?", Object.class, scan));
        assertThat(confirmedAt).isNull();
    }

    @Test
    void duplicateEditedFieldsCollapseInOrder() throws Exception {
        UUID scan = scan(TENANT, "AADHAAR", "0124");
        UUID rider = rider(TENANT, "234567890124");
        confirm(tokenFor(STAFF_EMAIL), scan,
                "{\"riderId\":\"" + code(rider) + "\",\"editedFields\":[\"name\",\"gender\",\"name\"]}")
                .andExpect(status().isNoContent());
        assertThat(edited(scan)).isEqualTo("{name,gender}");
    }

    @Test
    void aMissingEditedFieldsListStoresAnEmptyArray() throws Exception {
        UUID scan = scan(TENANT, "AADHAAR", "0124");
        UUID rider = rider(TENANT, "234567890124");
        confirm(tokenFor(STAFF_EMAIL), scan, "{\"riderId\":\"" + code(rider) + "\"}").andExpect(status().isNoContent());
        assertThat(edited(scan)).isEqualTo("{}");
    }

    @Test
    void aChassisScanConfirmsAgainstAVehicleByItsRegistryId() throws Exception {
        UUID scan = scan(TENANT, "CHASSIS", null);
        UUID vehicle = superAdmin(jdbc -> jdbc.queryForObject(
                "INSERT INTO vehicles (tenant_id, registry_id, chassis_number, make, model, battery_type, "
                        + "battery_vendor, hub, state, inducted_on) VALUES (?, 'SCN900', 'MD2A11CZ50WC12345', "
                        + "'Ather', 'Ather 450X', 'Yuma', 'Yuma', 'Koramangala', 'DEPLOYED', CURRENT_DATE) "
                        + "RETURNING id", UUID.class, TENANT));
        confirm(tokenFor(STAFF_EMAIL), scan,
                "{\"vehicleId\":\"SCN900\",\"editedFields\":[\"chassisNumber\"]}")
                .andExpect(status().isNoContent());
        var row = superAdmin(jdbc -> jdbc.queryForMap(
                "SELECT vehicle_id, edited_fields::text AS edited FROM document_scans WHERE id = ?", scan));
        assertThat(row.get("vehicle_id")).isEqualTo(vehicle);
        assertThat(row.get("edited")).isEqualTo("{chassisNumber}");
    }

    @Test
    void aChassisScanCannotConfirmAgainstARider() throws Exception {
        UUID scan = scan(TENANT, "CHASSIS", null);
        UUID rider = rider(TENANT, "234567890124");
        confirm(tokenFor(STAFF_EMAIL), scan, "{\"riderId\":\"" + code(rider) + "\",\"editedFields\":[]}")
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void aRiderCodeConfirmsAndStoresTheInternalId() throws Exception {
        UUID scan = scan(TENANT, "AADHAAR", "0124");
        UUID rider = rider(TENANT, "234567890124");

        confirm(tokenFor(STAFF_EMAIL), scan, "{\"riderId\":\"" + code(rider) + "\",\"editedFields\":[]}")
                .andExpect(status().isNoContent());

        UUID stored = superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT rider_id FROM document_scans WHERE id = ?", UUID.class, scan));
        assertThat(stored).isEqualTo(rider);
    }

    @Test
    void anUnknownOrInternalIdIsNotFound() throws Exception {
        UUID scan = scan(TENANT, "CHASSIS", null);
        String token = tokenFor(STAFF_EMAIL);
        confirm(token, scan, "{\"vehicleId\":\"NOSUCH1\",\"editedFields\":[]}").andExpect(status().isNotFound());
        UUID rider = rider(TENANT, "234567890124");
        UUID aadhaarScan = scan(TENANT, "AADHAAR", "0124");
        confirm(token, aadhaarScan, "{\"riderId\":\"" + rider.toString().substring(0, 8) + "\",\"editedFields\":[]}")
                .andExpect(status().isNotFound());
    }

    @Test
    void anOverlongIdIsRefused() throws Exception {
        UUID scan = scan(TENANT, "CHASSIS", null);
        confirm(tokenFor(STAFF_EMAIL), scan, "{\"vehicleId\":\"" + "X".repeat(21) + "\",\"editedFields\":[]}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.field").value("vehicleId"));
    }

    @Test
    void anotherTenantsVehicleCodeIsNotFound() throws Exception {
        UUID scan = scan(TENANT, "CHASSIS", null);
        superAdmin(jdbc -> jdbc.update(
                "INSERT INTO vehicles (tenant_id, registry_id, chassis_number, make, model, battery_type, "
                        + "battery_vendor, hub, state, inducted_on) VALUES (?, 'SCN901', 'MD2A11CZ50WC12346', "
                        + "'Ather', 'Ather 450X', 'Yuma', 'Yuma', 'Koramangala', 'DEPLOYED', CURRENT_DATE)",
                OTHER_TENANT));

        confirm(tokenFor(STAFF_EMAIL), scan, "{\"vehicleId\":\"SCN901\",\"editedFields\":[]}")
                .andExpect(status().isNotFound());
    }

    @Test
    void aCodeInOtherCaseStillConfirms() throws Exception {
        UUID scan = scan(TENANT, "AADHAAR", "0124");
        UUID rider = rider(TENANT, "234567890124");

        confirm(tokenFor(STAFF_EMAIL), scan, "{\"riderId\":\"" + code(rider).toLowerCase() + "\",\"editedFields\":[]}")
                .andExpect(status().isNoContent());
    }
}
