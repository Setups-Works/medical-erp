package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Writes and reads of {@code purchase_invoice} and {@code purchase_line} for entry, under the RLS tenant. */
@Repository
public class PurchaseEntryStore {

    public record SupplierFacts(UUID id, String name, String gstin, String stateCode, boolean active,
            boolean chargesTax) {
    }

    public record ItemFacts(UUID id, String code, String name, boolean active, String hsn, UUID taxRateId,
            UUID packUnitId, UUID looseUnitId) {
    }

    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
            UUID supplierId, String supplierName, String supplierInvoiceNo, LocalDate supplierInvoiceDate,
            String status, String notes, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst,
            BigDecimal discount, BigDecimal freight, BigDecimal otherCharges, BigDecimal roundOff, BigDecimal grandTotal,
            Instant postedAt, Instant reversedAt,
            String reverseReason, long version) {
    }

    public record Line(UUID id, int lineNo, UUID itemId, String itemCode, String itemName, String batchNo,
            LocalDate expiry, BigDecimal qty, BigDecimal freeQty, BigDecimal rate, BigDecimal mrp, BigDecimal ptr,
            BigDecimal pts, BigDecimal sellingRate, BigDecimal schemePct, BigDecimal discountPct, BigDecimal cashDiscountPct,
            BigDecimal specialDiscountPct, BigDecimal gstRate,
            BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal total) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PurchaseEntryStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The supplier with whether they may collect GST: by registration type, else by having a GSTIN. */
    public Optional<SupplierFacts> supplier(UUID tenantId, UUID id) {
        return jdbc.query("""
                select p.id, p.name, p.gstin, p.state_code, p.is_active,
                       coalesce(t.can_charge_tax, p.gstin is not null) as charges
                  from party p
                  left join party_registration_type t on t.code = p.registration_type
                 where p.tenant_id = :tenantId and p.id = :id and p.party_type = 'SUPPLIER'""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> new SupplierFacts(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("gstin"), rs.getString("state_code"), rs.getBoolean("is_active"),
                        rs.getBoolean("charges")))
                .stream().findFirst();
    }

    /** The GST portal's status last fetched for the party (PTY-15), or null when it was never checked. */
    public Optional<String[]> gstStatus(UUID tenantId, UUID partyId) {
        return jdbc.query("select gst_status, gst_checked_at::date::text from party where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> rs.getString("gst_status") == null ? null : new String[] {rs.getString(1), rs.getString(2)})
                .stream().filter(java.util.Objects::nonNull).findFirst();
    }

    public String branchState(UUID tenantId, UUID branchId) {
        return jdbc.queryForObject("select state_code from branch where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", branchId), String.class);
    }

    public Map<UUID, ItemFacts> items(UUID tenantId, Collection<UUID> ids) {
        Map<UUID, ItemFacts> out = new HashMap<>();
        jdbc.query("""
                select id, code, name, is_active, hsn_code, tax_rate_id, pack_unit_id, loose_unit_id from item
                 where tenant_id = :tenantId and id in (:ids)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", ids), rs -> {
                    UUID id = rs.getObject("id", UUID.class);
                    out.put(id, new ItemFacts(id, rs.getString("code"), rs.getString("name"),
                            rs.getBoolean("is_active"), rs.getString("hsn_code"),
                            rs.getObject("tax_rate_id", UUID.class), rs.getObject("pack_unit_id", UUID.class),
                            rs.getObject("loose_unit_id", UUID.class)));
                });
        return out;
    }

    /** The purchase free-quantity scheme in force on {@code on} for each medicine that has one (PRC-04). */
    public Map<UUID, BigDecimal[]> freeQtySchemes(UUID tenantId, Collection<UUID> itemIds, LocalDate on) {
        Map<UUID, BigDecimal[]> out = new HashMap<>();
        if (itemIds.isEmpty()) {
            return out;
        }
        jdbc.query("""
                select item_id, buy_qty, free_qty from free_qty_scheme
                 where tenant_id = :tenantId and item_id in (:ids) and active and applies_to in ('PURCHASE', 'BOTH')
                   and valid_from <= :on and (valid_to is null or valid_to >= :on)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", itemIds).addValue("on", Date.valueOf(on)),
                rs -> {
                    out.put(rs.getObject("item_id", UUID.class),
                            new BigDecimal[] {rs.getBigDecimal("buy_qty"), rs.getBigDecimal("free_qty")});
                });
        return out;
    }

    /**
     * Other live invoices of this supplier that look like the same bill (PUR-05): the same number once spaces, dashes,
     * slashes and leading zeros are ignored (any year), or the same invoice date and total under another number.
     */
    public List<String> lookAlikes(UUID tenantId, UUID supplierId, UUID exceptId, String number, LocalDate date,
            BigDecimal grandTotal) {
        return jdbc.queryForList("""
                select doc_no from purchase_invoice
                 where tenant_id = :tenantId and party_id = :party and id <> :except and status <> 'REVERSED'
                   and (regexp_replace(regexp_replace(lower(supplier_invoice_no), '[^a-z0-9]', '', 'g'), '^0+', '')
                            = regexp_replace(regexp_replace(lower(:no), '[^a-z0-9]', '', 'g'), '^0+', '')
                        or (supplier_invoice_date = :date and grand_total = :grand))
                 order by doc_date desc, doc_no limit 5""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("party", supplierId)
                        .addValue("except", exceptId).addValue("no", number).addValue("date", Date.valueOf(date))
                        .addValue("grand", grandTotal), String.class);
    }

    public Optional<UUID> findByKey(UUID tenantId, UUID userId, UUID key) {
        return jdbc.queryForList("""
                select id from purchase_invoice
                 where tenant_id = :tenantId and created_by = :by and idempotency_key = :key""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("by", userId).addValue("key", key),
                UUID.class).stream().findFirst();
    }

    public boolean supplierNumberUsed(UUID tenantId, UUID supplierId, UUID fyId, String number) {
        Integer n = jdbc.queryForObject("""
                select count(*) from purchase_invoice where tenant_id = :tenantId and party_id = :party
                   and fy_id = :fy and status <> 'REVERSED' and lower(btrim(supplier_invoice_no)) = lower(:no)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("party", supplierId).addValue("fy", fyId)
                        .addValue("no", number), Integer.class);
        return n != null && n > 0;
    }

    public void insert(UUID tenantId, Header h, List<Line> lines, UUID key, UUID userId, Instant now) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("id", h.id())
                .addValue("branch", h.branchId()).addValue("fy", h.fyId()).addValue("doc", h.docNo())
                .addValue("docDate", Date.valueOf(h.docDate())).addValue("party", h.supplierId())
                .addValue("sno", h.supplierInvoiceNo()).addValue("sdate", Date.valueOf(h.supplierInvoiceDate()))
                .addValue("notes", h.notes(), Types.VARCHAR).addValue("taxable", h.taxable())
                .addValue("cgst", h.cgst()).addValue("sgst", h.sgst()).addValue("igst", h.igst())
                .addValue("discount", h.discount()).addValue("freight", h.freight()).addValue("other", h.otherCharges())
                .addValue("round", h.roundOff()).addValue("grand", h.grandTotal())
                .addValue("key", key, Types.OTHER).addValue("now", Timestamp.from(now))
                .addValue("by", userId, Types.OTHER);
        jdbc.update("""
                insert into purchase_invoice (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                    supplier_invoice_no, supplier_invoice_date, notes, taxable_total, cgst_total, sgst_total,
                    igst_total, discount_total, freight_charge, other_charges, round_off, grand_total, idempotency_key, created_at, created_by,
                    updated_at, updated_by)
                values (:id, :tenantId, :branch, :fy, :doc, :docDate, :party, :sno, :sdate, :notes, :taxable, :cgst,
                    :sgst, :igst, :discount, :freight, :other, :round, :grand, :key, :now, :by, :now, :by)""", p);
        for (Line l : lines) {
            jdbc.update("""
                    insert into purchase_line (id, tenant_id, invoice_id, line_no, item_id, batch_no, expiry_date, qty,
                        free_qty, rate, mrp, ptr, pts, selling_rate, scheme_pct, discount_pct, cash_discount_pct,
                        special_discount_pct, gst_rate, taxable, cgst,
                        sgst, igst, line_total, created_at, created_by, updated_at, updated_by)
                    values (:line, :tenantId, :id, :no, :item, :batchNo, :expiry, :qty, :free, :rate, :mrp, :ptr, :pts,
                        :selling, :scheme, :disc, :cash, :special, :gst, :taxable, :cgst, :sgst, :igst, :total, :now, :by, :now, :by)""",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("line", l.id()).addValue("id", h.id())
                            .addValue("no", l.lineNo()).addValue("item", l.itemId()).addValue("batchNo", l.batchNo())
                            .addValue("expiry", Date.valueOf(l.expiry())).addValue("qty", l.qty())
                            .addValue("free", l.freeQty()).addValue("rate", l.rate()).addValue("mrp", l.mrp())
                            .addValue("ptr", l.ptr(), Types.NUMERIC).addValue("pts", l.pts(), Types.NUMERIC)
                            .addValue("selling", l.sellingRate(), Types.NUMERIC).addValue("scheme", l.schemePct())
                            .addValue("disc", l.discountPct()).addValue("cash", l.cashDiscountPct()).addValue("special", l.specialDiscountPct()).addValue("gst", l.gstRate())
                            .addValue("taxable", l.taxable()).addValue("cgst", l.cgst()).addValue("sgst", l.sgst())
                            .addValue("igst", l.igst()).addValue("total", l.total())
                            .addValue("now", Timestamp.from(now)).addValue("by", userId, Types.OTHER));
        }
    }

    private static final String HEADER = """
            select i.id, i.branch_id, b.name as branch_name, i.fy_id, i.doc_no, i.doc_date, i.party_id,
                   p.name as supplier_name, i.supplier_invoice_no, i.supplier_invoice_date, i.status, i.notes,
                   i.taxable_total, i.cgst_total, i.sgst_total, i.igst_total, i.discount_total, i.freight_charge, i.other_charges, i.round_off,
                   i.grand_total, i.posted_at, i.reversed_at, i.reverse_reason, i.version
              from purchase_invoice i
              join branch b on b.tenant_id = i.tenant_id and b.id = i.branch_id
              join party p on p.tenant_id = i.tenant_id and p.id = i.party_id
             where i.tenant_id = :tenantId and i.id = :id""";

    /** {@code lock} takes the invoice row for the post or reversal that follows. */
    public Optional<Header> find(UUID tenantId, UUID id, boolean lock) {
        return jdbc.query(HEADER + (lock ? " for update of i" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), (rs, n) -> header(rs)).stream()
                .findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select l.id, l.line_no, l.item_id, m.code, m.name, l.batch_no, l.expiry_date, l.qty, l.free_qty,
                       l.rate, l.mrp, l.ptr, l.pts, l.selling_rate, l.scheme_pct, l.discount_pct, l.cash_discount_pct,
                       l.special_discount_pct, l.gst_rate,
                       l.taxable, l.cgst, l.sgst, l.igst, l.line_total
                  from purchase_line l
                  join item m on m.tenant_id = l.tenant_id and m.id = l.item_id
                 where l.tenant_id = :tenantId and l.invoice_id = :id order by l.line_no""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", invoiceId),
                (rs, n) -> new Line(rs.getObject("id", UUID.class), rs.getInt("line_no"),
                        rs.getObject("item_id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getString("batch_no"), rs.getObject("expiry_date", LocalDate.class),
                        rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty"), rs.getBigDecimal("rate"),
                        rs.getBigDecimal("mrp"), rs.getBigDecimal("ptr"), rs.getBigDecimal("pts"),
                        rs.getBigDecimal("selling_rate"), rs.getBigDecimal("scheme_pct"),
                        rs.getBigDecimal("discount_pct"), rs.getBigDecimal("cash_discount_pct"),
                        rs.getBigDecimal("special_discount_pct"), rs.getBigDecimal("gst_rate"), rs.getBigDecimal("taxable"),
                        rs.getBigDecimal("cgst"), rs.getBigDecimal("sgst"), rs.getBigDecimal("igst"),
                        rs.getBigDecimal("line_total")));
    }

    public void setBatch(UUID tenantId, UUID lineId, UUID batchId) {
        jdbc.update("update purchase_line set batch_id = :batch where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", lineId).addValue("batch", batchId));
    }

    public void markPosted(UUID tenantId, UUID id, boolean inputCredit, UUID userId, Instant now) {
        jdbc.update("""
                update purchase_invoice set status = 'POSTED', input_credit = :credit, posted_at = :now, updated_at = :now, updated_by = :by,
                       version = version + 1 where tenant_id = :tenantId and id = :id""",
                stamp(tenantId, id, userId, now).addValue("credit", inputCredit));
    }

    public void markReversed(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("""
                update purchase_invoice set status = 'REVERSED', reversed_at = :now, reverse_reason = :reason,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                stamp(tenantId, id, userId, now).addValue("reason", reason));
    }

    private static MapSqlParameterSource stamp(UUID tenantId, UUID id, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id)
                .addValue("by", userId, Types.OTHER).addValue("now", Timestamp.from(now));
    }

    private static Header header(ResultSet rs) throws SQLException {
        Timestamp posted = rs.getTimestamp("posted_at");
        Timestamp reversed = rs.getTimestamp("reversed_at");
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getString("branch_name"), rs.getObject("fy_id", UUID.class), rs.getString("doc_no"),
                rs.getObject("doc_date", LocalDate.class), rs.getObject("party_id", UUID.class),
                rs.getString("supplier_name"), rs.getString("supplier_invoice_no"),
                rs.getObject("supplier_invoice_date", LocalDate.class), rs.getString("status"), rs.getString("notes"),
                rs.getBigDecimal("taxable_total"), rs.getBigDecimal("cgst_total"), rs.getBigDecimal("sgst_total"),
                rs.getBigDecimal("igst_total"), rs.getBigDecimal("discount_total"), rs.getBigDecimal("freight_charge"),
                rs.getBigDecimal("other_charges"), rs.getBigDecimal("round_off"),
                rs.getBigDecimal("grand_total"), posted == null ? null : posted.toInstant(),
                reversed == null ? null : reversed.toInstant(), rs.getString("reverse_reason"),
                rs.getLong("version"));
    }
}
