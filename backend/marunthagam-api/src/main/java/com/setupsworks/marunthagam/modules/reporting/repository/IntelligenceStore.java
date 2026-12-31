package com.setupsworks.marunthagam.modules.reporting.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Reads for the intelligence page (ANX-04, ANX-10): posted bills only, always by tenant and the viewer's branches. The usual gap is the median, as in RefillPatternMaths. */
@Repository
public class IntelligenceStore {

    /** {@code recent} is dated from {@code mid} on, {@code previous} from {@code start} to the day before {@code mid}; {@code from} is where the habit is read from. */
    public record Window(LocalDate from, LocalDate start, LocalDate mid, LocalDate today) {
    }

    public record Buyer(UUID id, String code, String name, int visits, LocalDate last, Integer usualGap, BigDecimal recent, BigDecimal previous) {
    }

    public record Habit(UUID partyId, String partyName, String phone, UUID itemId, String itemName, int purchases, LocalDate last, int usualGap) {
    }

    public record Sold(UUID branchId, UUID itemId, String code, String name, String branchName, BigDecimal recent, BigDecimal previous, LocalDate last) {
    }

    public record ItemSpend(UUID itemId, String name, BigDecimal recent, BigDecimal previous, LocalDate last) {
    }

    public record ItemBill(UUID invoiceId, String docNo, LocalDate date, String branchName, BigDecimal qty, BigDecimal amount) {
    }

    public record MonthQty(String month, BigDecimal qty) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    IntelligenceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource params(UUID tenantId, Collection<UUID> branches, Window w) {
        return new MapSqlParameterSource("t", tenantId).addValue("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches).addValue("from", w.from()).addValue("start", w.start())
                .addValue("mid", w.mid()).addValue("today", w.today());
    }

    /** Customers and retailers with a bill in the window. */
    public List<Buyer> buyers(UUID tenantId, Collection<UUID> branches, Window w) {
        return jdbc.query("""
                with bills as (
                    select party_id, doc_date, sum(grand_total) as amount from sales_invoice
                     where tenant_id = :t and status = 'POSTED' and party_id is not null and branch_id in (:branches) and doc_date between :from and :today group by party_id, doc_date),
                gaps as (select bills.*, doc_date - lag(doc_date) over (partition by party_id order by doc_date) as gap from bills)
                select p.id, p.code, p.name, count(*) as visits, max(g.doc_date) as last, floor(percentile_cont(0.5) within group (order by g.gap) + 0.5)::int as usual,
                       coalesce(sum(g.amount) filter (where g.doc_date >= :mid), 0) as recent, coalesce(sum(g.amount) filter (where g.doc_date >= :start and g.doc_date < :mid), 0) as previous
                  from gaps g join party p on p.id = g.party_id and p.tenant_id = :t
                 where p.party_type in ('CUSTOMER', 'RETAILER') and p.is_active and p.merged_into_id is null
                 group by p.id, p.code, p.name""", params(tenantId, branches, w), (rs, n) -> new Buyer(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"), rs.getInt("visits"),
                        rs.getObject("last", LocalDate.class), rs.getObject("usual", Integer.class), rs.getBigDecimal("recent"), rs.getBigDecimal("previous")));
    }

    /** Medicines a customer bought on at least {@code minPurchases} days in the window. */
    public List<Habit> habits(UUID tenantId, Collection<UUID> branches, Window w, int minPurchases) {
        return jdbc.query("""
                with bought as (
                    select distinct i.party_id, l.item_id, i.doc_date from sales_invoice i join sales_line l on l.invoice_id = i.id and l.tenant_id = i.tenant_id
                     where i.tenant_id = :t and i.status = 'POSTED' and i.party_id is not null and i.branch_id in (:branches) and i.doc_date between :from and :today),
                gaps as (select bought.*, doc_date - lag(doc_date) over (partition by party_id, item_id order by doc_date) as gap from bought),
                habit as (select party_id, item_id, count(*) as n, max(doc_date) as last, floor(percentile_cont(0.5) within group (order by gap) + 0.5)::int as usual
                            from gaps group by party_id, item_id having count(*) >= :min)
                select h.*, p.name as party_name, p.phone, it.name as item_name from habit h join party p on p.id = h.party_id and p.tenant_id = :t join item it on it.id = h.item_id and it.tenant_id = :t
                 where p.party_type = 'CUSTOMER' and p.is_active and p.merged_into_id is null""", params(tenantId, branches, w).addValue("min", minPurchases),
                (rs, n) -> new Habit(rs.getObject("party_id", UUID.class), rs.getString("party_name"), rs.getString("phone"), rs.getObject("item_id", UUID.class), rs.getString("item_name"), rs.getInt("n"),
                        rs.getObject("last", LocalDate.class), rs.getInt("usual")));
    }

