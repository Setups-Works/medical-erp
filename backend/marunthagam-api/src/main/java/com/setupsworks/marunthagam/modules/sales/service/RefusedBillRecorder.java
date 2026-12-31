package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.RefusedBill;
import com.setupsworks.marunthagam.modules.sales.domain.SaleBranch;
import com.setupsworks.marunthagam.modules.sales.repository.RefusedBillRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SaleBranchRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps a note of a counter bill refused for want of stock (RPT-18). Called after the billing transaction has rolled
 * back, so it has its own transaction. A branch that is not the tenant's own is left out.
 */
@Service
public class RefusedBillRecorder {

    private final RefusedBillRepository refused;
    private final SaleBranchRepository branches;
    private final AuditRecorder audit;
    private final Clock clock;

    RefusedBillRecorder(RefusedBillRepository refused, SaleBranchRepository branches, AuditRecorder audit, Clock clock) {
        this.refused = refused;
        this.branches = branches;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public void record(UUID branchId, String reasonCode, String message) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID own = branchId == null ? null : branches.findByTenantIdAndId(tenantId, branchId).map(SaleBranch::getId).orElse(null);
        String text = message.length() > 300 ? message.substring(0, 300) : message;
        UUID id = refused.saveAndFlush(new RefusedBill(tenantId, own, reasonCode, text, TenantContext.userId().orElse(null), clock.instant())).getId();
        audit.record(AuditEvent.of(AuditAction.REJECT, AuditEntity.SALES_INVOICE, id, "Refused a bill: not enough stock"));
    }
}
