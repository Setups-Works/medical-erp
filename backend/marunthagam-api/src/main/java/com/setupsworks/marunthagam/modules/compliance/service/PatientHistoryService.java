package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.domain.CustomerHealth;
import com.setupsworks.marunthagam.modules.compliance.domain.Prescription;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccess;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccessPurpose;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionLine;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PatientHistoryItemResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PatientHistoryMedicineResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PatientHistoryResponse;
import com.setupsworks.marunthagam.modules.compliance.mapper.PatientHistoryMapper;
import com.setupsworks.marunthagam.modules.compliance.repository.CustomerHealthRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionAccessRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionLineRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionSpecifications;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.sales.api.CustomerPurchases;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Patient prescription history (CMP-08, /compliance/patients/detail?id=): the prescriptions of a retail customer's posted bills (a prescription belongs to a customer only through
 * the sale it was linked to), shown ONLY while the customer's consent to keep health details is on record (DPDP s.6; withdrawing it erases the profile, so the history closes again),
 * for a recorded purpose, limited to the viewer's own branches. Minimum data: number, date, schedule, prescriber, bill number and the medicines with quantities; never the patient's
 * name, address, batches, manufacturers or the scanned files. Needs compliance.patient.read and compliance.prescription.view. Every prescription shown gets one immutable access event
 * and one audit entry (purpose only), like the prescription list. Page sizes are configuration ({@code meno.compliance.patient-history}).
 */
@Service
public class PatientHistoryService {

    @ConfigurationProperties("meno.compliance.patient-history")
    public record Properties(@DefaultValue("20") int pageSize, @DefaultValue("50") int maxPageSize) {
    }

    private final PrescriptionRepository prescriptions;
    private final PrescriptionLineRepository lines;
    private final PrescriptionAccessRepository accesses;
    private final CustomerHealthRepository health;
    private final PatientHistoryMapper mapper;
    private final CustomerLookup customers;
    private final CustomerPurchases purchases;
    private final BranchAccess branchAccess;
    private final BranchDirectory branchDirectory;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    PatientHistoryService(PrescriptionRepository prescriptions, PrescriptionLineRepository lines, PrescriptionAccessRepository accesses,
            CustomerHealthRepository health, PatientHistoryMapper mapper, CustomerLookup customers, CustomerPurchases purchases, BranchAccess branchAccess, BranchDirectory branchDirectory,
            Properties properties, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.prescriptions = prescriptions;
        this.lines = lines;
        this.accesses = accesses;
        this.mapper = mapper;
        this.health = health;
        this.customers = customers;
        this.purchases = purchases;
        this.branchAccess = branchAccess;
        this.branchDirectory = branchDirectory;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** Appends access events, so it is writable; nothing is logged when there is no consent or nothing to show. */
    @Transactional
    public PatientHistoryResponse history(UUID customerId, String purposeText, Integer page, Integer size) {
        permissions.require(CustomerHealthService.READ);
        permissions.require(PrescriptionService.VIEW);
        permissions.require(PrescriptionService.VIEW); // the second of two: the controller asks for compliance.patient.read
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        String purpose = purpose(purposeText);
        if (!customers.isRetail(tenantId, customerId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_CUSTOMER_NOT_FOUND", "This retail customer doesn't exist.");
        }
        var ref = customers.find(tenantId, customerId).orElseThrow();
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        var consent = health.findByTenantIdAndPartyId(tenantId, customerId).filter(CustomerHealth::hasConsent);
        if (consent.isEmpty() || ref.merged()) {
            return new PatientHistoryResponse(consent.isPresent(), consent.map(CustomerHealth::getConsentAt).orElse(null), consent.map(CustomerHealth::getConsentVersion).orElse(null), ref.name(), List.of(), pg, sz, 0, 0);
        }
        List<UUID> tenantBranches = branchDirectory.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        List<UUID> usable = branchAccess.usable(tenantId, actor, tenantBranches).stream().filter(tenantBranches::contains).toList();
        List<UUID> invoices = usable.isEmpty() ? List.of() : purchases.invoiceIds(tenantId, customerId, usable);
        org.springframework.data.domain.Page<Prescription> found = invoices.isEmpty() ? org.springframework.data.domain.Page.empty()
                : prescriptions.findAll(PrescriptionSpecifications.linkedTo(tenantId, invoices, usable), Paging.at(pg, sz));
        long total = found.getTotalElements();
        Instant now = clock.instant();
        for (Prescription p : found) {
            accesses.save(new PrescriptionAccess(tenantId, p.getId(), actor, purpose, now));
            audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PRESCRIPTION_ACCESS, p.getId(), "Opened a patient's prescription history for a recorded purpose").after(Map.of("purpose", purpose)));
        }
        Map<UUID, List<PatientHistoryMedicineResponse>> medicines = found.isEmpty() ? Map.of()
                : lines.findByTenantIdAndPrescriptionIdInOrderByPrescriptionIdAscLineNoAsc(tenantId, found.map(Prescription::getId).getContent()).stream()
                        .collect(Collectors.groupingBy(PrescriptionLine::getPrescriptionId, Collectors.mapping(mapper::toMedicine, Collectors.toList())));
        List<PatientHistoryItemResponse> items = found.stream().map(p -> mapper.toItem(p, medicines.getOrDefault(p.getId(), List.of()))).toList();
        return new PatientHistoryResponse(true, consent.get().getConsentAt(), consent.get().getConsentVersion(), ref.name(), items, pg, sz, total, (int) ((total + sz - 1) / sz));
    }

    private static String purpose(String value) {
        try {
            return PrescriptionAccessPurpose.valueOf(value == null ? "" : value.trim().toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_ACCESS_PURPOSE_INVALID", "Choose a purpose for viewing restricted prescription data.");
        }
    }
}
