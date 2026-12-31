package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** What a branch still has open, read from the other modules' tables (PLT-03): it can be switched off only when nothing is. */
@Repository
public class BranchCloseStore {

    private static final Map<String, String> OPEN = new LinkedHashMap<>();

    static {
        String branch = " where tenant_id = :tenantId and branch_id = :id and ";
        OPEN.put("batches in stock", "stock_balance" + branch + "qty > 0");
        OPEN.put("damaged batches", "damaged_stock_balance" + branch + "qty > 0");
        OPEN.put("transfers on the way", "stock_transfer where tenant_id = :tenantId and (from_branch_id = :id or to_branch_id = :id)"
                + " and status = 'IN_TRANSIT'");
        OPEN.put("open cash shifts", "cash_shift" + branch + "status = 'OPEN'");
        OPEN.put("held bills", "held_bill" + branch + "status = 'HELD'");
        OPEN.put("draft invoices", "sales_invoice" + branch + "status = 'DRAFT'");
        OPEN.put("open quotations", "quotation" + branch + "status = 'OPEN'");
        OPEN.put("draft sales orders", "sales_order" + branch + "status = 'DRAFT'");
        OPEN.put("reserved batches", "stock_reservation" + branch + "status = 'ACTIVE'");
        OPEN.put("delivery challans to invoice", "delivery_challan" + branch + "status <> 'CANCELLED' and sales_invoice_id is null");
        OPEN.put("draft sales returns", "sales_return" + branch + "status = 'DRAFT'");
        OPEN.put("draft purchase orders", "purchase_order" + branch + "status = 'DRAFT'");
        OPEN.put("draft purchase bills", "purchase_invoice" + branch + "status = 'DRAFT'");
        OPEN.put("draft purchase returns", "purchase_return" + branch + "status = 'DRAFT'");
        OPEN.put("open indents", "indent" + branch + "status in ('DRAFT', 'SUBMITTED', 'PARTIAL')");
        OPEN.put("stock counts under way", "stock_count" + branch + "status = 'COUNTING'");
    }

    private final NamedParameterJdbcTemplate jdbc;

    BranchCloseStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Waits for documents being saved in the branch, and holds new ones back until this change is done. */
    public void lock(UUID tenantId, UUID id) {
        jdbc.queryForList("select id from branch where tenant_id = :tenantId and id = :id for update", params(tenantId, id));
    }

    /** "3 batches in stock", "1 held bills" …; empty = nothing is open. */
    public List<String> open(UUID tenantId, UUID id) {
        return OPEN.entrySet().stream().map(e -> {
            Long n = jdbc.queryForObject("select count(*) from " + e.getValue(), params(tenantId, id), Long.class);
            return n == null || n == 0 ? null : e.getKey() + ": " + n;
        }).filter(java.util.Objects::nonNull).toList();
    }

    /** Read under a shared lock, so a branch is never switched off in the middle of a document. */
    public boolean active(UUID tenantId, UUID id) {
        return jdbc.queryForList("select is_active from branch where tenant_id = :tenantId and id = :id for share",
                params(tenantId, id), Boolean.class).stream().allMatch(Boolean.TRUE::equals);
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id);
    }
}
