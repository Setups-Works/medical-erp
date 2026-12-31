package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.util.Collection;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.api.PrescriptionGate;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionRepository;
import com.setupsworks.marunthagam.modules.sales.api.PrescriptionCheck;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class SalePrescriptionCheck implements PrescriptionCheck {

    private final PrescriptionGate gate;
    private final PrescriptionRepository prescriptions;
    private final AuditRecorder audit;
    private final Clock clock;

    SalePrescriptionCheck(PrescriptionGate gate, PrescriptionRepository prescriptions, AuditRecorder audit, Clock clock) {
        this.gate = gate;
        this.prescriptions = prescriptions;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public void enforce(UUID branchId, Collection<UUID> itemIds, UUID prescriptionId) {
        gate.enforce(branchId, itemIds, prescriptionId, null);
    }

    /** No screen permission: the person is posting a bill, and may not open prescriptions. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void attach(UUID prescriptionId, UUID invoiceId, String docNo) {
        UUID tenantId = TenantContext.requireTenantId();
        prescriptions.findForUpdate(tenantId, prescriptionId).filter(p -> !p.isLinked()).ifPresent(p -> {
            p.link(invoiceId, docNo, TenantContext.userId().orElseThrow(), clock.instant());
            prescriptions.flush();
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRESCRIPTION, prescriptionId,
                    "Linked a prescription to a sale"));
        });
    }
}
