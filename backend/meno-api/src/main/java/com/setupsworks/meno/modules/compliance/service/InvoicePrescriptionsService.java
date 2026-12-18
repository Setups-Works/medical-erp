package com.setupsworks.meno.modules.compliance.service;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.compliance.api.InvoicePrescriptions;
import com.setupsworks.meno.modules.compliance.domain.PrescriptionAccessPurpose;
import com.setupsworks.meno.modules.compliance.repository.PrescriptionStore;
import com.setupsworks.meno.modules.identity.api.BranchAccess;
import com.setupsworks.meno.modules.tenancy.api.BranchDirectory;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link InvoicePrescriptions}: the customer history's prescription section. Same rules as the prescription list
 * ({@link PrescriptionService#list}): view permission, a closed purpose, the viewer's own branches, one immutable
 * access event and one audit entry (purpose only) per prescription shown. Never reads or decrypts a patient field.
 * The doctor counts cover every matching prescription, so they are the only thing read about prescriptions that are
 * not on the page, and they carry no patient data. Must run in a writable transaction (it appends access events).
 */
@Service
class InvoicePrescriptionsService implements InvoicePrescriptions {

    private final PrescriptionStore store;
    private final BranchAccess branchAccess;
    private final BranchDirectory branchDirectory;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    InvoicePrescriptionsService(PrescriptionStore store, BranchAccess branchAccess, BranchDirectory branchDirectory,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.branchAccess = branchAccess;
        this.branchDirectory = branchDirectory;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public boolean mayView() {
        return permissions.has(PrescriptionService.VIEW);
    }

    @Override
    @Transactional
    public Result forInvoices(UUID tenantId, Collection<UUID> invoiceIds, String purpose, int offset, int limit) {
        permissions.require(PrescriptionService.VIEW);
        String reason = accessPurpose(purpose);
        UUID actor = TenantContext.userId().orElseThrow();
        List<UUID> tenantBranchIds = branchDirectory.branches(tenantId).stream()
                .map(BranchDirectory.BranchSummary::id).toList();
        List<UUID> usable = branchAccess.usable(tenantId, actor, tenantBranchIds).stream()
                .filter(tenantBranchIds::contains).toList();
        if (usable.isEmpty() || invoiceIds.isEmpty()) {
            return new Result(List.of(), 0, List.of(), 0);
        }
        long total = store.countLinked(tenantId, invoiceIds, usable);
        List<PrescriptionStore.LinkedRow> rows = offset >= total ? List.of()
                : store.pageLinked(tenantId, invoiceIds, usable, offset, limit);
        for (PrescriptionStore.LinkedRow r : rows) {
            store.logAccess(tenantId, r.id(), actor, reason, clock.instant());
            audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PRESCRIPTION_ACCESS, r.id(),
                    "Listed prescription metadata for a recorded purpose").after(Map.of("purpose", reason)));
        }
        List<DoctorCount> doctors = store.doctorTallies(tenantId, invoiceIds, usable).stream()
                .map(t -> new DoctorCount(t.doctorId(), t.doctorName(), t.prescriptions())).toList();
        long named = doctors.stream().mapToLong(DoctorCount::prescriptions).sum();
        List<Item> items = rows.stream().map(r -> new Item(r.id(), r.rxDate(), r.schedule(), r.rxNumber(), r.branchId(),
                r.invoiceId(), r.invoiceNumber(), r.doctorId(), r.doctorName())).toList();
        return new Result(items, total, doctors, total - named);
    }

    private static String accessPurpose(String value) {
        try {
            return PrescriptionAccessPurpose.valueOf(value == null ? "" : value.trim().toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException e) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "COMPLIANCE_ACCESS_PURPOSE_INVALID",
                    "Choose a purpose for viewing restricted prescription data.");
        }
    }
}
