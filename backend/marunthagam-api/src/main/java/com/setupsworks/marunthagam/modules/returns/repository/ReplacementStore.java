package com.setupsworks.marunthagam.modules.returns.repository;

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

/** Replacements for returned goods (RET-07). Plain JDBC with bound parameters; the sales return and invoice tables are read by join, as the other returns stores do. */
@Repository
public class ReplacementStore {

    public record Header(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, UUID customerId, String customerName, String notes, String status, Instant fulfilledAt,
            Instant cancelledAt, String cancelReason, UUID createdBy, Instant createdAt, long version) {
    }

    public record Line(UUID id, int lineNo, UUID returnLineId, UUID returnId, String returnNo, UUID itemId, String itemName, BigDecimal qtyDue, BigDecimal qtyReplaced) {
    }

    public record Supply(UUID id, UUID lineId, String itemName, UUID invoiceId, String invoiceNo, BigDecimal qty, LocalDate suppliedOn, Instant createdAt) {
    }

    public record Row(UUID id, String docNo, LocalDate docDate, String customerName, String status, int lines, BigDecimal qtyDue, BigDecimal qtyReplaced, long version) {
    }

    public record Counts(long open, long fulfilled, long cancelled, BigDecimal pending) {
    }

    /** A line of a customer's sales return and how much of it is already promised on a live replacement. */
    public record Returnable(UUID returnLineId, UUID returnId, String returnNo, LocalDate returnDate, UUID branchId, UUID itemId, String itemName, BigDecimal qty, BigDecimal committed) {
    }

    /** Replacement quantity of an item on a posted invoice (lines marked replacement) and how much of it earlier replacements already used. */
    public record Capacity(UUID invoiceId, String invoiceNo, LocalDate invoiceDate, UUID itemId, String itemName, BigDecimal flagged, BigDecimal used) {
    }

    public record NewHeader(UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate docDate, UUID customerId, String notes, UUID idempotencyKey, UUID userId, Instant now) {
    }

    public record NewLine(int lineNo, UUID returnLineId, UUID itemId, String itemName, BigDecimal qty) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ReplacementStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource t(UUID tenantId) {
        return new MapSqlParameterSource("t", tenantId);
    }

    private static Instant at(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }

    private static final String HEADER = "select r.id, r.branch_id, b.name as branch_name, r.doc_no, r.doc_date, r.customer_id, p.name as customer_name, r.notes, r.status, r.fulfilled_at, r.cancelled_at, "
            + "r.cancel_reason, r.created_by, r.created_at, r.version from replacement r join branch b on b.id = r.branch_id and b.tenant_id = r.tenant_id join party p on p.id = r.customer_id and p.tenant_id = r.tenant_id ";

