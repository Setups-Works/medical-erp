package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Contra vouchers and interest notes (PTY-25, PTY-29) under the caller's RLS tenant. */
@Repository
public class PartyAdjustmentStore {

    public record Row(UUID id, UUID branchId, String branchName, String kind, String docNo, LocalDate docDate,
            UUID customerId, String customerName, UUID supplierId, String supplierName, BigDecimal amount,
            LocalDate interestAsOf, BigDecimal interestPct, String interestBasis, String alreadyCharged, String narration,
            String status, Instant reversedAt, String reversalReason, String requestHash, Instant createdAt) {
    }

    public record NewRow(UUID id, UUID branchId, UUID fyId, String kind, String docNo, LocalDate docDate, UUID customerId,
            UUID supplierId, BigDecimal amount, LocalDate interestAsOf, BigDecimal interestPct, String interestBasis,
            String linesJson, String narration, String idempotencyKey, String requestHash) {
    }

    private static final String SELECT = """
            select a.id, a.branch_id, b.name as branch_name, a.kind, a.doc_no, a.doc_date, a.customer_id, c.name as customer_name,
                   a.supplier_id, s.name as supplier_name, a.amount, a.interest_as_of, a.interest_pct, a.interest_basis,
                   a.lines->>'alreadyCharged' as already_charged, a.narration, a.status, a.reversed_at, a.reversal_reason, a.request_hash, a.created_at
              from party_adjustment a
              join branch b on b.id = a.branch_id and b.tenant_id = a.tenant_id
              join party c on c.id = a.customer_id and c.tenant_id = a.tenant_id
              left join party s on s.id = a.supplier_id and s.tenant_id = a.tenant_id""";

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("kind"), rs.getString("doc_no"),
            rs.getObject("doc_date", LocalDate.class), rs.getObject("customer_id", UUID.class), rs.getString("customer_name"),
            rs.getObject("supplier_id", UUID.class), rs.getString("supplier_name"), rs.getBigDecimal("amount"),
            rs.getObject("interest_as_of", LocalDate.class), rs.getBigDecimal("interest_pct"), rs.getString("interest_basis"),
            rs.getString("already_charged"), rs.getString("narration"), rs.getString("status"),
            rs.getTimestamp("reversed_at") == null ? null : rs.getTimestamp("reversed_at").toInstant(),
            rs.getString("reversal_reason"), rs.getString("request_hash"), rs.getTimestamp("created_at").toInstant());

    public record Line(String docNo, LocalDate dueDate, String openAmount, long daysOverdue, String interest) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PartyAdjustmentStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** One writer per key (replay) and per customer (two contras cannot both use the same balance). */
    public void lock(String scope) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(:k, 0))", new MapSqlParameterSource("k", scope), rs -> null);
    }

    public Optional<Row> findByKey(UUID tenantId, UUID userId, String key) {
        return jdbc.query(SELECT + " where a.tenant_id = :t and a.created_by = :u and a.idempotency_key = :k",
                new MapSqlParameterSource("t", tenantId).addValue("u", userId).addValue("k", key), ROW).stream().findFirst();
    }

    public Optional<Row> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + " where a.tenant_id = :t and a.id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    /** Newest first; any filter may be null. */
    public List<Row> list(UUID tenantId, String kind, UUID customerId, int limit) {
        return jdbc.query(SELECT + " " + """
                where a.tenant_id = :t and (cast(:kind as varchar) is null or a.kind = :kind)
                   and (cast(:cust as uuid) is null or a.customer_id = :cust)
                 order by a.doc_date desc, a.id desc limit :limit""", new MapSqlParameterSource("t", tenantId)
                .addValue("kind", kind, Types.VARCHAR).addValue("cust", customerId, Types.OTHER).addValue("limit", limit), ROW);
    }

    /** The invoices an interest note was worked out from, as they stood when it was issued. */
    public List<Line> lines(UUID tenantId, UUID id) {
        return jdbc.query("""
                select e->>'docNo' as doc_no, e->>'dueDate' as due_date, e->>'openAmount' as open_amount,
                       (e->>'daysOverdue')::bigint as days, e->>'interest' as interest
                  from party_adjustment a, jsonb_array_elements(a.lines->'lines') with ordinality as t(e, n)
                 where a.tenant_id = :t and a.id = :id order by n""", new MapSqlParameterSource("t", tenantId).addValue("id", id),
                (rs, n) -> new Line(rs.getString("doc_no"), LocalDate.parse(rs.getString("due_date")),
                        rs.getString("open_amount"), rs.getLong("days"), rs.getString("interest")));
    }

    public void insert(UUID tenantId, NewRow r, UUID userId, Instant now) {
        jdbc.update("""
                insert into party_adjustment (id, tenant_id, branch_id, fy_id, kind, doc_no, doc_date, customer_id, supplier_id,
                    amount, interest_as_of, interest_pct, interest_basis, lines, narration, idempotency_key, request_hash,
                    created_at, created_by, updated_at, updated_by)
                values (:id, :t, :branch, :fy, :kind, :docNo, :date, :cust, :sup, :amount, :asOf, :pct, :basis,
                    cast(:lines as jsonb), :narr, :key, :hash, :now, :by, :now, :by)""",
                new MapSqlParameterSource("t", tenantId).addValue("id", r.id()).addValue("branch", r.branchId())
                        .addValue("fy", r.fyId()).addValue("kind", r.kind()).addValue("docNo", r.docNo())
                        .addValue("date", Date.valueOf(r.docDate())).addValue("cust", r.customerId())
                        .addValue("sup", r.supplierId(), Types.OTHER).addValue("amount", r.amount())
                        .addValue("asOf", r.interestAsOf() == null ? null : Date.valueOf(r.interestAsOf()), Types.DATE)
                        .addValue("pct", r.interestPct(), Types.NUMERIC).addValue("basis", r.interestBasis(), Types.VARCHAR)
                        .addValue("lines", r.linesJson(), Types.VARCHAR).addValue("narr", r.narration(), Types.VARCHAR)
                        .addValue("key", r.idempotencyKey(), Types.VARCHAR).addValue("hash", r.requestHash(), Types.VARCHAR)
                        .addValue("now", Timestamp.from(now)).addValue("by", userId));
    }

    public void markReversed(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("""
                update party_adjustment set status = 'REVERSED', reversed_at = :now, reversed_by = :by, reversal_reason = :why,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id""", new MapSqlParameterSource("t", tenantId).addValue("id", id)
                .addValue("why", reason).addValue("now", Timestamp.from(now)).addValue("by", userId));
    }

    /** What posted (not reversed) documents of a kind already took from a customer's balance. */
    public BigDecimal postedTotal(UUID tenantId, UUID customerId, String kind) {
        return jdbc.queryForObject("""
                select coalesce(sum(amount), 0) from party_adjustment
                 where tenant_id = :t and customer_id = :c and kind = :k and status = 'POSTED'""",
                new MapSqlParameterSource("t", tenantId).addValue("c", customerId).addValue("k", kind), BigDecimal.class);
    }

    public record PostedRow(UUID id, String kind, String docNo, LocalDate docDate, UUID branchId, String branchName,
            BigDecimal amount) {
    }

    /** Posted documents where the party is the customer ({@code asCustomer}) or the supplier side of a contra. */
    public List<PostedRow> posted(UUID tenantId, UUID partyId, boolean asCustomer) {
        return jdbc.query("select a.id, a.kind, a.doc_no, a.doc_date, a.branch_id, b.name as branch_name, a.amount "
                + "from party_adjustment a join branch b on b.id = a.branch_id and b.tenant_id = a.tenant_id "
                + "where a.tenant_id = :t and a.status = 'POSTED' and a." + (asCustomer ? "customer_id" : "supplier_id")
                + " = :p order by a.doc_date, a.id", new MapSqlParameterSource("t", tenantId).addValue("p", partyId),
                (rs, n) -> new PostedRow(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("doc_no"),
                        rs.getObject("doc_date", LocalDate.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("branch_name"), rs.getBigDecimal("amount")));
    }

    /** Posted documents of many customers (id plus the row), oldest first. */
    public List<java.util.Map.Entry<UUID, PostedRow>> postedOfCustomers(UUID tenantId, java.util.Collection<UUID> customerIds) {
        if (customerIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("select a.customer_id, a.id, a.kind, a.doc_no, a.doc_date, a.branch_id, b.name as branch_name, a.amount "
                + "from party_adjustment a join branch b on b.id = a.branch_id and b.tenant_id = a.tenant_id "
                + "where a.tenant_id = :t and a.status = 'POSTED' and a.customer_id in (:ids) order by a.doc_date, a.id",
                new MapSqlParameterSource("t", tenantId).addValue("ids", customerIds),
                (rs, n) -> java.util.Map.entry(rs.getObject("customer_id", UUID.class), new PostedRow(rs.getObject("id", UUID.class),
                        rs.getString("kind"), rs.getString("doc_no"), rs.getObject("doc_date", LocalDate.class),
                        rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getBigDecimal("amount"))));
    }
}
