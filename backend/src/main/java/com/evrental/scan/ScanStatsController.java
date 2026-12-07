package com.evrental.scan;

import com.evrental.common.ValidationException;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * How often a scan was right first time, per kind and source.
 *
 * <p>A scan counts as right first time when it was confirmed with no field
 * edited between the pre-fill and the save. Admins only. It runs under
 * {@code TenantFilter}'s transaction, so row-level security limits every
 * count to the caller's own tenant.
 */
@RestController
@RequestMapping("/api/v1/scans/stats")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN')")
public class ScanStatsController {

    public static final int MIN_DAYS = 1;
    public static final int MAX_DAYS = 365;

    private final JdbcTemplate jdbc;

    public ScanStatsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param scans every scan in the window
     * @param confirmed those whose form was saved
     * @param firstTimeRight confirmed with no edited field
     * @param rate {@code firstTimeRight / confirmed}; {@code null} when nothing
     *     is confirmed yet, since 0 would read as "always wrong"
     */
    public record SourceStats(ScanKind kind, ScanSource source, long scans, long confirmed,
                              long firstTimeRight, Double rate) {}

    public record ScanStats(int days, List<SourceStats> stats) {}

    @GetMapping
    public ScanStats stats(@RequestParam(value = "days", defaultValue = "30") int days) {
        if (days < MIN_DAYS || days > MAX_DAYS) {
            throw new ValidationException("days", "Days must be between " + MIN_DAYS + " and " + MAX_DAYS);
        }
        List<SourceStats> rows = jdbc.query(
                "SELECT kind, source, count(*) AS scans, "
                        + "count(confirmed_at) AS confirmed, "
                        + "count(*) FILTER (WHERE confirmed_at IS NOT NULL "
                        + "AND coalesce(cardinality(edited_fields), 0) = 0) AS first_time_right "
                        + "FROM document_scans WHERE created_at >= now() - make_interval(days => ?) "
                        + "GROUP BY kind, source ORDER BY kind, source",
                (rs, n) -> {
                    long confirmed = rs.getLong("confirmed");
                    long right = rs.getLong("first_time_right");
                    return new SourceStats(ScanKind.valueOf(rs.getString("kind")),
                            ScanSource.valueOf(rs.getString("source")), rs.getLong("scans"),
                            confirmed, right, confirmed == 0 ? null : (double) right / confirmed);
                }, days);
        return new ScanStats(days, rows);
    }
}
