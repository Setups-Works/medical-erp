package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Writes of draft sales returns. Reads are in {@link SalesReturnStore}. */
@Repository
public class SalesReturnWriteStore {

    public record NewReturn(UUID tenantId, UUID branchId, UUID fyId, String returnNo, LocalDate returnDate,
            UUID salesInvoiceId, UUID partyId, String customerName, String reasonCode, String notes,
            BigDecimal taxableTotal, BigDecimal cgstTotal, BigDecimal sgstTotal, BigDecimal igstTotal,
            BigDecimal grandTotal, UUID idempotencyKey, UUID userId, Instant now) {
    }

    public record NewLine(UUID salesLineId, UUID itemId, String itemName, UUID batchId, String batchNo,
            BigDecimal qty, BigDecimal rate, BigDecimal gstRate, BigDecimal taxable, BigDecimal cgst,
            BigDecimal sgst, BigDecimal igst, BigDecimal lineTotal, String restockState) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    SalesReturnWriteStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UUID> idByIdempotencyKey(UUID tenantId, UUID key) {
        return jdbc.queryForList("select id from sales_return where tenant_id = :tenantId and idempotency_key = :key",
                new MapSqlParameterSource("tenantId", tenantId).addValue("key", key), UUID.class).stream().findFirst();
    }

    /** Locks the return row until the transaction ends; false when the tenant has no such return. */
    public boolean lock(UUID tenantId, UUID id) {
        return !jdbc.queryForList("select id from sales_return where tenant_id = :tenantId and id = :id for update",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), UUID.class).isEmpty();
    }

    /**
     * Locks the invoice row until the transaction ends, so two returns of the same invoice are checked one after
     * the other and together can never take back more than was sold.
     */
    public void lockInvoice(UUID tenantId, UUID invoiceId) {
        jdbc.queryForList("select id from sales_invoice where tenant_id = :tenantId and id = :id for update",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", invoiceId), UUID.class);
    }

    /** A draft: no stock moves, nothing is posted. */
    public UUID insert(NewReturn r, List<NewLine> lines) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(r.now());
        jdbc.update("""
                insert into sales_return (id, tenant_id, branch_id, fy_id, return_no, return_date, sales_invoice_id,
                       party_id, customer_name, reason_code, notes, status, taxable_total, cgst_total, sgst_total,
                       igst_total, grand_total, idempotency_key, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :fyId, :returnNo, :returnDate, :invoiceId, :partyId,
                        :customerName, :reason, :notes, 'DRAFT', :taxable, :cgst, :sgst, :igst, :grand, :key, :now,
                        :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", r.tenantId())
                        .addValue("branchId", r.branchId()).addValue("fyId", r.fyId())
                        .addValue("returnNo", r.returnNo()).addValue("returnDate", r.returnDate())
                        .addValue("invoiceId", r.salesInvoiceId()).addValue("partyId", r.partyId())
                        .addValue("customerName", r.customerName()).addValue("reason", r.reasonCode())
                        .addValue("notes", r.notes()).addValue("taxable", r.taxableTotal())
                        .addValue("cgst", r.cgstTotal()).addValue("sgst", r.sgstTotal())
                        .addValue("igst", r.igstTotal()).addValue("grand", r.grandTotal())
                        .addValue("key", r.idempotencyKey()).addValue("userId", r.userId()).addValue("now", now));
        int lineNo = 1;
        for (NewLine l : lines) {
            jdbc.update("""
                    insert into sales_return_line (id, tenant_id, branch_id, return_id, line_no, sales_line_id,
                           item_id, item_name, batch_id, batch_no, qty, rate, gst_rate, taxable, cgst, sgst, igst,
                           line_total, restock_state, created_at, created_by, updated_at, updated_by)
                    values (:id, :tenantId, :branchId, :returnId, :lineNo, :salesLineId, :itemId, :itemName,
                            :batchId, :batchNo, :qty, :rate, :gstRate, :taxable, :cgst, :sgst, :igst, :lineTotal,
                            :restock, :now, :userId, :now, :userId)""",
                    new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", r.tenantId())
                            .addValue("branchId", r.branchId()).addValue("returnId", id).addValue("lineNo", lineNo++)
                            .addValue("salesLineId", l.salesLineId()).addValue("itemId", l.itemId())
                            .addValue("itemName", l.itemName()).addValue("batchId", l.batchId())
                            .addValue("batchNo", l.batchNo()).addValue("qty", l.qty()).addValue("rate", l.rate())
                            .addValue("gstRate", l.gstRate()).addValue("taxable", l.taxable())
                            .addValue("cgst", l.cgst()).addValue("sgst", l.sgst()).addValue("igst", l.igst())
                            .addValue("lineTotal", l.lineTotal()).addValue("restock", l.restockState())
                            .addValue("userId", r.userId()).addValue("now", now));
        }
        return id;
    }

    public void cancel(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("""
                update sales_return set status = 'CANCELLED', cancelled_at = :now, cancel_reason = :reason,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id and status = 'DRAFT'""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("reason", reason)
                        .addValue("userId", userId).addValue("now", Timestamp.from(now)));
    }
}
