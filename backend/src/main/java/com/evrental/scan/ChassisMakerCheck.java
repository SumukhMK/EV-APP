package com.evrental.scan;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Which first three characters (the maker code) this fleet's bikes of a model
 * share, so a misread first character is caught at entry. Runs on the request's
 * transaction, so row-level security limits it to the caller's tenant.
 */
@Component
public class ChassisMakerCheck {

    /** One bike alone proves nothing; two agreeing is the least that sets an expectation. */
    static final int MIN_BIKES = 2;

    private final JdbcTemplate jdbc;

    public ChassisMakerCheck(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The most common prefix among bikes of {@code model}, when at least two bikes have one. */
    public Optional<String> expectedPrefix(String model) {
        if (model == null || model.isBlank()) {
            return Optional.empty();
        }
        List<String> top = jdbc.queryForList(
                "SELECT left(chassis_number, 3) FROM vehicles WHERE model = ? "
                        + "GROUP BY 1 HAVING count(*) >= ? ORDER BY count(*) DESC, 1 LIMIT 1",
                String.class, model.trim(), MIN_BIKES);
        return top.stream().findFirst();
    }
}
