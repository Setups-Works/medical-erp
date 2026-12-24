package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Manual vouchers (journal, contra, receipt, payment) and their narration templates (ACX-01). Plain JDBC under RLS; every statement names the tenant. */
@Repository
public class JournalStore {

    public record Entry(UUID id, UUID branchId, String branchName, UUID fyId, String kind, String docNo, LocalDate date, String narration, String reference, BigDecimal amount, int lines, String status, String reverseReason,
            String payloadHash, long version) {
    }

    public record Ledger(UUID id, String code, String name, String kind, boolean party, boolean money) {
    }

    public record Template(UUID id, String kind, String name, String text, boolean active, long version) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    JournalStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource t(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static final String SELECT = "select j.id, j.branch_id, b.name, j.fy_id, j.kind, j.doc_no, j.voucher_date, j.narration, j.reference, j.amount, j.lines, j.status, j.reverse_reason, j.payload_hash, j.version "
            + "from journal_entry j join branch b on b.id = j.branch_id and b.tenant_id = j.tenant_id ";

    private static Entry entry(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Entry(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), rs.getDate(7).toLocalDate(), rs.getString(8), rs.getString(9),
                rs.getBigDecimal(10), rs.getInt(11), rs.getString(12), rs.getString(13), rs.getString(14), rs.getLong(15));
    }

    public Optional<Entry> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + "where j.tenant_id = :tenantId and j.id = :id" + (forUpdate ? " for update of j" : ""), t(tenantId).addValue("id", id), JournalStore::entry).stream().findFirst();
    }

    private static String where(String kind, String status, String like, LocalDate from, LocalDate to, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder(" where j.tenant_id = :tenantId");
        if (kind != null) {
            w.append(" and j.kind = :kind");
            p.addValue("kind", kind);
        }
        if (status != null) {
            w.append(" and j.status = :status");
            p.addValue("status", status);
        }
        if (like != null) {
            w.append(" and (lower(j.doc_no) like :like escape '\\' or lower(j.narration) like :like escape '\\' or lower(coalesce(j.reference, '')) like :like escape '\\')");
            p.addValue("like", like);
        }
        if (from != null) {
            w.append(" and j.voucher_date >= :from");
            p.addValue("from", Date.valueOf(from));
        }
        if (to != null) {
            w.append(" and j.voucher_date <= :to");
            p.addValue("to", Date.valueOf(to));
        }
        return w.toString();
    }

    public long count(UUID tenantId, String kind, String status, String like, LocalDate from, LocalDate to) {
        MapSqlParameterSource p = t(tenantId);
        Long n = jdbc.queryForObject("select count(*) from journal_entry j" + where(kind, status, like, from, to, p), p, Long.class);
        return n == null ? 0 : n;
    }

    public List<Entry> list(UUID tenantId, String kind, String status, String like, LocalDate from, LocalDate to, int offset, int limit) {
        MapSqlParameterSource p = t(tenantId).addValue("o", offset).addValue("n", limit);
        return jdbc.query(SELECT + where(kind, status, like, from, to, p) + " order by j.voucher_date desc, j.doc_no desc offset :o limit :n", p, JournalStore::entry);
    }

    public UUID insert(UUID tenantId, UUID id, UUID branchId, UUID fyId, String kind, String docNo, LocalDate date, String narration, String reference, BigDecimal amount, int lines, String hash, UUID userId, Instant now) {
        jdbc.update("""
                insert into journal_entry (id, tenant_id, branch_id, fy_id, kind, doc_no, voucher_date, narration, reference, amount, lines, payload_hash, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :b, :fy, :k, :no, :d, :n, :r, :a, :l, :h, :now, :u, :now, :u)""",
                t(tenantId).addValue("id", id).addValue("b", branchId).addValue("fy", fyId).addValue("k", kind).addValue("no", docNo).addValue("d", Date.valueOf(date)).addValue("n", narration).addValue("r", reference).addValue("a", amount)
                        .addValue("l", lines).addValue("h", hash).addValue("now", Timestamp.from(now)).addValue("u", userId));
        return id;
    }

    public void reverse(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("update journal_entry set status = 'REVERSED', reversed_at = :now, reversed_by = :u, reverse_reason = :r, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :tenantId and id = :id",
                t(tenantId).addValue("id", id).addValue("r", reason).addValue("now", Timestamp.from(now)).addValue("u", userId));
    }

    /** The ledgers a manual voucher can use: the business's own chart (party ledgers are flagged, cash and bank ledgers are the money ones). */
    public List<Ledger> ledgers(UUID tenantId, java.util.Set<UUID> money) {
        return jdbc.query("select id, code, name, kind, party_id is not null from ledger_account where tenant_id = :tenantId order by name", t(tenantId), (rs, n) -> new Ledger(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), money.contains(rs.getObject(1, UUID.class))));
    }

    public record Line(UUID ledgerId, String ledgerName, String side, BigDecimal amount) {
    }

    public List<Line> lines(UUID tenantId, UUID voucherId) {
        return jdbc.query("select e.ledger_id, a.name, e.side, e.amount from voucher_entry e join ledger_account a on a.id = e.ledger_id and a.tenant_id = e.tenant_id where e.tenant_id = :tenantId and e.voucher_id = :v order by e.line_no",
                t(tenantId).addValue("v", voucherId), (rs, n) -> new Line(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4)));
    }

    // ------------------------------------------------------------------ templates

    private static final String TEMPLATE = "select id, kind, name, text, is_active, version from narration_template ";

    private static Template template(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Template(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), rs.getLong(6));
    }

    public List<Template> templates(UUID tenantId) {
        return jdbc.query(TEMPLATE + "where tenant_id = :tenantId order by lower(name)", t(tenantId), JournalStore::template);
    }

    public Optional<Template> template(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(TEMPLATE + "where tenant_id = :tenantId and id = :id" + (forUpdate ? " for update" : ""), t(tenantId).addValue("id", id), JournalStore::template).stream().findFirst();
    }

    public boolean templateNameTaken(UUID tenantId, String name, UUID except) {
        Long n = jdbc.queryForObject("select count(*) from narration_template where tenant_id = :tenantId and lower(name) = lower(:n) and (cast(:x as uuid) is null or id <> :x)", t(tenantId).addValue("n", name).addValue("x", except, java.sql.Types.OTHER), Long.class);
        return n != null && n > 0;
    }

    public UUID insertTemplate(UUID tenantId, String kind, String name, String text, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("insert into narration_template (id, tenant_id, kind, name, text, created_at, created_by, updated_at, updated_by) values (:id, :tenantId, :k, :n, :t, :now, :u, :now, :u)",
                t(tenantId).addValue("id", id).addValue("k", kind).addValue("n", name).addValue("t", text).addValue("now", Timestamp.from(now)).addValue("u", userId));
        return id;
    }

    public void updateTemplate(UUID tenantId, UUID id, String kind, String name, String text, boolean active, UUID userId, Instant now) {
        jdbc.update("update narration_template set kind = :k, name = :n, text = :t, is_active = :a, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :tenantId and id = :id",
                t(tenantId).addValue("id", id).addValue("k", kind).addValue("n", name).addValue("t", text).addValue("a", active).addValue("now", Timestamp.from(now)).addValue("u", userId));
    }
}
