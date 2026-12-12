package com.evrental.rider;

import com.evrental.auth.JwtPrincipal;
import com.evrental.scan.ScanService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The masked Aadhaar copy kept when a rider was scanned in.
 *
 * <p>Admins only: staff scan cards but do not browse stored ones (C29). The
 * copy is never streamed through this server; the response is a five-minute
 * signed link to the private bucket, and each one issued is recorded.
 */
@RestController
@RequestMapping("/api/v1/riders")
public class RiderDocumentController {

    private final ScanService scans;

    public RiderDocumentController(ScanService scans) {
        this.scans = scans;
    }

    /** A link that opens the copy for {@code expiresInSeconds}. */
    public record AadhaarCopyLink(String url, long expiresInSeconds) {}

    /** @param riderId the rider's code, the id the rider API returns */
    @GetMapping("/{riderId}/aadhaar-copy")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN')")
    public AadhaarCopyLink aadhaarCopy(@PathVariable String riderId, Authentication authentication) {
        JwtPrincipal principal = (JwtPrincipal) authentication.getPrincipal();
        String url = scans.copyLink(riderId, principal.userId()).toString();
        return new AadhaarCopyLink(url, ScanService.COPY_LINK_TTL.toSeconds());
    }
}
