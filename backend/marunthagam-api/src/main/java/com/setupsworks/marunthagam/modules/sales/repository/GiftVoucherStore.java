package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** SQL for {@code gift_voucher} and {@code gift_voucher_entry} (CRM-09). Every method filters by tenant (plus RLS). */
@Repository
public class GiftVoucherStore {

    public record Row(UUID id, UUID companyId, UUID branchId, String branchName, String code, BigDecimal faceValue, BigDecimal balance, LocalDate soldOn, LocalDate expiresOn, UUID partyId,
            String partyName, String recipient, String status, long version, UUID creditNoteId) {
    }

    public record Entry(UUID id, String kind, BigDecimal amount, BigDecimal balanceAfter, LocalDate on, String tender, String reference, UUID invoiceId, String docNo, String note) {
    }

    public record Totals(BigDecimal usable, BigDecimal expired, long expiredCount) {
    }

    /** {@code state}: a GiftVoucherRules.State name or null for all; {@code code}: the whole code when that is what was typed. */
    public record Filter(Collection<UUID> branches, String q, String code, String state, LocalDate today) {
    }

    private static final String SELECT = "select v.*, b.name as branch_name, p.name as party_name";
    private static final String FROM = " from gift_voucher v join branch b on b.id = v.branch_id and b.tenant_id = v.tenant_id left join party p on p.id = v.party_id and p.tenant_id = v.tenant_id ";
    private static final String WHERE = """
             where v.tenant_id = :t and v.branch_id in (:branches)
               and (cast(:q as text) is null or v.recipient ilike :q or p.name ilike :q or right(v.code, 4) = upper(:last) or v.code = :code)
               and (cast(:state as text) is null or :state = case when v.status <> 'ACTIVE' then v.status when v.balance = 0 then 'USED'
                    when v.expires_on < :today then 'EXPIRED' else 'ACTIVE' end) """;

    private final NamedParameterJdbcTemplate jdbc;

    GiftVoucherStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource t(UUID tenantId) {
        return new MapSqlParameterSource("t", tenantId);
    }

    private static Collection<UUID> some(Collection<UUID> ids) {
        return ids.isEmpty() ? List.of(new UUID(0, 0)) : ids;
    }

    private static MapSqlParameterSource filter(UUID tenantId, Filter f) {
        String q = f.q() == null || f.q().isBlank() ? null : f.q().strip();
        return t(tenantId).addValue("branches", some(f.branches())).addValue("q", q == null ? null : "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%", Types.VARCHAR)
                .addValue("last", q, Types.VARCHAR).addValue("code", f.code(), Types.VARCHAR).addValue("state", f.state(), Types.VARCHAR).addValue("today", Date.valueOf(f.today()));
    }

