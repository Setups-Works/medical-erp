package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The returns tables that point at a party (Party merge, PTY-31): counting them and re-pointing them to the
 * survivor. Only {@code party_id} changes; posted returns and notes keep their snapshots, numbers and totals.
 */
@Repository
public class ReturnsPartyLinkStore {

    private final NamedParameterJdbcTemplate jdbc;

    ReturnsPartyLinkStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long countPurchaseReturns(UUID tenantId, UUID partyId) {
        return count("purchase_return", tenantId, partyId);
    }

    public long countDebitNotes(UUID tenantId, UUID partyId) {
        return count("purchase_debit_note", tenantId, partyId);
    }

    public long countClaims(UUID tenantId, UUID partyId) {
        return count("supplier_claim", tenantId, partyId);
    }

    public long countCustomerClaims(UUID tenantId, UUID partyId) {
        return count("customer_claim", tenantId, partyId);
    }

    public long countSalesReturns(UUID tenantId, UUID partyId) {
        return count("sales_return", tenantId, partyId);
    }

    public long countCreditNotes(UUID tenantId, UUID partyId) {
        return count("sales_credit_note", tenantId, partyId);
    }

    /**
     * A debit note's foreign key names the return's supplier as well, so both tables change in one statement (the
     * constraint is checked once, at its end). Returns {return rows, debit note rows}.
     */
    public int[] repointPurchaseReturnsAndDebitNotes(UUID tenantId, UUID keepId, UUID mergedId) {
        return jdbc.queryForObject("""
                with r as (update purchase_return set party_id = :keepId
                            where tenant_id = :tenantId and party_id = :mergedId returning 1),
                     d as (update purchase_debit_note set party_id = :keepId
                            where tenant_id = :tenantId and party_id = :mergedId returning 1)
                select (select count(*) from r)::int as returns, (select count(*) from d)::int as notes""",
                params(tenantId, keepId, mergedId),
                (rs, n) -> new int[] { rs.getInt("returns"), rs.getInt("notes") });
    }

    public int repointClaims(UUID tenantId, UUID keepId, UUID mergedId) {
        return repoint("supplier_claim", tenantId, keepId, mergedId);
    }

    public int repointCustomerClaims(UUID tenantId, UUID keepId, UUID mergedId) {
        return repoint("customer_claim", tenantId, keepId, mergedId);
    }

    public int repointSalesReturns(UUID tenantId, UUID keepId, UUID mergedId) {
        return repoint("sales_return", tenantId, keepId, mergedId);
    }

    public int repointCreditNotes(UUID tenantId, UUID keepId, UUID mergedId) {
        return repoint("sales_credit_note", tenantId, keepId, mergedId);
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
