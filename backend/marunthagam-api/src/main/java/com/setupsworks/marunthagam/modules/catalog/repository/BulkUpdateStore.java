package com.setupsworks.marunthagam.modules.catalog.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.catalog.domain.BulkItemField;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * SQL of the master bulk update (PLT-25): the medicines a change would touch, the batched update, and the
 * {@code bulk_update_job} rows. Plain JDBC like {@link ItemQueries}; every query filters on {@code tenant_id} (and
 * runs under the caller's RLS tenant). Column names come only from {@link BulkItemField}; values are bound.
 */
@Repository
public class BulkUpdateStore {

    /** A medicine that a change would alter, with the values of the changed fields as they are now. */
    public record Target(UUID id, String name, String code, Map<BulkItemField, String> before) {
    }

    /** A stored job; {@code filter} / {@code changes} are JSON text. */
    public record JobRow(UUID id, long jobNumber, String entity, String filter, String changes, int affectedCount,
            String status, UUID approvedBy, Instant approvedAt, UUID rejectedBy, Instant rejectedAt,
            String rejectReason, Instant appliedAt, UUID createdBy, Instant createdAt, Instant updatedAt,
            long version) {
    }

    private static final String JOB_COLUMNS = """
            id, job_number, entity, filter::text as filter_json, changes::text as changes_json, affected_count,
            status, approved_by, approved_at, rejected_by, rejected_at, reject_reason, applied_at, created_by,
            created_at, updated_at, version""";

    private final NamedParameterJdbcTemplate jdbc;

    BulkUpdateStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ the medicines

    /** How many matched medicines would actually change (at least one chosen field differs from the new value). */
    public long countChanging(ItemQueries.Filter f, Map<BulkItemField, String> changes) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        String where = ItemQueries.where(f, p) + " and " + differs(changes, p);
        Long n = jdbc.queryForObject("select count(*) from item i where " + where, p, Long.class);
        return n == null ? 0 : n;
    }

    /**
     * The medicines that would change, by name. {@code limit} caps the rows (the preview's sample); {@code lock}
     * keeps them locked for the rest of the transaction (applying), so nobody edits them between the check and the
     * update.
     */
    public List<Target> targets(ItemQueries.Filter f, Map<BulkItemField, String> changes, Integer limit, boolean lock) {
        MapSqlParameterSource p = new MapSqlParameterSource();
        StringBuilder cols = new StringBuilder();
        for (BulkItemField field : changes.keySet()) {
            cols.append(", ").append(field.shown()).append(" as ").append(field.column());
        }
        String sql = "select i.id, i.name, i.code" + cols + " from item i where " + ItemQueries.where(f, p) + " and "
                + differs(changes, p) + " order by lower(i.name), i.id" + (limit == null ? "" : " limit :limit")
                + (lock ? " for update of i" : "");
        if (limit != null) {
            p.addValue("limit", limit);
        }
        return jdbc.query(sql, p, (rs, n) -> {
            Map<BulkItemField, String> before = new EnumMap<>(BulkItemField.class);
            for (BulkItemField field : changes.keySet()) {
                before.put(field, rs.getString(field.column()));
            }
            return new Target(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("code"), before);
        });
    }

    /** The active category written like this (any case), as {@link BulkItemField#CATEGORY} shows it. */
    public Optional<String> category(UUID tenantId, String path) {
        return jdbc.queryForList("""
                select coalesce(p.name || :sep, '') || c.name from item_category c
                  left join item_category p on p.id = c.parent_id and p.tenant_id = c.tenant_id
                 where c.tenant_id = :tenantId and c.kind = 'CATEGORY' and c.is_active
                   and lower(coalesce(p.name || :sep, '') || c.name) = lower(:path)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("path", path)
                        .addValue("sep", BulkItemField.PATH), String.class).stream().findFirst();
    }

    /** Matched medicines whose usual sale discount is above this cap (the table refuses that pair). */
    public long usualDiscountAbove(ItemQueries.Filter f, String cap) {
        MapSqlParameterSource p = new MapSqlParameterSource("cap", cap);
        Long n = jdbc.queryForObject("select count(*) from item i where " + ItemQueries.where(f, p)
                + " and i.sale_discount_pct > cast(:cap as numeric)", p, Long.class);
        return n == null ? 0 : n;
    }

    /** Writes the new values on these medicines (already locked) and bumps their version. */
    public void applyBatch(UUID tenantId, List<UUID> ids, Map<BulkItemField, String> changes, UUID userId, Instant now) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("ids", ids)
                .addValue("now", Timestamp.from(now)).addValue("userId", userId);
        List<String> sets = new ArrayList<>();
        changes.forEach((field, value) -> {
            sets.add(field.column() + " = " + field.value(":v_" + field.key()));
            p.addValue("v_" + field.key(), value);
        });
        int updated = jdbc.update("update item i set " + String.join(", ", sets)
                + ", updated_at = :now, updated_by = :userId, version = version + 1"
                + " where tenant_id = :tenantId and id in (:ids)", p);
        if (updated != ids.size()) {
            // Cannot happen with the rows locked; if it ever does, the whole job must roll back.
            throw new IllegalStateException("Bulk update touched " + updated + " of " + ids.size() + " medicines");
        }
    }

    /** {@code i.col is distinct from :v} for each chosen field, any of them: the medicine has something to change. */
    private static String differs(Map<BulkItemField, String> changes, MapSqlParameterSource p) {
        List<String> parts = new ArrayList<>();
        changes.forEach((field, value) -> {
            parts.add("i." + field.column() + " is distinct from " + field.value(":v_" + field.key()));
            p.addValue("v_" + field.key(), value);
        });
        return "(" + String.join(" or ", parts) + ")";
    }

    // ------------------------------------------------------------------ jobs

    /**
     * The next job number of the tenant (1, 2, 3...). A transaction-scoped advisory lock per tenant makes two people
     * starting a job at once take turns, so the unique index never fires; it is released with the transaction.
     */
    public long nextJobNumber(UUID tenantId) {
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(:key, 0))",
                new MapSqlParameterSource("key", "bulk_update_job:" + tenantId));
        Long n = jdbc.queryForObject("select coalesce(max(job_number), 0) + 1 from bulk_update_job where tenant_id = :t",
                new MapSqlParameterSource("t", tenantId), Long.class);
        return n == null ? 1 : n;
    }

    public UUID insertJob(UUID tenantId, long jobNumber, String entity, String filterJson, String changesJson,
            int affectedCount, String status, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        boolean applied = "APPLIED".equals(status);
        jdbc.update("""
                insert into bulk_update_job (id, tenant_id, job_number, entity, filter, changes, affected_count, status,
                                             applied_at, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :number, :entity, cast(:filter as jsonb), cast(:changes as jsonb), :count,
                        :status, :appliedAt, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("number", jobNumber)
                        .addValue("entity", entity).addValue("filter", filterJson).addValue("changes", changesJson)
                        .addValue("count", affectedCount).addValue("status", status)
                        .addValue("appliedAt", applied ? Timestamp.from(now) : null)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return id;
    }

    public Optional<JobRow> findJob(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query("select " + JOB_COLUMNS + " from bulk_update_job where tenant_id = :t and id = :id"
                + (forUpdate ? " for update" : ""), new MapSqlParameterSource("t", tenantId).addValue("id", id),
                (rs, n) -> job(rs)).stream().findFirst();
    }

    public long countJobs(UUID tenantId, String status) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("status", status);
        Long n = jdbc.queryForObject("select count(*) from bulk_update_job where tenant_id = :t"
                + " and (cast(:status as varchar) is null or status = :status)", p, Long.class);
        return n == null ? 0 : n;
    }

    /** Newest first; ties by id (time-ordered), so pages never overlap. */
    public List<JobRow> listJobs(UUID tenantId, String status, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("status", status)
                .addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("select " + JOB_COLUMNS + " from bulk_update_job where tenant_id = :t"
                + " and (cast(:status as varchar) is null or status = :status)"
                + " order by created_at desc, id desc offset :offset limit :limit", p, (rs, n) -> job(rs));
    }

    /** PENDING_APPROVAL to APPLIED by an approver. */
    public void markApproved(UUID tenantId, UUID id, UUID userId, Instant now) {
        jdbc.update("""
                update bulk_update_job set status = 'APPLIED', approved_by = :userId, approved_at = :now,
                       applied_at = :now, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :t and id = :id""", new MapSqlParameterSource("t", tenantId).addValue("id", id)
                .addValue("userId", userId).addValue("now", Timestamp.from(now)));
    }

    /** PENDING_APPROVAL to REJECTED. */
    public void markRejected(UUID tenantId, UUID id, UUID userId, String reason, Instant now) {
        jdbc.update("""
                update bulk_update_job set status = 'REJECTED', rejected_by = :userId, rejected_at = :now,
                       reject_reason = :reason, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :t and id = :id""", new MapSqlParameterSource("t", tenantId).addValue("id", id)
                .addValue("userId", userId).addValue("reason", reason).addValue("now", Timestamp.from(now)));
    }

    private static JobRow job(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new JobRow(rs.getObject("id", UUID.class), rs.getLong("job_number"), rs.getString("entity"),
                rs.getString("filter_json"), rs.getString("changes_json"), rs.getInt("affected_count"),
                rs.getString("status"), rs.getObject("approved_by", UUID.class), instant(rs, "approved_at"),
                rs.getObject("rejected_by", UUID.class), instant(rs, "rejected_at"), rs.getString("reject_reason"),
                instant(rs, "applied_at"), rs.getObject("created_by", UUID.class), instant(rs, "created_at"),
                instant(rs, "updated_at"), rs.getLong("version"));
    }

    private static Instant instant(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
