package com.setupsworks.marunthagam.modules.returns.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.api.DebitNoteLedgerSource.LedgerDebitNote;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Posted debit notes of one supplier for the supplier ledger. Plain JDBC, bound parameters, tenant filter plus RLS. */
@Repository
public class DebitNoteLedgerQueries {

    private final NamedParameterJdbcTemplate jdbc;

    DebitNoteLedgerQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<LedgerDebitNote> postedDebitNotes(UUID tenantId, UUID supplierId) {
        return jdbc.query("""
                select d.id, d.doc_no, d.doc_date, d.branch_id, b.name as branch_name, d.grand_total
                  from purchase_debit_note d
                  join branch b on b.id = d.branch_id and b.tenant_id = d.tenant_id
                 where d.tenant_id = :tenantId and d.party_id = :supplierId and d.status = 'POSTED'
                 order by d.doc_date, d.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("supplierId", supplierId),
                (rs, n) -> new LedgerDebitNote(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                        rs.getObject("doc_date", LocalDate.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("branch_name"), rs.getBigDecimal("grand_total")));
    }
}
