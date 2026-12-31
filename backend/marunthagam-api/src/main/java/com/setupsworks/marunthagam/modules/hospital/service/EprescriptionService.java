package com.setupsworks.marunthagam.modules.hospital.service;

import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.notFound;
import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.rule;
import static com.setupsworks.marunthagam.modules.hospital.service.HospitalContext.trim;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.hospital.domain.FhirPrescription;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore;
import com.setupsworks.marunthagam.modules.hospital.repository.HospitalStore.Prescription;
import com.setupsworks.marunthagam.modules.sales.api.AdmissionBills;
import com.setupsworks.marunthagam.security.PermissionChecker;

import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.JsonNode;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Prescriptions sent in by clinic software, a hospital system or the business's ABDM integrator (INT-07, INT-08). They
 * are a work list: the counter bills them as usual, with the same checks, and marks them done with the bill number.
 */
@Service
public class EprescriptionService {

    static final String VIEW = "hospital.rx.view";
    static final String MANAGE = "hospital.rx.manage";

    public record Medicine(String name, BigDecimal quantity, String instructions) {
    }

    public record Content(String patientName, Integer age, String gender, String mobile, String abhaNumber, String doctorName,
            String doctorRegistration, LocalDate issuedOn, List<Medicine> medicines) {
    }

    @Schema(name = "Eprescription")
    public record View(UUID id, String source, String externalRef, String status, Instant receivedAt, String patientName, Integer age, String gender,
            String mobile, String abhaNumber, String doctorName, String doctorRegistration, LocalDate issuedOn, List<Medicine> medicines,
            String invoiceNo, String rejectReason) {
    }

    @Schema(name = "Eprescriptions")
    public record Page(List<View> items, int page, int size, long totalItems, int totalPages, boolean canManage) {
    }

    /** {@code repeated}: this reference had arrived before; nothing was added. */
    @Schema(name = "EprescriptionReceipt")
    public record Receipt(UUID id, String status, boolean repeated) {
    }

    private final HospitalStore store;
    private final HospitalContext ctx;
    private final AdmissionBills bills;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    EprescriptionService(HospitalStore store, HospitalContext ctx, AdmissionBills bills, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.ctx = ctx;
        this.bills = bills;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public Receipt receive(String source, String externalRef, Content content) {
        permissions.require(MANAGE);
        Prescription existing = store.prescriptionByRef(ctx.tenant(), source, externalRef).orElse(null);
        if (existing != null) {
            return new Receipt(existing.id(), existing.status(), true);
        }
        UUID id = Uuids.v7();
        store.insertPrescription(ctx.tenant(), id, source, externalRef, ctx.seal(id, content), content.medicines().size(), ctx.me(), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.EPRESCRIPTION, id, "Prescription received from " + source));
        return new Receipt(id, "NEW", false);
    }

    @Transactional
    public Receipt receiveFhir(JsonNode bundle) {
        permissions.require(MANAGE);
        FhirPrescription.Parsed p;
        try {
            p = FhirPrescription.read(bundle);
        } catch (IllegalArgumentException e) {
            throw rule("EPRESCRIPTION_BUNDLE", e.getMessage());
        }
        String abha = p.abhaNumber() == null ? null : p.abhaNumber().replaceAll("[ -]", "");
        if (abha != null && !abha.matches("\\d{14}")) {
            abha = null;
        }
        if (p.reference().length() > 80 || p.lines().size() > 100) {
            throw rule("EPRESCRIPTION_BUNDLE", "The bundle is too large.");
        }
        return receive("ABDM", p.reference(), new Content(cut(p.patientName(), 120), null, cut(p.gender(), 20), cut(p.mobile(), 20), abha, cut(p.doctorName(), 120),
                cut(p.doctorRegistration(), 40), p.issuedOn(), p.lines().stream().map(l -> new Medicine(cut(l.name(), 200), l.quantity(), cut(l.instructions(), 300))).toList()));
    }

    @Transactional(readOnly = true)
    public Page list(String status, int page, int size) {
        permissions.require(VIEW);
        var found = store.prescriptions(ctx.tenant(), status, page * size, size);
        return new Page(found.items().stream().map(this::view).toList(), page, size, found.total(), (int) Math.ceil(found.total() / (double) size), permissions.has(MANAGE));
    }

    @Transactional
    public View dispensed(UUID id, UUID branchId, String billNo) {
        permissions.require(MANAGE);
        Prescription p = waiting(id);
        var bill = (ctx.branches().contains(branchId) ? bills.findByNumber(ctx.tenant(), branchId, billNo.strip()) : java.util.Optional.<AdmissionBills.BillFacts>empty())
                .filter(b -> "POSTED".equals(b.status()))
                .orElseThrow(() -> rule("EPRESCRIPTION_BILL", "No posted bill with that number at this branch.").setProperty("field", "billNo"));
        finish(p, "DISPENSED", bill.id(), bill.docNo(), null);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.EPRESCRIPTION, id, "Dispensed on bill " + bill.docNo()));
        return view(store.prescription(ctx.tenant(), id).orElseThrow());
    }

    @Transactional
    public View reject(UUID id, String reason) {
        permissions.require(MANAGE);
        Prescription p = waiting(id);
        finish(p, "REJECTED", null, null, trim(reason));
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.EPRESCRIPTION, id, "Prescription turned down"));
        return view(store.prescription(ctx.tenant(), id).orElseThrow());
    }

    private Prescription waiting(UUID id) {
        Prescription p = store.prescription(ctx.tenant(), id).orElseThrow(() -> notFound("prescription"));
        if (!"NEW".equals(p.status())) {
            throw rule("EPRESCRIPTION_DONE", "This prescription was already dealt with.");
        }
        return p;
    }

    private void finish(Prescription p, String status, UUID invoiceId, String invoiceNo, String reason) {
        if (!store.finishPrescription(ctx.tenant(), p.id(), status, invoiceId, invoiceNo, reason, ctx.me(), clock.instant())) {
            throw HospitalContext.changed();
        }
    }

    private View view(Prescription p) {
        Content c = ctx.open(p.id(), p.payload(), Content.class);
        return new View(p.id(), p.source(), p.externalRef(), p.status(), p.receivedAt(), c.patientName(), c.age(), c.gender(), c.mobile(), c.abhaNumber(),
                c.doctorName(), c.doctorRegistration(), c.issuedOn(), c.medicines(), p.invoiceNo(), p.rejectReason());
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
