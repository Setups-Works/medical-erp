package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The guided-tour list (platform data) and what each practice session has completed: plain JDBC under the caller's
 * RLS tenant, filtering on {@code tenant_id} as well.
 */
@Repository
public class PracticeTourStore {

    public record TourStep(String code, int sortOrder, String title, String description, String needsFeature,
            boolean available) {
    }

    private static final RowMapper<TourStep> STEP = (rs, n) -> new TourStep(rs.getString("code"),
            rs.getInt("sort_order"), rs.getString("title"), rs.getString("description"),
            rs.getString("needs_feature"), rs.getBoolean("available"));

    private final NamedParameterJdbcTemplate jdbc;

    PracticeTourStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<TourStep> steps() {
        return jdbc.query("select code, sort_order, title, description, needs_feature, available "
                + "from practice_tour_step order by sort_order", STEP);
    }

    public Optional<TourStep> step(String code) {
        return jdbc.query("select code, sort_order, title, description, needs_feature, available "
                + "from practice_tour_step where code = :code", new MapSqlParameterSource("code", code), STEP)
                .stream().findFirst();
    }

    /** Step code to when it was completed, for one session. */
    public Map<String, Instant> completed(UUID tenantId, UUID sessionId) {
        return jdbc.query("select step_code, completed_at from practice_progress "
                + "where tenant_id = :tenantId and session_id = :sessionId",
                new MapSqlParameterSource("tenantId", tenantId).addValue("sessionId", sessionId),
                (rs, n) -> Map.entry(rs.getString("step_code"), rs.getTimestamp("completed_at").toInstant()))
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** Marks a step done once; marking it again changes nothing. Returns true when it was newly marked. */
    public boolean complete(UUID tenantId, UUID sessionId, String code, UUID by, Instant now) {
        return jdbc.update("""
                insert into practice_progress (session_id, step_code, tenant_id, completed_at, completed_by)
                values (:sessionId, :code, :tenantId, :now, :by)
                on conflict (session_id, step_code) do nothing""",
                new MapSqlParameterSource("sessionId", sessionId).addValue("code", code)
                        .addValue("tenantId", tenantId).addValue("now", java.sql.Timestamp.from(now))
                        .addValue("by", by)) == 1;
    }
}
