package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PriceAnalysisStore {

    public record ItemRow(UUID itemId, String itemCode, String itemName, BigDecimal lowestRate,
            BigDecimal highestRate, BigDecimal latestRate, UUID latestSupplierId, String latestSupplierName,
            LocalDate latestDate, long supplierCount, long purchaseCount, BigDecimal previousRate,
            BigDecimal changePct) {}

    public record HistoryRow(UUID supplierId, String supplierName, UUID invoiceId, String docNo,
            String supplierInvoiceNo, LocalDate invoiceDate, BigDecimal rate, BigDecimal qty,
            BigDecimal previousRate, BigDecimal changePct) {}

    private final NamedParameterJdbcTemplate jdbc;

    PriceAnalysisStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long countItems(UUID tenantId, UUID supplierId, UUID branchId, LocalDate from, LocalDate to, String search) {
        MapSqlParameterSource p = params(tenantId, supplierId, branchId, from, to, search);
        Long count = jdbc.queryForObject("""
                select count(distinct l.item_id)
                  from purchase_line l
                  join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                  join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and i.status = 'POSTED'
                    and (cast(:supplierId as uuid) is null or i.party_id = :supplierId)
                    and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
                    and (cast(:from as date) is null or i.doc_date >= :from)
                    and (cast(:to as date) is null or i.doc_date <= :to)
                    and (cast(:search as text) is null or lower(m.name) like :pattern escape '\\' or lower(m.code) like :pattern escape '\\')""",
                p, Long.class);
        return count == null ? 0 : count;
    }

    public List<ItemRow> items(UUID tenantId, UUID supplierId, UUID branchId, LocalDate from, LocalDate to,
            String search, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, supplierId, branchId, from, to, search)
                .addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                with purchased as (
                    select l.item_id, l.rate, i.doc_date, i.posted_at, i.id invoice_id, l.line_no,
                           i.party_id supplier_id, s.name supplier_name
                      from purchase_line l
                      join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                      join party s on s.id = i.party_id and s.tenant_id = i.tenant_id
                     where l.tenant_id = :tenantId and i.status = 'POSTED'
                       and (cast(:supplierId as uuid) is null or i.party_id = :supplierId)
                       and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
                       and (cast(:from as date) is null or i.doc_date >= :from)
                       and (cast(:to as date) is null or i.doc_date <= :to)
                ),
                ranked as (
                    select p.*,
                           lag(p.rate) over (partition by p.item_id order by p.doc_date, p.posted_at, p.invoice_id, p.line_no) previous_rate,
                           row_number() over (partition by p.item_id order by p.doc_date desc, p.posted_at desc, p.invoice_id desc, p.line_no desc) latest_rank
                      from purchased p
                ),
                aggregates as (
                    select item_id, min(rate) lowest_rate, max(rate) highest_rate,
                           count(distinct supplier_id) supplier_count, count(*) purchase_count
                      from purchased
                     group by item_id
                ),
                latest as (
                    select item_id, rate latest_rate, supplier_id latest_supplier_id, supplier_name latest_supplier_name,
                           doc_date latest_date, previous_rate
                      from ranked
                     where latest_rank = 1
                )
                select m.id, m.code, m.name, a.lowest_rate, a.highest_rate, l.latest_rate,
                       l.latest_supplier_id, l.latest_supplier_name, l.latest_date, a.supplier_count,
                       a.purchase_count, l.previous_rate
                  from aggregates a
                  join item m on m.id = a.item_id and m.tenant_id = :tenantId
                  join latest l on l.item_id = a.item_id
                 where (cast(:search as text) is null or lower(m.name) like :pattern escape '\\' or lower(m.code) like :pattern escape '\\')
                 order by lower(m.name), m.id
                 offset :offset limit :limit""",
                p, (rs, n) -> new ItemRow(
                        rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getBigDecimal("lowest_rate"), rs.getBigDecimal("highest_rate"),
                        rs.getBigDecimal("latest_rate"), rs.getObject("latest_supplier_id", UUID.class),
                        rs.getString("latest_supplier_name"), rs.getDate("latest_date").toLocalDate(),
                        rs.getLong("supplier_count"), rs.getLong("purchase_count"),
                        rs.getBigDecimal("previous_rate"), null));
    }

    /** Medicines whose last posted purchase rate differs from the purchase before it. */
    public long changedItems(UUID tenantId) {
        Long n = jdbc.queryForObject("""
                select count(*) from (
                    select l.rate,
                           lead(l.rate) over w as earlier, row_number() over w as nth
                      from purchase_line l
                      join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                     where l.tenant_id = :tenantId and i.status = 'POSTED'
                    window w as (partition by l.item_id order by i.doc_date desc, i.posted_at desc, i.id desc, l.line_no desc)) r
                 where r.nth = 1 and r.earlier is not null and r.rate <> r.earlier""",
                new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return n == null ? 0 : n;
    }

    public boolean itemExists(UUID tenantId, UUID itemId) {
        Boolean exists = jdbc.queryForObject("""
                select exists(select 1 from item where tenant_id = :tenantId and id = :id)
                """,
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", itemId), Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public long countHistory(UUID tenantId, UUID itemId, UUID supplierId, UUID branchId, LocalDate from, LocalDate to) {
        MapSqlParameterSource p = params(tenantId, supplierId, branchId, from, to, null).addValue("itemId", itemId);
        Long count = jdbc.queryForObject("""
                select count(*)
                  from purchase_line l
                  join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and i.status = 'POSTED' and l.item_id = :itemId
                   and (cast(:supplierId as uuid) is null or i.party_id = :supplierId)
                   and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
                   and (cast(:from as date) is null or i.doc_date >= :from)
                   and (cast(:to as date) is null or i.doc_date <= :to)
                """, p, Long.class);
        return count == null ? 0 : count;
    }

    public List<HistoryRow> history(UUID tenantId, UUID itemId, UUID supplierId, UUID branchId,
            LocalDate from, LocalDate to, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, supplierId, branchId, from, to, null)
                .addValue("itemId", itemId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                with ordered as (
                    select i.party_id supplier_id, s.name supplier_name, i.id invoice_id, i.doc_no,
                           i.supplier_invoice_no, i.doc_date, i.posted_at, l.line_no, l.rate, l.qty,
                           lag(l.rate) over (
                               partition by l.item_id
                               order by i.doc_date, i.posted_at, i.id, l.line_no
                           ) previous_rate
                      from purchase_line l
                      join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
                      join party s on s.id = i.party_id and s.tenant_id = i.tenant_id
                     where l.tenant_id = :tenantId and i.status = 'POSTED' and l.item_id = :itemId
                       and (cast(:supplierId as uuid) is null or i.party_id = :supplierId)
                       and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
                       and (cast(:from as date) is null or i.doc_date >= :from)
                       and (cast(:to as date) is null or i.doc_date <= :to)
                )
                select supplier_id, supplier_name, invoice_id, doc_no, supplier_invoice_no, doc_date,
                       rate, qty, previous_rate
                  from ordered
                 order by doc_date desc, posted_at desc, invoice_id desc, line_no desc
                 offset :offset limit :limit
                """, p, (rs, n) -> new HistoryRow(
                        rs.getObject("supplier_id", UUID.class), rs.getString("supplier_name"),
                        rs.getObject("invoice_id", UUID.class), rs.getString("doc_no"),
                        rs.getString("supplier_invoice_no"), rs.getDate("doc_date").toLocalDate(),
                        rs.getBigDecimal("rate"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("previous_rate"), null));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID supplierId, UUID branchId,
            LocalDate from, LocalDate to, String search) {
        String q = search == null ? null : search.trim();
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId)
                .addValue("supplierId", supplierId, Types.OTHER)
                .addValue("branchId", branchId, Types.OTHER)
                .addValue("from", from == null ? null : Date.valueOf(from), Types.DATE)
                .addValue("to", to == null ? null : Date.valueOf(to), Types.DATE)
                .addValue("search", q == null || q.isBlank() ? null : q);
        p.addValue("pattern", q == null || q.isBlank() ? null :
                "%" + q.toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        return p;
    }
}
