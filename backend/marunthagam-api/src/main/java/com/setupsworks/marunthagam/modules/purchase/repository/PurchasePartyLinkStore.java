package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The purchase tables that point at a supplier (Party merge, PTY-31): counting them and re-pointing them to the
 * survivor. Only {@code party_id} changes; a posted document keeps its own snapshots, number, date and totals.
 */
@Repository
public class PurchasePartyLinkStore {

    private final NamedParameterJdbcTemplate jdbc;

    PurchasePartyLinkStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long countInvoices(UUID tenantId, UUID partyId) {
        return count("purchase_invoice", tenantId, partyId);
    }

    public long countOrders(UUID tenantId, UUID partyId) {
        return count("purchase_order", tenantId, partyId);
    }

    public long countReceipts(UUID tenantId, UUID partyId) {
        return count("goods_receipt", tenantId, partyId);
    }

    public long countRates(UUID tenantId, UUID partyId) {
        return count("supplier_item_rate", tenantId, partyId);
    }

    /**
     * Supplier invoice numbers that both suppliers booked in the same financial year (ignoring case and spaces,
     * reversed ones aside): moving them together would break the one-number-per-supplier rule, so the merge stops.
     */
    public long clashingInvoiceNumbers(UUID tenantId, UUID keepId, UUID mergedId) {
        Long n = jdbc.queryForObject("""
                select count(*) from purchase_invoice m
                  join purchase_invoice k on k.tenant_id = m.tenant_id and k.party_id = :keepId and k.fy_id = m.fy_id
                   and lower(btrim(k.supplier_invoice_no)) = lower(btrim(m.supplier_invoice_no))
                   and k.status <> 'REVERSED'
                 where m.tenant_id = :tenantId and m.party_id = :mergedId and m.status <> 'REVERSED'""",
                params(tenantId, keepId, mergedId), Long.class);
        return n == null ? 0 : n;
    }

    public int repointInvoices(UUID tenantId, UUID keepId, UUID mergedId) {
        return repoint("purchase_invoice", tenantId, keepId, mergedId);
    }

    public int repointOrders(UUID tenantId, UUID keepId, UUID mergedId) {
        return repoint("purchase_order", tenantId, keepId, mergedId);
    }

    public int repointReceipts(UUID tenantId, UUID keepId, UUID mergedId) {
        return repoint("goods_receipt", tenantId, keepId, mergedId);
    }

    /** The merged supplier's price list: a medicine the survivor already has a rate for keeps the survivor's rate. */
    public int repointRates(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("""
                update supplier_item_rate r set party_id = :keepId
                 where r.tenant_id = :tenantId and r.party_id = :mergedId
                   and not exists (select 1 from supplier_item_rate k where k.tenant_id = r.tenant_id
                        and k.party_id = :keepId and k.item_id = r.item_id)""", params(tenantId, keepId, mergedId));
    }

    private long count(String table, UUID tenantId, UUID partyId) {
        // table is one of the fixed names above, never user input.
        Long n = jdbc.queryForObject("select count(*) from " + table + " where tenant_id = :tenantId and party_id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId), Long.class);
        return n == null ? 0 : n;
    }

    private int repoint(String table, UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("update " + table + " set party_id = :keepId where tenant_id = :tenantId and party_id = :mergedId",
                params(tenantId, keepId, mergedId));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID keepId, UUID mergedId) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("keepId", keepId).addValue("mergedId", mergedId);
    }
}
