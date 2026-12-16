package com.evrental.payment;

import com.evrental.auth.JwtPrincipal;
import com.evrental.payment.CollectionResponses.Account;
import com.evrental.payment.CollectionResponses.Collections;
import com.evrental.payment.CollectionResponses.Payment;
import com.evrental.payment.CollectionResponses.Today;
import com.evrental.common.ValidationException;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The money screens: Collections, a rider's account, payments, reversals and
 * the end-of-day count. Mirrors {@code lib/api/payments.ts}.
 *
 * <p>SUPER_ADMIN and FLEET_ADMIN only (RBAC.md, Money). The one exception is a
 * rider's account, which the rider profile shows to fleet staff too.
 */
@RestController
@RequestMapping("/api/v1/payments")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN')")
public class PaymentRunController {

    private final PaymentRunService payments;
    private final BillingClock clock;

    public PaymentRunController(PaymentRunService payments, BillingClock clock) {
        this.payments = payments;
        this.clock = clock;
    }

    @GetMapping("/collections")
    public Collections collections(Authentication authentication) {
        return payments.collections(principal(authentication).tenantId());
    }

    @GetMapping("/riders/{riderId}/account")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN','FLEET_STAFF')")
    public Account account(Authentication authentication, @PathVariable String riderId) {
        JwtPrincipal principal = principal(authentication);
        return payments.account(riderId, principal.userId(), principal.role());
    }

    /** Records money taken. Returns the payment, which is also its receipt. */
    @PostMapping("/collections")
    public Payment record(Authentication authentication, @Valid @RequestBody RecordPaymentRequest request) {
        JwtPrincipal principal = principal(authentication);
        return payments.record(principal.tenantId(), principal.userId(), request);
    }

    @GetMapping("/collections/{paymentId}")
    public Payment payment(@PathVariable UUID paymentId) {
        return payments.payment(paymentId);
    }

    /** Staff may call it too; ReversalPolicy decides which payments, and until when. */
    @PostMapping("/collections/{paymentId}/reverse")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN','FLEET_STAFF')")
    public Payment reverse(Authentication authentication, @PathVariable UUID paymentId,
                           @Valid @RequestBody ReversePaymentRequest request) {
        JwtPrincipal principal = principal(authentication);
        return payments.reverse(principal.userId(), principal.role(), paymentId, request);
    }

    /** The receipt as a PDF, the same page the rider app downloads. */
    @GetMapping(value = "/collections/{paymentId}/receipt", produces = "application/pdf")
    public org.springframework.http.ResponseEntity<byte[]> receipt(@PathVariable UUID paymentId) {
        var pdf = payments.receiptPdf(paymentId);
        var disposition = org.springframework.http.ContentDisposition.attachment().filename(pdf.filename()).build();
        return org.springframework.http.ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(org.springframework.http.MediaType.APPLICATION_PDF).body(pdf.bytes());
    }

    /** Called when the receipt is printed. After that, staff cannot reverse it on their own. */
    @PostMapping("/collections/{paymentId}/receipt-issued")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN','FLEET_STAFF')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void receiptIssued(@PathVariable UUID paymentId) {
        payments.markReceiptIssued(paymentId);
    }

    /**
     * Payments taken on one day ({@code date}, default today) or over a range
     * ({@code from} and {@code to}, both included, both required together).
     */
    @GetMapping("/today")
    public Today today(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (from != null || to != null) {
            if (from == null || to == null) {
                throw new ValidationException(from == null ? "from" : "to", "Pick both a start date and an end date",
                        java.util.Map.of("code", "INVALID_DATE_RANGE"));
            }
            return payments.received(from, to);
        }
        return payments.today(date == null ? clock.today() : date);
    }

    private static JwtPrincipal principal(Authentication authentication) {
        return (JwtPrincipal) authentication.getPrincipal();
    }
}
