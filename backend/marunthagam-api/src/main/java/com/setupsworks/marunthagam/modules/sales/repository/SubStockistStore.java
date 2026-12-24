package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Sub-stockists (WHS-18): plain JDBC under the caller's RLS tenant; every statement names the tenant as well. */
@Repository
public class SubStockistStore {

    public record Profile(UUID id, UUID partyId, String name, LocalDate startDate, BigDecimal commissionPercent, String territory,
            String notes, boolean active, long version) {
    }

    /** One medicine across the arrangement, quantities including free goods. */
    public record Holding(UUID itemId, String itemCode, String itemName, BigDecimal supplied, BigDecimal returned, BigDecimal sold) {

        public BigDecimal held() {
            return supplied.subtract(returned).subtract(sold);
        }
    }

    public record Supply(UUID invoiceId, String docNo, LocalDate docDate, BigDecimal taxable, BigDecimal total) {
    }

    public record Line(UUID itemId, String itemName, String batchNo, BigDecimal qty, BigDecimal freeQty, BigDecimal rate, BigDecimal amount) {
    }

    public record Sale(UUID id, LocalDate docDate, String soldTo, String reference, String notes, BigDecimal total, String status,
            String cancelReason, List<Line> lines, long version) {
    }

    public record Claim(UUID id, String docNo, LocalDate docDate, String type, String status, BigDecimal claimed, String creditNoteNo,
            BigDecimal credited) {
    }

    public record Figures(BigDecimal secondaryValue, int claimsCount, BigDecimal claimsCredited, int openClaims) {
    }

    public record Settlement(UUID id, LocalDate from, LocalDate to, BigDecimal secondaryValue, BigDecimal commissionPercent,
            BigDecimal commissionAmount, int claimsCount, BigDecimal claimsCredited, String creditNoteNo, LocalDate creditNoteDate,
            String notes, String status, String cancelReason, long version) {
    }

    private static final String PROFILE = """
            select s.*, p.name as party_name from sub_stockist s
              join party p on p.id = s.party_id and p.tenant_id = s.tenant_id
             where s.tenant_id = :t""";

    private static final String PROFILE_FILTER = """

             and (cast(:active as boolean) is null or s.active = :active)
             and (cast(:pattern as text) is null or lower(p.name) like :pattern escape '\\' or lower(s.territory) like :pattern escape '\\')""";

    private final NamedParameterJdbcTemplate jdbc;

    SubStockistStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---------------------------------------------------------------- the arrangement

    public long count(UUID tenantId, Boolean active, String q) {
        Long n = jdbc.queryForObject("select count(*) from (" + PROFILE + PROFILE_FILTER + ") x", filter(tenantId, active, q), Long.class);
        return n == null ? 0 : n;
    }

    public List<Profile> page(UUID tenantId, Boolean active, String q, long offset, int limit) {
        return jdbc.query(PROFILE + PROFILE_FILTER + " order by lower(p.name), s.id offset :offset limit :limit",
                filter(tenantId, active, q).addValue("offset", offset).addValue("limit", limit), SubStockistStore::profile);
    }

    public Optional<Profile> find(UUID tenantId, UUID id) {
        return jdbc.query(PROFILE + " and s.id = :id", params(tenantId, id), SubStockistStore::profile).stream().findFirst();
    }

    /** Holds the arrangement's row until the transaction ends, so two writes can't both pass the same check. */
    public void lock(UUID tenantId, UUID id) {
        jdbc.queryForList("select id from sub_stockist where tenant_id = :t and id = :id for update", params(tenantId, id), UUID.class);
    }

    public void insert(UUID tenantId, Profile p, UUID userId, Instant now) {
        jdbc.update("""
                insert into sub_stockist (id, tenant_id, party_id, start_date, commission_percent, territory, notes, active,
                    created_at, created_by, updated_at, updated_by)
                values (:id, :t, :partyId, :start, :commission, :territory, :notes, :active, :now, :userId, :now, :userId)""",
                profileParams(tenantId, p, userId, now));
    }

