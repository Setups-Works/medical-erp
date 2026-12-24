package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.CustomerPurchases.Bill;
import com.setupsworks.marunthagam.modules.sales.api.CustomerPurchases.BillPage;
import com.setupsworks.marunthagam.modules.sales.api.CustomerPurchases.BillTotals;
import com.setupsworks.marunthagam.modules.sales.api.CustomerPurchases.PurchasedItem;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Posted invoices of one customer for the customer history page. Plain JDBC, bound parameters, tenant filter plus RLS. */
@Repository
public class CustomerPurchaseQueries {

    private final NamedParameterJdbcTemplate jdbc;

    CustomerPurchaseQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public BillTotals totals(UUID tenantId, UUID customerId, Collection<UUID> branchIds) {
        if (branchIds.isEmpty()) {
            return new BillTotals(0, BigDecimal.ZERO, null, null);
        }
        return jdbc.queryForObject("""
                select count(*) as n, coalesce(sum(i.grand_total), 0) as total, min(i.doc_date) as first_date,
                       max(i.doc_date) as last_date
                  from sales_invoice i
                 where i.tenant_id = :tenantId and i.party_id = :customerId and i.status = 'POSTED'
                   and i.branch_id in (:branchIds)""", params(tenantId, customerId, branchIds),
                (rs, n) -> new BillTotals(rs.getLong("n"), rs.getBigDecimal("total"),
                        rs.getObject("first_date", LocalDate.class), rs.getObject("last_date", LocalDate.class)));
    }

    public BillPage bills(UUID tenantId, UUID customerId, Collection<UUID> branchIds, LocalDate from, LocalDate to,
            int offset, int limit) {
        if (branchIds.isEmpty()) {
            return new BillPage(List.of(), 0, BigDecimal.ZERO);
        }
        MapSqlParameterSource p = params(tenantId, customerId, branchIds).addValue("from", from).addValue("to", to);
        String where = " where i.tenant_id = :tenantId and i.party_id = :customerId and i.status = 'POSTED'"
                + " and i.branch_id in (:branchIds)"
                + " and (cast(:from as date) is null or i.doc_date >= :from)"
                + " and (cast(:to as date) is null or i.doc_date <= :to)";
        BillPage sums = jdbc.queryForObject("select count(*) as n, coalesce(sum(i.grand_total), 0) as total "
                + "from sales_invoice i" + where, p,
                (rs, n) -> new BillPage(List.of(), rs.getLong("n"), rs.getBigDecimal("total")));
        if (offset >= sums.totalItems()) {
            return sums;
        }
        List<Bill> items = jdbc.query("""
                select i.id, i.doc_no, i.doc_date, i.branch_id, b.name as branch_name, i.grand_total,
                       i.payment_mode_label
                  from sales_invoice i
                  join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id""" + where
                + " order by i.doc_date desc, i.id desc offset :offset limit :limit",
                p.addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new Bill(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                        rs.getObject("doc_date", LocalDate.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("branch_name"), rs.getBigDecimal("grand_total"),
                        rs.getString("payment_mode_label")));
        return new BillPage(items, sums.totalItems(), sums.filteredTotal());
    }

    public List<UUID> invoiceIds(UUID tenantId, UUID customerId, Collection<UUID> branchIds) {
        if (branchIds.isEmpty()) {
            return List.of();
        }
        return jdbc.queryForList("""
                select i.id from sales_invoice i
                 where i.tenant_id = :tenantId and i.party_id = :customerId and i.status = 'POSTED'
                   and i.branch_id in (:branchIds)
                 order by i.doc_date, i.id""", params(tenantId, customerId, branchIds), UUID.class);
    }

    /** One row per medicine and invoice date; the name is the one on the latest line that day (max is only a stable pick). */
    public List<PurchasedItem> purchasedItems(UUID tenantId, UUID customerId, Collection<UUID> branchIds,
            LocalDate from, LocalDate to) {
        if (branchIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                select l.item_id, max(l.item_name) as item_name, i.doc_date
                  from sales_invoice i
                  join sales_line l on l.invoice_id = i.id and l.tenant_id = i.tenant_id
                 where i.tenant_id = :tenantId and i.party_id = :customerId and i.status = 'POSTED'
                   and i.branch_id in (:branchIds) and i.doc_date >= :from and i.doc_date <= :to
                 group by l.item_id, i.doc_date
                 order by i.doc_date, l.item_id""",
                params(tenantId, customerId, branchIds).addValue("from", from).addValue("to", to),
                (rs, n) -> new PurchasedItem(rs.getObject("item_id", UUID.class), rs.getString("item_name"),
                        rs.getObject("doc_date", LocalDate.class)));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID customerId, Collection<UUID> branchIds) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("customerId", customerId)
                .addValue("branchIds", branchIds);
    }
}
