package com.setupsworks.marunthagam.modules.compliance.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditPeople;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.compliance.domain.Doctor;
import com.setupsworks.marunthagam.modules.compliance.domain.DoctorDetails;
import com.setupsworks.marunthagam.modules.compliance.domain.PatientVaultCipher;
import com.setupsworks.marunthagam.modules.compliance.domain.Prescription;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccess;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccessPurpose;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAttachment;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionLine;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionLinkRemoval;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionVaultPolicy;
import com.setupsworks.marunthagam.modules.compliance.domain.SealedText;
import com.setupsworks.marunthagam.modules.compliance.dto.request.PrescriptionCaptureRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.request.RegisterLineRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionBillingInvoiceResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionBillingResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionDetailResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionOptionsResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionPageResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionSummaryResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.UploadedAttachmentResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.VaultPolicyResponse;
import com.setupsworks.marunthagam.modules.compliance.mapper.PrescriptionMapper;
import com.setupsworks.marunthagam.modules.compliance.repository.DoctorRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionAccessRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionAttachmentRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionLineRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionLinkRemovalRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionSpecifications;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionVaultPolicyRepository;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.api.SalesInvoiceLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * List, capture and purpose-logged access to encrypted prescription data. The controller asks for the permission; the
 * branch, the purpose and the link rules are checked here.
 */
@Service
public class PrescriptionService {

    public static final String VIEW = "compliance.prescription.view";
    private static final String LINK = "compliance.prescription.link";
    private static final String UNLINK = "compliance.prescription.unlink";

    private static final int MIN_SEARCH = 2;
    private static final int MAX_ADDRESS = 300;
    private static final int MAX_LINES = 50;
    private static final BigDecimal MAX_QUANTITY = new BigDecimal("1000000");

    private final PrescriptionRepository prescriptions;
    private final PrescriptionLineRepository lines;
    private final PrescriptionAttachmentRepository attachments;
    private final PrescriptionAccessRepository accesses;
    private final PrescriptionLinkRemovalRepository removals;
    private final PrescriptionVaultPolicyRepository policies;
    private final PrescriptionMapper mapper;
    private final CatalogFacade catalog;
    private final DoctorRepository doctors;
    private final SalesInvoiceLookup invoices;
    private final BranchAccess branchAccess;
    private final BranchDirectory branchDirectory;
    private final PermissionChecker permissions;
    private final AuditPeople people;
    private final AuditRecorder audit;
    private final PatientVaultCipher cipher;
    private final Clock clock;
    private final long maxAttachmentBytes;

    PrescriptionService(PrescriptionRepository prescriptions, PrescriptionLineRepository lines,
            PrescriptionAttachmentRepository attachments, PrescriptionAccessRepository accesses,
            PrescriptionLinkRemovalRepository removals, PrescriptionVaultPolicyRepository policies,
            PrescriptionMapper mapper, CatalogFacade catalog, DoctorRepository doctors, SalesInvoiceLookup invoices,
            BranchAccess branchAccess, BranchDirectory branchDirectory, PermissionChecker permissions,
            AuditPeople people, AuditRecorder audit, PatientVaultCipher cipher, Clock clock,
            @Value("${meno.compliance.vault.max-file-bytes:5242880}") long maxAttachmentBytes) {
        this.prescriptions = prescriptions;
        this.lines = lines;
        this.attachments = attachments;
        this.accesses = accesses;
        this.removals = removals;
        this.policies = policies;
        this.mapper = mapper;
        this.catalog = catalog;
        this.doctors = doctors;
        this.invoices = invoices;
        this.branchAccess = branchAccess;
        this.branchDirectory = branchDirectory;
        this.permissions = permissions;
        this.people = people;
        this.audit = audit;
        this.cipher = cipher;
        this.clock = clock;
        this.maxAttachmentBytes = maxAttachmentBytes;
    }

    /** The result of a link call: the view plus whether anything changed (false = it was already linked to that sale). */
    public record Linked(PrescriptionBillingResponse view, boolean changed) {
    }

    public record AttachmentContent(String name, String contentType, byte[] bytes) {
    }

    // ------------------------------------------------------------------ list, options, detail

