package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** E-way bills prepared for posted invoices (WHS-07). Plain JDBC, bound parameters only. */
@Repository
public class EwayBillStore {

    public record Bill(UUID id, UUID branchId, UUID invoiceId, String status, String docNo, LocalDate docDate, String customerName, BigDecimal value,
            String transportMode, String vehicleType, String vehicleNo, String transporterGstin, String transporterName, String transDocNo, LocalDate transDocDate,
            int distanceKm, String ewbNo, LocalDate generatedOn, LocalDate validUntil, Instant cancelledAt, String cancelReason, long version) {
    }

    /** One line of the work list: an invoice and, when there is one, its live bill. */
    public record Row(UUID invoiceId, String docNo, LocalDate docDate, String customerName, String buyerGstin, BigDecimal value, UUID billId, String billStatus, String ewbNo,
            LocalDate validUntil, long version) {
    }

    public record Line(String itemName, String hsn, BigDecimal qty, BigDecimal taxable, BigDecimal gstRate, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal cess) {
    }

    public record Totals(BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal cess, BigDecimal grand) {
    }

    public record Counts(long toPrepare, long prepared, long generated, long cancelled) {
    }

    public record NewBill(UUID branchId, UUID invoiceId, String docNo, LocalDate docDate, String customerName, BigDecimal value, String transportMode, String vehicleType, String vehicleNo,
            String transporterGstin, String transporterName, String transDocNo, LocalDate transDocDate, int distanceKm) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    EwayBillStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Date d(LocalDate v) {
        return v == null ? null : Date.valueOf(v);
    }

    /** The limit in force on a date: the latest row not after it. */
    public BigDecimal threshold(LocalDate on) {
        return jdbc.queryForObject("select amount from eway_threshold where effective_from <= :on order by effective_from desc limit 1", new MapSqlParameterSource("on", Date.valueOf(on)), BigDecimal.class);
    }

    public record Option(String code, String label) {
    }

    public List<Option> options(String list) {
        return jdbc.query("select code, label from lookup_option where list_code = :l and active order by sort_order", new MapSqlParameterSource("l", list), (rs, n) -> new Option(rs.getString(1), rs.getString(2)));
    }

    private static final String FROM_INVOICES = " from sales_invoice i left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id "
            + "left join eway_bill b on b.tenant_id = i.tenant_id and b.invoice_id = i.id and b.status <> 'CANCELLED' ";

    private static String where(String status, boolean search) {
        String base = switch (status) {
            case "TO_PREPARE" -> "i.status = 'POSTED' and i.grand_total > :thr and b.id is null";
            case "PREPARED", "GENERATED" -> "i.status = 'POSTED' and b.status = '" + status + "'";
            default -> "i.status = 'POSTED' and (i.grand_total > :thr or b.id is not null)";
        };
        return " where i.tenant_id = :t and " + base + " and (cast(:from as date) is null or i.doc_date >= :from) and (cast(:to as date) is null or i.doc_date <= :to)"
                + (search ? " and (lower(i.doc_no) like :like escape '\\' or lower(coalesce(i.customer_name, p.name, '')) like :like escape '\\')" : "");
    }

    private static MapSqlParameterSource p(UUID tenantId, BigDecimal threshold, String like, LocalDate from, LocalDate to) {
        MapSqlParameterSource m = new MapSqlParameterSource("t", tenantId).addValue("thr", threshold).addValue("from", d(from), Types.DATE).addValue("to", d(to), Types.DATE);
        if (like != null) {
            m.addValue("like", like);
        }
        return m;
    }

    public long count(UUID tenantId, String status, BigDecimal threshold, String like, LocalDate from, LocalDate to) {
        if (status.equals("CANCELLED")) {
            return jdbc.queryForObject("select count(*) from eway_bill i where i.tenant_id = :t and i.status = 'CANCELLED' and (cast(:from as date) is null or i.doc_date >= :from) and (cast(:to as date) is null or i.doc_date <= :to)"
                    + (like == null ? "" : " and (lower(i.doc_no) like :like escape '\\' or lower(coalesce(i.customer_name, '')) like :like escape '\\')"), p(tenantId, threshold, like, from, to), Long.class);
        }
        return jdbc.queryForObject("select count(*)" + FROM_INVOICES + where(status, like != null), p(tenantId, threshold, like, from, to), Long.class);
    }