    private Header header(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(),
                rs.getObject("customer_id", UUID.class), rs.getString("customer_name"), rs.getString("notes"), rs.getString("status"), at(rs.getTimestamp("fulfilled_at")), at(rs.getTimestamp("cancelled_at")),
                rs.getString("cancel_reason"), rs.getObject("created_by", UUID.class), at(rs.getTimestamp("created_at")), rs.getLong("version"));
    }

    public Optional<Header> find(UUID tenantId, UUID id, boolean lock) {
        return jdbc.query(HEADER + "where r.tenant_id = :t and r.id = :id" + (lock ? " for update of r" : ""), t(tenantId).addValue("id", id), this::header).stream().findFirst();
    }

    public Optional<Header> findByKey(UUID tenantId, UUID key) {
        return jdbc.query(HEADER + "where r.tenant_id = :t and r.idempotency_key = :k", t(tenantId).addValue("k", key), this::header).stream().findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID id) {
        return jdbc.query("select l.id, l.line_no, l.return_line_id, sr.id as return_id, sr.return_no, l.item_id, l.item_name, l.qty_due, l.qty_replaced from replacement_line l "
                + "join sales_return_line rl on rl.id = l.return_line_id and rl.tenant_id = l.tenant_id join sales_return sr on sr.id = rl.return_id and sr.tenant_id = rl.tenant_id "
                + "where l.tenant_id = :t and l.replacement_id = :id order by l.line_no", t(tenantId).addValue("id", id),
                (rs, n) -> new Line(rs.getObject(1, UUID.class), rs.getInt(2), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7), rs.getBigDecimal(8), rs.getBigDecimal(9)));
    }

    public List<Supply> supplies(UUID tenantId, UUID id) {
        return jdbc.query("select s.id, s.line_id, l.item_name, s.invoice_id, i.doc_no, s.qty, s.supplied_on, s.created_at from replacement_supply s join replacement_line l on l.id = s.line_id and l.tenant_id = s.tenant_id "
                + "join sales_invoice i on i.id = s.invoice_id and i.tenant_id = s.tenant_id where s.tenant_id = :t and s.replacement_id = :id order by s.created_at, s.id", t(tenantId).addValue("id", id),
                (rs, n) -> new Supply(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getBigDecimal(6), rs.getDate(7).toLocalDate(), at(rs.getTimestamp(8))));
    }

    private static final String LIST_FROM = "from replacement r join party p on p.id = r.customer_id and p.tenant_id = r.tenant_id where r.tenant_id = :t and (cast(:status as varchar) is null or r.status = :status) "
            + "and (cast(:customer as uuid) is null or r.customer_id = :customer) and (cast(:from as date) is null or r.doc_date >= :from) and (cast(:to as date) is null or r.doc_date <= :to) "
            + "and (cast(:like as varchar) is null or lower(r.doc_no) like :like escape '\\' or lower(p.name) like :like escape '\\' or exists (select 1 from replacement_line l where l.replacement_id = r.id and l.tenant_id = r.tenant_id and lower(l.item_name) like :like escape '\\')) ";

    private MapSqlParameterSource filter(UUID tenantId, String status, UUID customerId, String like, LocalDate from, LocalDate to) {
        return t(tenantId).addValue("status", status, Types.VARCHAR).addValue("customer", customerId, Types.OTHER).addValue("like", like, Types.VARCHAR)
                .addValue("from", from == null ? null : Date.valueOf(from), Types.DATE).addValue("to", to == null ? null : Date.valueOf(to), Types.DATE);
    }

    public long count(UUID tenantId, String status, UUID customerId, String like, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("select count(*) " + LIST_FROM, filter(tenantId, status, customerId, like, from, to), Long.class);
    }

    public List<Row> page(UUID tenantId, String status, UUID customerId, String like, LocalDate from, LocalDate to, int offset, int limit) {
        return jdbc.query("select r.id, r.doc_no, r.doc_date, p.name, r.status, (select count(*) from replacement_line l where l.replacement_id = r.id and l.tenant_id = r.tenant_id), "
                + "(select coalesce(sum(l.qty_due), 0) from replacement_line l where l.replacement_id = r.id and l.tenant_id = r.tenant_id), "
                + "(select coalesce(sum(l.qty_replaced), 0) from replacement_line l where l.replacement_id = r.id and l.tenant_id = r.tenant_id), r.version " + LIST_FROM
                + "order by r.doc_date desc, r.doc_no desc offset :offset limit :limit", filter(tenantId, status, customerId, like, from, to).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getLong(9)));
    }

    public Counts counts(UUID tenantId) {
        return jdbc.queryForObject("select count(*) filter (where status = 'OPEN'), count(*) filter (where status = 'FULFILLED'), count(*) filter (where status = 'CANCELLED'), "
                + "coalesce((select sum(l.qty_due - l.qty_replaced) from replacement_line l join replacement r on r.id = l.replacement_id and r.tenant_id = l.tenant_id where r.tenant_id = :t and r.status = 'OPEN'), 0) "
                + "from replacement where tenant_id = :t", t(tenantId), (rs, n) -> new Counts(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getBigDecimal(4)));
    }

    /** A customer's return lines, newest first, with what is already promised. Returns that are cancelled are left out. */
    public List<Returnable> returnable(UUID tenantId, UUID customerId) {
        return jdbc.query("select rl.id, sr.id, sr.return_no, sr.return_date, sr.branch_id, rl.item_id, rl.item_name, rl.qty, "
                + "coalesce((select sum(l.qty_due) from replacement_line l join replacement r on r.id = l.replacement_id and r.tenant_id = l.tenant_id where l.tenant_id = rl.tenant_id and l.return_line_id = rl.id and r.status <> 'CANCELLED'), 0) "
                + "from sales_return_line rl join sales_return sr on sr.id = rl.return_id and sr.tenant_id = rl.tenant_id where rl.tenant_id = :t and sr.party_id = :c and sr.status <> 'CANCELLED' "
                + "order by sr.return_date desc, sr.return_no desc, rl.line_no", t(tenantId).addValue("c", customerId),
                (rs, n) -> new Returnable(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class), rs.getString(7), rs.getBigDecimal(8), rs.getBigDecimal(9)));
    }

    /** The given return lines of the customer, locked so that two promises for the same return wait for each other. */
    public List<Returnable> lockReturnLines(UUID tenantId, UUID customerId, List<UUID> returnLineIds) {
        jdbc.queryForList("select id from sales_return_line where tenant_id = :t and id in (:ids) order by id for update", t(tenantId).addValue("ids", returnLineIds), UUID.class);
        return returnable(tenantId, customerId).stream().filter(r -> returnLineIds.contains(r.returnLineId())).toList();
    }

    /** Replacement quantity on posted invoices of the customer, per invoice and item. {@code invoiceId} null lists every invoice. */
    public List<Capacity> capacity(UUID tenantId, UUID customerId, UUID invoiceId, List<UUID> itemIds) {
        return jdbc.query("select i.id, i.doc_no, i.doc_date, sl.item_id, max(sl.item_name), sum(sl.qty), "
                + "coalesce((select sum(s.qty) from replacement_supply s join replacement_line l on l.id = s.line_id and l.tenant_id = s.tenant_id where s.tenant_id = i.tenant_id and s.invoice_id = i.id and l.item_id = sl.item_id), 0) "
                + "from sales_invoice i join sales_line sl on sl.invoice_id = i.id and sl.tenant_id = i.tenant_id and sl.replacement where i.tenant_id = :t and i.party_id = :c and i.status = 'POSTED' "
                + "and (cast(:inv as uuid) is null or i.id = :inv) and sl.item_id in (:items) group by i.id, i.tenant_id, i.doc_no, i.doc_date, sl.item_id order by i.doc_date desc, i.doc_no desc",
                t(tenantId).addValue("c", customerId).addValue("inv", invoiceId, Types.OTHER).addValue("items", itemIds),
                (rs, n) -> new Capacity(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getObject(4, UUID.class), rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7)));
    }

    /** Locks the invoice row so two supplies against the same invoice wait for each other. */
    public void lockInvoice(UUID tenantId, UUID invoiceId) {
        jdbc.queryForList("select id from sales_invoice where tenant_id = :t and id = :i for update", t(tenantId).addValue("i", invoiceId), UUID.class);
    }

    public UUID insert(NewHeader h, List<NewLine> lines) {
        UUID id = com.setupsworks.marunthagam.common.persistence.Uuids.v7();
        Timestamp now = Timestamp.from(h.now());
        jdbc.update("insert into replacement (id, tenant_id, branch_id, fy_id, doc_no, doc_date, customer_id, notes, idempotency_key, created_at, created_by, updated_at, updated_by) "
                + "values (:id, :t, :br, :fy, :no, :dt, :c, :notes, :key, :now, :u, :now, :u)", t(h.tenantId()).addValue("id", id).addValue("br", h.branchId()).addValue("fy", h.fyId()).addValue("no", h.docNo())
                .addValue("dt", Date.valueOf(h.docDate())).addValue("c", h.customerId()).addValue("notes", h.notes()).addValue("key", h.idempotencyKey(), Types.OTHER).addValue("now", now).addValue("u", h.userId(), Types.OTHER));
        for (NewLine l : lines) {
            jdbc.update("insert into replacement_line (id, tenant_id, replacement_id, line_no, return_line_id, item_id, item_name, qty_due, created_at, created_by, updated_at, updated_by) "
                    + "values (:id, :t, :r, :no, :rl, :item, :name, :qty, :now, :u, :now, :u)", t(h.tenantId()).addValue("id", com.setupsworks.marunthagam.common.persistence.Uuids.v7()).addValue("r", id).addValue("no", l.lineNo())
                    .addValue("rl", l.returnLineId()).addValue("item", l.itemId()).addValue("name", l.itemName()).addValue("qty", l.qty()).addValue("now", now).addValue("u", h.userId(), Types.OTHER));
        }
        return id;
    }

    public void addSupply(UUID tenantId, UUID replacementId, UUID lineId, UUID invoiceId, BigDecimal qty, LocalDate on, UUID userId, Instant now) {
        Timestamp ts = Timestamp.from(now);
        jdbc.update("insert into replacement_supply (id, tenant_id, replacement_id, line_id, invoice_id, qty, supplied_on, recorded_by, created_at, created_by, updated_at, updated_by) "
                + "values (:id, :t, :r, :l, :i, :q, :on, :u, :now, :u, :now, :u)", t(tenantId).addValue("id", com.setupsworks.marunthagam.common.persistence.Uuids.v7()).addValue("r", replacementId).addValue("l", lineId).addValue("i", invoiceId)
                .addValue("q", qty).addValue("on", Date.valueOf(on)).addValue("u", userId).addValue("now", ts));
        jdbc.update("update replacement_line set qty_replaced = qty_replaced + :q, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :t and id = :l",
                t(tenantId).addValue("q", qty).addValue("l", lineId).addValue("u", userId).addValue("now", ts));
    }

    /** Moves the header to FULFILLED when no line has anything left to replace; returns whether it did. */
    public boolean fulfilIfDone(UUID tenantId, UUID id, UUID userId, Instant now) {
        return jdbc.update("update replacement set status = 'FULFILLED', fulfilled_at = :now, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :t and id = :id and status = 'OPEN' "
                + "and not exists (select 1 from replacement_line l where l.replacement_id = replacement.id and l.tenant_id = replacement.tenant_id and l.qty_replaced < l.qty_due)",
                t(tenantId).addValue("id", id).addValue("u", userId, Types.OTHER).addValue("now", Timestamp.from(now))) == 1;
    }

    public void touch(UUID tenantId, UUID id, UUID userId, Instant now) {
        jdbc.update("update replacement set updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :t and id = :id", t(tenantId).addValue("id", id).addValue("u", userId, Types.OTHER).addValue("now", Timestamp.from(now)));
    }

    public void cancel(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("update replacement set status = 'CANCELLED', cancelled_at = :now, cancel_reason = :r, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :t and id = :id",
                t(tenantId).addValue("id", id).addValue("r", reason).addValue("u", userId, Types.OTHER).addValue("now", Timestamp.from(now)));
    }

    public boolean hasSupplies(UUID tenantId, UUID id) {
        return jdbc.queryForObject("select exists (select 1 from replacement_supply where tenant_id = :t and replacement_id = :id)", t(tenantId).addValue("id", id), Boolean.class);
    }
}
