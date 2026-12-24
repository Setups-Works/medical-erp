package com.setupsworks.marunthagam.modules.party.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Outstanding bills brought in at the start (table party_opening_bill, V202612181600). */
@Repository
public class OpeningBillStore {

    private final NamedParameterJdbcTemplate jdbc;

    OpeningBillStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean billExists(UUID tenantId, UUID partyId, String billNo) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from party_opening_bill
                                where tenant_id = :tenantId and party_id = :partyId and lower(bill_no) = lower(:billNo))""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId)
                        .addValue("billNo", billNo), Boolean.class));
    }

    public java.util.List<com.setupsworks.marunthagam.modules.party.api.OpeningBills.Bill> list(UUID tenantId, UUID partyId) {
        return jdbc.query("""
                select id, bill_no, bill_date, due_date, amount from party_opening_bill
                 where tenant_id = :tenantId and party_id = :partyId order by due_date, lower(bill_no)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId),
                (rs, n) -> new com.setupsworks.marunthagam.modules.party.api.OpeningBills.Bill(rs.getObject("id", UUID.class),
                        rs.getString("bill_no"), rs.getDate("bill_date").toLocalDate(),
                        rs.getDate("due_date").toLocalDate(), rs.getBigDecimal("amount")));
    }

    public boolean hasBills(UUID tenantId, UUID partyId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from party_opening_bill where tenant_id = :tenantId and party_id = :partyId)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId), Boolean.class));
    }

    /** The party's type, or null when there is no such non-merged party in this tenant. */
    public String partyType(UUID tenantId, UUID partyId) {
        return jdbc.queryForList("select party_type from party where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId), String.class).stream()
                .findFirst().orElse(null);
    }

    /**
     * Adds one bill and raises the party's opening balance by it in the same statement order, so the balance is always
     * the sum of the bills. False when the party has an opening balance on the other side (nothing is written then).
     */
    public boolean add(UUID tenantId, UUID partyId, String billNo, LocalDate billDate, LocalDate dueDate,
            BigDecimal amount, String side, UUID by, Instant now) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("partyId", partyId)
                .addValue("id", com.setupsworks.marunthagam.common.persistence.Uuids.v7()).addValue("billNo", billNo)
                .addValue("billDate", java.sql.Date.valueOf(billDate)).addValue("dueDate", java.sql.Date.valueOf(dueDate))
                .addValue("amount", amount, Types.NUMERIC).addValue("side", side, Types.VARCHAR)
                .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now));
        int moved = jdbc.update("""
                update party set opening_balance = coalesce(opening_balance, 0) + :amount, opening_side = :side,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :partyId and (opening_side is null or opening_side = :side)""", p);
        if (moved != 1) {
            return false;
        }
        jdbc.update("""
                insert into party_opening_bill (id, tenant_id, party_id, bill_no, bill_date, due_date, amount, side,
                       created_at, created_by, updated_at, updated_by, version)
                values (:id, :tenantId, :partyId, :billNo, :billDate, :dueDate, :amount, :side, :now, :by, :now, :by, 0)""",
                p);
        return true;
    }
}
