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
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Chain indents (PUR-20): header, lines and the open-line views head office works from. Every statement names the tenant. */
@Repository
public class IndentStore {

    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
            LocalDate neededBy, String source, String status, String notes, Instant submittedAt, Instant cancelledAt,
            String cancelReason, long version, long lineCount, long handledCount) {
    }

    public record Line(UUID id, int lineNo, UUID itemId, String itemName, String itemCode, BigDecimal qty,
            String fulfilment, BigDecimal qtyFulfilled, UUID purchaseOrderId, UUID stockTransferId, String declinedReason) {
    }

    /** A line nobody has handled yet, with the indent it belongs to: what head office consolidates. */
    public record OpenLine(UUID lineId, UUID indentId, String indentNo, UUID branchId, String branchName, LocalDate neededBy,
            UUID itemId, String itemName, String itemCode, BigDecimal qty) {
    }

    public record NewHeader(UUID tenantId, UUID id, UUID branchId, UUID fyId, String docNo, LocalDate docDate,
            LocalDate neededBy, String source, String notes, UUID idempotencyKey, UUID by, Instant at) {
    }

    public record NewLine(UUID itemId, BigDecimal qty) {
    }

    public record Filter(String status, UUID branchId, Collection<UUID> onlyBranches, String like) {
    }

    public record OutletCount(UUID branchId, String branchName, String status, long indents) {
    }

    public record DocRef(UUID id, String docNo, String status) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    IndentStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ writes

    public UUID insert(NewHeader h, List<NewLine> lines) {
        jdbc.update("""
                insert into indent (id, tenant_id, branch_id, fy_id, doc_no, doc_date, needed_by, source, status, notes,
                    idempotency_key, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :branch, :fy, :no, :date, :needed, :source, 'DRAFT', :notes, :key, :at, :by, :at, :by)""",
                new MapSqlParameterSource("id", h.id()).addValue("t", h.tenantId()).addValue("branch", h.branchId())
                        .addValue("fy", h.fyId()).addValue("no", h.docNo()).addValue("date", Date.valueOf(h.docDate()))
                        .addValue("needed", h.neededBy() == null ? null : Date.valueOf(h.neededBy()))
                        .addValue("source", h.source()).addValue("notes", h.notes())
                        .addValue("key", h.idempotencyKey(), Types.OTHER).addValue("by", h.by(), Types.OTHER)
                        .addValue("at", Timestamp.from(h.at())));
        insertLines(h.tenantId(), h.id(), lines, h.by(), h.at());
        return h.id();
    }

    private void insertLines(UUID tenantId, UUID indentId, List<NewLine> lines, UUID by, Instant at) {
        int no = 1;
        for (NewLine l : lines) {
            jdbc.update("""
                    insert into indent_line (id, tenant_id, indent_id, line_no, item_id, qty, created_at, created_by,
                        updated_at, updated_by)
                    values (:id, :t, :indent, :no, :item, :qty, :at, :by, :at, :by)""",
                    new MapSqlParameterSource("id", Uuids.v7()).addValue("t", tenantId).addValue("indent", indentId)
                            .addValue("no", no++).addValue("item", l.itemId()).addValue("qty", l.qty())
                            .addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at)));
        }
    }

    /** Replaces the header fields and every line of a DRAFT; false when the version moved on or it is no longer a draft. */
    public boolean replaceDraft(UUID tenantId, UUID id, long version, LocalDate neededBy, String notes, String source,
            List<NewLine> lines, UUID by, Instant at) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("v", version)
                .addValue("needed", neededBy == null ? null : Date.valueOf(neededBy)).addValue("notes", notes)
                .addValue("source", source).addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at));
        if (jdbc.update("""
                update indent set needed_by = :needed, notes = :notes, source = :source, updated_at = :at, updated_by = :by,
                       version = version + 1
                 where tenant_id = :t and id = :id and version = :v and status = 'DRAFT'""", p) != 1) {
            return false;
        }
        jdbc.update("delete from indent_line where tenant_id = :t and indent_id = :id", p);
        insertLines(tenantId, id, lines, by, at);
        return true;
    }

    public boolean submit(UUID tenantId, UUID id, long version, UUID by, Instant at) {
        return jdbc.update("""
                update indent set status = 'SUBMITTED', submitted_at = :at, submitted_by = :by, updated_at = :at,
                       updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and version = :v and status = 'DRAFT'""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("v", version)
                        .addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at))) == 1;
    }

    public boolean cancel(UUID tenantId, UUID id, long version, String reason, UUID by, Instant at) {
        return jdbc.update("""
                update indent set status = 'CANCELLED', cancelled_at = :at, cancelled_by = :by, cancel_reason = :reason,
                       updated_at = :at, updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and version = :v and status in ('DRAFT', 'SUBMITTED')""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("v", version)
                        .addValue("reason", reason).addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at))) == 1;
    }

    /** Marks one open line handled; false when somebody handled it first. */
    public boolean handleLine(UUID tenantId, UUID lineId, String fulfilment, BigDecimal qty, UUID purchaseOrderId,
            UUID transferId, String declinedReason, UUID by, Instant at) {
        return jdbc.update("""
                update indent_line set fulfilment = :f, qty_fulfilled = :qty, purchase_order_id = :po, stock_transfer_id = :tr,
                       declined_reason = :why, handled_at = :at, handled_by = :by, updated_at = :at, updated_by = :by
                 where tenant_id = :t and id = :id and fulfilment is null""",
                new MapSqlParameterSource("t", tenantId).addValue("id", lineId).addValue("f", fulfilment)
                        .addValue("qty", qty, Types.NUMERIC).addValue("po", purchaseOrderId, Types.OTHER)
                        .addValue("tr", transferId, Types.OTHER).addValue("why", declinedReason)
                        .addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at))) == 1;
    }

    /** SUBMITTED / PARTIAL / FULFILLED / CLOSED from the lines, after head office handled some. */
    public String refreshStatus(UUID tenantId, UUID id, UUID by, Instant at) {
        return jdbc.queryForObject("""
                with s as (
                    select count(*) as total, count(*) filter (where fulfilment is not null) as handled,
                           count(*) filter (where fulfilment in ('PURCHASE', 'TRANSFER')) as served
                      from indent_line where tenant_id = :t and indent_id = :id)
                update indent set status = case when s.handled = 0 then 'SUBMITTED'
                                                when s.handled < s.total then 'PARTIAL'
                                                when s.served > 0 then 'FULFILLED' else 'CLOSED' end,
                       updated_at = :at, updated_by = :by, version = version + 1
                  from s where indent.tenant_id = :t and indent.id = :id and indent.status in ('SUBMITTED', 'PARTIAL')
                returning indent.status""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("by", by, Types.OTHER)
                        .addValue("at", Timestamp.from(at)), String.class);
    }

    // ------------------------------------------------------------------ reads

    private static final String HEADER = """
            select i.id, i.branch_id, b.name as branch_name, i.fy_id, i.doc_no, i.doc_date, i.needed_by, i.source, i.status,
                   i.notes, i.submitted_at, i.cancelled_at, i.cancel_reason, i.version,
                   (select count(*) from indent_line l where l.indent_id = i.id) as lines,
                   (select count(*) from indent_line l where l.indent_id = i.id and l.fulfilment is not null) as handled
              from indent i join branch b on b.id = i.branch_id
             where i.tenant_id = :t""";

    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(HEADER + " and i.id = :id" + (forUpdate ? " for update of i" : ""),
                new MapSqlParameterSource("t", tenantId).addValue("id", id), IndentStore::header).stream().findFirst();
    }

    public Optional<Header> findByIdempotencyKey(UUID tenantId, UUID key) {
        return jdbc.query(HEADER + " and i.idempotency_key = :key", new MapSqlParameterSource("t", tenantId).addValue("key", key),
                IndentStore::header).stream().findFirst();
    }

    private static String where(Filter f, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder();
        if (f.status() != null) {
            w.append(" and i.status = :status");
            p.addValue("status", f.status());
        }
        if (f.branchId() != null) {
            w.append(" and i.branch_id = :branch");
            p.addValue("branch", f.branchId());
        }
        if (f.onlyBranches() != null) {
            w.append(" and i.branch_id in (:only)");
            p.addValue("only", f.onlyBranches().isEmpty() ? List.of(new UUID(0, 0)) : f.onlyBranches());
        }
        if (f.like() != null) {
            w.append(" and lower(i.doc_no) like :like escape '\\'");
            p.addValue("like", f.like());
        }
        return w.toString();
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        Long n = jdbc.queryForObject("select count(*) from indent i where i.tenant_id = :t" + where(f, p), p, Long.class);
        return n == null ? 0 : n;
    }

    public List<Header> page(UUID tenantId, Filter f, int offset, int size) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("offset", offset).addValue("size", size);
        return jdbc.query(HEADER + where(f, p) + " order by i.doc_date desc, i.created_at desc, i.id desc offset :offset limit :size",
                p, IndentStore::header);
    }

    public List<Line> lines(UUID tenantId, UUID indentId) {
        return jdbc.query("""
                select l.id, l.line_no, l.item_id, i.name as item_name, i.code as item_code, l.qty, l.fulfilment,
                       l.qty_fulfilled, l.purchase_order_id, l.stock_transfer_id, l.declined_reason
                  from indent_line l join item i on i.id = l.item_id
                 where l.tenant_id = :t and l.indent_id = :id order by l.line_no""",
                new MapSqlParameterSource("t", tenantId).addValue("id", indentId),
                (rs, n) -> new Line(rs.getObject("id", UUID.class), rs.getInt("line_no"), rs.getObject("item_id", UUID.class),
                        rs.getString("item_name"), rs.getString("item_code"), rs.getBigDecimal("qty"), rs.getString("fulfilment"),
                        rs.getBigDecimal("qty_fulfilled"), rs.getObject("purchase_order_id", UUID.class),
                        rs.getObject("stock_transfer_id", UUID.class), rs.getString("declined_reason")));
    }

    /** The lines of these ids that are still open, with their indent (SUBMITTED or PARTIAL only), locked for update. */
    public List<OpenLine> lockOpenLines(UUID tenantId, Collection<UUID> lineIds) {
        return jdbc.query(openSql("and l.id in (:ids)") + " for update of l",
                new MapSqlParameterSource("t", tenantId).addValue("ids", lineIds), IndentStore::open);
    }

    /** Every open line of every indent waiting for head office, oldest need first. */
    public List<OpenLine> openLines(UUID tenantId) {
        return jdbc.query(openSql(""), new MapSqlParameterSource("t", tenantId), IndentStore::open);
    }

    private static String openSql(String extra) {
        return """
                select l.id, x.id as indent_id, x.doc_no, x.branch_id, b.name as branch_name, x.needed_by, l.item_id,
                       i.name as item_name, i.code as item_code, l.qty
                  from indent_line l join indent x on x.id = l.indent_id and x.tenant_id = l.tenant_id
                  join branch b on b.id = x.branch_id join item i on i.id = l.item_id
                 where l.tenant_id = :t and l.fulfilment is null and x.status in ('SUBMITTED', 'PARTIAL') """ + extra + """

                 order by x.needed_by nulls last, x.doc_date, x.doc_no, l.line_no""";
    }

    public List<OutletCount> outletCounts(UUID tenantId, Collection<UUID> onlyBranches) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        String only = "";
        if (onlyBranches != null) {
            only = " and i.branch_id in (:only)";
            p.addValue("only", onlyBranches.isEmpty() ? List.of(new UUID(0, 0)) : onlyBranches);
        }
        return jdbc.query("""
                select i.branch_id, b.name as branch_name, i.status, count(*) as n
                  from indent i join branch b on b.id = i.branch_id
                 where i.tenant_id = :t""" + only + """

                 group by i.branch_id, b.name, i.status order by b.name, i.status""", p,
                (rs, n) -> new OutletCount(rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                        rs.getString("status"), rs.getLong("n")));
    }

    public List<DocRef> orders(UUID tenantId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.query("select id, doc_no, status from purchase_order where tenant_id = :t and id in (:ids)",
                new MapSqlParameterSource("t", tenantId).addValue("ids", ids),
                (rs, n) -> new DocRef(rs.getObject("id", UUID.class), rs.getString("doc_no"), rs.getString("status")));
    }

    /** Units of each medicine already asked for on this branch's open indents (not yet handled, not draft-cancelled). */
    public java.util.Map<UUID, BigDecimal> openQtyByItem(UUID tenantId, UUID branchId) {
        java.util.Map<UUID, BigDecimal> out = new java.util.HashMap<>();
        jdbc.query("""
                select l.item_id, sum(l.qty) as qty from indent_line l join indent x on x.id = l.indent_id
                 where l.tenant_id = :t and x.branch_id = :b and l.fulfilment is null
                   and x.status in ('DRAFT', 'SUBMITTED', 'PARTIAL') group by l.item_id""",
                new MapSqlParameterSource("t", tenantId).addValue("b", branchId),
                (rs) -> {
                    out.put(rs.getObject("item_id", UUID.class), rs.getBigDecimal("qty"));
                });
        return out;
    }

    public static String likePattern(String search) {
        return "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static OpenLine open(ResultSet rs, int n) throws SQLException {
        Date needed = rs.getDate("needed_by");
        return new OpenLine(rs.getObject("id", UUID.class), rs.getObject("indent_id", UUID.class), rs.getString("doc_no"),
                rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), needed == null ? null : needed.toLocalDate(),
                rs.getObject("item_id", UUID.class), rs.getString("item_name"), rs.getString("item_code"), rs.getBigDecimal("qty"));
    }

    private static Header header(ResultSet rs, int n) throws SQLException {
        Date needed = rs.getDate("needed_by");
        Timestamp sub = rs.getTimestamp("submitted_at");
        Timestamp can = rs.getTimestamp("cancelled_at");
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                rs.getObject("fy_id", UUID.class), rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(),
                needed == null ? null : needed.toLocalDate(), rs.getString("source"), rs.getString("status"),
                rs.getString("notes"), sub == null ? null : sub.toInstant(), can == null ? null : can.toInstant(),
                rs.getString("cancel_reason"), rs.getLong("version"), rs.getLong("lines"), rs.getLong("handled"));
    }
}
