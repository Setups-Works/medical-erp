package com.setupsworks.marunthagam.modules.inventory.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.StockIssues;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.Posting;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class StockIssueService implements StockIssues {
    private final StockLedger ledger;
    private final Clock clock;
    private final AuditRecorder audit;
    private final SaleBatchGuard guard;

    StockIssueService(StockLedger ledger, Clock clock, AuditRecorder audit, SaleBatchGuard guard) {
        this.ledger = ledger;
        this.clock = clock;
        this.audit = audit;
        this.guard = guard;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void issue(UUID tenantId, UUID branchId, UUID invoiceId, List<IssueLine> lines, UUID userId) {
        guard.check(tenantId, branchId, lines.stream().map(IssueLine::batchId).distinct().toList(), true);
        Posting p = new Posting(tenantId, branchId, "SALE", "SALES_INVOICE", invoiceId, userId, clock.instant());
        for (IssueLine line : lines) {
            if (!ledger.take(p, line.batchId(), line.qty(), line.lineId())) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_INSUFFICIENT_STOCK",
                        "Not enough stock is available for this batch.");
            }
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BATCH, line.batchId(),
                    "Issued stock for sales invoice " + invoiceId));
        }
    }
}
