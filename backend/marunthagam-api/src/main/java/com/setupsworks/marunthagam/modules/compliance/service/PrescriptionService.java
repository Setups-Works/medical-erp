package com.setupsworks.marunthagam.modules.compliance.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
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
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccessPurpose;
import com.setupsworks.marunthagam.modules.compliance.repository.DoctorRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionStore;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionStore.Attachment;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionStore.Filter;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionStore.NewAttachment;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionStore.NewPrescription;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionStore.Row;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.api.SalesInvoiceLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** List, capture and purpose-logged access to encrypted prescription data. */
@Service
public class PrescriptionService {

    public static final String VIEW = "compliance.prescription.view";
    public static final String MANAGE = "compliance.prescription.manage";
    public static final String ATTACH = "compliance.prescription.attach";
    public static final String READ = "compliance.prescription.read";
    public static final String LEGAL_HOLD = "compliance.prescription.legalhold";
    public static final String LINK = "compliance.prescription.link";
    public static final String UNLINK = "compliance.prescription.unlink";

    private static final int MIN_SEARCH = 2;
    private static final int MAX_ADDRESS = 300;
    private static final int MAX_LINES = 50;
    private static final BigDecimal MAX_QUANTITY = new BigDecimal("1000000");
    private final AuditPeople people;
    private final PrescriptionStore store;
    private final CatalogFacade catalog;
    private final DoctorRepository doctors;
    private final SalesInvoiceLookup invoices;
    private final BranchAccess branchAccess;
    private final BranchDirectory branchDirectory;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final PatientVaultCipher cipher;
    private final Clock clock;
    private final long maxAttachmentBytes;

    public PrescriptionService(PrescriptionStore store, CatalogFacade catalog, DoctorRepository doctors,
            SalesInvoiceLookup invoices, BranchAccess branchAccess,
            BranchDirectory branchDirectory,
            PermissionChecker permissions, AuditRecorder audit, PatientVaultCipher cipher, Clock clock, AuditPeople people,
            @Value("${meno.compliance.vault.max-file-bytes:5242880}") long maxAttachmentBytes) {
        this.store = store;
        this.catalog = catalog;
        this.doctors = doctors;
        this.invoices = invoices;
        this.branchAccess = branchAccess;
        this.branchDirectory = branchDirectory;
        this.permissions = permissions;
        this.audit = audit;
        this.cipher = cipher;
        this.clock = clock;
        this.people = people;
        this.maxAttachmentBytes = maxAttachmentBytes;
    }

    public record PrescriptionSummary(UUID id, UUID branchId, UUID invoiceId, String invoiceNumber,
            String schedule, String rxNumber, LocalDate rxDate, Integer retentionYears, String retentionSource,
            LocalDate retentionStartDate, long attachments, UUID doctorId, String doctorName, Instant createdAt,
            long version) { }

    public record PrescriptionPage(List<PrescriptionSummary> items, int page, int size, long totalItems,
            int totalPages, boolean legalHold) { }

    public record PrescriptionDetail(UUID id, UUID branchId, UUID invoiceId, String invoiceNumber,
            String schedule, String rxNumber, LocalDate rxDate, String patientName, Integer retentionYears,
            String retentionSource, LocalDate retentionStartDate, List<AttachmentSummary> attachments,
            UUID doctorId, String doctorName, String patientAddress, List<RegisterLine> lines, Instant createdAt,
            long version) { }

    /** One supply on the register: drug, quantity, manufacturer, batch and expiry (Rule 65(3)). */
    public record RegisterLine(int lineNo, String drugName, BigDecimal quantity, String manufacturer, String batchNo,
            LocalDate expiryDate) { }