    public List<Row> page(UUID tenantId, String status, BigDecimal threshold, String like, LocalDate from, LocalDate to, int offset, int limit) {
        MapSqlParameterSource m = p(tenantId, threshold, like, from, to).addValue("offset", offset).addValue("limit", limit);
        if (status.equals("CANCELLED")) {
            return jdbc.query("select i.invoice_id, i.doc_no, i.doc_date, i.customer_name, null as buyer_gstin, i.consignment_value, i.id as bill_id, i.status as bill_status, i.ewb_no, i.valid_until, i.version from eway_bill i "
                    + "where i.tenant_id = :t and i.status = 'CANCELLED' and (cast(:from as date) is null or i.doc_date >= :from) and (cast(:to as date) is null or i.doc_date <= :to)"
                    + (like == null ? "" : " and (lower(i.doc_no) like :like escape '\\' or lower(coalesce(i.customer_name, '')) like :like escape '\\')") + " order by i.updated_at desc offset :offset limit :limit", m, this::row);
        }
        return jdbc.query("select i.id as invoice_id, i.doc_no, i.doc_date, coalesce(i.customer_name, p.name) as customer_name, coalesce(i.customer_gstin, p.gstin) as buyer_gstin, i.grand_total as consignment_value, "
                + "b.id as bill_id, b.status as bill_status, b.ewb_no, b.valid_until, coalesce(b.version, 0) as version" + FROM_INVOICES + where(status, like != null)
                + " order by i.doc_date desc, i.doc_no desc offset :offset limit :limit", m, this::row);
    }

