package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Supplier claims (RET-04): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. Reads join the
 * branch and supplier names the screens show. Never string-concatenates a value: only fixed SQL fragments are joined.
 */
@Repository
public class SupplierClaimStore {

    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
            UUID supplierId, String supplierCode, String supplierName, String claimType, String claimTypeLabel,
            String notes, String status, BigDecimal claimedTotal, Instant submittedAt, String creditNoteNo,
            LocalDate creditNoteDate, BigDecimal creditAmount, Instant settledAt, Instant closedAt,
            String closeReason, Instant createdAt, long version, int lineCount) {
    }

    public record Line(int lineNo, UUID itemId, String itemCode, String itemName, String batchNo, LocalDate expiryDate,
            BigDecimal qty, BigDecimal rate, BigDecimal amount, String notes) {
    }

    /** A line as it is saved: every value already parsed and checked by the rules. */
    public record NewLine(UUID itemId, String batchNo, LocalDate expiryDate, BigDecimal qty, BigDecimal rate,
            BigDecimal amount, String notes) {
    }

    public record NewClaim(UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate docDate, UUID supplierId,
            String claimType, String notes, BigDecimal claimedTotal, UUID idempotencyKey, UUID userId, Instant now) {
    }

    public record ClaimType(String code, String label) {
    }

    /** List filters; every one is optional. {@code pattern} is the already-escaped LIKE pattern. */
    public record Filter(String status, UUID supplierId, UUID branchId, String claimType, String pattern,
            LocalDate from, LocalDate to) {
    }

    private static final String SELECT = """
            select c.id, c.branch_id, b.name as branch_name, c.fy_id, c.doc_no, c.doc_date, c.party_id,
                   p.code as supplier_code, p.name as supplier_name, c.claim_type, t.label as claim_type_label,
                   c.notes, c.status, c.claimed_total, c.submitted_at, c.credit_note_no, c.credit_note_date,
                   c.credit_amount, c.settled_at, c.closed_at, c.close_reason, c.created_at, c.version,
                   (select count(*) from supplier_claim_line l
                     where l.tenant_id = c.tenant_id and l.claim_id = c.id) as line_count
              from supplier_claim c
              join branch b on b.id = c.branch_id and b.tenant_id = c.tenant_id
              join party p on p.id = c.party_id and p.tenant_id = c.tenant_id
              join lookup_option t on t.list_code = c.type_list and t.code = c.claim_type
             where c.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    SupplierClaimStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The claim of this tenant; {@code forUpdate} locks the row so two status changes can't interleave. */
    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and c.id = :id" + (forUpdate ? " for update of c" : ""),
                tenant(tenantId).addValue("id", id), SupplierClaimStore::header).stream().findFirst();
    }

    public Optional<Header> findByIdempotencyKey(UUID tenantId, UUID key) {
        return jdbc.query(SELECT + " and c.idempotency_key = :key", tenant(tenantId).addValue("key", key),
                SupplierClaimStore::header).stream().findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID claimId) {
        return jdbc.query("""
                select l.line_no, l.item_id, i.code as item_code, i.name as item_name, l.batch_no, l.expiry_date,
                       l.qty, l.rate, l.amount, l.notes
                  from supplier_claim_line l
                  join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.claim_id = :claimId order by l.line_no""",
                tenant(tenantId).addValue("claimId", claimId),
                (rs, n) -> new Line(rs.getInt("line_no"), rs.getObject("item_id", UUID.class),
                        rs.getString("item_code"), rs.getString("item_name"), rs.getString("batch_no"),
                        date(rs, "expiry_date"), rs.getBigDecimal("qty"), rs.getBigDecimal("rate"),
                        rs.getBigDecimal("amount"), rs.getString("notes")));
    }

    /** The claim types, in display order (platform list supplier_claim_type). */
    public List<ClaimType> claimTypes() {
        return jdbc.query("""
                select code, label from lookup_option
                 where list_code = 'supplier_claim_type' and active order by sort_order""",
                new MapSqlParameterSource(), (rs, n) -> new ClaimType(rs.getString("code"), rs.getString("label")));
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        Long n = jdbc.queryForObject("select count(*) from (" + SELECT + filter(f, p) + ") x", p, Long.class);
        return n == null ? 0 : n;
    }

    /** Newest first; ties by creation then id (UUIDv7, time-ordered) so pages never overlap. */
    public List<Header> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + filter(f, p)
                + " order by c.doc_date desc, c.created_at desc, c.id desc offset :offset limit :limit", p,
                SupplierClaimStore::header);
    }

    public UUID insert(NewClaim r, List<NewLine> lines) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(r.now());
        jdbc.update("""
                insert into supplier_claim (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, claim_type,
                                            notes, status, claimed_total, idempotency_key, created_at, created_by,
                                            updated_at, updated_by)
                values (:id, :tenantId, :branchId, :fyId, :docNo, :docDate, :supplierId, :claimType, :notes, 'OPEN',
                        :total, :key, :now, :userId, :now, :userId)""",
                tenant(r.tenantId()).addValue("id", id).addValue("branchId", r.branchId()).addValue("fyId", r.fyId())
                        .addValue("docNo", r.docNo()).addValue("docDate", r.docDate())
                        .addValue("supplierId", r.supplierId()).addValue("claimType", r.claimType())
                        .addValue("notes", r.notes()).addValue("total", r.claimedTotal())
                        .addValue("key", r.idempotencyKey()).addValue("now", now).addValue("userId", r.userId()));
        insertLines(r.tenantId(), id, lines, now, r.userId());
        return id;
    }

    /** The new content of an open claim; its lines are replaced. */
    public void update(UUID tenantId, UUID id, UUID supplierId, String claimType, String notes,
            BigDecimal claimedTotal, List<NewLine> lines, UUID userId, Instant at) {
        Timestamp now = Timestamp.from(at);
        jdbc.update("""
                update supplier_claim set party_id = :partyId, claim_type = :claimType, notes = :notes,
                       claimed_total = :total, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("partyId", supplierId).addValue("claimType", claimType)
                        .addValue("notes", notes).addValue("total", claimedTotal).addValue("now", now)
                        .addValue("userId", userId));
        jdbc.update("delete from supplier_claim_line where tenant_id = :tenantId and claim_id = :id",
                tenant(tenantId).addValue("id", id));
        insertLines(tenantId, id, lines, now, userId);
    }

    private void insertLines(UUID tenantId, UUID id, List<NewLine> lines, Timestamp now, UUID userId) {
        int lineNo = 1;
        for (NewLine l : lines) {
            jdbc.update("""
                    insert into supplier_claim_line (id, tenant_id, claim_id, line_no, item_id, batch_no, expiry_date,
                                                     qty, rate, amount, notes, created_at, created_by, updated_at,
                                                     updated_by)
                    values (:id, :tenantId, :claimId, :lineNo, :itemId, :batchNo, :expiryDate, :qty, :rate, :amount,
                            :notes, :now, :userId, :now, :userId)""",
                    tenant(tenantId).addValue("id", Uuids.v7()).addValue("claimId", id)
                            .addValue("lineNo", lineNo++).addValue("itemId", l.itemId())
                            .addValue("batchNo", l.batchNo()).addValue("expiryDate", l.expiryDate())
                            .addValue("qty", l.qty()).addValue("rate", l.rate()).addValue("amount", l.amount())
                            .addValue("notes", l.notes()).addValue("now", now).addValue("userId", userId));
        }
    }

    public void markSubmitted(UUID tenantId, UUID id, UUID userId, Instant now) {
        jdbc.update("""
                update supplier_claim set status = 'SUBMITTED', submitted_at = :now, updated_at = :now,
                       updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public void markSettled(UUID tenantId, UUID id, String creditNoteNo, LocalDate creditNoteDate,
            BigDecimal creditAmount, UUID userId, Instant now) {
        jdbc.update("""
                update supplier_claim set status = 'SETTLED', settled_at = :now, credit_note_no = :no,
                       credit_note_date = :date, credit_amount = :amount, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("no", creditNoteNo).addValue("date", creditNoteDate)
                        .addValue("amount", creditAmount).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
    }

    /** {@code status} is REJECTED or CANCELLED; the reason says why. */
    public void markClosed(UUID tenantId, UUID id, String status, String reason, UUID userId, Instant now) {
        jdbc.update("""
                update supplier_claim set status = :status, closed_at = :now, close_reason = :reason,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("status", status).addValue("reason", reason)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static String filter(Filter f, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        if (f.status() != null) {
            c.add("c.status = :status");
            p.addValue("status", f.status());
        }
        if (f.supplierId() != null) {
            c.add("c.party_id = :supplierId");
            p.addValue("supplierId", f.supplierId());
        }
        if (f.branchId() != null) {
            c.add("c.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.claimType() != null) {
            c.add("c.claim_type = :claimType");
            p.addValue("claimType", f.claimType());
        }
        if (f.pattern() != null) {
            c.add("(lower(c.doc_no) like :pattern escape '\\' or lower(c.credit_note_no) like :pattern escape '\\'"
                    + " or lower(p.name) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        if (f.from() != null) {
            c.add("c.doc_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            c.add("c.doc_date <= :to");
            p.addValue("to", f.to());
        }
        return c.isEmpty() ? "" : " and " + String.join(" and ", c);
    }

    /** The LIKE pattern for a typed search: case-insensitive "contains", with the wildcards escaped. */
    public static String likePattern(String search) {
        return "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static Header header(ResultSet rs, int n) throws SQLException {
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getString("branch_name"), rs.getObject("fy_id", UUID.class), rs.getString("doc_no"),
                date(rs, "doc_date"), rs.getObject("party_id", UUID.class), rs.getString("supplier_code"),
                rs.getString("supplier_name"), rs.getString("claim_type"), rs.getString("claim_type_label"),
                rs.getString("notes"), rs.getString("status"), rs.getBigDecimal("claimed_total"),
                instant(rs, "submitted_at"), rs.getString("credit_note_no"), date(rs, "credit_note_date"),
                rs.getBigDecimal("credit_amount"), instant(rs, "settled_at"), instant(rs, "closed_at"),
                rs.getString("close_reason"), instant(rs, "created_at"), rs.getLong("version"), rs.getInt("line_count"));
    }

    private static LocalDate date(ResultSet rs, String column) throws SQLException {
        java.sql.Date d = rs.getDate(column);
        return d == null ? null : d.toLocalDate();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
