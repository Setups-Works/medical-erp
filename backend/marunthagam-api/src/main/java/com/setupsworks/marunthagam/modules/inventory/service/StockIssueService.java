package com.setupsworks.marunthagam.modules.inventory.service;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.StockIssues;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class StockIssueService implements StockIssues {
    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;
    private final AuditRecorder audit;
    private final SaleBatchGuard guard;

    StockIssueService(NamedParameterJdbcTemplate jdbc, Clock clock, AuditRecorder audit, SaleBatchGuard guard) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.audit = audit;
        this.guard = guard;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void issue(UUID tenantId, UUID branchId, UUID invoiceId, List<IssueLine> lines, UUID userId) {
        guard.check(tenantId, branchId, lines.stream().map(IssueLine::batchId).distinct().toList(), true);
        Timestamp now = Timestamp.from(clock.instant());
        for (IssueLine line : lines) {
            MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId)
                    .addValue("branchId", branchId).addValue("batchId", line.batchId())
                    .addValue("qty", line.qty()).addValue("now", now).addValue("by", userId, Types.OTHER)
                    .addValue("invoice", invoiceId).addValue("line", line.lineId())
                    .addValue("movement", Uuids.v7()).addValue("change", line.qty().negate());
            int changed = jdbc.update("""
                    update stock_balance set qty = qty - :qty, updated_at = :now, updated_by = :by,
                           version = version + 1
                     where tenant_id = :tenantId and branch_id = :branchId
                       and batch_id = :batchId and qty >= :qty""", p);
            if (changed != 1) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_INSUFFICIENT_STOCK",
                        "Not enough stock is available for this batch.");
            }
            jdbc.update("""
                    insert into inventory_movement (
                        id, tenant_id, branch_id, batch_id, qty_change, movement_type,
                        source_type, source_id, source_line_id, occurred_at, created_at, created_by
                    ) values (
                        :movement, :tenantId, :branchId, :batchId, :change, 'SALE',
                        'SALES_INVOICE', :invoice, :line, :now, :now, :by
                    )""", p);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BATCH, line.batchId(),
                    "Issued stock for sales invoice " + invoiceId));
        }
    }
}