    /** One medicine of the prescription as billing needs it: name and quantity only. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "PrescriptionBillingLine")
    public record BillingLine(int lineNo, String drugName, BigDecimal quantity) { }

    /** The sale a prescription is linked to; {@code docNo} is the sales record's own number. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "PrescriptionBillingInvoice")
    public record BillingInvoice(UUID invoiceId, String docNo) { }

    /**
     * What counter billing needs when it opens with a prescription. No patient identity field exists on this type
     * (no name, address or phone), by design.
     */
    @io.swagger.v3.oas.annotations.media.Schema(name = "PrescriptionBillingView")
    public record BillingView(UUID id, UUID branchId, String branchName, String rxNumber, LocalDate rxDate,
            String schedule, String scheduleLabel, String doctorName, List<BillingLine> lines,
            BillingInvoice linkedInvoice, boolean canLink, boolean canUnlink, List<RemovedLink> removedLinks, long version) { }

    /** A sale this prescription was linked to by mistake, newest first. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "PrescriptionRemovedLink")
    public record RemovedLink(String docNo, String reason, Instant removedAt, String removedByName) { }

    /** The result of a link call: the view plus whether anything changed (false = it was already linked to that sale). */
    public record Linked(BillingView view, boolean changed) { }

    public record AttachmentSummary(UUID id, String originalName, String contentType, long sizeBytes,
            String sha256, Instant createdAt) { }

    public record NewPrescription(UUID branchId, UUID invoiceId, String invoiceNumber, String schedule,
            String rxNumber, LocalDate rxDate, String patientName, UUID doctorId, String patientAddress,
            List<RegisterLine> lines) { }

    public record UploadedAttachment(UUID id, String originalName, String contentType, long sizeBytes,
            String sha256, Instant createdAt) { }

    public record AttachmentContent(String name, String contentType, byte[] bytes) { }

    public record VaultPolicy(boolean legalHold) { }
    public record PrescriptionOptions(List<CatalogFacade.ScheduleOption> schedules,
            List<BranchDirectory.BranchSummary> branches, List<String> accessPurposes) { }

