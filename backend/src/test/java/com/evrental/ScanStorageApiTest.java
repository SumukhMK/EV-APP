package com.evrental;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evrental.common.AadhaarCipher;
import com.evrental.scan.PdfFixtures;
import com.evrental.scan.QrImages;
import com.evrental.scan.ocr.OcrMode;
import com.evrental.scan.ocr.OcrPage;
import com.evrental.scan.ocr.OcrWord;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockPart;
import org.springframework.test.web.servlet.ResultActions;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Keeping a masked copy of the card (C26), reading it back through a signed
 * link (C27, C29), all against a real MinIO.
 */
class ScanStorageApiTest extends ScanStorageTestBase {

    /** Where the stub OCR "reads" the three groups of 234567890124 on the test card. */
    private static final Rectangle G1 = new Rectangle(100, 400, 80, 30);
    private static final Rectangle G2 = new Rectangle(200, 400, 80, 30);
    private static final Rectangle G3 = new Rectangle(300, 400, 80, 30);
    private static final int GREY = 128;

    @Autowired
    private AadhaarCipher cipher;

    /**
     * A card grey where the number is printed, so masking shows as black on
     * grey, with a QR that is not an Aadhaar one: the finder sees a code, it
     * decodes to nothing, and the scan reads the printed text. A copy is only
     * kept when a QR was found, so the masker knows where it is.
     */
    private static BufferedImage card() {
        BufferedImage img = cardWithoutQr();
        Graphics2D g = img.createGraphics();
        g.drawImage(QrImages.qr("not an aadhaar code", 7), 500, 40, null);
        g.dispose();
        return img;
    }

    private static BufferedImage cardWithoutQr() {
        BufferedImage img = new BufferedImage(800, 500, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 800, 500);
        g.setColor(new Color(GREY, GREY, GREY));
        for (Rectangle r : List.of(G1, G2, G3)) {
            g.fillRect(r.x, r.y, r.width, r.height);
        }
        g.dispose();
        return img;
    }

    private static OcrPage numberPage(Rectangle g1, Rectangle g2, Rectangle g3) {
        return new OcrPage(List.of(
                new OcrWord("Ravi", 90, new Rectangle(100, 100, 60, 30), 0),
                new OcrWord("Kumar", 90, new Rectangle(170, 100, 80, 30), 0),
                new OcrWord("DOB:", 90, new Rectangle(100, 200, 60, 30), 1),
                new OcrWord("15/03/1994", 90, new Rectangle(170, 200, 140, 30), 1),
                new OcrWord("MALE", 90, new Rectangle(100, 300, 60, 30), 2),
                new OcrWord("2345", 90, g1, 3),
                new OcrWord("6789", 90, g2, 3),
                new OcrWord("0124", 90, g3, 3)));
    }

    private static int luma(BufferedImage img, int x, int y) {
        int rgb = img.getRGB(x, y);
        return (((rgb >> 16) & 0xff) + ((rgb >> 8) & 0xff) + (rgb & 0xff)) / 3;
    }

    private static int centreLuma(BufferedImage img, Rectangle r) {
        return luma(img, (int) r.getCenterX(), (int) r.getCenterY());
    }

    private ResultActions upload(String email, String name, byte[] bytes, String keepCopy) throws Exception {
        var b = multipart("/api/v1/scans/aadhaar");
        b.file(new MockMultipartFile("file", name, "application/octet-stream", bytes));
        if (keepCopy != null) {
            b.part(new MockPart("keepCopy", keepCopy.getBytes(StandardCharsets.UTF_8)));
        }
        b.header("Authorization", "Bearer " + tokenFor(email));
        return mvc.perform(b);
    }

    private String objectKey(UUID scanId) {
        return superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT object_key FROM document_scans WHERE id = ?", String.class, scanId));
    }

    private static UUID scanId(ResultActions r) throws Exception {
        JsonNode body = new ObjectMapper().readTree(r.andReturn().getResponse().getContentAsString());
        return UUID.fromString(body.get("scanId").asString());
    }

