package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * {@code customer_receipt} and {@code customer_receipt_allocation} (ACC-02). Plain JDBC with bound parameters; every
 * query filters by tenant and RLS filters again. The branch name is read with a tenant-scoped join, as the purchase
 * module's ledger query does.
 */
@Repository
public class CustomerReceiptStore {

    private static final String HEADER = """
            select p.id, p.doc_no, p.branch_id, b.name as branch_name, p.customer_id, p.receipt_date, p.amount,
                   p.mode_code, p.mode_label, p.reference, p.cheque_no, p.cheque_date, p.cheque_bank, p.is_pdc,
                   p.status, p.cleared_at, p.reversed_at, p.reversal_reason, p.created_by, p.created_at,
                   p.updated_at, p.version, p.request_hash,
                   coalesce((select sum(a.amount) from customer_receipt_allocation a
                              where a.receipt_id = p.id and a.tenant_id = p.tenant_id), 0) as allocated
              from customer_receipt p
              join branch b on b.id = p.branch_id and b.tenant_id = p.tenant_id""";

    private final NamedParameterJdbcTemplate jdbc;

    CustomerReceiptStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Header(UUID id, String docNo, UUID branchId, String branchName, UUID customerId,
            LocalDate receiptDate, BigDecimal amount, String modeCode, String modeLabel, String reference,
            String chequeNo, LocalDate chequeDate, String chequeBank, boolean pdc, String status, Instant clearedAt,
            Instant reversedAt, String reversalReason, UUID createdBy, Instant createdAt, Instant updatedAt,
            long version, String requestHash, BigDecimal allocated) {
    }

    public record Allocation(UUID invoiceId, BigDecimal amount, String docNo, LocalDate docDate) {
    }

    public record NewReceipt(UUID id, UUID branchId, UUID fyId, String docNo, UUID customerId, LocalDate receiptDate,
            BigDecimal amount, String modeCode, String modeLabel, String reference, String chequeNo,
            LocalDate chequeDate, String chequeBank, String idempotencyKey, String requestHash) {
    }

    /** {@code createdBy} null = everyone's; set for a field collector, who sees only their own. */
    public record Filter(UUID customerId, String status, LocalDate from, LocalDate to, String q, UUID createdBy) {
    }

    public record Page(List<Header> rows, long total) {
    }

    public record Summary(long recorded, long cleared, long reversed, BigDecimal paid, BigDecimal onAccount,
            long pendingCount, BigDecimal pendingAmount) {
    }

    private static final RowMapper<Header> HEADER_ROW = (rs, n) -> new Header(rs.getObject("id", UUID.class),
            rs.getString("doc_no"), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
            rs.getObject("customer_id", UUID.class), rs.getObject("receipt_date", LocalDate.class),
            rs.getBigDecimal("amount"), rs.getString("mode_code"), rs.getString("mode_label"),
            rs.getString("reference"), rs.getString("cheque_no"), rs.getObject("cheque_date", LocalDate.class),
            rs.getString("cheque_bank"), rs.getBoolean("is_pdc"), rs.getString("status"), instant(rs.getTimestamp("cleared_at")),
            instant(rs.getTimestamp("reversed_at")), rs.getString("reversal_reason"),
            rs.getObject("created_by", UUID.class), rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"), rs.getString("request_hash"),
            rs.getBigDecimal("allocated"));

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    // ------------------------------------------------------------------ locks and replay

