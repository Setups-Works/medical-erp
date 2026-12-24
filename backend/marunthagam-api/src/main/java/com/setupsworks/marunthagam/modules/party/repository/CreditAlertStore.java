package com.setupsworks.marunthagam.modules.party.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** What the credit-overdue alert watches (NTF-05): read only, always under one tenant. */
@Repository
public class CreditAlertStore {

    private final NamedParameterJdbcTemplate jdbc;

    CreditAlertStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record OverdueBill(UUID billId, UUID partyId, String partyName, String billNo, LocalDate dueDate,
            BigDecimal amount) {
    }

    /** Bills customers and retailers still owe us (side DR) that fell due on or before {@code dueOnOrBefore}. */
    public List<OverdueBill> overdue(UUID tenantId, LocalDate dueOnOrBefore) {
        return jdbc.query("""
                select b.id, b.party_id, p.name, b.bill_no, b.due_date, b.amount
                  from party_opening_bill b join party p on p.id = b.party_id and p.tenant_id = b.tenant_id
                 where b.tenant_id = :tenantId and b.side = 'DR' and p.is_active
                   and p.party_type in ('CUSTOMER', 'RETAILER') and b.due_date <= :due
                 order by b.due_date, b.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("due", Date.valueOf(dueOnOrBefore)),
                (rs, n) -> new OverdueBill(rs.getObject("id", UUID.class), rs.getObject("party_id", UUID.class),
                        rs.getString("name"), rs.getString("bill_no"), rs.getDate("due_date").toLocalDate(),
                        rs.getBigDecimal("amount")));
    }
}
