package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseGstFacts.InvoiceFacts;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseGstFacts.LineFacts;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * GST facts of purchase invoices (GST-11): headers with branch and supplier, then their lines with the medicine's HSN.
 * Plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. Statuses go in as one comma string.
 */
@Repository
public class PurchaseGstQueries {

    private static final String HEADER = """
            select i.id, i.doc_no, i.doc_date, i.supplier_invoice_no, i.supplier_invoice_date, i.status,
                   i.branch_id, b.name as branch_name, b.state_code as branch_state, i.party_id, p.name as party_name,
                   p.gstin, p.state_code as party_state, i.taxable_total, i.cgst_total, i.sgst_total, i.igst_total,
                   i.cess_total, i.round_off, i.grand_total
              from purchase_invoice i
              join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
              join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId""";

    private static final String RANGE = " and i.doc_date between :from and :to"
            + " and (cast(:statuses as text) is null or i.status = any (string_to_array(:statuses, ',')))"
            + " and (cast(:branchId as uuid) is null or i.branch_id = :branchId)";

    private final NamedParameterJdbcTemplate jdbc;

    PurchaseGstQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(UUID tenantId, LocalDate from, LocalDate to, List<String> statuses, UUID branchId) {
        Long n = jdbc.queryForObject("select count(*) from purchase_invoice i where i.tenant_id = :tenantId" + RANGE,
                range(tenantId, from, to, statuses, branchId), Long.class);
        return n == null ? 0 : n;
    }

    public List<InvoiceFacts> invoices(UUID tenantId, LocalDate from, LocalDate to, List<String> statuses,
            UUID branchId, int limit) {
        MapSqlParameterSource p = range(tenantId, from, to, statuses, branchId).addValue("limit", limit);
        List<Header> headers = jdbc.query(HEADER + RANGE + " order by i.doc_date, i.doc_no, i.id limit :limit", p,
                (rs, n) -> header(rs));
        return withLines(tenantId, headers);
    }

    public Optional<InvoiceFacts> invoice(UUID tenantId, UUID id) {
        List<Header> headers = jdbc.query(HEADER + " and i.id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), (rs, n) -> header(rs));
        return withLines(tenantId, headers).stream().findFirst();
    }

    private List<InvoiceFacts> withLines(UUID tenantId, List<Header> headers) {
        if (headers.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<LineFacts>> lines = new LinkedHashMap<>();
        headers.forEach(h -> lines.put(h.id(), new ArrayList<>()));
        String ids = String.join(",", headers.stream().map(h -> h.id().toString()).toList());
        jdbc.query("""
                select l.invoice_id, l.line_no, l.item_id, it.name as item_name, it.hsn_code, l.taxable, l.gst_rate,
                       l.cgst, l.sgst, l.igst, l.line_total
                  from purchase_line l
                  join item it on it.id = l.item_id and it.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.invoice_id = any (cast(string_to_array(:ids, ',') as uuid[]))
                 order by l.invoice_id, l.line_no""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", ids), rs -> {
                    lines.get(rs.getObject("invoice_id", UUID.class)).add(new LineFacts(rs.getInt("line_no"),
                            rs.getObject("item_id", UUID.class), rs.getString("item_name"), rs.getString("hsn_code"),
                            rs.getBigDecimal("taxable"), rs.getBigDecimal("gst_rate"), rs.getBigDecimal("cgst"),
                            rs.getBigDecimal("sgst"), rs.getBigDecimal("igst"), rs.getBigDecimal("line_total")));
                });
        return headers.stream().map(h -> h.with(lines.get(h.id()))).toList();
    }

    private static MapSqlParameterSource range(UUID tenantId, LocalDate from, LocalDate to, List<String> statuses,
            UUID branchId) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from))
                .addValue("to", Date.valueOf(to))
                .addValue("statuses", statuses == null || statuses.isEmpty() ? null : String.join(",", statuses))
                .addValue("branchId", branchId);
    }

    private static Header header(ResultSet rs) throws SQLException {
        return new Header(rs.getObject("id", UUID.class), rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(),
                rs.getString("supplier_invoice_no"), rs.getDate("supplier_invoice_date").toLocalDate(),
                rs.getString("status"), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                rs.getString("branch_state"), rs.getObject("party_id", UUID.class), rs.getString("party_name"),
                rs.getString("gstin"), rs.getString("party_state"), rs.getBigDecimal("taxable_total"),
                rs.getBigDecimal("cgst_total"), rs.getBigDecimal("sgst_total"), rs.getBigDecimal("igst_total"),
                rs.getBigDecimal("cess_total"), rs.getBigDecimal("round_off"), rs.getBigDecimal("grand_total"));
    }

    private record Header(UUID id, String docNo, LocalDate docDate, String supplierInvoiceNo,
            LocalDate supplierInvoiceDate, String status, UUID branchId, String branchName, String branchState,
            UUID supplierId, String supplierName, String gstin, String supplierState, BigDecimal taxable,
            BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal cess,
            BigDecimal roundOff, BigDecimal grand) {

        InvoiceFacts with(List<LineFacts> lines) {
            return new InvoiceFacts(id, docNo, docDate, supplierInvoiceNo, supplierInvoiceDate, status, branchId,
                    branchName, branchState, supplierId, supplierName, gstin, supplierState, taxable, cgst, sgst, igst,
                    cess, roundOff, grand, List.copyOf(lines));
        }
    }
}
