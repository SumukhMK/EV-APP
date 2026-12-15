package com.evrental.scan;

import com.evrental.auth.JwtPrincipal;
import com.evrental.scan.ocr.OcrEngine;
import com.evrental.scan.store.DocumentStore;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/scans")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN','FLEET_STAFF')")
public class ScanController {

    private final ScanService scans;
    private final DocumentStore store;
    private final OcrEngine ocr;

    public ScanController(ScanService scans, DocumentStore store, OcrEngine ocr) {
        this.scans = scans;
        this.store = store;
        this.ocr = ocr;
    }

    /**
     * A photo of the card or the e-Aadhaar PDF. {@code password} opens a
     * locked PDF; it is used once and never stored, logged or echoed. It is
     * read only as a multipart part, never from the query string, which ends
     * up in access logs and browser history.
     *
     * <p>{@code TenantFilter} skips this path, so no transaction or pooled
     * connection is held while the file uploads and parses; {@link ScanLog}
     * opens its own for the one insert.
     *
     * <p>{@code keepCopy=true} (a multipart part) also stores a masked copy of
     * a card photo; any other value, or none, keeps nothing.
     */
    @PostMapping("/aadhaar")
    public ScanResult aadhaar(@RequestParam("file") MultipartFile file,
                              @RequestPart(value = "password", required = false) String password,
                              @RequestPart(value = "keepCopy", required = false) String keepCopy,
                              Authentication authentication)
            throws IOException, UnsupportedDocumentException, PdfPasswordException {
        JwtPrincipal principal = (JwtPrincipal) authentication.getPrincipal();
        boolean keep = keepCopy != null && "true".equalsIgnoreCase(keepCopy.trim());
        // The stream, not getBytes(): the bytes are read once a parse slot is held.
        return scans.scanAadhaarFile(file::getInputStream, password, keep,
                principal.tenantId(), principal.userId());
    }

    /**
     * What the phone already decoded itself; nothing is uploaded. A JSON
     * {@code null} body reads as "nothing found" rather than an error.
     */
    @PostMapping("/aadhaar/parse")
    public ScanResult parse(@RequestBody(required = false) ParseRequest request, Authentication authentication) {
        JwtPrincipal principal = (JwtPrincipal) authentication.getPrincipal();
        return scans.parseAadhaar(request, principal.tenantId(), principal.userId());
    }

    /**
     * Typed or device-read chassis text. Small JSON, so it stays under
     * {@code TenantFilter}'s transaction, which the maker-prefix lookup needs.
     */
    @PostMapping("/chassis/parse")
    public ScanResult chassis(@RequestBody(required = false) ParseRequest request,
                              @RequestParam(value = "model", required = false) String model,
                              Authentication authentication) {
        JwtPrincipal principal = (JwtPrincipal) authentication.getPrincipal();
        return scans.parseChassis(request, model, principal.tenantId(), principal.userId());
    }

    /**
     * A photo of the chassis plate or the RC. Like the Aadhaar upload,
     * {@code TenantFilter} skips this path so the upload and OCR hold no
     * pooled connection.
     *
     * @param model the vehicle model on the form, for the maker-prefix check
     */
    @PostMapping("/chassis")
    public ScanResult chassisFile(@RequestParam("file") MultipartFile file,
                                  @RequestParam(value = "model", required = false) String model,
                                  Authentication authentication)
            throws IOException, UnsupportedDocumentException {
        JwtPrincipal principal = (JwtPrincipal) authentication.getPrincipal();
        return scans.scanChassisFile(file::getInputStream, model, principal.tenantId(), principal.userId());
    }

    /** Called once the pre-filled rider or vehicle is saved. */
    @PostMapping("/{id}/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirm(@PathVariable UUID id, @RequestBody ConfirmScanRequest request) {
        scans.confirm(id, request);
    }

    @GetMapping("/capabilities")
    public CapabilitiesResponse capabilities() {
        return new CapabilitiesResponse(ocr.enabled(), store.enabled());
    }
}
