package com.setupsworks.marunthagam.modules.audit.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Plain JDBC on the chain of {@code audit_log} (SEC-01): the head, the signed anchors, the verifier's results, and the
 * ordered reads that export (ADM-18) and streaming use. The hashes themselves are written by a database trigger and
 * recomputed here through {@code audit_row_hash}, the same function, so Java never has its own copy of the format.
 */
@Repository
public class AuditChainStore {

    public record Head(long seq, byte[] hash) {
    }

    /** First entry that does not fit: {@code reason} is GAP (a missing number), LINK (wrong previous hash) or CONTENT. */
    public record Break(long seq, String reason) {
    }

    public record Anchor(UUID id, UUID tenantId, LocalDate anchoredOn, long lastSeq, byte[] headHash, String kid,
            byte[] signature) {
    }

    public record Check(Instant checkedAt, boolean ok, long rowsChecked, int anchorsChecked, Long brokenSeq,
            String reason) {
    }

    /** One chained entry as exports and the stream carry it; {@code before} / {@code after} are masked JSON text. */
    public record ChainedRow(long seq, UUID id, Instant at, UUID userId, String action, String entityType,
            String entityId, String summary, String before, String after, String ip, byte[] prevHash, byte[] hash) {
    }

    private static final String COLUMNS = "seq, id, at, user_id, action, entity_type, entity_id, summary, "
            + "before::text as b, after::text as a, ip, prev_hash, hash";

    private static final RowMapper<ChainedRow> CHAINED = (rs, i) -> new ChainedRow(rs.getLong("seq"),
            rs.getObject("id", UUID.class), rs.getTimestamp("at").toInstant(), rs.getObject("user_id", UUID.class),
            rs.getString("action"), rs.getString("entity_type"), rs.getString("entity_id"), rs.getString("summary"),
            rs.getString("b"), rs.getString("a"), rs.getString("ip"), rs.getBytes("prev_hash"), rs.getBytes("hash"));

    private final NamedParameterJdbcTemplate jdbc;

    AuditChainStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Head> head(UUID tenantId) {
        return jdbc.query("select last_seq, last_hash from audit_chain_head where tenant_id = :t",
                new MapSqlParameterSource("t", tenantId), (rs, i) -> new Head(rs.getLong(1), rs.getBytes(2)))
                .stream().findFirst();
    }

