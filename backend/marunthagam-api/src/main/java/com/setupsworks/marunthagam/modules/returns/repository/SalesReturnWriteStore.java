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

        public NewLine withRestock(String state) {
            return new NewLine(salesLineId, itemId, itemName, batchId, batchNo, qty, rate, gstRate, taxable, cgst, sgst, igst,
                    lineTotal, state);
        }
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
            insertLine(r.tenantId(), r.branchId(), id, lineNo++, l, r.userId(), now);
        }
        return id;
    }

    /** A return the customer brought without the bill (RET-09): the database then refuses any GST on it. */
    public void markNoBill(UUID tenantId, UUID id) {
        jdbc.update("update sales_return set no_bill = true where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id));
    }

    /** A line as it is on the draft now, locked, with what pharmacists and replacements already did with it. */
    public record KeptLine(UUID id, UUID salesLineId, BigDecimal qty, String restockState, boolean inspected,
            boolean onReplacement, BigDecimal replaced) {
    }

    /** Locks the lines, so none is inspected or put on a replacement while the return is changed. */
    public List<KeptLine> lockLines(UUID tenantId, UUID returnId) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("returnId", returnId);
        jdbc.queryForList("select id from sales_return_line where tenant_id = :tenantId and return_id = :returnId "
                + "order by id for update", p, UUID.class);
        return jdbc.query("""
                select l.id, l.sales_line_id, l.qty, l.restock_state, l.inspection_result is not null as inspected,
                       exists (select 1 from replacement_line x
                                where x.tenant_id = l.tenant_id and x.return_line_id = l.id) as on_replacement,
                       (select coalesce(sum(x.qty_due), 0) from replacement_line x
                          join replacement r on r.id = x.replacement_id and r.tenant_id = x.tenant_id
                         where x.tenant_id = l.tenant_id and x.return_line_id = l.id and r.status <> 'CANCELLED') as replaced
                  from sales_return_line l where l.tenant_id = :tenantId and l.return_id = :returnId""", p,
                (rs, n) -> new KeptLine(rs.getObject("id", UUID.class), rs.getObject("sales_line_id", UUID.class),
                        rs.getBigDecimal("qty"), rs.getString("restock_state"), rs.getBoolean("inspected"),
                        rs.getBoolean("on_replacement"), rs.getBigDecimal("replaced")));
    }

    /**
     * New content of a draft. Lines that stay keep their id, and their inspection only while {@code sameQty} holds:
     * another quantity is other goods, so they are looked at again. {@code kept} maps a sold line to the line on the draft.
     */
    public void update(NewReturn r, UUID id, List<NewLine> lines, java.util.Map<UUID, KeptLine> kept) {
        Timestamp now = Timestamp.from(r.now());
        jdbc.update("""
                update sales_return set reason_code = :reason, notes = :notes, taxable_total = :taxable, cgst_total = :cgst,
                       sgst_total = :sgst, igst_total = :igst, grand_total = :grand, updated_at = :now,
                       updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id and status = 'DRAFT'""",
                new MapSqlParameterSource("tenantId", r.tenantId()).addValue("id", id).addValue("reason", r.reasonCode())
                        .addValue("notes", r.notes()).addValue("taxable", r.taxableTotal()).addValue("cgst", r.cgstTotal())
                        .addValue("sgst", r.sgstTotal()).addValue("igst", r.igstTotal()).addValue("grand", r.grandTotal())
                        .addValue("userId", r.userId()).addValue("now", now));
        List<UUID> stay = lines.stream().map(l -> kept.get(l.salesLineId())).filter(java.util.Objects::nonNull)
                .map(KeptLine::id).toList();
        for (KeptLine k : kept.values()) {
            MapSqlParameterSource p = new MapSqlParameterSource("tenantId", r.tenantId()).addValue("id", k.id());
            // The line numbers are unique: step aside before they are given out again.
            jdbc.update(stay.contains(k.id())
                    ? "update sales_return_line set line_no = line_no + 1000000 where tenant_id = :tenantId and id = :id"
                    : "delete from sales_return_line where tenant_id = :tenantId and id = :id", p);
        }
        int lineNo = 1;
        for (NewLine l : lines) {
            KeptLine k = kept.get(l.salesLineId());
            if (k == null) {
                insertLine(r.tenantId(), r.branchId(), id, lineNo++, l, r.userId(), now);
                continue;
            }
            jdbc.update("""
                    update sales_return_line set line_no = :lineNo, qty = :qty, taxable = :taxable, cgst = :cgst, sgst = :sgst,
                           igst = :igst, line_total = :lineTotal, restock_state = :restock,
                           inspection_result = case when :sameQty then inspection_result end,
                           inspected_at = case when :sameQty then inspected_at end,
                           inspected_by = case when :sameQty then inspected_by end,
                           inspection_note = case when :sameQty then inspection_note end,
                           updated_at = :now, updated_by = :userId, version = version + 1
                     where tenant_id = :tenantId and id = :id""",
                    new MapSqlParameterSource("tenantId", r.tenantId()).addValue("id", k.id()).addValue("lineNo", lineNo++)
                            .addValue("qty", l.qty()).addValue("taxable", l.taxable()).addValue("cgst", l.cgst())
                            .addValue("sgst", l.sgst()).addValue("igst", l.igst()).addValue("lineTotal", l.lineTotal())
                            .addValue("restock", l.restockState()).addValue("sameQty", k.qty().compareTo(l.qty()) == 0)
                            .addValue("userId", r.userId()).addValue("now", now));
        }
    }

    private void insertLine(UUID tenantId, UUID branchId, UUID id, int lineNo, NewLine l, UUID userId, Timestamp now) {
        jdbc.update("""
                insert into sales_return_line (id, tenant_id, branch_id, return_id, line_no, sales_line_id,
                       item_id, item_name, batch_id, batch_no, qty, rate, gst_rate, taxable, cgst, sgst, igst,
                       line_total, restock_state, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :returnId, :lineNo, :salesLineId, :itemId, :itemName,
                        :batchId, :batchNo, :qty, :rate, :gstRate, :taxable, :cgst, :sgst, :igst, :lineTotal,
                        :restock, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", tenantId)
                        .addValue("branchId", branchId).addValue("returnId", id).addValue("lineNo", lineNo)
                        .addValue("salesLineId", l.salesLineId()).addValue("itemId", l.itemId())
                        .addValue("itemName", l.itemName()).addValue("batchId", l.batchId())
                        .addValue("batchNo", l.batchNo()).addValue("qty", l.qty()).addValue("rate", l.rate())
                        .addValue("gstRate", l.gstRate()).addValue("taxable", l.taxable())
                        .addValue("cgst", l.cgst()).addValue("sgst", l.sgst()).addValue("igst", l.igst())
                        .addValue("lineTotal", l.lineTotal()).addValue("restock", l.restockState())
                        .addValue("userId", userId).addValue("now", now));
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