    @Transactional
    public PrescriptionPage list(String q, String schedule, LocalDate from, LocalDate to, int page, int size,
            String purpose) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String reason = accessPurpose(purpose);
        String search = normalize(q);
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " characters to search.");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_DATE_RANGE_INVALID",
                    "The start date must be on or before the end date.");
        }
        String scheduleCode = schedule == null || schedule.isBlank() ? null : normalizeCode(schedule);
        UUID actor = TenantContext.userId().orElseThrow();
        List<UUID> usableBranches = usableBranchIds(tenantId, actor);
        if (usableBranches.isEmpty()) {
            return new PrescriptionPage(List.of(), page, size, 0, 0, store.legalHold(tenantId));
        }
        Filter filter = new Filter(tenantId, usableBranches, search, scheduleCode, from, to);
        long total = store.count(filter);
        long offset = (long) page * size;
        List<PrescriptionSummary> items = offset >= total ? List.of()
                : store.page(filter, (int) offset, size).stream().map(PrescriptionService::summary).toList();
        for (PrescriptionSummary item : items) {
            store.logAccess(tenantId, item.id(), actor, reason, clock.instant());
            audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PRESCRIPTION_ACCESS, item.id(),
                    "Listed prescription metadata for a recorded purpose").after(Map.of("purpose", reason)));
        }
        return new PrescriptionPage(items, page, size, total, (int) ((total + size - 1) / size), store.legalHold(tenantId));
    }

    @Transactional(readOnly = true)
    public PrescriptionOptions options() {
        permissions.require(VIEW);
        TenantContext.requireTenantId();
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElse(null);
        List<BranchDirectory.BranchSummary> branches = branchDirectory.branches(tenantId);
        Set<UUID> usable = Set.copyOf(usableBranchIds(tenantId, actor));
        List<BranchDirectory.BranchSummary> usableBranches = branches.stream()
                .filter(b -> usable.contains(b.id())).toList();
        return new PrescriptionOptions(catalog.drugSchedules(), usableBranches,
                java.util.Arrays.stream(PrescriptionAccessPurpose.values()).map(Enum::name).toList());
    }

    @Transactional
    public PrescriptionSummary create(NewPrescription command) {
        permissions.require(MANAGE);
        return capture(command);
    }

    /**
     * The capture itself, without the screen permission: also used by the sale-posting recorder (a billing operator may
     * post a sale without being allowed to type prescriptions by hand). Same validation, retention copy and audit.
     */
    @Transactional
    PrescriptionSummary capture(NewPrescription command) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElse(null);
        if (!usableBranchIds(tenantId, actor).contains(command.branchId())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_BRANCH_UNAVAILABLE",
                    "Choose a branch you work at.");
        }
        String schedule = normalizeCode(command.schedule());
        CatalogFacade.ScheduleRetention retention = catalog.scheduleRetention(schedule).orElseThrow(() ->
                new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_SCHEDULE_NOT_FOUND",
                        "Choose a drug schedule from the configured list."));
        String name = patientName(command.patientName());
        String rxNumber = optionalText(command.rxNumber(), 80, "The prescription number must be 80 characters or fewer.");
        String invoiceNumber = optionalText(command.invoiceNumber(), 40, "The invoice number must be 40 characters or fewer.");
        if (command.invoiceId() == null && invoiceNumber != null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "Choose the invoice, or leave the invoice number blank.");
        }
        if (command.invoiceId() != null) {
            // The number is the sales module's own snapshot, never the typed text: the register must match the bill.
            SalesInvoiceLookup.InvoiceRef invoice = invoices.find(tenantId, command.invoiceId()).orElseThrow(() ->
                    new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_INVOICE_NOT_FOUND",
                            "That invoice wasn't found. Choose an invoice from this pharmacy."));
            if (!invoice.branchId().equals(command.branchId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_INVOICE_BRANCH_MISMATCH",
                        "That invoice belongs to a different branch.");
            }
            invoiceNumber = invoice.docNo();
        }
        UUID doctorId = command.doctorId();
        String doctorName = null;
        if (doctorId != null) {
            DoctorDetails doctor = doctors.findByTenantIdAndId(tenantId, doctorId).map(Doctor::getDetails).orElseThrow(() ->
                    new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_DOCTOR_NOT_FOUND",
                            "Choose a doctor from your doctor list."));
            if (!doctor.active()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_DOCTOR_INACTIVE",
                        "That doctor is inactive. Choose another doctor or make this one active first.");
            }
            doctorName = doctor.name();
        }
        String address = optionalText(command.patientAddress(), MAX_ADDRESS, "The patient address must be " + MAX_ADDRESS + " characters or fewer.");
        List<PrescriptionStore.Line> lines = registerLines(command.lines());
        UUID id = Uuids.v7();
        PatientVaultCipher.Sealed sealed = cipher.seal(tenantId, id, name.getBytes(StandardCharsets.UTF_8));
        PrescriptionStore.SealedAddress sealedAddress = null;
        if (address != null) {
            PatientVaultCipher.Sealed a = cipher.seal(tenantId, id, address.getBytes(StandardCharsets.UTF_8));
            sealedAddress = new PrescriptionStore.SealedAddress(a.ciphertext(), a.nonce(), a.wrappedKey(), a.keyId());
        }
        Instant now = clock.instant();
        // Retention counts from the prescription date (today when none was typed). Deletion itself is SEC-17's job and
        // is not done here: this only records when the keep-until clock started, so the date is never "undetermined".
        LocalDate retentionStart = command.rxDate() != null ? command.rxDate() : LocalDate.ofInstant(now, clock.getZone());
        store.insert(new PrescriptionStore.NewPrescription(id, tenantId, command.branchId(), command.invoiceId(), invoiceNumber,
                schedule, rxNumber, command.rxDate(), sealed.ciphertext(), sealed.nonce(), (short) name.length(),
                sealed.wrappedKey(), sealed.keyId(), retention.retentionYears(), retention.source(), retentionStart, doctorId, doctorName,
                sealedAddress, actor, now));
        store.insertLines(tenantId, id, lines, actor, now);
        // Counts only: the address, drug and batch particulars belong to the register, not to the audit trail.
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PRESCRIPTION, id,
                "Captured a prescription record").after(Map.of("schedule", schedule,
                        "retentionYears", retention.retentionYears() == null ? "not configured" : retention.retentionYears(),
                        "registerLines", lines.size(), "addressRecorded", address != null)));
        return summary(store.find(tenantId, id).orElseThrow());
    }

    @Transactional
    public PrescriptionDetail get(UUID id, String purpose) {
        permissions.require(READ);
        UUID tenantId = TenantContext.requireTenantId();
        String reason = accessPurpose(purpose);
        UUID actor = TenantContext.userId().orElseThrow();
        Row row = store.find(tenantId, id).orElseThrow(PrescriptionService::notFound);
        requireBranchAccess(tenantId, actor, row.branchId());
        store.logAccess(tenantId, id, actor, reason, clock.instant());
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PRESCRIPTION_ACCESS, id,
                "Read prescription details for a recorded purpose").after(Map.of("purpose", reason)));
        String patientName = new String(cipher.open(tenantId, row.id(), row.patientCiphertext(), row.patientNonce(),
                row.wrappedDataKey(), row.wrappingKeyId()), StandardCharsets.UTF_8);
        String address = row.addressCiphertext() == null ? null : new String(cipher.open(tenantId, row.id(),
                row.addressCiphertext(), row.addressNonce(), row.addressWrappedKey(), row.addressKeyId()), StandardCharsets.UTF_8);
        List<RegisterLine> lines = store.lines(tenantId, id).stream().map(l -> new RegisterLine(l.lineNo(), l.drugName(),
                l.quantity(), l.manufacturer(), l.batchNo(), l.expiryDate())).toList();
        return detail(row, patientName, address, lines, attachments(row));
    }

    /**
     * The prescription as the counter needs it (POS-06). Same purpose-logged read as the detail endpoint, with the
     * purpose fixed to DISPENSING (billing a prescription is supplying against it); no patient identity is read or
     * decrypted. Needs the view permission, or the link permission (a billing operator links but may not browse).
     */
    @Transactional
    public BillingView billing(UUID id) {
        requireViewOrLink();
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        Row row = store.find(tenantId, id).orElseThrow(PrescriptionService::notFound);
        requireBranchAccess(tenantId, actor, row.branchId());
        String reason = PrescriptionAccessPurpose.DISPENSING.name();
        store.logAccess(tenantId, id, actor, reason, clock.instant());
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PRESCRIPTION_ACCESS, id,
                "Opened a prescription for billing").after(Map.of("purpose", reason)));
        return billingView(row);
    }

    /**
     * Links a captured prescription to a posted sale of the same business and branch. Linking is not edited (a
     * wrong link is taken off first, {@link #unlinkInvoice}): the same sale again changes nothing; another sale is {@code COMPLIANCE_PRESCRIPTION_ALREADY_LINKED}.
     */
    @Transactional
    public Linked linkInvoice(UUID id, UUID invoiceId, long expectedVersion) {
        permissions.require(LINK);
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        Row row = store.find(tenantId, id).orElseThrow(PrescriptionService::notFound);
        requireBranchAccess(tenantId, actor, row.branchId());
        if (row.invoiceId() != null) {
            if (row.invoiceId().equals(invoiceId)) return new Linked(billingView(row), false);
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMPLIANCE_PRESCRIPTION_ALREADY_LINKED",
                    "This prescription is already linked to another sale.");
        }
        if (row.version() != expectedVersion) throw versionConflict();
        SalesInvoiceLookup.InvoiceRef invoice = invoices.find(tenantId, invoiceId)
                .filter(i -> "POSTED".equals(i.status())).orElseThrow(PrescriptionService::invoiceNotFound);
        if (!invoice.branchId().equals(row.branchId())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_INVOICE_BRANCH_MISMATCH",
                    "That invoice belongs to a different branch.");
        }
        // The number is the sales module's own snapshot, never typed text.
        if (!store.linkInvoice(tenantId, id, invoice.id(), invoice.docNo(), expectedVersion, actor, clock.instant())) {
            throw versionConflict();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRESCRIPTION, id, "Linked a prescription to a sale")
                .before(Map.of("linkedInvoice", "none"))
                .after(Map.of("linkedInvoice", invoice.docNo(), "invoiceId", invoice.id())));
        return new Linked(billingView(store.find(tenantId, id).orElseThrow()), true);
    }

    /**
     * Takes a prescription off a sale it was linked to by mistake. The old link stays in the history with the reason.
     * A register entry the sale wrote itself is not a link someone made, so it stays with its sale.
     */
    @Transactional
    public BillingView unlinkInvoice(UUID id, String reason, long expectedVersion) {
        permissions.require(UNLINK);
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElseThrow();
        Row row = store.find(tenantId, id).orElseThrow(PrescriptionService::notFound);
        requireBranchAccess(tenantId, actor, row.branchId());
        String why = reason == null ? "" : reason.strip().replaceAll("\\s+", " ");
        if (why.length() < 3 || why.length() > 200) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_UNLINK_REASON_INVALID",
                    "Give a reason of 3 to 200 characters.").setProperty("field", "reason");
        }
        if (row.invoiceId() == null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMPLIANCE_PRESCRIPTION_NOT_LINKED",
                    "This prescription is not linked to a sale.");
        }
        if (store.linkedAt(tenantId, id).isEmpty()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMPLIANCE_PRESCRIPTION_LINK_PERMANENT",
                    "This record was written by the sale itself, so it stays with that sale.");
        }
        if (!store.unlinkInvoice(tenantId, id, why, expectedVersion, actor, clock.instant())) throw versionConflict();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRESCRIPTION, id, "Took a prescription off a sale")
                .before(Map.of("linkedInvoice", row.invoiceNumber(), "invoiceId", row.invoiceId()))
                .after(Map.of("linkedInvoice", "none")));
        return billingView(store.find(tenantId, id).orElseThrow());
    }

    private void requireViewOrLink() {
        if (!permissions.has(LINK)) permissions.require(VIEW);
    }

    private BillingView billingView(Row row) {
        UUID tenantId = row.tenantId();
        String branchName = branchDirectory.branches(tenantId).stream().filter(b -> b.id().equals(row.branchId()))
                .map(BranchDirectory.BranchSummary::name).findFirst().orElse(null);
        String label = catalog.drugSchedules().stream().filter(s -> s.code().equals(row.schedule()))
                .map(CatalogFacade.ScheduleOption::label).findFirst().orElse(row.schedule());
        List<BillingLine> lines = store.lines(tenantId, row.id()).stream()
                .map(l -> new BillingLine(l.lineNo(), l.drugName(), l.quantity())).toList();
        BillingInvoice linked = row.invoiceId() == null ? null : new BillingInvoice(row.invoiceId(), row.invoiceNumber());
        boolean canUnlink = linked != null && permissions.has(UNLINK) && store.linkedAt(tenantId, row.id()).isPresent();
        List<PrescriptionStore.Removal> removals = store.removals(tenantId, row.id());
        Map<UUID, String> names = removals.isEmpty() ? Map.of() : people.names(tenantId);
        List<RemovedLink> removed = removals.stream().map(r -> new RemovedLink(r.invoiceNumber(), r.reason(), r.removedAt(),
                names.get(r.removedBy()))).toList();
        return new BillingView(row.id(), row.branchId(), branchName, row.rxNumber(), row.rxDate(), row.schedule(), label,
                row.doctorName(), lines, linked, linked == null && permissions.has(LINK), canUnlink, removed, row.version());
    }

    private static MarunthagamException versionConflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static MarunthagamException invoiceNotFound() {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMPLIANCE_INVOICE_NOT_FOUND",
                "That invoice wasn't found. Choose an invoice from this pharmacy.");
    }

    @Transactional
    public UploadedAttachment addAttachment(UUID id, byte[] bytes) {
        permissions.require(ATTACH);
        UUID tenantId = TenantContext.requireTenantId();
        Row row = store.find(tenantId, id).orElseThrow(PrescriptionService::notFound);
        requireBranchAccess(tenantId, TenantContext.userId().orElseThrow(), row.branchId());
        if (bytes.length == 0 || bytes.length > maxAttachmentBytes) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_ATTACHMENT_SIZE_INVALID",
                    "Choose a non-empty file within the configured upload limit.");
        }
        String contentType = sniff(bytes);
        if (contentType == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_ATTACHMENT_TYPE_INVALID",
                    "Upload a PDF, JPEG or PNG image.");
        }
        String name = safeAttachmentName(contentType);
        UUID attachmentId = Uuids.v7();
        PatientVaultCipher.Sealed sealed = cipher.seal(tenantId, attachmentId, bytes);
        Instant now = clock.instant();
        String hash = sha256(bytes);
        store.addAttachment(new NewAttachment(attachmentId, tenantId, id, name, contentType, bytes.length, hash,
                sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(), sealed.keyId(),
                TenantContext.userId().orElse(null), now));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PRESCRIPTION_ATTACHMENT, attachmentId,
                "Added an encrypted prescription attachment").after(Map.of("prescriptionId", id,
                        "contentType", contentType, "sizeBytes", bytes.length)));
        return new UploadedAttachment(attachmentId, name, contentType, bytes.length, hash, now);
    }

    @Transactional
    public AttachmentContent downloadAttachment(UUID prescriptionId, UUID attachmentId, String purpose) {
        permissions.require(READ);
        UUID tenantId = TenantContext.requireTenantId();
        String reason = accessPurpose(purpose);
        UUID actor = TenantContext.userId().orElseThrow();
        Row row = store.find(tenantId, prescriptionId).orElseThrow(PrescriptionService::notFound);
        requireBranchAccess(tenantId, actor, row.branchId());
        Attachment a = store.attachment(tenantId, prescriptionId, attachmentId).orElseThrow(PrescriptionService::notFound);
        store.logAccess(tenantId, prescriptionId, actor, reason, clock.instant());
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.PRESCRIPTION_ACCESS, prescriptionId,
                "Downloaded a prescription attachment for a recorded purpose").after(Map.of("purpose", reason,
                        "attachmentId", attachmentId)));
        byte[] content = cipher.open(tenantId, a.id(), a.ciphertext(), a.nonce(), a.wrappedDataKey(), a.wrappingKeyId());
        if (!sha256(content).equals(a.sha256())) {
            throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "COMPLIANCE_ATTACHMENT_INTEGRITY_FAILED",
                    "This attachment is temporarily unavailable. Contact your administrator.");
        }
        return new AttachmentContent(a.originalName(), a.contentType(), content);
    }

    @Transactional(readOnly = true)
    public VaultPolicy policy() {
        permissions.require(VIEW);
        return new VaultPolicy(store.legalHold(TenantContext.requireTenantId()));
    }

    @Transactional
    public VaultPolicy setLegalHold(boolean hold) {
        permissions.require(LEGAL_HOLD);
        UUID tenantId = TenantContext.requireTenantId();
        UUID actor = TenantContext.userId().orElse(null);
        boolean before = store.legalHold(tenantId);
        if (before != hold) {
            store.setLegalHold(tenantId, hold, actor, clock.instant());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PRESCRIPTION_VAULT_POLICY, tenantId,
                    "Changed the tenant prescription legal hold").before(Map.of("legalHold", before))
                    .after(Map.of("legalHold", hold)));
        }
        return new VaultPolicy(hold);
    }

    private List<AttachmentSummary> attachments(Row row) {
        return store.attachments(row.tenantId(), row.id()).stream().map(a -> new AttachmentSummary(a.id(),
                a.originalName(), a.contentType(), a.sizeBytes(), a.sha256(), a.createdAt())).toList();
    }

    private List<UUID> usableBranchIds(UUID tenantId, UUID actor) {
        List<UUID> tenantBranchIds = branchDirectory.branches(tenantId).stream()
                .map(BranchDirectory.BranchSummary::id).toList();
        return branchAccess.usable(tenantId, actor, tenantBranchIds).stream()
                .filter(tenantBranchIds::contains).toList();
    }

    private void requireBranchAccess(UUID tenantId, UUID actor, UUID branchId) {
        if (!branchAccess.usable(tenantId, actor, List.of(branchId)).contains(branchId)) {
            throw notFound();
        }
    }

    private static PrescriptionSummary summary(Row r) {
        return new PrescriptionSummary(r.id(), r.branchId(), r.invoiceId(), r.invoiceNumber(), r.schedule(),
                r.rxNumber(), r.rxDate(), r.retentionYears(), r.retentionSource(), r.retentionStartDate(),
                r.attachmentCount(), r.doctorId(), r.doctorName(), r.createdAt(), r.version());
    }

    private static PrescriptionDetail detail(Row r, String name, String address, List<RegisterLine> lines,
            List<AttachmentSummary> attachments) {
        return new PrescriptionDetail(r.id(), r.branchId(), r.invoiceId(), r.invoiceNumber(), r.schedule(),
                r.rxNumber(), r.rxDate(), name, r.retentionYears(), r.retentionSource(), r.retentionStartDate(),
                attachments, r.doctorId(), r.doctorName(), address, lines, r.createdAt(), r.version());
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
        if (text == null) throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED", "Enter the patient name.");
        if (text.length() > 120) throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                "The patient name must be 120 characters or fewer.");
        return text;
    }

    /** Validates the supplies of one capture; every field is required on a line because the register needs all of them. */
    private static List<PrescriptionStore.Line> registerLines(List<RegisterLine> input) {
        if (input == null || input.isEmpty()) return List.of();
        if (input.size() > MAX_LINES) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                    "A prescription can list at most " + MAX_LINES + " drugs.");
        }
        List<PrescriptionStore.Line> lines = new java.util.ArrayList<>();
        int n = 0;
        for (RegisterLine l : input) {
            n++;
            String where = "Drug " + n + ": ";
            String drug = requiredText(l.drugName(), 200, where + "enter the drug name (200 characters or fewer).");
            String maker = requiredText(l.manufacturer(), 200, where + "enter the manufacturer (200 characters or fewer).");
            String batch = requiredText(l.batchNo(), 60, where + "enter the batch number (60 characters or fewer).");
            if (l.quantity() == null || l.quantity().signum() <= 0 || l.quantity().compareTo(MAX_QUANTITY) > 0
                    || l.quantity().scale() > 4) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED",
                        where + "enter a quantity above 0 and up to " + MAX_QUANTITY.toPlainString() + ", with at most 4 decimals.");
            }
            if (l.expiryDate() == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED", where + "enter the expiry date.");
            }
            lines.add(new PrescriptionStore.Line(Uuids.v7(), n, drug, l.quantity(), maker, batch, l.expiryDate()));
        }
        return lines;
    }

    private static String requiredText(String value, int max, String message) {
        String text = normalize(value);
        if (text == null || text.length() > max) throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED", message);
        return text;
    }

    private static String optionalText(String value, int max, String message) {
        if (value == null || value.isBlank()) return null;
        String text = normalize(value);
        if (text.length() > max) throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_VALIDATION_FAILED", message);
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
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_ACCESS_PURPOSE_INVALID",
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

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "COMPLIANCE_PRESCRIPTION_NOT_FOUND",
                "This prescription record wasn't found.");
    }
}
