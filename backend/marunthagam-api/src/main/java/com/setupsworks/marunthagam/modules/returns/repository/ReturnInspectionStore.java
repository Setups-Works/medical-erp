package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Return inspection (RET-08): the lines of sales returns with the pharmacist's decision, plain JDBC under the caller's
 * RLS tenant, filtering on tenant_id as well. The invoice number and the batch expiry are read with joins (the sales
 * and inventory modules are read like the other returns stores do until facades exist). Only fixed SQL fragments are
 * joined; every value is a bound parameter. The only write is {@link #record}, which never touches stock.
 */
@Repository
public class ReturnInspectionStore {

    public record InspectionLine(UUID lineId, long version, int lineNo, UUID returnId, String returnNo,
            LocalDate returnDate, String returnStatus, UUID branchId, String branchName, String customerName,
            String salesInvoiceNo, UUID itemId, String itemName, String batchNo, LocalDate batchExpiry, BigDecimal qty,
            String restockState, String inspectionResult, Instant inspectedAt, UUID inspectedBy,
            String inspectedByName, String inspectionNote) {
    }

    /** Counts over the filtered set, ignoring the status tab: pending, and inspected (any return status). */
    public record Counts(long pending, long inspected) {
    }

    /** Worklist filters; {@code pattern} is the already-escaped LIKE pattern. */
    public record Filter(String status, UUID branchId, String pattern, LocalDate from, LocalDate to) {
    }

    private static final String SELECT = """
            select l.id as line_id, l.version, l.line_no, r.id as return_id, r.return_no, r.return_date,
                   r.status as return_status, r.branch_id, b.name as branch_name,
                   coalesce(r.customer_name, p.name) as customer_name, si.doc_no as sales_invoice_no, l.item_id,
                   l.item_name, l.batch_no, bt.expiry_date as batch_expiry, l.qty, l.restock_state,
                   l.inspection_result, l.inspected_at, l.inspected_by, u.full_name as inspected_by_name,
                   l.inspection_note
            """;

    private static final String FROM = """
              from sales_return_line l
              join sales_return r on r.id = l.return_id and r.tenant_id = l.tenant_id
              join branch b on b.id = r.branch_id and b.tenant_id = r.tenant_id
              left join party p on p.id = r.party_id and p.tenant_id = r.tenant_id
              left join sales_invoice si on si.id = r.sales_invoice_id and si.tenant_id = r.tenant_id
              left join batch bt on bt.id = l.batch_id and bt.tenant_id = l.tenant_id
              left join app_user u on u.id = l.inspected_by and u.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    ReturnInspectionStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<InspectionLine> find(UUID tenantId, UUID lineId) {
        return jdbc.query(SELECT + FROM + " and l.id = :id", tenant(tenantId).addValue("id", lineId),
                ReturnInspectionStore::line).stream().findFirst();
    }

    /**
     * Locks the line (not the return) so two people saving the same line queue up; the version check then tells the
     * second one. Returns empty for another tenant's line.
     */
    public Optional<InspectionLine> findForUpdate(UUID tenantId, UUID lineId) {
        jdbc.query("select 1 from sales_return_line where tenant_id = :tenantId and id = :id for update",
                tenant(tenantId).addValue("id", lineId), (rs, n) -> 1);
        return find(tenantId, lineId);
    }

    /** Newest return first; ties by line number so pages never overlap. */
    public List<InspectionLine> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + FROM + filter(f, p)
                + " order by r.return_date desc, r.created_at desc, r.id desc, l.line_no offset :offset limit :limit",
                p, ReturnInspectionStore::line);
    }

    /** How many lines match the filter (the status tab included). */
    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        Long n = jdbc.queryForObject("select count(*) " + FROM + filter(f, p), p, Long.class);
        return n == null ? 0 : n;
    }

    /** The tab counts: same text, branch and date filters, whatever the status. */
    public Counts counts(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        String where = filter(new Filter("ALL_LINES", f.branchId(), f.pattern(), f.from(), f.to()), p);
        return jdbc.queryForObject("""
                select count(*) filter (where r.status = 'DRAFT' and l.inspection_result is null) as pending,
                       count(*) filter (where l.inspection_result is not null) as inspected
                """ + FROM + where, p, (rs, n) -> new Counts(rs.getLong("pending"), rs.getLong("inspected")));
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        return !jdbc.queryForList("select 1 from branch where tenant_id = :tenantId and id = :id limit 1",
                tenant(tenantId).addValue("id", branchId), Integer.class).isEmpty();
    }

    /** Records the decision and the matching restock mark. Nothing else changes; no stock moves. */
    public void record(UUID tenantId, UUID lineId, String result, String restockState, String note, UUID userId,
            Instant now) {
        jdbc.update("""
                update sales_return_line set inspection_result = :result, restock_state = :restock,
                       inspection_note = :note, inspected_at = :now, inspected_by = :userId, updated_at = :now,
                       updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", lineId).addValue("result", result).addValue("restock", restockState)
                        .addValue("note", note).addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static String filter(Filter f, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        switch (f.status()) {
            case "PENDING" -> c.add("(r.status = 'DRAFT' and l.inspection_result is null)");
            case "INSPECTED" -> c.add("l.inspection_result is not null");
            case "ALL" -> c.add("(r.status = 'DRAFT' or l.inspection_result is not null)");
            default -> { /* every line, for the counts */ }
        }
        if (f.branchId() != null) {
            c.add("r.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.pattern() != null) {
            c.add("(lower(r.return_no) like :pattern escape '\\' or lower(coalesce(r.customer_name, p.name)) "
                    + "like :pattern escape '\\' or lower(si.doc_no) like :pattern escape '\\' "
                    + "or lower(l.item_name) like :pattern escape '\\' or lower(l.batch_no) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        if (f.from() != null) {
            c.add("r.return_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            c.add("r.return_date <= :to");
            p.addValue("to", f.to());
        }
        return c.isEmpty() ? "" : " and " + String.join(" and ", c);
    }

    private static InspectionLine line(ResultSet rs, int n) throws SQLException {
        java.sql.Date expiry = rs.getDate("batch_expiry");
        Timestamp at = rs.getTimestamp("inspected_at");
        return new InspectionLine(rs.getObject("line_id", UUID.class), rs.getLong("version"), rs.getInt("line_no"),
                rs.getObject("return_id", UUID.class), rs.getString("return_no"),
                rs.getDate("return_date").toLocalDate(), rs.getString("return_status"),
                rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("customer_name"),
                rs.getString("sales_invoice_no"), rs.getObject("item_id", UUID.class), rs.getString("item_name"),
                rs.getString("batch_no"), expiry == null ? null : expiry.toLocalDate(), rs.getBigDecimal("qty"),
                rs.getString("restock_state"), rs.getString("inspection_result"), at == null ? null : at.toInstant(),
                rs.getObject("inspected_by", UUID.class), rs.getString("inspected_by_name"),
                rs.getString("inspection_note"));
    }
}
