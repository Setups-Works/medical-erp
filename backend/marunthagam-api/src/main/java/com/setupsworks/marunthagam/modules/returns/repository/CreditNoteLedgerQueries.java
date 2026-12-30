package com.setupsworks.marunthagam.modules.returns.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.api.CreditNoteLedgerSource.LedgerCreditNote;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Posted credit notes of one customer for the customer ledger. Plain JDBC, bound parameters, tenant filter plus RLS. */
@Repository
public class CreditNoteLedgerQueries {

    private final NamedParameterJdbcTemplate jdbc;

    CreditNoteLedgerQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** One query for many customers; the rows are grouped by customer, oldest first. */
    public java.util.Map<UUID, List<LedgerCreditNote>> postedCreditNotesOf(UUID tenantId,
            java.util.Collection<UUID> customerIds) {
        java.util.Map<UUID, List<LedgerCreditNote>> byCustomer = new java.util.LinkedHashMap<>();
        if (customerIds.isEmpty()) {
            return byCustomer;
        }
        jdbc.query("""
                select c.party_id, c.id, c.credit_note_no, c.note_date, c.branch_id, b.name as branch_name, c.grand_total
                  from sales_credit_note c
                  join branch b on b.id = c.branch_id and b.tenant_id = c.tenant_id
                 where c.tenant_id = :tenantId and c.party_id in (:ids) and c.status = 'POSTED'
                   and c.settle_mode not in ('REFUND', 'EXCHANGE')
                 order by c.note_date, c.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", customerIds),
                rs -> {
                    byCustomer.computeIfAbsent(rs.getObject("party_id", UUID.class), k -> new java.util.ArrayList<>())
                            .add(new LedgerCreditNote(rs.getObject("id", UUID.class), rs.getString("credit_note_no"),
                                    rs.getObject("note_date", LocalDate.class), rs.getObject("branch_id", UUID.class),
                                    rs.getString("branch_name"), rs.getBigDecimal("grand_total")));
                });
        return byCustomer;
    }

    /** A REFUND note is paid back in cash and an EXCHANGE note is spent on a bill by its code, so both leave the customer's balance as it was. */
    public List<LedgerCreditNote> postedCreditNotes(UUID tenantId, UUID customerId) {
        return jdbc.query("""
                select c.id, c.credit_note_no, c.note_date, c.branch_id, b.name as branch_name, c.grand_total
                  from sales_credit_note c
                  join branch b on b.id = c.branch_id and b.tenant_id = c.tenant_id
                 where c.tenant_id = :tenantId and c.party_id = :customerId and c.status = 'POSTED'
                   and c.settle_mode not in ('REFUND', 'EXCHANGE')
                 order by c.note_date, c.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("customerId", customerId),
                (rs, n) -> new LedgerCreditNote(rs.getObject("id", UUID.class), rs.getString("credit_note_no"),
                        rs.getObject("note_date", LocalDate.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("branch_name"), rs.getBigDecimal("grand_total")));
    }
}