    /** Units sold (with free ones) per branch and medicine that sold anything in the earlier half. */
    public List<Sold> sold(UUID tenantId, Collection<UUID> branches, Window w) {
        return jdbc.query("""
                select i.branch_id, l.item_id, it.code, it.name, b.name as branch_name, coalesce(sum(l.qty + l.free_qty) filter (where i.doc_date >= :mid), 0) as recent,
                       coalesce(sum(l.qty + l.free_qty) filter (where i.doc_date < :mid), 0) as previous, max(i.doc_date) as last
                  from sales_invoice i join sales_line l on l.invoice_id = i.id and l.tenant_id = i.tenant_id join item it on it.id = l.item_id and it.tenant_id = :t
                  join branch b on b.id = i.branch_id and b.tenant_id = :t
                 where i.tenant_id = :t and i.status = 'POSTED' and i.branch_id in (:branches) and i.doc_date between :start and :today
                 group by i.branch_id, l.item_id, it.code, it.name, b.name having sum(l.qty + l.free_qty) filter (where i.doc_date < :mid) > 0""", params(tenantId, branches, w),
                (rs, n) -> new Sold(rs.getObject("branch_id", UUID.class), rs.getObject("item_id", UUID.class), rs.getString("code"), rs.getString("name"), rs.getString("branch_name"),
                        rs.getBigDecimal("recent"), rs.getBigDecimal("previous"), rs.getObject("last", LocalDate.class)));
    }

    /** What one customer spent on each medicine, now and before; the biggest fall first. */
    public List<ItemSpend> spend(UUID tenantId, Collection<UUID> branches, Window w, UUID partyId, int limit) {
        return jdbc.query("""
                select l.item_id, it.name, coalesce(sum(l.line_total) filter (where i.doc_date >= :mid), 0) as recent, coalesce(sum(l.line_total) filter (where i.doc_date < :mid), 0) as previous, max(i.doc_date) as last
                  from sales_invoice i join sales_line l on l.invoice_id = i.id and l.tenant_id = i.tenant_id join item it on it.id = l.item_id and it.tenant_id = :t
                 where i.tenant_id = :t and i.status = 'POSTED' and i.party_id = :party and i.branch_id in (:branches) and i.doc_date between :start and :today
                 group by l.item_id, it.name
                 order by coalesce(sum(l.line_total) filter (where i.doc_date >= :mid), 0) - coalesce(sum(l.line_total) filter (where i.doc_date < :mid), 0), it.name limit :limit""",
                params(tenantId, branches, w).addValue("party", partyId).addValue("limit", limit), (rs, n) -> new ItemSpend(rs.getObject("item_id", UUID.class), rs.getString("name"),
                        rs.getBigDecimal("recent"), rs.getBigDecimal("previous"), rs.getObject("last", LocalDate.class)));
    }

    public List<String> itemName(UUID tenantId, UUID itemId) {
        return jdbc.queryForList("select name from item where tenant_id = :t and id = :i", new MapSqlParameterSource("t", tenantId).addValue("i", itemId), String.class);
    }

    /** The latest bills with this medicine. No customer: the page is about the medicine. */
    public List<ItemBill> itemBills(UUID tenantId, Collection<UUID> branches, UUID itemId, int limit) {
        return jdbc.query("""
                select i.id, i.doc_no, i.doc_date, b.name as branch_name, sum(l.qty + l.free_qty) as qty, sum(l.line_total) as amount
                  from sales_invoice i join sales_line l on l.invoice_id = i.id and l.tenant_id = i.tenant_id join branch b on b.id = i.branch_id and b.tenant_id = :t
                 where i.tenant_id = :t and i.status = 'POSTED' and l.item_id = :item and i.branch_id in (:branches) group by i.id, i.doc_no, i.doc_date, b.name order by i.doc_date desc, i.id desc limit :limit""",
                new MapSqlParameterSource("t", tenantId).addValue("item", itemId).addValue("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches).addValue("limit", limit),
                (rs, n) -> new ItemBill(rs.getObject("id", UUID.class), rs.getString("doc_no"), rs.getObject("doc_date", LocalDate.class), rs.getString("branch_name"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("amount")));
    }

    /** Units sold in each month from {@code from} to {@code today}; months without a sale are 0. */
    public List<MonthQty> itemMonths(UUID tenantId, Collection<UUID> branches, UUID itemId, LocalDate from, LocalDate today) {
        return jdbc.query("""
                select to_char(m, 'YYYY-MM') as month, coalesce((select sum(l.qty + l.free_qty) from sales_invoice i join sales_line l on l.invoice_id = i.id and l.tenant_id = i.tenant_id
                         where i.tenant_id = :t and i.status = 'POSTED' and l.item_id = :item and i.branch_id in (:branches) and i.doc_date >= m::date and i.doc_date < (m + interval '1 month')::date), 0) as qty
                  from generate_series(date_trunc('month', cast(:from as date)::timestamp), date_trunc('month', cast(:today as date)::timestamp), interval '1 month') m order by m""",
                new MapSqlParameterSource("t", tenantId).addValue("item", itemId).addValue("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches).addValue("from", from).addValue("today", today),
                (rs, n) -> new MonthQty(rs.getString("month"), rs.getBigDecimal("qty")));
    }
}
