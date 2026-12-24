package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Collection sheets, their lines and collection entries (WHS-21): plain JDBC under the caller's RLS tenant. */
@Repository
public class CollectionSheetStore {

    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate sheetDate,
            UUID salesmanId, String salesmanName, String notes, String status, Instant closedAt, Instant cancelledAt,
            String cancelReason, Instant createdAt, long version, int lineCount, BigDecimal assigned,
            BigDecimal collected) {
    }

    public record Line(UUID id, int lineNo, UUID customerId, String customerName, UUID invoiceId, String invoiceNo,
            LocalDate invoiceDate, LocalDate dueDate, BigDecimal assigned, BigDecimal collected) {
    }

    public record Entry(UUID id, UUID lineId, BigDecimal amount, LocalDate collectedOn, String reference, String note,
            UUID recordedBy, String recordedByName, Instant createdAt) {
    }

    public record NewSheet(UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate sheetDate, UUID salesmanId,
            String notes, UUID idempotencyKey, UUID userId, Instant now) {
    }

    public record NewLine(UUID customerId, UUID invoiceId, String invoiceNo, LocalDate invoiceDate, LocalDate dueDate,
            BigDecimal assigned) {
    }

    /** Every filter is optional. */
    public record Filter(String status, UUID salesmanId, LocalDate from, LocalDate to, String pattern) {
    }

    public record ReportRow(UUID salesmanId, String salesmanName, long sheets, long bills, BigDecimal assigned,
            BigDecimal collected) {
    }

    private static final String SELECT = """
            select s.id, s.branch_id, b.name as branch_name, s.fy_id, s.doc_no, s.sheet_date, s.salesman_id,
                   m.name as salesman_name, s.notes, s.status, s.closed_at, s.cancelled_at, s.cancel_reason,
                   s.created_at, s.version,
                   (select count(*) from collection_sheet_line l where l.tenant_id = s.tenant_id and l.sheet_id = s.id) as line_count,
                   (select coalesce(sum(l.assigned_amount), 0) from collection_sheet_line l
                     where l.tenant_id = s.tenant_id and l.sheet_id = s.id) as assigned,
                   (select coalesce(sum(e.amount), 0) from collection_entry e
                     where e.tenant_id = s.tenant_id and e.sheet_id = s.id) as collected
              from collection_sheet s
              join branch b on b.id = s.branch_id and b.tenant_id = s.tenant_id
              join salesman m on m.id = s.salesman_id and m.tenant_id = s.tenant_id
             where s.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    CollectionSheetStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and s.id = :id" + (forUpdate ? " for update of s" : ""),
                tenant(tenantId).addValue("id", id), CollectionSheetStore::header).stream().findFirst();
    }

    public Optional<Header> findByKey(UUID tenantId, UUID key) {
        return jdbc.query(SELECT + " and s.idempotency_key = :key", tenant(tenantId).addValue("key", key),
                CollectionSheetStore::header).stream().findFirst();
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        Long n = jdbc.queryForObject("select count(*) from (" + SELECT + where(f, p) + ") x", p, Long.class);
        return n == null ? 0 : n;
    }

    public List<Header> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + where(f, p) + " order by s.sheet_date desc, s.id desc offset :offset limit :limit", p,
                CollectionSheetStore::header);
    }

    private static String where(Filter f, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        if (f.status() != null) {
            c.add("s.status = :status");
            p.addValue("status", f.status());
        }
        if (f.salesmanId() != null) {
            c.add("s.salesman_id = :salesmanId");
            p.addValue("salesmanId", f.salesmanId());
        }
        if (f.from() != null) {
            c.add("s.sheet_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            c.add("s.sheet_date <= :to");
            p.addValue("to", f.to());
        }
        if (f.pattern() != null) {
            c.add("(lower(s.doc_no) like :pattern escape '\\' or lower(m.name) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        return c.isEmpty() ? "" : " and " + String.join(" and ", c);
    }

    public List<Line> lines(UUID tenantId, UUID sheetId) {
        return jdbc.query("""
                select l.id, l.line_no, l.customer_id, p.name as customer_name, l.invoice_id, l.invoice_no,
                       l.invoice_date, l.due_date, l.assigned_amount,
                       (select coalesce(sum(e.amount), 0) from collection_entry e
                         where e.tenant_id = l.tenant_id and e.line_id = l.id) as collected
                  from collection_sheet_line l
                  join party p on p.id = l.customer_id and p.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.sheet_id = :sheetId order by l.line_no""",
                tenant(tenantId).addValue("sheetId", sheetId),
                (rs, n) -> new Line(rs.getObject("id", UUID.class), rs.getInt("line_no"),
                        rs.getObject("customer_id", UUID.class), rs.getString("customer_name"),
                        rs.getObject("invoice_id", UUID.class), rs.getString("invoice_no"),
                        rs.getObject("invoice_date", LocalDate.class), rs.getObject("due_date", LocalDate.class),
                        rs.getBigDecimal("assigned_amount"), rs.getBigDecimal("collected")));
    }

    public Optional<Line> findLine(UUID tenantId, UUID sheetId, UUID lineId, boolean forUpdate) {
        if (forUpdate) {
            jdbc.query("select id from collection_sheet_line where tenant_id = :tenantId and id = :id for update",
                    tenant(tenantId).addValue("id", lineId), (rs, n) -> 1);
        }
        return lines(tenantId, sheetId).stream().filter(l -> l.id().equals(lineId)).findFirst();
    }

    public List<Entry> entries(UUID tenantId, UUID sheetId) {
        return jdbc.query("""
                select e.id, e.line_id, e.amount, e.collected_on, e.reference, e.note, e.recorded_by,
                       u.full_name as recorded_by_name, e.created_at
                  from collection_entry e left join app_user u on u.id = e.recorded_by
                 where e.tenant_id = :tenantId and e.sheet_id = :sheetId order by e.collected_on, e.created_at, e.id""",
                tenant(tenantId).addValue("sheetId", sheetId),
                (rs, n) -> new Entry(rs.getObject("id", UUID.class), rs.getObject("line_id", UUID.class),
                        rs.getBigDecimal("amount"), rs.getObject("collected_on", LocalDate.class),
                        rs.getString("reference"), rs.getString("note"), rs.getObject("recorded_by", UUID.class),
                        rs.getString("recorded_by_name"), rs.getTimestamp("created_at").toInstant()));
    }

    public UUID insert(NewSheet s, List<NewLine> lines) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(s.now());
        jdbc.update("""
                insert into collection_sheet (id, tenant_id, branch_id, fy_id, doc_no, sheet_date, salesman_id, notes,
                    status, idempotency_key, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :fyId, :docNo, :sheetDate, :salesmanId, :notes, 'OPEN', :key, :now,
                        :userId, :now, :userId)""",
                tenant(s.tenantId()).addValue("id", id).addValue("branchId", s.branchId()).addValue("fyId", s.fyId())
                        .addValue("docNo", s.docNo()).addValue("sheetDate", s.sheetDate())
                        .addValue("salesmanId", s.salesmanId()).addValue("notes", s.notes())
                        .addValue("key", s.idempotencyKey()).addValue("now", now).addValue("userId", s.userId()));
        addLines(s.tenantId(), id, 1, lines, s.userId(), s.now());
        return id;
    }

    public void addLines(UUID tenantId, UUID sheetId, int firstLineNo, List<NewLine> lines, UUID userId, Instant at) {
        int no = firstLineNo;
        for (NewLine l : lines) {
            jdbc.update("""
                    insert into collection_sheet_line (id, tenant_id, sheet_id, line_no, customer_id, invoice_id,
                        invoice_no, invoice_date, due_date, assigned_amount, active, created_at, created_by, updated_at,
                        updated_by)
                    values (:id, :tenantId, :sheetId, :no, :customerId, :invoiceId, :invoiceNo, :invoiceDate, :dueDate,
                            :assigned, true, :now, :userId, :now, :userId)""",
                    tenant(tenantId).addValue("id", Uuids.v7()).addValue("sheetId", sheetId).addValue("no", no++)
                            .addValue("customerId", l.customerId()).addValue("invoiceId", l.invoiceId())
                            .addValue("invoiceNo", l.invoiceNo()).addValue("invoiceDate", l.invoiceDate())
                            .addValue("dueDate", l.dueDate()).addValue("assigned", l.assigned())
                            .addValue("now", Timestamp.from(at)).addValue("userId", userId));
        }
    }

    public int nextLineNo(UUID tenantId, UUID sheetId) {
        Integer n = jdbc.queryForObject("select coalesce(max(line_no), 0) + 1 from collection_sheet_line "
                + "where tenant_id = :tenantId and sheet_id = :sheetId", tenant(tenantId).addValue("sheetId", sheetId),
                Integer.class);
        return n == null ? 1 : n;
    }

    public void deleteLine(UUID tenantId, UUID lineId) {
        jdbc.update("delete from collection_sheet_line where tenant_id = :tenantId and id = :id",
                tenant(tenantId).addValue("id", lineId));
    }

    public UUID insertEntry(UUID tenantId, UUID sheetId, UUID lineId, BigDecimal amount, LocalDate collectedOn,
            String reference, String note, UUID userId, Instant at) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into collection_entry (id, tenant_id, sheet_id, line_id, amount, collected_on, reference, note,
                    recorded_by, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :sheetId, :lineId, :amount, :on, :reference, :note, :userId, :now, :userId, :now,
                        :userId)""",
                tenant(tenantId).addValue("id", id).addValue("sheetId", sheetId).addValue("lineId", lineId)
                        .addValue("amount", amount).addValue("on", collectedOn).addValue("reference", reference)
                        .addValue("note", note).addValue("userId", userId).addValue("now", Timestamp.from(at)));
        return id;
    }

    public Optional<Entry> findEntry(UUID tenantId, UUID sheetId, UUID entryId) {
        return entries(tenantId, sheetId).stream().filter(e -> e.id().equals(entryId)).findFirst();
    }

    public void deleteEntry(UUID tenantId, UUID entryId) {
        jdbc.update("delete from collection_entry where tenant_id = :tenantId and id = :id",
                tenant(tenantId).addValue("id", entryId));
    }

    public void touch(UUID tenantId, UUID sheetId, UUID userId, Instant at) {
        jdbc.update("""
                update collection_sheet set updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", sheetId).addValue("now", Timestamp.from(at)).addValue("userId", userId));
    }

    /** OPEN to CLOSED; the bills are free to go on another sheet. */
    public void markClosed(UUID tenantId, UUID sheetId, UUID userId, Instant at) {
        jdbc.update("""
                update collection_sheet set status = 'CLOSED', closed_at = :now, closed_by = :userId, updated_at = :now,
                       updated_by = :userId, version = version + 1 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", sheetId).addValue("now", Timestamp.from(at)).addValue("userId", userId));
        releaseLines(tenantId, sheetId);
    }

    public void markCancelled(UUID tenantId, UUID sheetId, String reason, UUID userId, Instant at) {
        jdbc.update("""
                update collection_sheet set status = 'CANCELLED', cancelled_at = :now, cancel_reason = :reason,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", sheetId).addValue("now", Timestamp.from(at))
                        .addValue("reason", reason).addValue("userId", userId));
        releaseLines(tenantId, sheetId);
    }

    private void releaseLines(UUID tenantId, UUID sheetId) {
        jdbc.update("update collection_sheet_line set active = false where tenant_id = :tenantId and sheet_id = :sheetId",
                tenant(tenantId).addValue("sheetId", sheetId));
    }

    /** Bills (of the given ones) that are on an OPEN sheet, with that sheet's number. */
    public Map<UUID, String> openSheetOf(UUID tenantId, List<UUID> invoiceIds) {
        if (invoiceIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.query("""
                select l.invoice_id, s.doc_no from collection_sheet_line l
                  join collection_sheet s on s.id = l.sheet_id and s.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.active and l.invoice_id in (:ids)""",
                tenant(tenantId).addValue("ids", invoiceIds),
                (rs, n) -> Map.entry(rs.getObject("invoice_id", UUID.class), rs.getString("doc_no")))
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a));
    }

    /** Assigned vs collected per salesman for sheets dated in the range (cancelled sheets have nothing on them). */
    public List<ReportRow> report(UUID tenantId, LocalDate from, LocalDate to, UUID salesmanId) {
        MapSqlParameterSource p = tenant(tenantId).addValue("from", from).addValue("to", to)
                .addValue("salesmanId", salesmanId);
        return jdbc.query("""
                select s.salesman_id, m.name as salesman_name, count(distinct s.id) as sheets,
                       count(l.id) as bills, coalesce(sum(l.assigned_amount), 0) as assigned,
                       coalesce(sum((select coalesce(sum(e.amount), 0) from collection_entry e
                                      where e.tenant_id = l.tenant_id and e.line_id = l.id)), 0) as collected
                  from collection_sheet s
                  join salesman m on m.id = s.salesman_id and m.tenant_id = s.tenant_id
                  left join collection_sheet_line l on l.sheet_id = s.id and l.tenant_id = s.tenant_id
                 where s.tenant_id = :tenantId and s.status <> 'CANCELLED' and s.sheet_date >= :from
                   and s.sheet_date <= :to and (cast(:salesmanId as uuid) is null or s.salesman_id = :salesmanId)
                 group by s.salesman_id, m.name order by lower(m.name)""", p,
                (rs, n) -> new ReportRow(rs.getObject("salesman_id", UUID.class), rs.getString("salesman_name"),
                        rs.getLong("sheets"), rs.getLong("bills"), rs.getBigDecimal("assigned"),
                        rs.getBigDecimal("collected")));
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        Boolean b = jdbc.queryForObject("select exists (select 1 from branch where tenant_id = :tenantId and id = :id)",
                tenant(tenantId).addValue("id", branchId), Boolean.class);
        return Boolean.TRUE.equals(b);
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static Header header(ResultSet rs, int n) throws SQLException {
        Timestamp closed = rs.getTimestamp("closed_at");
        Timestamp cancelled = rs.getTimestamp("cancelled_at");
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getString("branch_name"), rs.getObject("fy_id", UUID.class), rs.getString("doc_no"),
                rs.getObject("sheet_date", LocalDate.class), rs.getObject("salesman_id", UUID.class),
                rs.getString("salesman_name"), rs.getString("notes"), rs.getString("status"),
                closed == null ? null : closed.toInstant(), cancelled == null ? null : cancelled.toInstant(),
                rs.getString("cancel_reason"), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"),
                rs.getInt("line_count"), rs.getBigDecimal("assigned"), rs.getBigDecimal("collected"));
    }
}
