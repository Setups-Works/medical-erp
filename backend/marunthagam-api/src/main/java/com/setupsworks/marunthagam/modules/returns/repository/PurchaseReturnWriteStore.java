package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Writes of draft purchase returns. Reads are in {@link PurchaseReturnStore}. */
@Repository
public class PurchaseReturnWriteStore {

    public record NewReturn(UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate docDate, UUID supplierId,
            String reason, String notes, BigDecimal total, boolean fromDamaged, UUID idempotencyKey, UUID userId, Instant now) {
    }

    public record NewLine(UUID itemId, UUID batchId, BigDecimal qty, BigDecimal rate, BigDecimal amount) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PurchaseReturnWriteStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UUID> idByIdempotencyKey(UUID tenantId, UUID key) {
        return jdbc.queryForList("select id from purchase_return where tenant_id = :tenantId and idempotency_key = :key",
                new MapSqlParameterSource("tenantId", tenantId).addValue("key", key), UUID.class).stream().findFirst();
    }

    /** Locks the row until the transaction ends; false when the tenant has no such return. */
    public boolean lock(UUID tenantId, UUID id) {
        return !jdbc.queryForList("select id from purchase_return where tenant_id = :tenantId and id = :id for update",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), UUID.class).isEmpty();
    }

    /** A draft: no GST worked out, so the grand total is the taxable total. */
    public UUID insert(NewReturn r, List<NewLine> lines) {
        UUID id = Uuids.v7();
        Timestamp now = Timestamp.from(r.now());
        jdbc.update("""
                insert into purchase_return (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, reason, notes,
                       status, taxable_total, grand_total, from_damaged, idempotency_key, created_at, created_by, updated_at,
                       updated_by)
                values (:id, :tenantId, :branchId, :fyId, :docNo, :docDate, :partyId, :reason, :notes, 'DRAFT',
                        :total, :total, :fromDamaged, :key, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", r.tenantId())
                        .addValue("branchId", r.branchId()).addValue("fyId", r.fyId()).addValue("docNo", r.docNo())
                        .addValue("docDate", r.docDate()).addValue("partyId", r.supplierId())
                        .addValue("reason", r.reason()).addValue("notes", r.notes()).addValue("total", r.total())
                        .addValue("fromDamaged", r.fromDamaged()).addValue("key", r.idempotencyKey()).addValue("userId", r.userId()).addValue("now", now));
        int lineNo = 1;
        for (NewLine l : lines) {
            jdbc.update("""
                    insert into purchase_return_line (id, tenant_id, branch_id, return_id, line_no, item_id, batch_id,
                           qty, rate, taxable, gst_rate, line_total, created_at, created_by, updated_at, updated_by)
                    values (:id, :tenantId, :branchId, :returnId, :lineNo, :itemId, :batchId, :qty, :rate, :amount, 0,
                            :amount, :now, :userId, :now, :userId)""",
                    new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", r.tenantId())
                            .addValue("branchId", r.branchId()).addValue("returnId", id).addValue("lineNo", lineNo++)
                            .addValue("itemId", l.itemId()).addValue("batchId", l.batchId()).addValue("qty", l.qty())
                            .addValue("rate", l.rate()).addValue("amount", l.amount()).addValue("userId", r.userId())
                            .addValue("now", now));
        }
        return id;
    }

    public void cancel(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("""
                update purchase_return set status = 'CANCELLED', cancelled_at = :now, cancel_reason = :reason,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id and status = 'DRAFT'""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("reason", reason)
                        .addValue("userId", userId).addValue("now", Timestamp.from(now)));
    }
}
