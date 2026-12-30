package com.setupsworks.marunthagam.modules.compliance.web;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.compliance.service.PrescriptionService;
import com.setupsworks.marunthagam.modules.compliance.service.PrescriptionService.AttachmentContent;
import com.setupsworks.marunthagam.modules.compliance.service.PrescriptionService.PrescriptionDetail;
import com.setupsworks.marunthagam.modules.compliance.service.PrescriptionService.PrescriptionOptions;
import com.setupsworks.marunthagam.modules.compliance.service.PrescriptionService.PrescriptionPage;
import com.setupsworks.marunthagam.modules.compliance.service.PrescriptionService.PrescriptionSummary;
import com.setupsworks.marunthagam.modules.compliance.service.PrescriptionService.VaultPolicy;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Prescription list, capture, purpose-logged detail and attachment endpoints. */
@RestController
@RequestMapping(path = "/api/v1/prescriptions", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Prescriptions", description = "Tenant-scoped, encrypted prescription records and attachments.")
class PrescriptionController {

    private final PrescriptionService service;
    private final long maxFileBytes;

    PrescriptionController(PrescriptionService service,
            @Value("${meno.compliance.vault.max-file-bytes:5242880}") long maxFileBytes) {
        this.service = service;
        this.maxFileBytes = maxFileBytes;
    }

    record CaptureRequest(@NotNull(message = "Choose a branch you work at.") UUID branchId, UUID invoiceId,
            @Size(max = 40, message = "The invoice number must be 40 characters or fewer.") String invoiceNumber,
            @NotBlank(message = "Choose a drug schedule.") @Size(max = 50, message = "The schedule code must be 50 characters or fewer.") String schedule,
            @Size(max = 80, message = "The prescription number must be 80 characters or fewer.") String rxNumber,
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate rxDate,
            @NotBlank(message = "Enter the patient name.") @Size(max = 120, message = "The patient name must be 120 characters or fewer.") String patientName,
            UUID doctorId,
            @Size(max = 300, message = "The patient address must be 300 characters or fewer.") String patientAddress,
            @Size(max = 50, message = "A prescription can list at most 50 drugs.") List<@Valid RegisterLineRequest> lines) {
        @AssertTrue(message = "Choose the invoice, or leave the invoice number blank.")
        boolean invoiceReferenceConsistent() {
            return invoiceId != null || invoiceNumber == null || invoiceNumber.isBlank();
        }
    }

    record RegisterLineRequest(
            @NotBlank(message = "Enter the drug name.") @Size(max = 200, message = "The drug name must be 200 characters or fewer.") String drugName,
            @NotNull(message = "Enter the quantity.") @jakarta.validation.constraints.DecimalMin(value = "0", inclusive = false, message = "The quantity must be above 0.")
            @jakarta.validation.constraints.DecimalMax(value = "1000000", message = "The quantity is too large.")
            @jakarta.validation.constraints.Digits(integer = 7, fraction = 4, message = "The quantity can have at most 4 decimals.") BigDecimal quantity,
            @NotBlank(message = "Enter the manufacturer.") @Size(max = 200, message = "The manufacturer must be 200 characters or fewer.") String manufacturer,
            @NotBlank(message = "Enter the batch number.") @Size(max = 60, message = "The batch number must be 60 characters or fewer.") String batchNo,
            @NotNull(message = "Enter the expiry date.") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expiryDate) { }

    record InvoiceLinkRequest(@NotNull(message = "Choose the sale to link.") UUID invoiceId) { }

    record LegalHoldRequest(@NotNull Boolean legalHold) { }

    @Operation(summary = "List prescription records without patient fields")
    @ApiResponse(responseCode = "200", description = "Page of prescription records; patient details are excluded")
    @ApiResponse(responseCode = "400", description = "Search or query validation failed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    PrescriptionPage list(@RequestParam @NotBlank(message = "Choose a purpose for viewing prescription data.")
            @jakarta.validation.constraints.Pattern(regexp = "DISPENSING|CUSTOMER_REQUEST|LEGAL_INSPECTION|PHARMACY_AUDIT|OTHER",
                    message = "Choose a purpose for viewing prescription data.") String purpose,
            @RequestParam(required = false) @Size(max = 100, message = "Search text must be 100 characters or fewer.") String q,
            @RequestParam(required = false) @Size(max = 50, message = "The schedule code must be 50 characters or fewer.") String schedule,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @jakarta.validation.constraints.Min(0) int page,
            @RequestParam(defaultValue = "25") @jakarta.validation.constraints.Min(1) @Max(200) int size) {
        return service.list(q, schedule, from, to, page, size, purpose);
    }

    @Operation(summary = "Prescription form choices from the tenant configuration")
    @GetMapping("/options")
    PrescriptionOptions options() { return service.options(); }

    @Operation(summary = "Capture an encrypted prescription record")
    @ApiResponse(responseCode = "201", description = "Prescription captured")
    @ApiResponse(responseCode = "400", description = "Field validation failed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_BRANCH_UNAVAILABLE, COMPLIANCE_SCHEDULE_NOT_FOUND, COMPLIANCE_INVOICE_NOT_FOUND, COMPLIANCE_INVOICE_BRANCH_MISMATCH, COMPLIANCE_DOCTOR_NOT_FOUND, COMPLIANCE_DOCTOR_INACTIVE")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PrescriptionSummary> create(@Valid @RequestBody CaptureRequest request) {
        PrescriptionSummary created = service.create(new PrescriptionService.NewPrescription(request.branchId(),
                request.invoiceId(), request.invoiceNumber(), request.schedule(), request.rxNumber(), request.rxDate(),
                request.patientName(), request.doctorId(), request.patientAddress(),
                request.lines() == null ? null : request.lines().stream().map(l -> new PrescriptionService.RegisterLine(0,
                        l.drugName(), l.quantity(), l.manufacturer(), l.batchNo(), l.expiryDate())).toList()));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @Operation(summary = "Read restricted prescription details; every read needs a purpose")
    @ApiResponse(responseCode = "200", description = "Prescription details and attachment metadata")
    @ApiResponse(responseCode = "400", description = "COMPLIANCE_ACCESS_PURPOSE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_PRESCRIPTION_NOT_FOUND")
    @GetMapping("/{id}")
    PrescriptionDetail get(@PathVariable UUID id, @RequestParam @NotBlank(message = "Choose a purpose for viewing prescription data.")
            @jakarta.validation.constraints.Pattern(regexp = "DISPENSING|CUSTOMER_REQUEST|LEGAL_INSPECTION|PHARMACY_AUDIT|OTHER",
                    message = "Choose a purpose for viewing prescription data.") String purpose) {
        return service.get(id, purpose);
    }

    @Operation(summary = "A prescription as counter billing needs it (no patient identity)",
            description = "Opened by POS with ?rx=id. Logged like the detail read with the purpose fixed to DISPENSING. "
                    + "ETag = the version; canLink is true when it is not linked and the caller may link.")
    @ApiResponse(responseCode = "200", description = "Prescription summary, drug lines and the linked sale")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_PRESCRIPTION_NOT_FOUND (also another business's)")
    @GetMapping("/{id}/billing")
    ResponseEntity<PrescriptionService.BillingView> billing(@PathVariable UUID id) {
        PrescriptionService.BillingView view = service.billing(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(view.version())).body(view);
    }

    @Operation(summary = "Link a captured prescription to a posted sale",
            description = "If-Match = the prescription version. The sale must be a posted sale of this business and the "
                    + "prescription's branch. The same sale again changes nothing (200); another sale is 409. "
                    + "A wrong link is taken off with /invoice-unlink first.")
    @ApiResponse(responseCode = "200", description = "Linked (or already linked to that sale); ETag = the version")
    @ApiResponse(responseCode = "400", description = "Field validation failed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_PRESCRIPTION_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMPLIANCE_PRESCRIPTION_ALREADY_LINKED, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_INVOICE_NOT_FOUND, COMPLIANCE_INVOICE_BRANCH_MISMATCH")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/invoice-link", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PrescriptionService.BillingView> linkInvoice(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody InvoiceLinkRequest request) {
        long version = Versions.fromIfMatch(ifMatch);
        PrescriptionService.Linked linked = service.linkInvoice(id, request.invoiceId(), version);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(linked.view().version())).body(linked.view());
    }

    /** @param reason why the link was wrong; must not name the patient */
    public record InvoiceUnlinkRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(min = 3, max = 200) String reason) {
    }

    @Operation(summary = "Take a prescription off a sale it was linked to by mistake",
            description = "If-Match = the prescription version. Needs compliance.prescription.unlink. The old link stays in "
                    + "removedLinks with the reason. A register entry the sale wrote itself can't be taken off.")
    @ApiResponse(responseCode = "200", description = "Not linked any more; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED, COMPLIANCE_UNLINK_REASON_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_PRESCRIPTION_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMPLIANCE_PRESCRIPTION_NOT_LINKED, COMPLIANCE_PRESCRIPTION_LINK_PERMANENT, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/invoice-unlink", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PrescriptionService.BillingView> unlinkInvoice(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody InvoiceUnlinkRequest request) {
        PrescriptionService.BillingView view = service.unlinkInvoice(id, request.reason(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(view.version())).body(view);
    }

    @Operation(summary = "Add a PDF or image attachment to an encrypted prescription record")
    @ApiResponse(responseCode = "201", description = "Encrypted attachment stored")
    @ApiResponse(responseCode = "400", description = "COMPLIANCE_ATTACHMENT_SIZE_INVALID or type invalid")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @PostMapping(path = "/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<?> upload(@PathVariable UUID id, @RequestPart("file") MultipartFile file) {
        if (file.getSize() > maxFileBytes) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_ATTACHMENT_SIZE_INVALID",
                    "Choose a file within the configured upload limit.");
        }
        try {
            return ResponseEntity.status(HttpStatus.CREATED).body(service.addAttachment(id, file.getBytes()));
        } catch (IOException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMPLIANCE_ATTACHMENT_UNREADABLE",
                    "This file couldn't be read. Choose it again and retry.");
        }
    }

    @Operation(summary = "Download an encrypted attachment for a recorded purpose")
    @ApiResponse(responseCode = "200", description = "The verified attachment bytes")
    @ApiResponse(responseCode = "400", description = "COMPLIANCE_ACCESS_PURPOSE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_PRESCRIPTION_NOT_FOUND")
    @GetMapping(path = "/{id}/attachments/{attachmentId}/content", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    ResponseEntity<ByteArrayResource> download(@PathVariable UUID id, @PathVariable UUID attachmentId,
            @RequestParam @NotBlank(message = "Choose a purpose for viewing prescription data.")
            @jakarta.validation.constraints.Pattern(regexp = "DISPENSING|CUSTOMER_REQUEST|LEGAL_INSPECTION|PHARMACY_AUDIT|OTHER",
                    message = "Choose a purpose for viewing prescription data.") String purpose) {
        AttachmentContent file = service.downloadAttachment(id, attachmentId, purpose);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.name()).build().toString())
                .body(new ByteArrayResource(file.bytes()));
    }

    @Operation(summary = "Read the tenant legal-hold flag")
    @GetMapping(path = "/policy")
    VaultPolicy policy() { return service.policy(); }

    @Operation(summary = "Set or clear the tenant legal hold")
    @PutMapping(path = "/policy/legal-hold", consumes = MediaType.APPLICATION_JSON_VALUE)
    VaultPolicy setLegalHold(@Valid @RequestBody LegalHoldRequest request) {
        return service.setLegalHold(request.legalHold());
    }
}