    @Test
    void capabilitiesSayCopiesCanBeKept() throws Exception {
        mvc.perform(get("/api/v1/scans/capabilities")
                        .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"ocr\":false,\"storage\":true}", true));
    }

    @Test
    void aKeptCopyIsStoredWithTheFirstEightDigitsBlackedOut() throws Exception {
        ScanAadhaarApiTest.OCR.set(() -> numberPage(G1, G2, G3));

        ResultActions r = upload(STAFF_EMAIL, "card.png", QrImages.png(card()), "true")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("OCR"))
                .andExpect(jsonPath("$.warnings[?(@.code == 'COPY_NOT_KEPT')]").isEmpty());

        UUID scan = scanId(r);
        String key = TENANT + "/scans/" + scan + ".jpg";
        assertThat(objectKey(scan)).isEqualTo(key);
        assertThat(keys()).containsExactly(key);
        HeadObjectResponse head = S3.headObject(b -> b.bucket(BUCKET).key(key));
        assertThat(head.contentType()).isEqualTo("image/jpeg");
        assertThat(head.serverSideEncryption()).isEqualTo(ServerSideEncryption.AES256);

        BufferedImage stored = ImageIO.read(new ByteArrayInputStream(getObject(key)));
        assertThat(stored.getWidth()).isEqualTo(800);
        assertThat(stored.getHeight()).isEqualTo(500);
        assertThat(centreLuma(stored, G1)).isLessThan(40);
        assertThat(centreLuma(stored, G2)).isLessThan(40);
        assertThat(centreLuma(stored, G3)).isBetween(GREY - 30, GREY + 30);
        // The scan's one OCR pass was reused for the mask, not repeated.
        assertThat(ScanAadhaarApiTest.OCR_MODES).containsExactly(OcrMode.CARD);
    }

    @Test
    void aCardReadFromItsQrIsStillMaskedAndSoIsTheQr() throws Exception {
        BufferedImage qr = QrImages.qr(ScanAadhaarApiTest.QR_TEXT, 7);
        BufferedImage img = QrImages.onCard(qr, 2000, 1300, 300, 10);
        Rectangle n1 = new Rectangle(1000, 1100, 80, 30);
        Rectangle n2 = new Rectangle(1100, 1100, 80, 30);
        Rectangle n3 = new Rectangle(1200, 1100, 80, 30);
        ScanAadhaarApiTest.OCR.set(() -> numberPage(n1, n2, n3));

        ResultActions r = upload(STAFF_EMAIL, "card.png", QrImages.png(img), "true")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("SECURE_QR"));

        String key = objectKey(scanId(r));
        assertThat(key).isNotNull();
        BufferedImage stored = ImageIO.read(new ByteArrayInputStream(getObject(key)));
        assertThat(centreLuma(stored, n1)).isLessThan(40);
        assertThat(centreLuma(stored, n2)).isLessThan(40);
        // The code's light modules are gone: the whole printed code is one black block.
        int light = 0;
        for (int y = 10 + qr.getHeight() / 10; y < 10 + qr.getHeight() * 9 / 10; y += 5) {
            for (int x = 300 + qr.getWidth() / 10; x < 300 + qr.getWidth() * 9 / 10; x += 5) {
                if (luma(stored, x, y) > 100) {
                    light++;
                }
            }
        }
        assertThat(light).isZero();
        // The QR answered the scan, so OCR ran only to find the number to hide.
        assertThat(ScanAadhaarApiTest.OCR_MODES).containsExactly(OcrMode.CARD);
    }

    @Test
    void noCopyIsKeptWhenTheNumberCannotBeFound() throws Exception {
        ScanAadhaarApiTest.OCR.set(() -> new OcrPage(List.of(
                new OcrWord("Ravi", 90, new Rectangle(100, 100, 60, 30), 0),
                new OcrWord("Kumar", 90, new Rectangle(170, 100, 80, 30), 0))));

        ResultActions r = upload(STAFF_EMAIL, "card.png", QrImages.png(card()), "true")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[?(@.code == 'COPY_NOT_KEPT')].message")
                        .value("We couldn't hide the number, so no copy was kept."));

        assertThat(objectKey(scanId(r))).isNull();
        assertThat(keys()).isEmpty();
    }

    @Test
    void noCopyIsKeptOfAPhotoWhereNoQrWasFound() throws Exception {
        ScanAadhaarApiTest.OCR.set(() -> numberPage(G1, G2, G3));

        ResultActions r = upload(STAFF_EMAIL, "card.png", QrImages.png(cardWithoutQr()), "true")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("OCR"))
                .andExpect(jsonPath("$.warnings[?(@.code == 'COPY_NOT_KEPT')].message")
                        .value("We couldn't hide the number, so no copy was kept."));

        assertThat(objectKey(scanId(r))).isNull();
        assertThat(keys()).isEmpty();
    }

    @Test
    void noCopyIsKeptWithoutOcr() throws Exception {
        upload(STAFF_EMAIL, "card.png", QrImages.png(card()), "true")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[?(@.code == 'COPY_NOT_KEPT')].message")
                        .value("We couldn't hide the number, so no copy was kept."));
        assertThat(keys()).isEmpty();
    }

    @Test
    void aPdfIsScannedButNoCopyIsKept() throws Exception {
        byte[] pdf = PdfFixtures.pdf(List.of("Ravi Kumar", "DOB: 15/03/1994", "MALE", "2345 6789 0124"),
                null, null, 1);

        ResultActions r = upload(STAFF_EMAIL, "e.pdf", pdf, "true")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("PDF_TEXT"))
                .andExpect(jsonPath("$.warnings[?(@.code == 'COPY_NOT_KEPT')].message")
                        .value("Copies are kept only for photos of the card."));

        assertThat(objectKey(scanId(r))).isNull();
        assertThat(keys()).isEmpty();
    }

    @Test
    void withoutKeepCopyNothingIsStored() throws Exception {
        ScanAadhaarApiTest.OCR.set(() -> numberPage(G1, G2, G3));

        upload(STAFF_EMAIL, "card.png", QrImages.png(card()), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[?(@.code == 'COPY_NOT_KEPT')]").isEmpty());
        assertThat(keys()).isEmpty();
    }

    // --- reading a copy back -------------------------------------------------

    private UUID rider(UUID tenant, String code) {
        UUID id = UUID.randomUUID();
        superAdmin(jdbc -> jdbc.update("INSERT INTO riders (id, rider_code, tenant_id, name, phone, "
                        + "plan_amount_paise, deposit_held_paise, billing_day, payment_day, payment_mode, "
                        + "platform, onboarded_on, aadhaar_encrypted) "
                        + "VALUES (?, ?, ?, 'Ravi Kumar', '9000000001', 0, 0, 'MONDAY', 'MONDAY', 'UPI', "
                        + "'Swiggy', CURRENT_DATE, ?)",
                id, code, tenant, cipher.encrypt("234567890124")));
        return id;
    }

    /** A confirmed scan of the rider with a stored copy; returns the object key. */
    private String storedCopy(UUID tenant, UUID rider) {
        UUID scan = UUID.randomUUID();
        String key = tenant + "/scans/" + scan + ".jpg";
        superAdmin(jdbc -> jdbc.update("INSERT INTO document_scans (id, tenant_id, kind, source, fields_found, "
                        + "aadhaar_last4, duration_ms, rider_id, confirmed_at, object_key) "
                        + "VALUES (?, ?, 'AADHAAR', 'OCR', ARRAY['name'], '0124', 5, ?, now(), ?)",
                scan, tenant, rider, key));
        putObject(key, "masked-jpeg".getBytes(StandardCharsets.UTF_8));
        return key;
    }

    private int accessRows() {
        return superAdmin(jdbc -> jdbc.queryForObject("SELECT count(*) FROM document_access WHERE tenant_id = ?",
                Integer.class, TENANT));
    }

    private ResultActions copyLink(String email, String riderCode) throws Exception {
        return mvc.perform(get("/api/v1/riders/" + riderCode + "/aadhaar-copy")
                .header("Authorization", "Bearer " + tokenFor(email)));
    }

    @Test
    void anAdminGetsAShortLivedLinkAndTheViewIsRecorded() throws Exception {
        UUID rider = rider(TENANT, "SCNCOPY1");
        storedCopy(TENANT, rider);

        ResultActions r = copyLink(ADMIN_EMAIL, "scncopy1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresInSeconds").value(300));

        String url = new ObjectMapper().readTree(r.andReturn().getResponse().getContentAsString())
                .get("url").asString();
        HttpClient http = HttpClient.newHttpClient();
        HttpResponse<byte[]> signed = http.send(HttpRequest.newBuilder(URI.create(url)).build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(signed.statusCode()).isEqualTo(200);
        assertThat(new String(signed.body(), StandardCharsets.UTF_8)).isEqualTo("masked-jpeg");
        // The bucket is private: the same address without the signature is refused.
        String unsigned = url.substring(0, url.indexOf('?'));
        assertThat(http.send(HttpRequest.newBuilder(URI.create(unsigned)).build(),
                HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(403);

        Map<String, Object> row = superAdmin(jdbc -> jdbc.queryForMap(
                "SELECT a.rider_id, u.email FROM document_access a JOIN users u ON u.id = a.actor_id "
                        + "WHERE a.tenant_id = ?", TENANT));
        assertThat(row.get("rider_id")).isEqualTo(rider);
        assertThat(row.get("email")).isEqualTo(ADMIN_EMAIL);
    }

    @Test
    void staffCannotOpenStoredCopies() throws Exception {
        UUID rider = rider(TENANT, "SCNCOPY2");
        storedCopy(TENANT, rider);

        copyLink(STAFF_EMAIL, "SCNCOPY2").andExpect(status().isForbidden());
        assertThat(accessRows()).isZero();
    }

    @Test
    void anotherFleetsAdminSeesNoCopy() throws Exception {
        UUID rider = rider(TENANT, "SCNCOPY3");
        storedCopy(TENANT, rider);

        copyLink(OTHER_FLEET_ADMIN_EMAIL, "SCNCOPY3").andExpect(status().isNotFound());
        assertThat(accessRows()).isZero();
    }

    @Test
    void aRiderWithoutAConfirmedCopyIsNotFound() throws Exception {
        UUID rider = rider(TENANT, "SCNCOPY4");
        superAdmin(jdbc -> jdbc.update("INSERT INTO document_scans (tenant_id, kind, source, fields_found, "
                        + "duration_ms, rider_id, object_key) "
                        + "VALUES (?, 'AADHAAR', 'OCR', ARRAY['name'], 5, ?, 'x/scans/y.jpg')",
                TENANT, rider));

        copyLink(ADMIN_EMAIL, "SCNCOPY4").andExpect(status().isNotFound());
        assertThat(accessRows()).isZero();
    }
}
