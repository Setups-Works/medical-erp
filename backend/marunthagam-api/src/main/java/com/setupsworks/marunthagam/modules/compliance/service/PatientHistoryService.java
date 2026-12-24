package com.setupsworks.marunthagam.modules.compliance.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccessPurpose;
import com.setupsworks.marunthagam.modules.compliance.repository.CustomerHealthStore;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionStore;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.sales.api.CustomerPurchases;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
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

    @Schema(name = "PatientHistoryMedicine")
    public record Medicine(String drugName, BigDecimal quantity) {
    }

    @Schema(name = "PatientHistoryItem")
    public record Item(UUID id, LocalDate rxDate, String schedule, String rxNumber, UUID branchId, String invoiceNumber, String doctorName, List<Medicine> medicines) {
    }

    @Schema(name = "PatientHistory")
    public record History(boolean consentRecorded, Instant consentAt, String consentVersion, String customerName, List<Item> items, int page, int size, long totalItems, int totalPages) {
    }

    private final PrescriptionStore prescriptions;
    private final CustomerHealthStore health;
    private final CustomerLookup customers;
    private final CustomerPurchases purchases;
    private final BranchAccess branchAccess;
    private final BranchDirectory branchDirectory;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    PatientHistoryService(PrescriptionStore prescriptions, CustomerHealthStore health, CustomerLookup customers, CustomerPurchases purchases, BranchAccess branchAccess, BranchDirectory branchDirectory,
            Properties properties, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.prescriptions = prescriptions;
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
    public History history(UUID customerId, String purposeText, Integer page, Integer size) {
        permissions.require(CustomerHealthService.READ);
        permissions.require(PrescriptionService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        String purpose = purpose(purposeText);
        if (!customers.isRetail(tenantId, customerId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_CUSTOMER_NOT_FOUND", "This retail customer doesn't exist.");
        }
        var ref = customers.find(tenantId, customerId).orElseThrow();
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        var consent = health.find(tenantId, customerId).filter(r -> r.consentAt() != null);
        if (consent.isEmpty() || ref.merged()) {
            return new History(consent.isPresent(), consent.map(CustomerHealthStore.Row::consentAt).orElse(null), consent.map(CustomerHealthStore.Row::consentVersion).orElse(null), ref.name(), List.of(), pg, sz, 0, 0);
        }
        List<UUID> tenantBranches = branchDirectory.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        List<UUID> usable = branchAccess.usable(tenantId, actor, tenantBranches).stream().filter(tenantBranches::contains).toList();
        List<UUID> invoices = usable.isEmpty() ? List.of() : purchases.invoiceIds(tenantId, customerId, usable);
        long total = invoices.isEmpty() ? 0 : prescriptions.countLinked(tenantId, invoices, usable);
        long offset = (long) pg * sz;
        List<PrescriptionStore.LinkedRow> rows = offset >= total ? List.of() : prescriptions.pageLinked(tenantId, invoices, usable, (int) offset, sz);
        Instant now = clock.instant();
        for (PrescriptionStore.LinkedRow r : rows) {
            prescriptions.logAccess(tenantId, r.id(), actor, purpose, now);
            audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PRESCRIPTION_ACCESS, r.id(), "Opened a patient's prescription history for a recorded purpose").after(Map.of("purpose", purpose)));
        }
        List<Item> items = rows.stream().map(r -> new Item(r.id(), r.rxDate(), r.schedule(), r.rxNumber(), r.branchId(), r.invoiceNumber(), r.doctorName(),
                prescriptions.lines(tenantId, r.id()).stream().map(l -> new Medicine(l.drugName(), l.quantity())).toList())).toList();
        return new History(true, consent.get().consentAt(), consent.get().consentVersion(), ref.name(), items, pg, sz, total, (int) ((total + sz - 1) / sz));
    }

    private static String purpose(String value) {
        try {
            return PrescriptionAccessPurpose.valueOf(value == null ? "" : value.trim().toUpperCase(Locale.ROOT)).name();
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_ACCESS_PURPOSE_INVALID", "Choose a purpose for viewing restricted prescription data.");
        }
    }
}
