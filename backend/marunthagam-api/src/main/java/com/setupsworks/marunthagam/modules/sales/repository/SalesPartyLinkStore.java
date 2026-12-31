package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The sales tables that point at a customer or retailer (Party merge, PTY-31): counting them and re-pointing them to
 * the survivor. Only {@code party_id} changes; a posted invoice keeps its customer snapshots, number and totals.
 */
@Repository
public class SalesPartyLinkStore {

    private final NamedParameterJdbcTemplate jdbc;

    SalesPartyLinkStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long countInvoices(UUID tenantId, UUID partyId) {
        return count("sales_invoice", tenantId, partyId);
    }

    public long countHeldBills(UUID tenantId, UUID partyId) {
        return count("held_bill", tenantId, partyId);
    }

    public long countSetups(UUID tenantId, UUID partyId) {
        return count("customer_sales_setup", tenantId, partyId);
    }

    public long countVouchers(UUID tenantId, UUID partyId) {
        return count("gift_voucher", tenantId, partyId);
    }

    public int repointVouchers(UUID tenantId, UUID keepId, UUID mergedId) {
        return repoint("gift_voucher", tenantId, keepId, mergedId);
    }

    public int repointInvoices(UUID tenantId, UUID keepId, UUID mergedId) {
        return repoint("sales_invoice", tenantId, keepId, mergedId);
    }

    public int repointHeldBills(UUID tenantId, UUID keepId, UUID mergedId) {
        return repoint("held_bill", tenantId, keepId, mergedId);
    }

    /** Route, salesman and rate level: the survivor keeps its own; the merged one's moves only if the survivor has none. */
    public int repointSetup(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.update("""
                update customer_sales_setup s set party_id = :keepId
                 where s.tenant_id = :tenantId and s.party_id = :mergedId
                   and not exists (select 1 from customer_sales_setup k where k.tenant_id = s.tenant_id
                        and k.party_id = :keepId)""", params(tenantId, keepId, mergedId));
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
