package com.evrental.rider;

import com.evrental.auth.JwtPrincipal;
import com.evrental.common.NotFoundException;
import com.evrental.common.ValidationException;
import com.evrental.payment.BillingClock;
import com.evrental.payment.BillingPeriod;
import com.evrental.payment.PaymentRunService;
import com.evrental.service.CreateServiceJobRequest;
import com.evrental.service.ServiceJobService;
import com.evrental.service.ServiceJobSource;
import com.evrental.service.ServiceQueue;
import com.evrental.service.DamageCategory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Rider endpoints take their subject exclusively from the authenticated account. */
@RestController
@RequestMapping("/api/v1/rider/me")
public class RiderWorkspaceController {
    private final JdbcTemplate jdbc;
    private final RiderService riders;
    private final PaymentRunService payments;
    private final ServiceJobService jobs;
    private final BillingClock clock;

    public RiderWorkspaceController(JdbcTemplate jdbc, RiderService riders, PaymentRunService payments,
                                   ServiceJobService jobs, BillingClock clock) {
        this.jdbc = jdbc;
        this.riders = riders;
        this.payments = payments;
        this.jobs = jobs;
        this.clock = clock;
    }

    private Rider ownRider(JwtPrincipal principal) {
        UUID id = jdbc.queryForList("SELECT id FROM riders WHERE login_user_id = ? AND tenant_id = ?",
                        UUID.class, principal.userId(), principal.tenantId()).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Your login has no linked rider record. Contact your fleet administrator."));
        return riders.findById(id);
    }

    record Payment(UUID paymentId, String receipt, LocalDate date, long amount, String kind, boolean reversed) {}
    record Ticket(String id, String vehicle, String issue, String status, Instant opened, Instant closed) {}
    record Event(String ticket, String stage, Instant at) {}
    record Vehicle(String model, String registration, String hub, String battery) {}
    record Workspace(RiderDetailResponse rider, Vehicle vehicle, long balance, LocalDate nextDue,
                     List<Payment> payments, List<Ticket> tickets, List<Event> events) {}

    @GetMapping
    Workspace get(@AuthenticationPrincipal JwtPrincipal caller) {
        Rider rider = ownRider(caller);
        var profile = riders.toDetailResponse(rider);
        var account = payments.account(rider.getRiderCode(), caller.userId(), caller.role());
        var history = account.lines().stream()
                .filter(line -> line.paymentId() != null)
                .map(line -> new Payment(line.paymentId(), line.receiptNo(), line.date(), Math.abs(line.amount()), line.kind(), line.reversed()))
                .toList();
        var tickets = jdbc.query("""
                SELECT j.job_code, v.registry_id, j.damage_notes, j.status, j.created_on, j.closed_on
                FROM service_jobs j JOIN vehicles v ON v.id = j.vehicle_id
                WHERE j.rider_id = ? ORDER BY j.created_on DESC, j.id
                """, (rs, i) -> new Ticket(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getTimestamp(5).toInstant(), rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant()), rider.getId());
        var events = jdbc.query("""
                SELECT j.job_code, e.queue, e.occurred_on FROM service_job_events e
                JOIN service_jobs j ON e.job_id = j.id WHERE j.rider_id = ? ORDER BY e.occurred_on, e.id
                """, (rs, i) -> new Event(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()), rider.getId());
        Vehicle vehicle = jdbc.query("SELECT model, registration_number, hub, battery_type FROM vehicles WHERE registry_id = ?",
                (rs, i) -> new Vehicle(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)),
                profile.currentVehicleId()).stream().findFirst().orElse(null);
        return new Workspace(profile, vehicle, account.owes(), vehicle == null ? null :
                BillingPeriod.endOnOrAfter(rider.getBillingDay(), clock.today()), history, tickets, events);
    }

    enum RequestType { SERVICE, RSA }

    @PostMapping(value = "/payments/{paymentId}/receipt", produces = "application/pdf")
    public org.springframework.http.ResponseEntity<byte[]> downloadReceipt(
            @AuthenticationPrincipal JwtPrincipal caller, @PathVariable UUID paymentId) {
        var pdf = payments.issueRiderReceipt(ownRider(caller), paymentId);
        var disposition = org.springframework.http.ContentDisposition.attachment().filename(pdf.filename()).build();
        return org.springframework.http.ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(org.springframework.http.MediaType.APPLICATION_PDF).body(pdf.bytes());
    }
    record ServiceRequest(@NotNull RequestType type, @NotNull DamageCategory damage, @NotBlank @Size(max = 2000) String issue,
                          @Size(max = 100) String location) {}

    @PostMapping("/tickets")
    @ResponseStatus(HttpStatus.CREATED)
    Ticket submit(@AuthenticationPrincipal JwtPrincipal caller, @Valid @RequestBody ServiceRequest request) {
        Rider rider = ownRider(caller);
        String vehicle = riders.toResponse(rider).currentVehicleId();
        if (vehicle == null) throw new ValidationException("vehicle", "You need an assigned vehicle to request service");
        if (request.type() == RequestType.RSA && (request.location() == null || request.location().isBlank()))
            throw new ValidationException("location", "Enter your location for roadside assistance");
        var source = request.type() == RequestType.RSA ? ServiceJobSource.RSA : ServiceJobSource.WALK_IN;
        var intake = new CreateServiceJobRequest(vehicle, rider.getRiderCode(), source, request.damage(),
                request.issue().trim(), ServiceQueue.ASSESSMENT, request.location(), null, null, rider.getName(), null, null);
        var job = jobs.open(intake, caller.tenantId(), caller.userId(), rider.getName());
        return new Ticket(job.getJobCode(), vehicle, job.getDamageNotes(), job.getStatus().name(), job.getCreatedOn(), null);
    }
}