    public boolean update(UUID tenantId, Profile p, UUID userId, Instant now) {
        return jdbc.update("""
                update sub_stockist set start_date = :start, commission_percent = :commission, territory = :territory, notes = :notes,
                       active = :active, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :t and id = :id and version = :version""", profileParams(tenantId, p, userId, now)) == 1;
    }

    /** The earliest secondary sale or settlement still standing: the start date can't move past it. */
    public LocalDate firstActivity(UUID tenantId, UUID id) {
        return jdbc.queryForObject("""
                select least(
                    (select min(doc_date) from sub_stockist_sale where tenant_id = :t and sub_stockist_id = :id and status = 'POSTED'),
                    (select min(period_from) from sub_stockist_settlement where tenant_id = :t and sub_stockist_id = :id and status = 'SETTLED'))""",
                params(tenantId, id), LocalDate.class);
    }

    // ---------------------------------------------------------------- what they hold and what was sent

    /**
     * Posted wholesale bills to them less posted returns from them (both from the start date) less their posted
     * secondary sales. A medicine merged into another counts as the one that stayed.
     */
    public List<Holding> holdings(UUID tenantId, Profile p) {
        return jdbc.query("""
                with m as (
                    select l.item_id, l.qty + l.free_qty as supplied, 0 as returned, 0 as sold
                      from sales_invoice d join sales_line l on l.invoice_id = d.id and l.tenant_id = d.tenant_id
                     where d.tenant_id = :t and d.party_id = :partyId and d.status = 'POSTED' and d.sale_type = 'WHOLESALE' and d.doc_date >= :start
                    union all
                    select l.item_id, 0, l.qty, 0
                      from sales_return d join sales_return_line l on l.return_id = d.id and l.tenant_id = d.tenant_id
                     where d.tenant_id = :t and d.party_id = :partyId and d.status = 'POSTED' and d.return_date >= :start
                    union all
                    select l.item_id, 0, 0, l.qty + l.free_qty
                      from sub_stockist_sale d join sub_stockist_sale_line l on l.sale_id = d.id and l.tenant_id = d.tenant_id
                     where d.tenant_id = :t and d.sub_stockist_id = :id and d.status = 'POSTED'
                )
                select k.id, k.code, k.name, sum(m.supplied) as supplied, sum(m.returned) as returned, sum(m.sold) as sold
                  from m
                  join item i on i.id = m.item_id and i.tenant_id = :t
                  join item k on k.id = coalesce(i.merged_into_id, i.id) and k.tenant_id = :t
                 group by k.id, k.code, k.name order by lower(k.name), k.id""",
                params(tenantId, p.id()).addValue("partyId", p.partyId()).addValue("start", p.startDate()),
                (rs, n) -> new Holding(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getBigDecimal("supplied"), rs.getBigDecimal("returned"), rs.getBigDecimal("sold")));
    }

    public long supplyCount(UUID tenantId, Profile p) {
        Long n = jdbc.queryForObject("select count(*) " + SUPPLIES, params(tenantId, p.id()).addValue("partyId", p.partyId()).addValue("start", p.startDate()), Long.class);
        return n == null ? 0 : n;
    }

    public List<Supply> supplies(UUID tenantId, Profile p, long offset, int limit) {
        return jdbc.query("select id, doc_no, doc_date, taxable_total, grand_total " + SUPPLIES + " order by doc_date desc, id desc offset :offset limit :limit",
                params(tenantId, p.id()).addValue("partyId", p.partyId()).addValue("start", p.startDate()).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new Supply(rs.getObject("id", UUID.class), rs.getString("doc_no"), rs.getObject("doc_date", LocalDate.class),
                        rs.getBigDecimal("taxable_total"), rs.getBigDecimal("grand_total")));
    }

    private static final String SUPPLIES = "from sales_invoice where tenant_id = :t and party_id = :partyId and status = 'POSTED' "
            + "and sale_type = 'WHOLESALE' and doc_date >= :start";

