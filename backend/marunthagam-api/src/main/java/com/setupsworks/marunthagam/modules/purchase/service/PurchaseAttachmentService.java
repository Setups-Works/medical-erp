package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.files.api.Attachments;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseAttachmentResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.PurchaseAttachmentMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInvoiceRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The supplier's bill (a scan or photo) and other papers attached to a purchase invoice (PUR-10, PLT-24). Seeing them
 * needs {@code purchase.invoice.view}, adding or removing {@code purchase.invoice.create}. Allowed types and the size
 * limit are the tenant's settings ({@code attachments.*}). A posted invoice may still get its scan later: the invoice
 * is not changed by it. OCR is not built; the bill's lines are keyed in or read by the import (PUR-16).
 */
@Service
public class PurchaseAttachmentService {

    static final String OWNER = "PURCHASE_INVOICE";

    private final PurchaseInvoiceRepository invoices;
    private final Attachments attachments;
    private final SettingsFacade settings;
    private final PurchaseAttachmentMapper mapper;
    private final Clock clock;

    PurchaseAttachmentService(PurchaseInvoiceRepository invoices, Attachments attachments, SettingsFacade settings,
            PurchaseAttachmentMapper mapper, Clock clock) {
        this.clock = clock;
        this.invoices = invoices;
        this.attachments = attachments;
        this.settings = settings;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<PurchaseAttachmentResponse> list(UUID invoiceId) {
        exists(invoiceId);
        return attachments.list(OWNER, invoiceId).stream().map(mapper::toResponse).toList();
    }

    @Transactional
    public PurchaseAttachmentResponse add(UUID invoiceId, String label, String name, byte[] bytes) {
        exists(invoiceId);
        Set<FileKind> allowed = EnumSet.noneOf(FileKind.class);
        if (settings.flag("attachments.allow_pdf")) {
            allowed.add(FileKind.PDF);
        }
        if (settings.flag("attachments.allow_images")) {
            allowed.add(FileKind.JPEG);
            allowed.add(FileKind.PNG);
        }
        long max = settings.number("attachments.max_mb") * 1024L * 1024L;
        LocalDate retainUntil = LocalDate.now(clock.withZone(ZoneId.of("Asia/Kolkata")))
                .plusYears(settings.number("attachments.retention_years"));
        return mapper.toResponse(attachments.add(OWNER, invoiceId, label, name, bytes, allowed, max, retainUntil));
    }

    @Transactional(readOnly = true)
    public StoredFileContent open(UUID invoiceId, UUID attachmentId) {
        exists(invoiceId);
        return attachments.open(OWNER, invoiceId, attachmentId).orElseThrow(PurchaseAttachmentService::missing);
    }

    @Transactional
    public void remove(UUID invoiceId, UUID attachmentId) {
        exists(invoiceId);
        if (!attachments.remove(OWNER, invoiceId, attachmentId, settings.flag("attachments.legal_hold"))) {
            throw missing();
        }
    }

    private void exists(UUID invoiceId) {
        if (!invoices.existsByTenantIdAndId(TenantContext.requireTenantId(), invoiceId)) {
            throw PurchaseErrors.notFound("PURCHASE_INVOICE_NOT_FOUND", "This purchase invoice doesn't exist.");
        }
    }

    private static MarunthagamException missing() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "PURCHASE_ATTACHMENT_NOT_FOUND",
                "This attachment doesn't exist.");
    }
}