    private static Row row(ResultSet rs) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("company_id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("code"),
                rs.getBigDecimal("face_value"), rs.getBigDecimal("balance"), rs.getDate("sold_on").toLocalDate(), rs.getDate("expires_on").toLocalDate(), rs.getObject("party_id", UUID.class),
                rs.getString("party_name"), rs.getString("recipient"), rs.getString("status"), rs.getLong("version"), rs.getObject("sales_credit_note_id", UUID.class));
    }

    public long count(UUID tenantId, Filter f) {
        Long n = jdbc.queryForObject("select count(*)" + FROM + WHERE, filter(tenantId, f), Long.class);
        return n == null ? 0 : n;
    }

    public List<Row> page(UUID tenantId, Filter f, long offset, int limit) {
        return jdbc.query(SELECT + FROM + WHERE + "order by v.sold_on desc, v.id desc offset :o limit :n", filter(tenantId, f).addValue("o", offset).addValue("n", limit), (rs, n) -> row(rs));
    }

    /** What customers can still spend, and what is left on expired vouchers. */
    public Totals totals(UUID tenantId, Collection<UUID> branches, LocalDate today) {
        return jdbc.queryForObject("""
                select coalesce(sum(balance) filter (where expires_on >= :today), 0) as usable, coalesce(sum(balance) filter (where expires_on < :today), 0) as expired,
                       count(*) filter (where expires_on < :today and balance > 0) as expired_count
                  from gift_voucher where tenant_id = :t and branch_id in (:branches) and status = 'ACTIVE'""",
                t(tenantId).addValue("branches", some(branches)).addValue("today", Date.valueOf(today)),
                (rs, n) -> new Totals(rs.getBigDecimal("usable"), rs.getBigDecimal("expired"), rs.getLong("expired_count")));
    }

    /** A customer's vouchers that can still pay a bill of this company, the one ending first on top. */
    public List<Row> usableOf(UUID tenantId, UUID partyId, UUID companyId, LocalDate today, int limit) {
        return jdbc.query(SELECT + FROM + """
                 where v.tenant_id = :t and v.party_id = :party and v.company_id = :company and v.status = 'ACTIVE' and v.balance > 0 and v.expires_on >= :today
                 order by v.expires_on, v.id limit :n""",
                t(tenantId).addValue("party", partyId).addValue("company", companyId).addValue("today", Date.valueOf(today)).addValue("n", limit), (rs, n) -> row(rs));
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + FROM + "where v.tenant_id = :t and v.id = :id" + (forUpdate ? " for update of v" : ""), t(tenantId).addValue("id", id), (rs, n) -> row(rs)).stream().findFirst();
    }

    public Optional<Row> byCode(UUID tenantId, String code, boolean forUpdate) {
        return jdbc.query(SELECT + FROM + "where v.tenant_id = :t and v.code = :code" + (forUpdate ? " for update of v" : ""), t(tenantId).addValue("code", code), (rs, n) -> row(rs))
                .stream().findFirst();
    }

    public Optional<Row> byCreditNote(UUID tenantId, UUID creditNoteId) {
        return jdbc.query(SELECT + FROM + "where v.tenant_id = :t and v.sales_credit_note_id = :note", t(tenantId).addValue("note", creditNoteId), (rs, n) -> row(rs)).stream().findFirst();
    }

    public List<Entry> entries(UUID tenantId, UUID voucherId) {
        return jdbc.query("""
                select e.*, i.doc_no from gift_voucher_entry e left join sales_invoice i on i.id = e.invoice_id and i.tenant_id = e.tenant_id
                 where e.tenant_id = :t and e.voucher_id = :v order by e.created_at, e.id""", t(tenantId).addValue("v", voucherId),
                (rs, n) -> new Entry(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getBigDecimal("amount"), rs.getBigDecimal("balance_after"), rs.getDate("entry_date").toLocalDate(),
                        rs.getString("tender"), rs.getString("reference"), rs.getObject("invoice_id", UUID.class), rs.getString("doc_no"), rs.getString("note")));
    }

    /** False when the code is already taken (ask for another). */
    public boolean insert(UUID tenantId, Row v, UUID by, Instant now) {
        return jdbc.update("""
                insert into gift_voucher (id, tenant_id, company_id, branch_id, code, face_value, balance, sold_on, expires_on, party_id, recipient, sales_credit_note_id, status, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :company, :branch, :code, :value, :value, :on, :expires, :party, :recipient, :note, 'ACTIVE', :now, :by, :now, :by)
                on conflict on constraint uq_gift_voucher_code do nothing""",
                t(tenantId).addValue("id", v.id()).addValue("company", v.companyId()).addValue("branch", v.branchId()).addValue("code", v.code()).addValue("value", v.faceValue())
                        .addValue("on", Date.valueOf(v.soldOn())).addValue("expires", Date.valueOf(v.expiresOn())).addValue("party", v.partyId(), Types.OTHER)
                        .addValue("note", v.creditNoteId(), Types.OTHER).addValue("recipient", v.recipient(), Types.VARCHAR).addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER)) == 1;
    }

    /** The voucher row must be locked. The entry and the new balance go together. */
    public UUID move(UUID tenantId, UUID branchId, UUID voucherId, Entry e, String status, UUID by, Instant now) {
        UUID id = Uuids.v7();
        MapSqlParameterSource p = t(tenantId).addValue("id", id).addValue("branch", branchId).addValue("voucher", voucherId).addValue("kind", e.kind()).addValue("amount", e.amount())
                .addValue("after", e.balanceAfter()).addValue("on", Date.valueOf(e.on())).addValue("tender", e.tender(), Types.VARCHAR).addValue("reference", e.reference(), Types.VARCHAR)
                .addValue("invoice", e.invoiceId(), Types.OTHER).addValue("note", e.note(), Types.VARCHAR).addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER).addValue("status", status);
        jdbc.update("""
                insert into gift_voucher_entry (id, tenant_id, branch_id, voucher_id, kind, amount, balance_after, entry_date, tender, reference, invoice_id, note, created_at, created_by)
                values (:id, :t, :branch, :voucher, :kind, :amount, :after, :on, :tender, :reference, :invoice, :note, :now, :by)""", p);
        if (!"SALE".equals(e.kind()) && !"RETURN".equals(e.kind())) {
            jdbc.update("update gift_voucher set balance = :after, status = :status, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :voucher", p);
        }
        return id;
    }

    public void extend(UUID tenantId, UUID id, LocalDate expiresOn, UUID by, Instant now) {
        jdbc.update("update gift_voucher set expires_on = :e, updated_at = :now, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id",
                t(tenantId).addValue("id", id).addValue("e", Date.valueOf(expiresOn)).addValue("now", Timestamp.from(now)).addValue("by", by, Types.OTHER));
    }
}