    @Transactional
    public PrescriptionPageResponse list(String q, String schedule, LocalDate from, LocalDate to, int page, int size,
            String purpose) {
        UUID tenantId = TenantContext.requireTenantId();
        String reason = accessPurpose(purpose);
        String search = normalize(q);
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " characters to search.");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_DATE_RANGE_INVALID",
                    "The start date must be on or before the end date.");
        }
        String scheduleCode = schedule == null || schedule.isBlank() ? null : normalizeCode(schedule);
        UUID actor = TenantContext.userId().orElseThrow();
        List<UUID> usable = usableBranchIds(tenantId, actor);
        if (usable.isEmpty()) {
            return new PrescriptionPageResponse(List.of(), page, size, 0, 0, legalHold(tenantId));
        }
        Page<Prescription> found = prescriptions.findAll(
                PrescriptionSpecifications.list(tenantId, usable, search, scheduleCode, from, to), Paging.at(page, size));
        Map<UUID, Long> files = found.isEmpty() ? Map.of()
                : attachments.tallies(tenantId, found.map(Prescription::getId).getContent()).stream().collect(
                        Collectors.toMap(PrescriptionAttachmentRepository.Tally::getPrescriptionId,
                                PrescriptionAttachmentRepository.Tally::getAttachments));
        for (Prescription p : found) {
            logAccess(p, actor, reason, "Listed prescription metadata for a recorded purpose", Map.of("purpose", reason));
        }
        return new PrescriptionPageResponse(
                found.stream().map(p -> mapper.toSummary(p, files.getOrDefault(p.getId(), 0L))).toList(), page, size,
                found.getTotalElements(), found.getTotalPages(), legalHold(tenantId));
    }

    @Transactional(readOnly = true)
    public PrescriptionOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> usable = Set.copyOf(usableBranchIds(tenantId, TenantContext.userId().orElse(null)));
        return new PrescriptionOptionsResponse(catalog.drugSchedules(),
                branchDirectory.branches(tenantId).stream().filter(b -> usable.contains(b.id())).toList(),
                Arrays.stream(PrescriptionAccessPurpose.values()).map(Enum::name).toList());
    }

    @Transactional
    public PrescriptionDetailResponse get(UUID id, String purpose) {
        UUID tenantId = TenantContext.requireTenantId();
        String reason = accessPurpose(purpose);
        UUID actor = TenantContext.userId().orElseThrow();
        Prescription p = find(tenantId, id, actor);
        logAccess(p, actor, reason, "Read prescription details for a recorded purpose", Map.of("purpose", reason));
        return mapper.toDetail(p, cipher.openText(tenantId, id, p.getPatientName()),
                cipher.openText(tenantId, id, p.getPatientAddress()),
                lines(p).stream().map(mapper::toLine).toList(),
                attachments.findFactsByTenantIdAndPrescriptionIdOrderByCreatedAtAscIdAsc(tenantId, id).stream()
                        .map(mapper::toAttachment).toList());
    }

    // ------------------------------------------------------------------ capture

    /**
     * Captures one prescription. Also used by the sale-posting recorder, so it asks for no permission itself (a billing
     * operator may post a sale without being allowed to type prescriptions by hand; the controller asks the person who does).
     */
    @Transactional
    public PrescriptionSummaryResponse capture(PrescriptionCaptureRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElse(null);
        if (!usableBranchIds(tenantId, actor).contains(r.branchId())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_BRANCH_UNAVAILABLE",
                    "Choose a branch you work at.");
        }
        String schedule = normalizeCode(r.schedule());
        CatalogFacade.ScheduleRetention retention = catalog.scheduleRetention(schedule).orElseThrow(() ->
                new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_SCHEDULE_NOT_FOUND",
                        "Choose a drug schedule from the configured list."));
        String name = patientName(r.patientName());
        String rxNumber = optionalText(r.rxNumber(), 80, "The prescription number must be 80 characters or fewer.");
        Prescription.Sale sale = sale(tenantId, r);
        Prescription.Prescriber prescriber = prescriber(tenantId, r.doctorId());
        String address = optionalText(r.patientAddress(), MAX_ADDRESS,
                "The patient address must be " + MAX_ADDRESS + " characters or fewer.");
        List<PrescriptionLine.Supply> supplies = supplies(r.lines());

        UUID id = Uuids.v7();
        Instant now = clock.instant();
        // Retention counts from the prescription date (today when none was typed). Deletion itself is SEC-17's job and
        // is not done here: this only records when the keep-until clock started, so the date is never "undetermined".
        LocalDate retentionStart = r.rxDate() != null ? r.rxDate() : LocalDate.ofInstant(now, clock.getZone());
        Prescription p = prescriptions.saveAndFlush(new Prescription(id, tenantId,
                new Prescription.Particulars(r.branchId(), schedule, rxNumber, r.rxDate(), retention.retentionYears(),
                        retention.source(), retentionStart),
                new Prescription.Patient(seal(tenantId, id, name), name.length(),
                        address == null ? null : seal(tenantId, id, address)),
                sale, prescriber, actor, now));
        List<PrescriptionLine> register = new ArrayList<>();
        for (PrescriptionLine.Supply supply : supplies) {
            register.add(new PrescriptionLine(tenantId, id, register.size() + 1, supply, actor, now));
        }
        lines.saveAllAndFlush(register);
        // Counts only: the address, drug and batch particulars belong to the register, not to the audit trail.
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PRESCRIPTION, id, "Captured a prescription record")
                .after(Map.of("schedule", schedule,
                        "retentionYears", retention.retentionYears() == null ? "not configured" : retention.retentionYears(),
                        "registerLines", register.size(), "addressRecorded", address != null)));
        return mapper.toSummary(p, 0);
    }

    /** The number is the sales module's own snapshot, never the typed text: the register must match the bill. */
    private Prescription.Sale sale(UUID tenantId, PrescriptionCaptureRequest r) {
        String typed = optionalText(r.invoiceNumber(), 40, "The invoice number must be 40 characters or fewer.");
        if (r.invoiceId() == null) {
            if (typed != null) {
                throw invalid("Choose the invoice, or leave the invoice number blank.");
            }
            return new Prescription.Sale(null, null);
        }
        SalesInvoiceLookup.InvoiceRef invoice = invoices.find(tenantId, r.invoiceId())
                .orElseThrow(PrescriptionService::invoiceNotFound);
        if (!invoice.branchId().equals(r.branchId())) {
            throw invoiceOfAnotherBranch();
        }
        return new Prescription.Sale(invoice.id(), invoice.docNo());
    }

    private Prescription.Prescriber prescriber(UUID tenantId, UUID doctorId) {
        if (doctorId == null) {
            return new Prescription.Prescriber(null, null);
        }
        DoctorDetails doctor = doctors.findByTenantIdAndId(tenantId, doctorId).map(Doctor::getDetails).orElseThrow(() ->
                new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_DOCTOR_NOT_FOUND",
                        "Choose a doctor from your doctor list."));
        if (!doctor.active()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_DOCTOR_INACTIVE",
                    "That doctor is inactive. Choose another doctor or make this one active first.");
        }
        return new Prescription.Prescriber(doctorId, doctor.name());
    }

    private SealedText seal(UUID tenantId, UUID id, String text) {
        return SealedText.of(cipher.seal(tenantId, id, text.getBytes(StandardCharsets.UTF_8)));
    }

    // ------------------------------------------------------------------ billing and the link to a sale

    /**
     * The prescription as the counter needs it (POS-06). Same purpose-logged read as the detail endpoint, with the
     * purpose fixed to DISPENSING (billing a prescription is supplying against it); no patient identity is opened.
     */
    @Transactional
    public PrescriptionBillingResponse billing(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        Prescription p = find(tenantId, id, actor);
        String reason = PrescriptionAccessPurpose.DISPENSING.name();
        logAccess(p, actor, reason, "Opened a prescription for billing", Map.of("purpose", reason));
        return billingView(p);
    }

    /**
     * Links a captured prescription to a posted sale of the same business and branch. Linking is not edited (a wrong
     * link is taken off first, {@link #unlinkInvoice}): the same sale again changes nothing; another sale is
     * {@code COMPLIANCE_PRESCRIPTION_ALREADY_LINKED}.
     */
    @Transactional
    public Linked linkInvoice(UUID id, UUID invoiceId, long expectedVersion) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        Prescription p = findForUpdate(tenantId, id, actor);
        if (p.isLinked()) {
            if (p.getInvoiceId().equals(invoiceId)) {
                return new Linked(billingView(p), false);
            }
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMPLIANCE_PRESCRIPTION_ALREADY_LINKED",
                    "This prescription is already linked to another sale.");
        }
        if (p.getVersion() != expectedVersion) {
            throw versionConflict();
        }
        SalesInvoiceLookup.InvoiceRef invoice = invoices.find(tenantId, invoiceId)
                .filter(i -> "POSTED".equals(i.status())).orElseThrow(PrescriptionService::invoiceNotFound);
        if (!invoice.branchId().equals(p.getBranchId())) {
            throw invoiceOfAnotherBranch();
        }
        // The number is the sales module's own snapshot, never typed text.
        p.link(invoice.id(), invoice.docNo(), actor, clock.instant());
        prescriptions.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRESCRIPTION, id, "Linked a prescription to a sale")
                .before(Map.of("linkedInvoice", "none"))
                .after(Map.of("linkedInvoice", invoice.docNo(), "invoiceId", invoice.id())));
        return new Linked(billingView(p), true);
    }

    /**
     * Takes a prescription off a sale it was linked to by mistake. The old link stays in the history with the reason.
     * A register entry the sale wrote itself is not a link someone made, so it stays with its sale.
     */
    @Transactional
    public PrescriptionBillingResponse unlinkInvoice(UUID id, String reason, long expectedVersion) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        Prescription p = findForUpdate(tenantId, id, actor);
        String why = reason == null ? "" : reason.strip().replaceAll("\\s+", " ");
        if (why.length() < 3 || why.length() > 200) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_UNLINK_REASON_INVALID",
                    "Give a reason of 3 to 200 characters.").setProperty("field", "reason");
        }
        if (!p.isLinked()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMPLIANCE_PRESCRIPTION_NOT_LINKED",
                    "This prescription is not linked to a sale.");
        }
        if (p.getLinkedAt() == null) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMPLIANCE_PRESCRIPTION_LINK_PERMANENT",
                    "This record was written by the sale itself, so it stays with that sale.");
        }
        if (p.getVersion() != expectedVersion) {
            throw versionConflict();
        }
        Instant now = clock.instant();
        Map<String, Object> before = Map.of("linkedInvoice", p.getInvoiceNumber(), "invoiceId", p.getInvoiceId());
        removals.save(new PrescriptionLinkRemoval(p, why, actor, now));
        p.unlink(actor, now);
        prescriptions.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRESCRIPTION, id, "Took a prescription off a sale")
                .before(before).after(Map.of("linkedInvoice", "none")));
        return billingView(p);
    }

    private PrescriptionBillingResponse billingView(Prescription p) {
        UUID tenantId = p.getTenantId();
        String branchName = branchDirectory.branches(tenantId).stream().filter(b -> b.id().equals(p.getBranchId()))
                .map(BranchDirectory.BranchSummary::name).findFirst().orElse(null);
        String label = catalog.drugSchedules().stream().filter(s -> s.code().equals(p.getScheduleCode()))
                .map(CatalogFacade.ScheduleOption::label).findFirst().orElse(p.getScheduleCode());
        List<PrescriptionLinkRemoval> removed =
                removals.findByTenantIdAndPrescriptionIdOrderByRemovedAtDescIdDesc(tenantId, p.getId());
        Map<UUID, String> names = removed.isEmpty() ? Map.of() : people.names(tenantId);
        return new PrescriptionBillingResponse(p.getId(), p.getBranchId(), branchName, p.getRxNumber(), p.getRxDate(),
                p.getScheduleCode(), label, p.getDoctorName(), lines(p).stream().map(mapper::toBillingLine).toList(),
                p.isLinked() ? new PrescriptionBillingInvoiceResponse(p.getInvoiceId(), p.getInvoiceNumber()) : null,
                !p.isLinked() && permissions.has(LINK), p.getLinkedAt() != null && permissions.has(UNLINK),
                removed.stream().map(r -> mapper.toRemovedLink(r, names.get(r.getRemovedBy()))).toList(), p.getVersion());
    }

    // ------------------------------------------------------------------ attachments

    @Transactional
    public UploadedAttachmentResponse addAttachment(UUID id, byte[] bytes) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        find(tenantId, id, actor);
        if (bytes.length == 0 || bytes.length > maxAttachmentBytes) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_ATTACHMENT_SIZE_INVALID",
                    "Choose a non-empty file within the configured upload limit.");
        }
        String contentType = sniff(bytes);
        if (contentType == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_ATTACHMENT_TYPE_INVALID",
                    "Upload a PDF, JPEG or PNG image.");
        }
        PrescriptionAttachment file = new PrescriptionAttachment(tenantId, id, safeAttachmentName(contentType),
                contentType, bytes.length, sha256(bytes), actor, clock.instant());
        file.keep(SealedText.of(cipher.seal(tenantId, file.getId(), bytes)));
        attachments.saveAndFlush(file);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PRESCRIPTION_ATTACHMENT, file.getId(),
                "Added an encrypted prescription attachment").after(Map.of("prescriptionId", id,
                        "contentType", contentType, "sizeBytes", bytes.length)));
        return mapper.toUploaded(file);
    }

    @Transactional
    public AttachmentContent downloadAttachment(UUID prescriptionId, UUID attachmentId, String purpose) {
        UUID tenantId = TenantContext.requireTenantId();
        String reason = accessPurpose(purpose);
        UUID actor = TenantContext.userId().orElseThrow();
        Prescription p = find(tenantId, prescriptionId, actor);
        PrescriptionAttachment file = attachments
                .findByTenantIdAndPrescriptionIdAndId(tenantId, prescriptionId, attachmentId)
                .orElseThrow(PrescriptionService::notFound);
        logAccess(p, actor, reason, "Downloaded a prescription attachment for a recorded purpose",
                Map.of("purpose", reason, "attachmentId", attachmentId));
        SealedText sealed = file.getContent();
        byte[] content = cipher.open(tenantId, file.getId(), sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(),
                sealed.keyId());
        if (!sha256(content).equals(file.getSha256())) {
            throw new MarunthagamException(ErrorKind.UNAVAILABLE, "COMPLIANCE_ATTACHMENT_INTEGRITY_FAILED",
                    "This attachment is temporarily unavailable. Contact your administrator.");
        }
        return new AttachmentContent(file.getOriginalName(), file.getContentType(), content);
    }

    // ------------------------------------------------------------------ legal hold

    @Transactional(readOnly = true)
    public VaultPolicyResponse policy() {
        return new VaultPolicyResponse(legalHold(TenantContext.requireTenantId()));
    }

    @Transactional
    public VaultPolicyResponse setLegalHold(boolean hold) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        PrescriptionVaultPolicy policy = policies.findById(tenantId)
                .orElseGet(() -> new PrescriptionVaultPolicy(tenantId, actor, now));
        if (policy.isLegalHold() != hold) {
            policy.hold(hold, actor, now);
            policies.saveAndFlush(policy);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRESCRIPTION_VAULT_POLICY, tenantId,
                    "Changed the tenant prescription legal hold").before(Map.of("legalHold", !hold))
                    .after(Map.of("legalHold", hold)));
        }
        return new VaultPolicyResponse(hold);
    }

    private boolean legalHold(UUID tenantId) {
        return policies.findById(tenantId).map(PrescriptionVaultPolicy::isLegalHold).orElse(false);
    }

    // ------------------------------------------------------------------ helpers

    /** A prescription of a branch the person works at; any other is "not found", so its existence is not given away. */
    private Prescription find(UUID tenantId, UUID id, UUID actor) {
        return prescriptions.findByTenantIdAndId(tenantId, id).filter(p -> mayUse(p, actor))
                .orElseThrow(PrescriptionService::notFound);
    }

    private Prescription findForUpdate(UUID tenantId, UUID id, UUID actor) {
        return prescriptions.findForUpdate(tenantId, id).filter(p -> mayUse(p, actor))
                .orElseThrow(PrescriptionService::notFound);
    }

    private boolean mayUse(Prescription p, UUID actor) {
        return branchAccess.usable(p.getTenantId(), actor, List.of(p.getBranchId())).contains(p.getBranchId());
    }

    private List<UUID> usableBranchIds(UUID tenantId, UUID actor) {
        List<UUID> all = branchDirectory.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        return branchAccess.usable(tenantId, actor, all).stream().filter(all::contains).toList();
    }

    private List<PrescriptionLine> lines(Prescription p) {
        return lines.findByTenantIdAndPrescriptionIdInOrderByPrescriptionIdAscLineNoAsc(p.getTenantId(), List.of(p.getId()));
    }

    /** One access event and one audit entry per prescription shown, in the same transaction as the read. */
    private void logAccess(Prescription p, UUID actor, String purpose, String what, Map<String, Object> facts) {
        accesses.save(new PrescriptionAccess(p.getTenantId(), p.getId(), actor, purpose, clock.instant()));
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PRESCRIPTION_ACCESS, p.getId(), what).after(facts));
    }

    private static MarunthagamException invoiceNotFound() {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_INVOICE_NOT_FOUND",
                "That invoice wasn't found. Choose an invoice from this pharmacy.");
    }

    private static MarunthagamException invoiceOfAnotherBranch() {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMPLIANCE_INVOICE_BRANCH_MISMATCH",
                "That invoice belongs to a different branch.");
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String text = value.trim().replaceAll("\\s+", " ");
        return text.isEmpty() ? null : text;
    }

    private static String normalizeCode(String value) {
        return value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT);
    }

    private static String patientName(String value) {
        String text = normalize(value);
        if (text == null) throw invalid("Enter the patient name.");
        if (text.length() > 120) throw invalid("The patient name must be 120 characters or fewer.");
        return text;
    }

    /** Validates the supplies of one capture; every field is required on a line because the register needs all of them. */
    private static List<PrescriptionLine.Supply> supplies(List<RegisterLineRequest> input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        if (input.size() > MAX_LINES) {
            throw invalid("A prescription can list at most " + MAX_LINES + " drugs.");
        }
        List<PrescriptionLine.Supply> supplies = new ArrayList<>();
        for (RegisterLineRequest l : input) {
            String where = "Drug " + (supplies.size() + 1) + ": ";
            String drug = requiredText(l.drugName(), 200, where + "enter the drug name (200 characters or fewer).");
            String maker = requiredText(l.manufacturer(), 200, where + "enter the manufacturer (200 characters or fewer).");
            String batch = requiredText(l.batchNo(), 60, where + "enter the batch number (60 characters or fewer).");
            if (l.quantity() == null || l.quantity().signum() <= 0 || l.quantity().compareTo(MAX_QUANTITY) > 0
                    || l.quantity().scale() > 4) {
                throw invalid(where + "enter a quantity above 0 and up to " + MAX_QUANTITY.toPlainString()
                        + ", with at most 4 decimals.");
            }
            if (l.expiryDate() == null) {
                throw invalid(where + "enter the expiry date.");
            }
            supplies.add(new PrescriptionLine.Supply(drug, l.quantity(), maker, batch, l.expiryDate()));
        }
        return supplies;
    }

    private static String requiredText(String value, int max, String message) {
        String text = normalize(value);
        if (text == null || text.length() > max) throw invalid(message);
        return text;
    }

    private static String optionalText(String value, int max, String message) {
        if (value == null || value.isBlank()) return null;
        String text = normalize(value);
        if (text.length() > max) throw invalid(message);
        return text;
    }

    private static String safeAttachmentName(String contentType) {
        return switch (contentType) {
            case "application/pdf" -> "prescription.pdf";
            case "image/jpeg" -> "prescription.jpg";
            case "image/png" -> "prescription.png";
            default -> "prescription-file";
        };
    }

    private static String accessPurpose(String value) {
        try {
            return PrescriptionAccessPurpose.valueOf(value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT)).name();
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_ACCESS_PURPOSE_INVALID",
                    "Choose a purpose for viewing restricted prescription data.");
        }
    }

    private static String sniff(byte[] b) {
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') return "application/pdf";
        if (b.length >= 3 && (b[0] & 255) == 0xff && (b[1] & 255) == 0xd8 && (b[2] & 255) == 0xff) return "image/jpeg";
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
        if (b.length >= png.length && MessageDigest.isEqual(png, java.util.Arrays.copyOf(b, png.length))) return "image/png";
        return null;
    }

    private static String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 is part of every Java runtime", e); }
    }

    private static MarunthagamException invalid(String message) {
        return new MarunthagamException(ErrorKind.INVALID, "COMMON_VALIDATION_FAILED", message);
    }

    private static MarunthagamException versionConflict() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "COMPLIANCE_PRESCRIPTION_NOT_FOUND",
                "This prescription record wasn't found.");
    }
}
