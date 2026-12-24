package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.AdmissionBills;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link AdmissionBills} over the bill, its lines and the posted returns against it. */
@Service
class AdmissionBillsService implements AdmissionBills {

    private static final String BILLS = """
            select i.id, i.branch_id, i.doc_no, i.doc_date, i.status, i.grand_total,
                   coalesce((select sum(r.grand_total) from sales_return r
                              where r.tenant_id = i.tenant_id and r.sales_invoice_id = i.id and r.status = 'POSTED'), 0) as returned
              from sales_invoice i where i.tenant_id = :tenant and\s""";

    private final NamedParameterJdbcTemplate jdbc;

    AdmissionBillsService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BillFacts> findByNumber(UUID tenantId, UUID branchId, String docNo) {
        return read(tenantId, "i.branch_id = :branch and upper(i.doc_no) = upper(:no) order by i.doc_date desc limit 1",
                new MapSqlParameterSource("tenant", tenantId).addValue("branch", branchId).addValue("no", docNo)).stream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public List<BillFacts> facts(UUID tenantId, Collection<UUID> invoiceIds) {
        if (invoiceIds.isEmpty()) {
            return List.of();
        }
        return read(tenantId, "i.id in (:ids) order by i.doc_date, i.doc_no",
                new MapSqlParameterSource("tenant", tenantId).addValue("ids", invoiceIds));
    }

    private List<BillFacts> read(UUID tenantId, String where, MapSqlParameterSource params) {
        return jdbc.query(BILLS + where, params, (rs, n) -> {
            UUID id = rs.getObject("id", UUID.class);
            return new BillFacts(id, rs.getObject("branch_id", UUID.class), rs.getString("doc_no"), rs.getObject("doc_date", LocalDate.class),
                    rs.getString("status"), rs.getBigDecimal("grand_total"), rs.getBigDecimal("returned"), lines(tenantId, id));
        });
    }

    private List<Line> lines(UUID tenantId, UUID invoiceId) {
        return new ArrayList<>(jdbc.query("select item_id, qty from sales_line where tenant_id = :tenant and invoice_id = :id order by line_no",
                new MapSqlParameterSource("tenant", tenantId).addValue("id", invoiceId),
                (rs, n) -> new Line(rs.getObject("item_id", UUID.class), rs.getObject("qty", BigDecimal.class))));
    }
}
