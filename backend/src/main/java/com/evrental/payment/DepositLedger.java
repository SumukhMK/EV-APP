package com.evrental.payment;

import com.evrental.common.ConflictException;
import com.evrental.common.Money;
import com.evrental.common.ValidationException;
import com.evrental.rider.Rider;
import com.evrental.rider.RiderDepositAccess;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records all deposit movements. The rider row serializes changes to that rider's balance. */
@Service
public class DepositLedger {

    enum Kind { OPENING, TOP_UP, DEDUCTION, REFUND }

    private final JdbcTemplate jdbc;
    private final RiderDepositAccess riderAccess;
    private final BillingClock clock;

    public DepositLedger(JdbcTemplate jdbc, RiderDepositAccess riderAccess, BillingClock clock) {
        this.jdbc = jdbc;
        this.riderAccess = riderAccess;
        this.clock = clock;
    }

    /** A missing opening entry means the actual balance is unknown. */
    public Long available(UUID riderId) {
        return jdbc.queryForObject("""
                SELECT CASE WHEN count(*) FILTER (WHERE kind = 'OPENING') > 0
                            THEN sum(amount_paise) END
                  FROM rider_deposit_entries WHERE rider_id = ?
                """, Long.class, riderId);
    }

    record StatementEntry(Instant at, Kind kind, long amountPaise) {}

    List<StatementEntry> statementEntriesFor(UUID riderId) {
        return jdbc.query("""
                SELECT recorded_at, kind, abs(amount_paise) AS amount_paise
                  FROM rider_deposit_entries
                 WHERE rider_id = ? AND kind IN ('TOP_UP', 'REFUND')
                """, (rs, row) -> new StatementEntry(rs.getTimestamp("recorded_at").toInstant(),
                        Kind.valueOf(rs.getString("kind")), rs.getLong("amount_paise")),
                riderId);
    }

    @Transactional
    public void openAtOnboarding(Rider rider, long paid) {
        append(rider, Kind.OPENING, rider.getId(), paid, null);
    }

    @Transactional
    public long topUp(UUID riderId, UUID reference, long amount, UUID actor) {
        Money.requireWholeRupees("amount", amount);
        Rider rider = riderAccess.lock(riderId);
        long balance = requireAvailable(riderId, "amount");
        Long previous = entry(rider, Kind.TOP_UP, reference);
        if (previous != null) {
            if (previous != amount) {
                throw new ConflictException("This top-up was already recorded with a different amount");
            }
            return balance;
        }
        if (amount > rider.getDepositPlanPaise() - balance) {
            throw new ValidationException("amount", "Top-up cannot be more than the amount needed to reach the deposit plan");
        }
        append(rider, Kind.TOP_UP, reference, amount, actor);
        return balance + amount;
    }

    long deductForRepair(Rider lockedRider, UUID jobId, long cost) {
        UUID riderId = lockedRider.getId();
        Long previous = entry(lockedRider, Kind.DEDUCTION, jobId);
        if (previous != null) {
            return -previous;
        }
        long covered = Math.min(cost, requireAvailable(riderId, "liability"));
        if (covered > 0) {
            append(lockedRider, Kind.DEDUCTION, jobId, -covered, null);
        }
        return covered;
    }

    @Transactional
    public void refund(UUID riderId, UUID assignmentId, long amount) {
        Rider rider = riderAccess.lock(riderId);
        if (amount > requireAvailable(riderId, "depositRefund")) {
            throw new ValidationException("depositRefund", "Refund cannot be more than the available deposit balance");
        }
        append(rider, Kind.REFUND, assignmentId, -amount, null);
    }

    public long requireAvailable(UUID riderId, String field) {
        Long balance = available(riderId);
        if (balance == null) {
            throw new ValidationException(field, "This rider has no recorded available deposit balance",
                    Map.of("code", "DEPOSIT_BALANCE_UNCONFIRMED"));
        }
        return balance;
    }

    private Long entry(Rider rider, Kind kind, UUID source) {
        return jdbc.query("""
                SELECT amount_paise FROM rider_deposit_entries
                 WHERE tenant_id = ? AND rider_id = ? AND kind = ? AND source_id = ?
                """, rs -> rs.next() ? rs.getLong(1) : null,
                rider.getTenantId(), rider.getId(), kind.name(), source);
    }

    private void append(Rider rider, Kind kind, UUID source, long amount, UUID actor) {
        jdbc.update("""
                INSERT INTO rider_deposit_entries
                    (tenant_id, rider_id, kind, source_id, amount_paise, recorded_by, recorded_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, rider.getTenantId(), rider.getId(), kind.name(), source, amount, actor,
                java.sql.Timestamp.from(clock.now()));
        // Old clients still read depositHeld. The ledger is the source for this projection.
        rider.setDepositHeldPaise(requireAvailable(rider.getId(), "amount"));
    }
}