    public long chainedRows(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(*) from audit_log where tenant_id = :t and seq is not null",
                new MapSqlParameterSource("t", tenantId), Long.class);
        return n == null ? 0 : n;
    }

    /** Every tenant that has a chain; run as system (the job) so row-level security lets the list through. */
    public List<UUID> tenantsWithChain() {
        return jdbc.query("select tenant_id from audit_chain_head order by tenant_id",
                (rs, i) -> rs.getObject(1, UUID.class));
    }

    /**
     * The first entry (lowest number) whose number does not follow the one before, whose previous hash is not the
     * one before's hash, or whose stored hash is not what its own fields give now.
     */
    public Optional<Break> firstBreak(UUID tenantId) {
        return jdbc.query("""
                select seq, case
                           when seq <> coalesce(prev_seq, 0) + 1 then 'GAP'
                           when prev_hash is distinct from expected_prev then 'LINK'
                           else 'CONTENT' end as reason
                  from (select seq, hash, prev_hash,
                               lag(hash) over w as expected_prev, lag(seq) over w as prev_seq,
                               audit_row_hash(prev_hash, seq, id, tenant_id, user_id, action, entity_type, entity_id,
                                              summary, before, after, ip, at) as calculated
                          from audit_log where tenant_id = :t and seq is not null
                        window w as (order by seq)) chain
                 where seq <> coalesce(prev_seq, 0) + 1 or prev_hash is distinct from expected_prev
                    or hash is distinct from calculated
                 order by seq limit 1""", new MapSqlParameterSource("t", tenantId),
                (rs, i) -> new Break(rs.getLong(1), rs.getString(2))).stream().findFirst();
    }

    public Optional<byte[]> hashAt(UUID tenantId, long seq) {
        return jdbc.query("select hash from audit_log where tenant_id = :t and seq = :s limit 1",
                new MapSqlParameterSource("t", tenantId).addValue("s", seq), (rs, i) -> rs.getBytes(1)).stream()
                .findFirst();
    }

    // ---------- anchors ----------

    public boolean anchorExists(UUID tenantId, LocalDate day) {
        Integer n = jdbc.queryForObject("select count(*) from audit_anchor where tenant_id = :t and anchored_on = :d",
                new MapSqlParameterSource("t", tenantId).addValue("d", day), Integer.class);
        return n != null && n > 0;
    }

    public void insertAnchor(Anchor a) {
        jdbc.update("""
                insert into audit_anchor (id, tenant_id, anchored_on, last_seq, head_hash, kid, signature)
                values (:id, :t, :d, :s, :h, :kid, :sig)""", new MapSqlParameterSource("id", a.id())
                .addValue("t", a.tenantId()).addValue("d", a.anchoredOn()).addValue("s", a.lastSeq())
                .addValue("h", a.headHash()).addValue("kid", a.kid()).addValue("sig", a.signature()));
    }

    public List<Anchor> anchors(UUID tenantId) {
        return jdbc.query("""
                select id, tenant_id, anchored_on, last_seq, head_hash, kid, signature
                  from audit_anchor where tenant_id = :t order by anchored_on""",
                new MapSqlParameterSource("t", tenantId), (rs, i) -> new Anchor(rs.getObject(1, UUID.class),
                        rs.getObject(2, UUID.class), rs.getObject(3, LocalDate.class), rs.getLong(4), rs.getBytes(5),
                        rs.getString(6), rs.getBytes(7)));
    }

    // ---------- the verifier's latest result ----------

    public void saveCheck(UUID tenantId, Check c) {
        jdbc.update("""
                insert into audit_chain_check (tenant_id, checked_at, ok, rows_checked, anchors_checked, broken_seq,
                                               reason)
                values (:t, :at, :ok, :rows, :anchors, :seq, :reason)
                on conflict (tenant_id) do update set checked_at = excluded.checked_at, ok = excluded.ok,
                    rows_checked = excluded.rows_checked, anchors_checked = excluded.anchors_checked,
                    broken_seq = excluded.broken_seq, reason = excluded.reason""",
                new MapSqlParameterSource("t", tenantId).addValue("at", Timestamp.from(c.checkedAt()))
                        .addValue("ok", c.ok()).addValue("rows", c.rowsChecked()).addValue("anchors", c.anchorsChecked())
                        .addValue("seq", c.brokenSeq()).addValue("reason", c.reason()));
    }

    public Optional<Check> latestCheck(UUID tenantId) {
        return jdbc.query("""
                select checked_at, ok, rows_checked, anchors_checked, broken_seq, reason
                  from audit_chain_check where tenant_id = :t""", new MapSqlParameterSource("t", tenantId),
                (rs, i) -> new Check(rs.getTimestamp(1).toInstant(), rs.getBoolean(2), rs.getLong(3), rs.getInt(4),
                        (Long) rs.getObject(5), rs.getString(6))).stream().findFirst();
    }

    // ---------- ordered reads ----------

    /** Oldest first, for the stream: entries after {@code afterSeq}. */
    public List<ChainedRow> after(UUID tenantId, long afterSeq, int limit) {
        return jdbc.query("select " + COLUMNS + " from audit_log where tenant_id = :t and seq > :s order by seq "
                + "limit :l", new MapSqlParameterSource("t", tenantId).addValue("s", afterSeq).addValue("l", limit),
                CHAINED);
    }

    /**
     * The export: entries matching the filter, oldest first, at most {@code limit}, handed one by one so the caller
     * never holds the whole log. Entries from before the chain have no number (seq 0, no hash).
     */
    public void export(AuditLogStore.Filter f, int limit, Consumer<ChainedRow> out) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String where = AuditLogStore.whereClause(f, params);
        params.addValue("l", limit);
        jdbc.query("select coalesce(seq, 0) as seq, id, at, user_id, action, entity_type, entity_id, summary, "
                + "before::text as b, after::text as a, ip, prev_hash, hash from audit_log where " + where
                + " order by at, id limit :l", params, rs -> {
                    out.accept(CHAINED.mapRow(rs, 0));
                });
    }

    /** How many entries the export would hold, to say when it was cut short. */
    public long exportCount(AuditLogStore.Filter f) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        Long n = jdbc.queryForObject("select count(*) from audit_log where " + AuditLogStore.whereClause(f, params),
                params, Long.class);
        return n == null ? 0 : n;
    }
}
