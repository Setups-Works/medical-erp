package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.api.InvoicePrescriptions;
import com.setupsworks.marunthagam.modules.compliance.domain.Prescription;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccess;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccessPurpose;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionAccessRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionSpecifications;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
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

    private final PrescriptionRepository prescriptions;
    private final PrescriptionAccessRepository accesses;
    private final BranchAccess branchAccess;
    private final BranchDirectory branchDirectory;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    InvoicePrescriptionsService(PrescriptionRepository prescriptions, PrescriptionAccessRepository accesses,
            BranchAccess branchAccess, BranchDirectory branchDirectory, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.prescriptions = prescriptions;
        this.accesses = accesses;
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
        // The caller asks for whole pages, so the offset is always a multiple of the limit.
        Page<Prescription> found = prescriptions.findAll(PrescriptionSpecifications.linkedTo(tenantId, invoiceIds, usable),
                Paging.at(offset / limit, limit));
        for (Prescription p : found) {
            accesses.save(new PrescriptionAccess(tenantId, p.getId(), actor, reason, clock.instant()));
            audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PRESCRIPTION_ACCESS, p.getId(),
                    "Listed prescription metadata for a recorded purpose").after(Map.of("purpose", reason)));
        }
        List<DoctorCount> doctors = prescriptions.doctorTallies(tenantId, invoiceIds, usable).stream()
                .map(t -> new DoctorCount(t.getDoctorId(), t.getDoctorName(), t.getPrescriptions())).toList();
        long named = doctors.stream().mapToLong(DoctorCount::prescriptions).sum();
        List<Item> items = found.stream().map(p -> new Item(p.getId(), p.getRxDate(), p.getScheduleCode(), p.getRxNumber(),
                p.getBranchId(), p.getInvoiceId(), p.getInvoiceNumber(), p.getDoctorId(), p.getDoctorName())).toList();
        return new Result(items, found.getTotalElements(), doctors, found.getTotalElements() - named);
    }

    private static String accessPurpose(String value) {
        try {
            return PrescriptionAccessPurpose.valueOf(value == null ? "" : value.trim().toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_ACCESS_PURPOSE_INVALID",
                    "Choose a purpose for viewing restricted prescription data.");
        }
    }
}
