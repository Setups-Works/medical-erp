package com.setupsworks.marunthagam.modules.purchase.web;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseAttachmentResponse;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseAttachmentService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Attachments of a purchase invoice (PUR-10, PLT-24). Permissions are checked here; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/purchase-invoices/{invoiceId}/attachments")
@Tag(name = "Purchase attachments", description = "The supplier's bill scan and other papers on a purchase invoice.")
@RequiresPermission("purchase.invoice.view")
class PurchaseAttachmentController {

    private final PurchaseAttachmentService service;

    PurchaseAttachmentController(PurchaseAttachmentService service) {
        this.service = service;
    }

    @Operation(summary = "The invoice's attachments")
    @ApiResponse(responseCode = "200", description = "Oldest first")
    @ApiResponse(responseCode = "404", description = "PURCHASE_INVOICE_NOT_FOUND (also another business's)")
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    List<PurchaseAttachmentResponse> listPurchaseAttachments(@PathVariable UUID invoiceId) {
        return service.list(invoiceId);
    }

    @Operation(summary = "Attach a file (PDF, JPEG or PNG)",
            description = "Types and the size limit come from the business's attachment settings.")
    @ApiResponse(responseCode = "201", description = "Saved")
    @ApiResponse(responseCode = "400", description = "FILES_TOO_LARGE, FILES_TYPE_NOT_ALLOWED")
    @ApiResponse(responseCode = "422", description = "FILES_INFECTED")
    @RequiresPermission("purchase.invoice.create")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PurchaseAttachmentResponse> addPurchaseAttachment(@PathVariable UUID invoiceId,
            @RequestParam(required = false) String label, @RequestPart("file") MultipartFile file) throws IOException {
        String name = file.getOriginalFilename() == null || file.getOriginalFilename().isBlank() ? "bill"
                : file.getOriginalFilename();
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(invoiceId, label, name, file.getBytes()));
    }

    @Operation(summary = "Download an attachment")
    @ApiResponse(responseCode = "200", description = "The file")
    @ApiResponse(responseCode = "404", description = "PURCHASE_ATTACHMENT_NOT_FOUND")
    @GetMapping(path = "/{attachmentId}", produces = { "application/pdf", "image/jpeg", "image/png" })
    ResponseEntity<byte[]> purchaseAttachment(@PathVariable UUID invoiceId, @PathVariable UUID attachmentId) {
        StoredFileContent file = service.open(invoiceId, attachmentId);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_TYPE, file.info().kind().contentType())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.info().originalName()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store").header("X-Content-Type-Options", "nosniff")
                .body(file.bytes());
    }

    @Operation(summary = "Remove an attachment", description = "The audit trail keeps the record.")
    @ApiResponse(responseCode = "204", description = "Removed")
    @RequiresPermission("purchase.invoice.create")
    @DeleteMapping("/{attachmentId}")
    ResponseEntity<Void> removePurchaseAttachment(@PathVariable UUID invoiceId, @PathVariable UUID attachmentId) {
        service.remove(invoiceId, attachmentId);
        return ResponseEntity.noContent().build();
    }
}