    // ---------------------------------------------------------------- secondary sales

    public void insertSale(UUID tenantId, UUID subStockistId, Sale s, UUID key, UUID userId, Instant now) {
        jdbc.update("""
                insert into sub_stockist_sale (id, tenant_id, sub_stockist_id, doc_date, sold_to, reference, notes, total, idempotency_key,
                    created_at, created_by, updated_at, updated_by)
                values (:id, :t, :owner, :date, :soldTo, :reference, :notes, :total, :key, :now, :userId, :now, :userId)""",
                params(tenantId, s.id()).addValue("owner", subStockistId).addValue("date", s.docDate()).addValue("soldTo", s.soldTo())
                        .addValue("reference", s.reference()).addValue("notes", s.notes()).addValue("total", s.total()).addValue("key", key)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId, Types.OTHER));
        int lineNo = 1;
        for (Line l : s.lines()) {
            jdbc.update("""
                    insert into sub_stockist_sale_line (id, tenant_id, sale_id, line_no, item_id, batch_no, qty, free_qty, rate, amount)
                    values (:id, :t, :saleId, :lineNo, :itemId, :batchNo, :qty, :freeQty, :rate, :amount)""",
                    params(tenantId, Uuids.v7()).addValue("saleId", s.id()).addValue("lineNo", lineNo++).addValue("itemId", l.itemId())
                            .addValue("batchNo", l.batchNo()).addValue("qty", l.qty()).addValue("freeQty", l.freeQty())
                            .addValue("rate", l.rate()).addValue("amount", l.amount()));
        }
    }

    /** The sale an Idempotency-Key already made: its id and owner. */
    public Optional<UUID[]> saleByKey(UUID tenantId, UUID key) {
        return byKey("sub_stockist_sale", tenantId, key);
    }

    public long saleCount(UUID tenantId, UUID subStockistId) {
        Long n = jdbc.queryForObject("select count(*) from sub_stockist_sale where tenant_id = :t and sub_stockist_id = :id",
                params(tenantId, subStockistId), Long.class);
        return n == null ? 0 : n;
    }

    public List<Sale> sales(UUID tenantId, UUID subStockistId, long offset, int limit) {
        return sales(tenantId, "select * from sub_stockist_sale where tenant_id = :t and sub_stockist_id = :id order by doc_date desc, id desc offset :offset limit :limit",
                params(tenantId, subStockistId).addValue("offset", offset).addValue("limit", limit));
    }

    public Optional<Sale> sale(UUID tenantId, UUID subStockistId, UUID saleId) {
        return sales(tenantId, "select * from sub_stockist_sale where tenant_id = :t and sub_stockist_id = :owner and id = :id",
                params(tenantId, saleId).addValue("owner", subStockistId)).stream().findFirst();
    }

    private List<Sale> sales(UUID tenantId, String sql, MapSqlParameterSource p) {
        List<Sale> rows = jdbc.query(sql, p, (rs, n) -> new Sale(rs.getObject("id", UUID.class), rs.getObject("doc_date", LocalDate.class),
                rs.getString("sold_to"), rs.getString("reference"), rs.getString("notes"), rs.getBigDecimal("total"), rs.getString("status"),
                rs.getString("cancel_reason"), List.of(), rs.getLong("version")));
        if (rows.isEmpty()) {
            return rows;
        }
        Map<UUID, List<Line>> lines = new HashMap<>();
        jdbc.query("""
                select l.*, i.name as item_name from sub_stockist_sale_line l join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                 where l.tenant_id = :t and l.sale_id in (:ids) order by l.line_no""",
                new MapSqlParameterSource("t", tenantId).addValue("ids", rows.stream().map(Sale::id).toList()), rs -> {
                    lines.computeIfAbsent(rs.getObject("sale_id", UUID.class), k -> new ArrayList<>())
                            .add(new Line(rs.getObject("item_id", UUID.class), rs.getString("item_name"), rs.getString("batch_no"),
                                    rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty"), rs.getBigDecimal("rate"), rs.getBigDecimal("amount")));
                });
        return rows.stream().map(s -> new Sale(s.id(), s.docDate(), s.soldTo(), s.reference(), s.notes(), s.total(), s.status(),
                s.cancelReason(), lines.getOrDefault(s.id(), List.of()), s.version())).toList();
    }

    public boolean cancelSale(UUID tenantId, UUID saleId, long version, String reason, UUID userId, Instant now) {
        return cancel("sub_stockist_sale", "POSTED", tenantId, saleId, version, reason, userId, now);
    }

    // ---------------------------------------------------------------- claims and settlements

    /** Their customer claims (returns, WHS-13) from the start date; read only, they are raised and answered there. */
    public List<Claim> claims(UUID tenantId, Profile p) {
        return jdbc.query("""
                select id, doc_no, doc_date, claim_type, status, claimed_total, credit_note_no, credit_amount from customer_claim
                 where tenant_id = :t and party_id = :partyId and doc_date >= :start order by doc_date desc, id desc limit 500""",
                new MapSqlParameterSource("t", tenantId).addValue("partyId", p.partyId()).addValue("start", p.startDate()),
                (rs, n) -> new Claim(rs.getObject("id", UUID.class), rs.getString("doc_no"), rs.getObject("doc_date", LocalDate.class),
                        rs.getString("claim_type"), rs.getString("status"), rs.getBigDecimal("claimed_total"), rs.getString("credit_note_no"),
                        rs.getBigDecimal("credit_amount")));
    }

    public Figures figures(UUID tenantId, Profile p, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("""
                select (select coalesce(sum(total), 0) from sub_stockist_sale
                         where tenant_id = :t and sub_stockist_id = :id and status = 'POSTED' and doc_date between :from and :to) as secondary_value,
                       count(*) filter (where status = 'RESOLVED') as resolved,
                       coalesce(sum(credit_amount) filter (where status = 'RESOLVED'), 0) as credited,
                       count(*) filter (where status = 'OPEN') as open
                  from customer_claim where tenant_id = :t and party_id = :partyId and doc_date between :from and :to""",
                params(tenantId, p.id()).addValue("partyId", p.partyId()).addValue("from", from).addValue("to", to),
                (rs, n) -> new Figures(rs.getBigDecimal("secondary_value"), rs.getInt("resolved"), rs.getBigDecimal("credited"), rs.getInt("open")));
    }

    public List<Settlement> settlements(UUID tenantId, UUID subStockistId) {
        return jdbc.query("select * from sub_stockist_settlement where tenant_id = :t and sub_stockist_id = :id order by period_from desc, id desc",
                params(tenantId, subStockistId), SubStockistStore::settlement);
    }

    public Optional<UUID[]> settlementByKey(UUID tenantId, UUID key) {
        return byKey("sub_stockist_settlement", tenantId, key);
    }

    public void insertSettlement(UUID tenantId, UUID subStockistId, Settlement s, UUID key, UUID userId, Instant now) {
        jdbc.update("""
                insert into sub_stockist_settlement (id, tenant_id, sub_stockist_id, period_from, period_to, secondary_value,
                    commission_percent, commission_amount, claims_count, claims_credited, credit_note_no, credit_note_date, notes,
                    idempotency_key, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :owner, :from, :to, :value, :percent, :commission, :claims, :credited, :creditNo, :creditDate, :notes,
                    :key, :now, :userId, :now, :userId)""",
                params(tenantId, s.id()).addValue("owner", subStockistId).addValue("from", s.from()).addValue("to", s.to())
                        .addValue("value", s.secondaryValue()).addValue("percent", s.commissionPercent())
                        .addValue("commission", s.commissionAmount()).addValue("claims", s.claimsCount())
                        .addValue("credited", s.claimsCredited()).addValue("creditNo", s.creditNoteNo())
                        .addValue("creditDate", s.creditNoteDate(), Types.DATE).addValue("notes", s.notes()).addValue("key", key)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId, Types.OTHER));
    }

    public boolean cancelSettlement(UUID tenantId, UUID settlementId, long version, String reason, UUID userId, Instant now) {
        return cancel("sub_stockist_settlement", "SETTLED", tenantId, settlementId, version, reason, userId, now);
    }

    // ---------------------------------------------------------------- party merge

    /** The arrangement follows the customer that stays, unless that one already is a sub-stockist. */
    public int repointParty(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("""
                update sub_stockist set party_id = :keep, version = version + 1 where tenant_id = :t and party_id = :merged
                   and not exists (select 1 from sub_stockist o where o.tenant_id = :t and o.party_id = :keep)""",
                new MapSqlParameterSource("t", tenantId).addValue("keep", keepId).addValue("merged", mergedId));
    }

    public long countForParty(UUID tenantId, UUID partyId) {
        Long n = jdbc.queryForObject("select count(*) from sub_stockist where tenant_id = :t and party_id = :id", params(tenantId, partyId), Long.class);
        return n == null ? 0 : n;
    }

    // ---------------------------------------------------------------- helpers

    // table and status are constants of this class, never input
    private boolean cancel(String table, String from, UUID tenantId, UUID id, long version, String reason, UUID userId, Instant now) {
        return jdbc.update("update " + table + " set status = 'CANCELLED', cancel_reason = :reason, cancelled_at = :now, updated_at = :now, "
                + "updated_by = :userId, version = version + 1 where tenant_id = :t and id = :id and version = :version and status = '" + from + "'",
                params(tenantId, id).addValue("reason", reason).addValue("version", version).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId, Types.OTHER)) == 1;
    }

    private Optional<UUID[]> byKey(String table, UUID tenantId, UUID key) {
        return jdbc.query("select id, sub_stockist_id from " + table + " where tenant_id = :t and idempotency_key = :id", params(tenantId, key),
                (rs, n) -> new UUID[] { rs.getObject("id", UUID.class), rs.getObject("sub_stockist_id", UUID.class) }).stream().findFirst();
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id) {
        return new MapSqlParameterSource("t", tenantId).addValue("id", id);
    }

    private static MapSqlParameterSource filter(UUID tenantId, Boolean active, String q) {
        return new MapSqlParameterSource("t", tenantId).addValue("active", active, Types.BOOLEAN)
                .addValue("pattern", q == null ? null : "%" + q.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                        .replace("_", "\\_") + "%", Types.VARCHAR);
    }

    private static MapSqlParameterSource profileParams(UUID tenantId, Profile p, UUID userId, Instant now) {
        return params(tenantId, p.id()).addValue("partyId", p.partyId()).addValue("start", p.startDate())
                .addValue("commission", p.commissionPercent(), Types.NUMERIC).addValue("territory", p.territory())
                .addValue("notes", p.notes()).addValue("active", p.active()).addValue("version", p.version())
                .addValue("now", Timestamp.from(now)).addValue("userId", userId, Types.OTHER);
    }

    private static Profile profile(ResultSet rs, int n) throws SQLException {
        return new Profile(rs.getObject("id", UUID.class), rs.getObject("party_id", UUID.class), rs.getString("party_name"),
                rs.getObject("start_date", LocalDate.class), rs.getBigDecimal("commission_percent"), rs.getString("territory"),
                rs.getString("notes"), rs.getBoolean("active"), rs.getLong("version"));
    }

    private static Settlement settlement(ResultSet rs, int n) throws SQLException {
        return new Settlement(rs.getObject("id", UUID.class), rs.getObject("period_from", LocalDate.class),
                rs.getObject("period_to", LocalDate.class), rs.getBigDecimal("secondary_value"), rs.getBigDecimal("commission_percent"),
                rs.getBigDecimal("commission_amount"), rs.getInt("claims_count"), rs.getBigDecimal("claims_credited"),
                rs.getString("credit_note_no"), rs.getObject("credit_note_date", LocalDate.class), rs.getString("notes"),
                rs.getString("status"), rs.getString("cancel_reason"), rs.getLong("version"));
    }
}
