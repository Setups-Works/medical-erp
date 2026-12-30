package com.setupsworks.marunthagam.modules.returns.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.api.RefundNotes;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link RefundNotes} over {@code sales_credit_note}, under the RLS tenant. */
@Service
class RefundNotesService implements RefundNotes {

    private final NamedParameterJdbcTemplate jdbc;

    RefundNotesService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Note> ofInvoice(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select id, branch_id, credit_note_no, note_date, grand_total from sales_credit_note
                 where tenant_id = :t and sales_invoice_id = :i and status = 'POSTED' and settle_mode = 'REFUND'
                 order by note_date, id""", new MapSqlParameterSource("t", tenantId).addValue("i", invoiceId),
                (rs, n) -> new Note(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("credit_note_no"), rs.getDate("note_date").toLocalDate(), rs.getBigDecimal("grand_total")));
    }
}