    private Row row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        Date vu = rs.getDate("valid_until");
        Date dd = rs.getDate("doc_date");
        return new Row(rs.getObject("invoice_id", UUID.class), rs.getString("doc_no"), dd.toLocalDate(), rs.getString("customer_name"), rs.getString("buyer_gstin"), rs.getBigDecimal("consignment_value"),
                rs.getObject("bill_id", UUID.class), rs.getString("bill_status"), rs.getString("ewb_no"), vu == null ? null : vu.toLocalDate(), rs.getLong("version"));
    }

    public Counts counts(UUID tenantId, BigDecimal threshold) {
        MapSqlParameterSource m = p(tenantId, threshold, null, null, null);
        return new Counts(count(tenantId, "TO_PREPARE", threshold, null, null, null), count(tenantId, "PREPARED", threshold, null, null, null), count(tenantId, "GENERATED", threshold, null, null, null),
                jdbc.queryForObject("select count(*) from eway_bill where tenant_id = :t and status = 'CANCELLED'", m, Long.class));
    }

    private Bill bill(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        Date td = rs.getDate("trans_doc_date");
        Date go = rs.getDate("ewb_generated_on");
        Date vu = rs.getDate("valid_until");
        Timestamp ca = rs.getTimestamp("cancelled_at");
        return new Bill(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getObject("invoice_id", UUID.class), rs.getString("status"), rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(),
                rs.getString("customer_name"), rs.getBigDecimal("consignment_value"), rs.getString("transport_mode"), rs.getString("vehicle_type"), rs.getString("vehicle_no"), rs.getString("transporter_gstin"),
                rs.getString("transporter_name"), rs.getString("trans_doc_no"), td == null ? null : td.toLocalDate(), rs.getInt("distance_km"), rs.getString("ewb_no"), go == null ? null : go.toLocalDate(),
                vu == null ? null : vu.toLocalDate(), ca == null ? null : ca.toInstant(), rs.getString("cancel_reason"), rs.getLong("version"));
    }

    public Optional<Bill> find(UUID tenantId, UUID id) {
        return jdbc.query("select * from eway_bill where tenant_id = :t and id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id), this::bill).stream().findFirst();
    }

    public List<Bill> findMany(UUID tenantId, List<UUID> ids) {
        return jdbc.query("select * from eway_bill where tenant_id = :t and id in (:ids) order by doc_date, doc_no", new MapSqlParameterSource("t", tenantId).addValue("ids", ids), this::bill);
    }

    public Optional<Bill> liveForInvoice(UUID tenantId, UUID invoiceId) {
        return jdbc.query("select * from eway_bill where tenant_id = :t and invoice_id = :i and status <> 'CANCELLED'", new MapSqlParameterSource("t", tenantId).addValue("i", invoiceId), this::bill).stream().findFirst();
    }

    public void insert(UUID tenantId, UUID id, NewBill b, UUID userId, Instant now) {
        jdbc.update("insert into eway_bill (id, tenant_id, branch_id, invoice_id, status, doc_no, doc_date, customer_name, consignment_value, transport_mode, vehicle_type, vehicle_no, transporter_gstin, transporter_name, "
                + "trans_doc_no, trans_doc_date, distance_km, created_at, created_by, updated_at, updated_by) values (:id, :t, :br, :inv, 'PREPARED', :no, :dt, :cn, :val, :mode, :vt, :veh, :tg, :tn, :tdn, :tdd, :dist, :now, :u, :now, :u)",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("br", b.branchId()).addValue("inv", b.invoiceId()).addValue("no", b.docNo()).addValue("dt", d(b.docDate())).addValue("cn", b.customerName())
                        .addValue("val", b.value()).addValue("mode", b.transportMode()).addValue("vt", b.vehicleType()).addValue("veh", b.vehicleNo()).addValue("tg", b.transporterGstin()).addValue("tn", b.transporterName())
                        .addValue("tdn", b.transDocNo()).addValue("tdd", d(b.transDocDate()), Types.DATE).addValue("dist", b.distanceKm()).addValue("now", Timestamp.from(now)).addValue("u", userId, Types.OTHER));
    }

    /** Part B only, and only while the bill is still PREPARED at the version the person saw. */
    public boolean updatePartB(UUID tenantId, UUID id, long version, NewBill b, UUID userId, Instant now) {
        return jdbc.update("update eway_bill set transport_mode = :mode, vehicle_type = :vt, vehicle_no = :veh, transporter_gstin = :tg, transporter_name = :tn, trans_doc_no = :tdn, trans_doc_date = :tdd, distance_km = :dist, "
                + "updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :t and id = :id and version = :v and status = 'PREPARED'",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("v", version).addValue("mode", b.transportMode()).addValue("vt", b.vehicleType()).addValue("veh", b.vehicleNo()).addValue("tg", b.transporterGstin())
                        .addValue("tn", b.transporterName()).addValue("tdn", b.transDocNo()).addValue("tdd", d(b.transDocDate()), Types.DATE).addValue("dist", b.distanceKm()).addValue("now", Timestamp.from(now)).addValue("u", userId, Types.OTHER)) == 1;
    }

    public boolean markGenerated(UUID tenantId, UUID id, long version, String ewbNo, LocalDate on, LocalDate validUntil, UUID userId, Instant now) {
        return jdbc.update("update eway_bill set status = 'GENERATED', ewb_no = :no, ewb_generated_on = :on, valid_until = :vu, updated_at = :now, updated_by = :u, version = version + 1 "
                + "where tenant_id = :t and id = :id and version = :v and status = 'PREPARED'", new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("v", version).addValue("no", ewbNo).addValue("on", d(on))
                .addValue("vu", d(validUntil)).addValue("now", Timestamp.from(now)).addValue("u", userId, Types.OTHER)) == 1;
    }

    public boolean markCancelled(UUID tenantId, UUID id, long version, String reason, UUID userId, Instant now) {
        return jdbc.update("update eway_bill set status = 'CANCELLED', cancelled_at = :now, cancel_reason = :r, updated_at = :now, updated_by = :u, version = version + 1 "
                + "where tenant_id = :t and id = :id and version = :v and status in ('PREPARED', 'GENERATED')", new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("v", version).addValue("r", reason)
                .addValue("now", Timestamp.from(now)).addValue("u", userId, Types.OTHER)) == 1;
    }

    public List<Line> lines(UUID tenantId, UUID invoiceId) {
        return jdbc.query("select l.item_name, coalesce(it.hsn_code, '') as hsn, l.qty, l.taxable, l.gst_rate, l.cgst, l.sgst, l.igst, 0 as cess from sales_line l join item it on it.id = l.item_id and it.tenant_id = l.tenant_id "
                + "where l.tenant_id = :t and l.invoice_id = :i order by l.line_no", new MapSqlParameterSource("t", tenantId).addValue("i", invoiceId),
                (rs, n) -> new Line(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9)));
    }

    public Optional<Totals> totals(UUID tenantId, UUID invoiceId) {
        return jdbc.query("select taxable_total, cgst_total, sgst_total, igst_total, cess_total, grand_total from sales_invoice where tenant_id = :t and id = :i", new MapSqlParameterSource("t", tenantId).addValue("i", invoiceId),
                (rs, n) -> new Totals(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6))).stream().findFirst();
    }
}
