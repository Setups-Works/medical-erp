package com.setupsworks.marunthagam.modules.payment.repository;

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

/** Cheque bounces (ACC-14): written once, never changed (a trigger too). Plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. */
@Repository
public class ChequeBounceStore {

    public record Bounce(UUID id, UUID branchId, UUID receiptId, UUID customerId, LocalDate bouncedOn, String reasonCode,
            String note, BigDecimal charge, Instant createdAt) {
    }

    public record Reason(String code, String label) {
    }

    private static final String COLUMNS = "select id, branch_id, receipt_id, customer_id, bounced_on, reason_code, note, charge, created_at from cheque_bounce ";

    private final NamedParameterJdbcTemplate jdbc;

    ChequeBounceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Bounce row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Bounce(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                rs.getObject(4, UUID.class), rs.getObject(5, LocalDate.class), rs.getString(6), rs.getString(7),
                rs.getBigDecimal(8), rs.getTimestamp(9).toInstant());
    }

    public List<Reason> reasons() {
        return jdbc.query("select code, label from lookup_option where list_code = 'cheque_bounce_reason' and active order by sort_order",
                new MapSqlParameterSource(), (rs, n) -> new Reason(rs.getString(1), rs.getString(2)));
    }

    public Optional<Bounce> findByReceipt(UUID tenantId, UUID receiptId) {
        return jdbc.query(COLUMNS + "where tenant_id = :tenantId and receipt_id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", receiptId), ChequeBounceStore::row).stream().findFirst();
    }

    /** Newest first; a customer id narrows it. */
    public List<Bounce> list(UUID tenantId, UUID customerId, int limit) {
        return jdbc.query(COLUMNS + "where tenant_id = :tenantId and (cast(:customer as uuid) is null or customer_id = :customer) order by bounced_on desc, id desc limit :limit",
                new MapSqlParameterSource("tenantId", tenantId).addValue("customer", customerId, Types.OTHER).addValue("limit", limit),
                ChequeBounceStore::row);
    }

    public int countFor(UUID tenantId, UUID customerId) {
        Integer n = jdbc.queryForObject("select count(*) from cheque_bounce where tenant_id = :tenantId and customer_id = :customer",
                new MapSqlParameterSource("tenantId", tenantId).addValue("customer", customerId), Integer.class);
        return n == null ? 0 : n;
    }

    public void insert(UUID tenantId, Bounce b, UUID userId, Instant now) {
        jdbc.update("""
                insert into cheque_bounce (id, tenant_id, branch_id, receipt_id, customer_id, bounced_on, reason_code, note, charge,
                                           created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branch, :receipt, :customer, :on, :reason, :note, :charge, :now, :by, :now, :by)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", b.id()).addValue("branch", b.branchId())
                        .addValue("receipt", b.receiptId()).addValue("customer", b.customerId())
                        .addValue("on", Date.valueOf(b.bouncedOn())).addValue("reason", b.reasonCode())
                        .addValue("note", b.note(), Types.VARCHAR).addValue("charge", b.charge())
                        .addValue("now", Timestamp.from(now)).addValue("by", userId));
    }
}
