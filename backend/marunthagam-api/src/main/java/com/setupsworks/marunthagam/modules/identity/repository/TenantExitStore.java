package com.setupsworks.marunthagam.modules.identity.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code tenant_exit} and {@code retention_rule} over plain JDBC (PLT-37). The export ZIP lives in the row and is read only by {@link #exportBytes}. */
@Repository
public class TenantExitStore {

    public record Exit(UUID id, String status, String reason, Instant requestedAt, LocalDate eraseAfter, String exportName, Long exportSize, Integer exportFiles, Long exportRows, Instant exportAt,
            Instant completedAt, String certificateNo, String certificate, Instant cancelledAt, String requestedBy) {
    }

    public record Rule(String code, String label, String legalBasis, int years, String sourceUrl, String confidence) {
    }

    private static final String COLUMNS = "e.id, e.status, e.reason, e.requested_at, e.erase_after, e.export_name, e.export_size, e.export_files, e.export_rows, e.export_at, e.completed_at, e.certificate_no, e.certificate::text as certificate, e.cancelled_at, u.full_name";

    private final NamedParameterJdbcTemplate jdbc;

    TenantExitStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Instant at(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static Exit map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Exit(rs.getObject("id", UUID.class), rs.getString("status"), rs.getString("reason"), at(rs.getTimestamp("requested_at")), rs.getDate("erase_after").toLocalDate(), rs.getString("export_name"),
                (Long) rs.getObject("export_size"), (Integer) rs.getObject("export_files"), (Long) rs.getObject("export_rows"), at(rs.getTimestamp("export_at")), at(rs.getTimestamp("completed_at")),
                rs.getString("certificate_no"), rs.getString("certificate"), at(rs.getTimestamp("cancelled_at")), rs.getString("full_name"));
    }

    /** The open request, else the newest one (so a finished exit still shows its certificate). */
    public Optional<Exit> current(UUID tenantId) {
        return jdbc.query("select " + COLUMNS + " from tenant_exit e left join app_user u on u.id = e.requested_by where e.tenant_id = :t order by (e.status = 'REQUESTED') desc, e.requested_at desc limit 1",
                new MapSqlParameterSource("t", tenantId), (rs, n) -> map(rs)).stream().findFirst();
    }

    public Optional<Exit> find(UUID tenantId, UUID id) {
        return jdbc.query("select " + COLUMNS + " from tenant_exit e left join app_user u on u.id = e.requested_by where e.tenant_id = :t and e.id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> map(rs)).stream().findFirst();
    }

    public List<Exit> history(UUID tenantId, int limit) {
        return jdbc.query("select " + COLUMNS + " from tenant_exit e left join app_user u on u.id = e.requested_by where e.tenant_id = :t order by e.requested_at desc limit :l", new MapSqlParameterSource("t", tenantId).addValue("l", limit), (rs, n) -> map(rs));
    }

    public void insert(UUID tenantId, UUID id, String reason, UUID by, Instant now, LocalDate eraseAfter) {
        jdbc.update("insert into tenant_exit (id, tenant_id, status, reason, requested_by, requested_at, erase_after, created_at, created_by, updated_at, updated_by) values (:id, :t, 'REQUESTED', :reason, :by, :now, :after, :now, :by, :now, :by)",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("reason", reason).addValue("by", by).addValue("now", Timestamp.from(now)).addValue("after", java.sql.Date.valueOf(eraseAfter)));
    }

    public boolean saveExport(UUID tenantId, UUID id, byte[] bytes, String name, int files, long rows, UUID by, Instant now) {
        return jdbc.update("update tenant_exit set export_bytes = :b, export_name = :n, export_size = :s, export_files = :f, export_rows = :r, export_at = :now, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id and status = 'REQUESTED'",
                new MapSqlParameterSource("b", bytes).addValue("n", name).addValue("s", (long) bytes.length).addValue("f", files).addValue("r", rows).addValue("now", Timestamp.from(now)).addValue("by", by).addValue("t", tenantId).addValue("id", id)) == 1;
    }

    public Optional<byte[]> exportBytes(UUID tenantId, UUID id) {
        return jdbc.query("select export_bytes from tenant_exit where tenant_id = :t and id = :id and export_bytes is not null", new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> rs.getBytes(1)).stream().findFirst();
    }

    public boolean cancel(UUID tenantId, UUID id, UUID by, Instant now) {
        return jdbc.update("update tenant_exit set status = 'CANCELLED', cancelled_at = :now, export_bytes = null, export_name = null, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id and status = 'REQUESTED'",
                new MapSqlParameterSource("now", Timestamp.from(now)).addValue("by", by).addValue("t", tenantId).addValue("id", id)) == 1;
    }

    /** Completing drops the export copy too: the certificate is the record that stays. */
    public boolean complete(UUID tenantId, UUID id, String certificateNo, String certificateJson, UUID by, Instant now) {
        return jdbc.update("update tenant_exit set status = 'COMPLETED', completed_at = :now, completed_by = :by, certificate_no = :no, certificate = cast(:c as jsonb), export_bytes = null, export_name = null, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id and status = 'REQUESTED'",
                new MapSqlParameterSource("now", Timestamp.from(now)).addValue("by", by).addValue("no", certificateNo).addValue("c", certificateJson).addValue("t", tenantId).addValue("id", id)) == 1;
    }

    public List<Rule> rules() {
        return jdbc.query("select code, label, legal_basis, years, source_url, confidence from retention_rule order by sort_order, code", (rs, n) -> new Rule(rs.getString("code"), rs.getString("label"), rs.getString("legal_basis"), rs.getInt("years"), rs.getString("source_url"), rs.getString("confidence")));
    }

    public String businessName(UUID tenantId) {
        return jdbc.queryForObject("select name from tenant where id = :t", new MapSqlParameterSource("t", tenantId), String.class);
    }

    /** Closes every sign-in of the business once it has left. */
    public int disableUsers(UUID tenantId) {
        return jdbc.update("update app_user set status = 'DISABLED' where tenant_id = :t and status <> 'DISABLED'", new MapSqlParameterSource("t", tenantId));
    }
}
