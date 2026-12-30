package com.setupsworks.marunthagam.modules.taxation.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Tax invoices of stock transfers. Reads the transfer (inventory), its branches and companies (tenancy) and the HSN of the
 * medicine (catalog) read-only, as the return queries of this module do. Every statement names the tenant.
 */
@Repository
public class TransferInvoiceStore {

    /** One end of the transfer as it is today; the invoice keeps a copy. */
    public record Site(UUID branchId, UUID companyId, String legalName, String gstin, String address, String stateCode) {
    }

    public record Transfer(UUID id, String docNo, String status, UUID fromBranchId, UUID toBranchId) {
    }

    /** A line of the transfer; {@code hsn} is the medicine's own today. */
    public record Sent(int lineNo, UUID itemId, String itemName, String hsn, String batchNo, LocalDate expiry, BigDecimal qty,
            BigDecimal purchaseRate) {
    }

    public record Line(int lineNo, UUID itemId, String itemName, String hsn, String batchNo, LocalDate expiry, BigDecimal qty,
            BigDecimal rate, BigDecimal taxable, BigDecimal gstRate, BigDecimal cgst, BigDecimal sgst, BigDecimal igst) {
    }

    public record Invoice(UUID id, UUID transferId, UUID fromCompanyId, UUID toCompanyId, UUID fromBranchId, UUID toBranchId,
            UUID fyId, String docNo, LocalDate docDate, String fromName, String fromGstin, String fromAddress, String toName,
            String toGstin, String toAddress, String placeOfSupply, boolean interState, BigDecimal taxable, BigDecimal cgst,
            BigDecimal sgst, BigDecimal igst, BigDecimal grandTotal, String status, Instant cancelledAt, String cancelReason) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    TransferInvoiceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource params(UUID tenantId) {
        return new MapSqlParameterSource("t", tenantId);
    }

