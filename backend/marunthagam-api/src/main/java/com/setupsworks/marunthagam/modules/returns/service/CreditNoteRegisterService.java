package com.setupsworks.marunthagam.modules.returns.service;

import java.sql.Date;
import java.sql.Types;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.api.CreditNoteRegister;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CreditNoteRegister} over {@code sales_credit_note}, under the RLS tenant. */
@Service
@Transactional(readOnly = true)
class CreditNoteRegisterService implements CreditNoteRegister {

    private static final String FROM = """
              from sales_credit_note n
              left join branch b on b.id = n.branch_id and b.tenant_id = n.tenant_id
              left join party c on c.id = n.party_id and c.tenant_id = n.tenant_id
             where n.tenant_id = :tenantId and n.status = 'POSTED'
               and (cast(:branchId as uuid) is null or n.branch_id = :branchId)
               and (cast(:from as date) is null or n.note_date >= :from)
               and (cast(:to as date) is null or n.note_date <= :to)
               and (cast(:pattern as text) is null or lower(n.credit_note_no) like :pattern escape '\\'
                    or lower(coalesce(c.name, n.customer_name)) like :pattern escape '\\')""";

    private final NamedParameterJdbcTemplate jdbc;

    CreditNoteRegisterService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Row> notes(UUID tenantId, Filter filter, int offset, int limit) {
        return jdbc.query("""
                select n.id, n.credit_note_no, n.note_date, b.name as branch_name,
                       coalesce(c.name, n.customer_name) as customer, n.taxable_total,
                       n.cgst_total + n.sgst_total + n.igst_total + n.cess_total as tax, n.grand_total
                """ + FROM + "\n order by n.note_date desc, n.credit_note_no desc, n.id offset :offset limit :limit",
                params(tenantId, filter).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("credit_note_no"),
                        rs.getDate("note_date").toLocalDate(), rs.getString("branch_name"), rs.getString("customer"),
                        rs.getBigDecimal("taxable_total"), rs.getBigDecimal("tax"), rs.getBigDecimal("grand_total")));
    }

    @Override
    public long count(UUID tenantId, Filter filter) {
        Long n = jdbc.queryForObject("select count(*) " + FROM, params(tenantId, filter), Long.class);
        return n == null ? 0 : n;
    }

    private static MapSqlParameterSource params(UUID tenantId, Filter f) {
        return new MapSqlParameterSource("tenantId", tenantId)
                .addValue("branchId", f.branchId(), Types.OTHER)
                .addValue("from", f.from() == null ? null : Date.valueOf(f.from()), Types.DATE)
                .addValue("to", f.to() == null ? null : Date.valueOf(f.to()), Types.DATE)
                .addValue("pattern", f.q() == null ? null : "%" + f.q().toLowerCase(Locale.ROOT).replace("\\", "\\\\")
                        .replace("%", "\\%").replace("_", "\\_") + "%", Types.VARCHAR);
    }
}
