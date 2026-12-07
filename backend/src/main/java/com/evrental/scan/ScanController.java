package com.evrental.scan;

import com.evrental.auth.JwtPrincipal;
import java.io.IOException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/scans")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN','FLEET_STAFF')")
public class ScanController {

    private final ScanService scans;
    private final ScanProperties properties;

    public ScanController(ScanService scans, ScanProperties properties) {
        this.scans = scans;
        this.properties = properties;
    }

    /**
     * A photo of the card or the e-Aadhaar PDF. {@code password} opens a
     * locked PDF; it is used once and never stored, logged or echoed.
     */
    @PostMapping("/aadhaar")
    public ScanResult aadhaar(@RequestParam("file") MultipartFile file,
                              @RequestParam(value = "password", required = false) String password,
                              Authentication authentication)
            throws IOException, UnsupportedDocumentException, PdfPasswordException {
        JwtPrincipal principal = (JwtPrincipal) authentication.getPrincipal();
        return scans.scanAadhaarFile(file.getBytes(), password, principal.tenantId(), principal.userId());
    }

    /** What the phone already decoded itself; nothing is uploaded. */
    @PostMapping("/aadhaar/parse")
    public ScanResult parse(@RequestBody ParseRequest request, Authentication authentication) {
        JwtPrincipal principal = (JwtPrincipal) authentication.getPrincipal();
        return scans.parseAadhaar(request, principal.tenantId(), principal.userId());
    }

    @GetMapping("/capabilities")
    public CapabilitiesResponse capabilities() {
        return new CapabilitiesResponse(properties.ocrAvailable(), properties.storageEnabled());
    }
}