    /** The transfer, locked so receiving, cancelling and invoicing it happen one after the other. */
    public Optional<Transfer> transfer(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query("select id, doc_no, status, from_branch_id, to_branch_id from stock_transfer where tenant_id = :t and id = :id"
                + (forUpdate ? " for update" : ""), params(tenantId).addValue("id", id),
                (rs, n) -> new Transfer(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class),
                        rs.getObject(5, UUID.class))).stream().findFirst();
    }

    public List<Sent> lines(UUID tenantId, UUID transferId) {
        return jdbc.query("""
                select l.line_no, l.item_id, i.name, i.hsn_code, l.batch_no, l.expiry_date, l.qty, l.purchase_rate
                  from stock_transfer_line l join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                 where l.tenant_id = :t and l.transfer_id = :id order by l.line_no""", params(tenantId).addValue("id", transferId),
                (rs, n) -> new Sent(rs.getInt(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getObject(6, LocalDate.class), rs.getBigDecimal(7), rs.getBigDecimal(8)));
    }

    public Site site(UUID tenantId, UUID branchId) {
        return jdbc.queryForObject("""
                select b.id, c.id as company_id, c.legal_name, c.gstin, b.state_code,
                       concat_ws(', ', nullif(b.address_line1, ''), nullif(b.address_line2, ''), nullif(b.city, ''), nullif(b.pin, '')) as address
                  from branch b join company c on c.id = b.company_id and c.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.id = :id""", params(tenantId).addValue("id", branchId),
                (rs, n) -> new Site(rs.getObject("id", UUID.class), rs.getObject("company_id", UUID.class), rs.getString("legal_name"),
                        rs.getString("gstin"), rs.getString("address"), rs.getString("state_code")));
    }

    public void insert(UUID tenantId, Invoice v, List<Line> lines, UUID by, Instant at) {
        jdbc.update("""
                insert into transfer_invoice (id, tenant_id, transfer_id, from_company_id, to_company_id, from_branch_id, to_branch_id,
                    fy_id, doc_no, doc_date, from_name, from_gstin, from_address, to_name, to_gstin, to_address, place_of_supply,
                    inter_state, taxable_total, cgst_total, sgst_total, igst_total, grand_total, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :transfer, :fromCompany, :toCompany, :fromBranch, :toBranch, :fy, :no, :date, :fromName, :fromGstin,
                    :fromAddress, :toName, :toGstin, :toAddress, :pos, :inter, :taxable, :cgst, :sgst, :igst, :total, :at, :by, :at, :by)""",
                params(tenantId).addValue("id", v.id()).addValue("transfer", v.transferId()).addValue("fromCompany", v.fromCompanyId())
                        .addValue("toCompany", v.toCompanyId()).addValue("fromBranch", v.fromBranchId()).addValue("toBranch", v.toBranchId())
                        .addValue("fy", v.fyId()).addValue("no", v.docNo()).addValue("date", v.docDate()).addValue("fromName", v.fromName())
                        .addValue("fromGstin", v.fromGstin()).addValue("fromAddress", v.fromAddress()).addValue("toName", v.toName())
                        .addValue("toGstin", v.toGstin()).addValue("toAddress", v.toAddress()).addValue("pos", v.placeOfSupply())
                        .addValue("inter", v.interState()).addValue("taxable", v.taxable()).addValue("cgst", v.cgst()).addValue("sgst", v.sgst())
                        .addValue("igst", v.igst()).addValue("total", v.grandTotal()).addValue("at", Timestamp.from(at))
                        .addValue("by", by, Types.OTHER));
        jdbc.batchUpdate("""
                insert into transfer_invoice_line (id, tenant_id, invoice_id, line_no, item_id, item_name, hsn, batch_no, expiry_date, qty,
                    rate, taxable, gst_rate, cgst, sgst, igst)
                values (:id, :t, :invoice, :no, :item, :name, :hsn, :batch, :expiry, :qty, :rate, :taxable, :gst, :cgst, :sgst, :igst)""",
                lines.stream().map(l -> params(tenantId).addValue("id", Uuids.v7()).addValue("invoice", v.id()).addValue("no", l.lineNo())
                        .addValue("item", l.itemId()).addValue("name", l.itemName()).addValue("hsn", l.hsn()).addValue("batch", l.batchNo())
                        .addValue("expiry", l.expiry()).addValue("qty", l.qty()).addValue("rate", l.rate()).addValue("taxable", l.taxable())
                        .addValue("gst", l.gstRate()).addValue("cgst", l.cgst()).addValue("sgst", l.sgst()).addValue("igst", l.igst()))
                        .toArray(MapSqlParameterSource[]::new));
    }

    /** The live invoice of the transfer, else the last cancelled one. */
    public Optional<Invoice> ofTransfer(UUID tenantId, UUID transferId) {
        return jdbc.query("select * from transfer_invoice where tenant_id = :t and transfer_id = :id order by status = 'POSTED' desc, created_at desc limit 1",
                params(tenantId).addValue("id", transferId), (rs, n) -> {
                    Timestamp cancelled = rs.getTimestamp("cancelled_at");
                    return new Invoice(rs.getObject("id", UUID.class), transferId, rs.getObject("from_company_id", UUID.class),
                            rs.getObject("to_company_id", UUID.class), rs.getObject("from_branch_id", UUID.class), rs.getObject("to_branch_id", UUID.class),
                            rs.getObject("fy_id", UUID.class), rs.getString("doc_no"), rs.getObject("doc_date", LocalDate.class), rs.getString("from_name"),
                            rs.getString("from_gstin"), rs.getString("from_address"), rs.getString("to_name"), rs.getString("to_gstin"),
                            rs.getString("to_address"), rs.getString("place_of_supply"), rs.getBoolean("inter_state"), rs.getBigDecimal("taxable_total"),
                            rs.getBigDecimal("cgst_total"), rs.getBigDecimal("sgst_total"), rs.getBigDecimal("igst_total"), rs.getBigDecimal("grand_total"),
                            rs.getString("status"), cancelled == null ? null : cancelled.toInstant(), rs.getString("cancel_reason"));
                }).stream().findFirst();
    }

    public List<Line> invoiceLines(UUID tenantId, UUID invoiceId) {
        return jdbc.query("select * from transfer_invoice_line where tenant_id = :t and invoice_id = :id order by line_no",
                params(tenantId).addValue("id", invoiceId), (rs, n) -> new Line(rs.getInt("line_no"), rs.getObject("item_id", UUID.class),
                        rs.getString("item_name"), rs.getString("hsn"), rs.getString("batch_no"), rs.getObject("expiry_date", LocalDate.class),
                        rs.getBigDecimal("qty"), rs.getBigDecimal("rate"), rs.getBigDecimal("taxable"), rs.getBigDecimal("gst_rate"),
                        rs.getBigDecimal("cgst"), rs.getBigDecimal("sgst"), rs.getBigDecimal("igst")));
    }

    public void cancel(UUID tenantId, UUID id, String reason, UUID by, Instant at) {
        jdbc.update("""
                update transfer_invoice set status = 'CANCELLED', cancel_reason = :reason, cancelled_at = :at, cancelled_by = :by,
                       updated_at = :at, updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and status = 'POSTED'""", params(tenantId).addValue("id", id).addValue("reason", reason)
                        .addValue("at", Timestamp.from(at)).addValue("by", by, Types.OTHER));
    }
}