    /** Serialises writers of one idempotency key, so two retries cannot both insert. */
    public void lockKey(UUID tenantId, UUID userId, String key) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(:key, 0))",
                new MapSqlParameterSource("key", "customer_receipt:key:" + tenantId + ":" + userId + ":" + key),
                rs -> null);
    }

    /** Serialises receipts and reversals of one customer, so two people cannot both fill the same bill. */
    public void lockCustomer(UUID tenantId, UUID customerId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(:key, 0))",
                new MapSqlParameterSource("key", "customer_receipt:customer:" + tenantId + ":" + customerId),
                rs -> null);
    }

    public Optional<Header> findByKey(UUID tenantId, UUID userId, String key) {
        return jdbc.query(HEADER + " where p.tenant_id = :tenantId and p.created_by = :userId "
                + "and p.idempotency_key = :key", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("userId", userId).addValue("key", key), HEADER_ROW).stream().findFirst();
    }

    // ------------------------------------------------------------------ reads

    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(HEADER + " where p.tenant_id = :tenantId and p.id = :id"
                + (forUpdate ? " for update of p" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), HEADER_ROW).stream().findFirst();
    }

    public List<Allocation> allocations(UUID tenantId, UUID receiptId) {
        return jdbc.query("""
                select invoice_id, amount, doc_no, doc_date from customer_receipt_allocation
                 where tenant_id = :tenantId and receipt_id = :receiptId order by created_at, id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("receiptId", receiptId),
                (rs, n) -> new Allocation(rs.getObject("invoice_id", UUID.class), rs.getBigDecimal("amount"),
                        rs.getString("doc_no"), rs.getObject("doc_date", LocalDate.class)));
    }

    public Page page(UUID tenantId, Filter f, int offset, int size) {
        MapSqlParameterSource p = params(tenantId, f).addValue("offset", offset).addValue("size", size);
        String where = where(f, true);
        List<Header> rows = jdbc.query(HEADER + where + " order by p.receipt_date desc, p.created_at desc, p.id desc "
                + "limit :size offset :offset", p, HEADER_ROW);
        Long total = jdbc.queryForObject("select count(*) from customer_receipt p" + where, p, Long.class);
        return new Page(rows, total == null ? 0 : total);
    }

    /** Counts and sums for the filter WITHOUT its status (the screen's tabs show every status). */
    public Summary summary(UUID tenantId, Filter f) {
        return jdbc.queryForObject("""
                select count(*) filter (where p.status = 'RECORDED') as recorded,
                       count(*) filter (where p.status = 'CLEARED') as cleared,
                       count(*) filter (where p.status = 'REVERSED') as reversed,
                       coalesce(sum(p.amount) filter (where p.status <> 'REVERSED'), 0) as paid,
                       coalesce(sum(p.amount - coalesce(a.allocated, 0)) filter (where p.status <> 'REVERSED'), 0) as on_account,
                       count(*) filter (where p.status = 'RECORDED' and p.is_pdc) as pending_count,
                       coalesce(sum(p.amount) filter (where p.status = 'RECORDED' and p.is_pdc), 0) as pending_amount
                  from customer_receipt p
                  left join (select receipt_id, sum(amount) as allocated from customer_receipt_allocation
                              where tenant_id = :tenantId group by receipt_id) a on a.receipt_id = p.id"""
                + where(f, false), params(tenantId, f),
                (rs, n) -> new Summary(rs.getLong("recorded"), rs.getLong("cleared"), rs.getLong("reversed"),
                        rs.getBigDecimal("paid"), rs.getBigDecimal("on_account"), rs.getLong("pending_count"),
                        rs.getBigDecimal("pending_amount")));
    }

    /** Receipts of these customers that are not reversed, oldest first; {@code countPdc} false leaves out a RECORDED PDC. */
    public List<Header> notReversed(UUID tenantId, java.util.Collection<UUID> customerIds, boolean countPdc) {
        return jdbc.query(HEADER + " where p.tenant_id = :tenantId and p.customer_id in (:ids) "
                + "and p.status <> 'REVERSED'" + (countPdc ? "" : " and not (p.status = 'RECORDED' and p.is_pdc)")
                + " order by p.receipt_date, p.id", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("ids", customerIds), HEADER_ROW);
    }

    /** Allocations of every receipt of these customers that is not reversed: receipt id to (invoice id to amount). */
    public Map<UUID, Map<UUID, BigDecimal>> allocationsOfCustomers(UUID tenantId, java.util.Collection<UUID> customerIds) {
        Map<UUID, Map<UUID, BigDecimal>> out = new LinkedHashMap<>();
        jdbc.query("""
                select a.receipt_id, a.invoice_id, a.amount
                  from customer_receipt_allocation a
                  join customer_receipt p on p.id = a.receipt_id and p.tenant_id = a.tenant_id
                 where a.tenant_id = :tenantId and p.customer_id in (:ids) and p.status <> 'REVERSED'
                 order by a.created_at, a.id""", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("ids", customerIds), rs -> {
                    out.computeIfAbsent(rs.getObject("receipt_id", UUID.class), k -> new LinkedHashMap<>())
                            .put(rs.getObject("invoice_id", UUID.class), rs.getBigDecimal("amount"));
                });
        return out;
    }

    // ------------------------------------------------------------------ writes

    public void insert(UUID tenantId, NewReceipt n, UUID userId, Instant now) {
        jdbc.update("""
                insert into customer_receipt (id, tenant_id, branch_id, fy_id, doc_no, customer_id, receipt_date,
                        amount, mode_code, mode_label, reference, cheque_no, cheque_date, cheque_bank,
                        idempotency_key, request_hash, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :fyId, :docNo, :customerId, :receiptDate, :amount, :modeCode,
                        :modeLabel, :reference, :chequeNo, :chequeDate, :chequeBank, :key, :hash, :now, :userId,
                        :now, :userId)""", new MapSqlParameterSource("id", n.id()).addValue("tenantId", tenantId)
                .addValue("branchId", n.branchId()).addValue("fyId", n.fyId()).addValue("docNo", n.docNo())
                .addValue("customerId", n.customerId()).addValue("receiptDate", Date.valueOf(n.receiptDate()))
                .addValue("amount", n.amount()).addValue("modeCode", n.modeCode()).addValue("modeLabel", n.modeLabel())
                .addValue("reference", n.reference()).addValue("chequeNo", n.chequeNo())
                .addValue("chequeDate", n.chequeDate() == null ? null : Date.valueOf(n.chequeDate()))
                .addValue("chequeBank", n.chequeBank()).addValue("key", n.idempotencyKey())
                .addValue("hash", n.requestHash()).addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public void insertAllocation(UUID tenantId, UUID receiptId, Allocation a, UUID userId,
            Instant now) {
        jdbc.update("""
                insert into customer_receipt_allocation (id, tenant_id, receipt_id, invoice_id, amount, doc_no, doc_date, created_at,
                        created_by, updated_at, updated_by)
                values (:id, :tenantId, :receiptId, :invoiceId, :amount, :docNo, :docDate, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", com.setupsworks.marunthagam.common.persistence.Uuids.v7())
                        .addValue("tenantId", tenantId).addValue("receiptId", receiptId)
                        .addValue("invoiceId", a.invoiceId()).addValue("amount", a.amount()).addValue("docNo", a.docNo())
                        .addValue("docDate", Date.valueOf(a.docDate()))
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    public void markCleared(UUID tenantId, UUID id, UUID userId, Instant now) {
        jdbc.update("""
                update customer_receipt set status = 'CLEARED', cleared_at = :now, cleared_by = :userId,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("id", id).addValue("userId", userId).addValue("now", Timestamp.from(now)));
    }

    public void markReversed(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("""
                update customer_receipt set status = 'REVERSED', reversed_at = :now, reversed_by = :userId,
                       reversal_reason = :reason, updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("id", id).addValue("reason", reason).addValue("userId", userId)
                .addValue("now", Timestamp.from(now)));
    }

    // ------------------------------------------------------------------ helpers

    private static String where(Filter f, boolean withStatus) {
        StringBuilder w = new StringBuilder(" where p.tenant_id = :tenantId");
        if (f.customerId() != null) {
            w.append(" and p.customer_id = :customerId");
        }
        if (f.createdBy() != null) {
            w.append(" and p.created_by = :createdBy");
        }
        if (withStatus && f.status() != null) {
            w.append(" and p.status = :status");
        }
        if (f.from() != null) {
            w.append(" and p.receipt_date >= :from");
        }
        if (f.to() != null) {
            w.append(" and p.receipt_date <= :to");
        }
        if (f.q() != null) {
            w.append(" and (p.doc_no ilike :q escape '\\' or p.reference ilike :q escape '\\' "
                    + "or p.cheque_no ilike :q escape '\\')");
        }
        return w.toString();
    }

    private static MapSqlParameterSource params(UUID tenantId, Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId);
        if (f.customerId() != null) {
            p.addValue("customerId", f.customerId());
        }
        if (f.createdBy() != null) {
            p.addValue("createdBy", f.createdBy());
        }
        if (f.status() != null) {
            p.addValue("status", f.status());
        }
        if (f.from() != null) {
            p.addValue("from", Date.valueOf(f.from()));
        }
        if (f.to() != null) {
            p.addValue("to", Date.valueOf(f.to()));
        }
        if (f.q() != null) {
            p.addValue("q", "%" + f.q().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return p;
    }

}
