package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.taxation.api.TransferInvoicePosted;
import com.setupsworks.marunthagam.modules.taxation.domain.TransferInvoice;
import com.setupsworks.marunthagam.modules.taxation.domain.TransferInvoice.Site;
import com.setupsworks.marunthagam.modules.taxation.domain.TransferInvoiceLine;
import com.setupsworks.marunthagam.modules.taxation.domain.TransferInvoiceLine.Goods;
import com.setupsworks.marunthagam.modules.taxation.domain.TransferTax;
import com.setupsworks.marunthagam.modules.taxation.dto.request.CancelTransferInvoiceRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.response.TransferInvoiceResponse;
import com.setupsworks.marunthagam.modules.taxation.mapper.TransferInvoiceMapper;
import com.setupsworks.marunthagam.modules.taxation.repository.TransferInvoiceLineRepository;
import com.setupsworks.marunthagam.modules.taxation.repository.TransferInvoiceRepository;
import com.setupsworks.marunthagam.modules.taxation.repository.TransferInvoiceRepository.Transfer;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.InputTaxCredit;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The GST tax invoice of a stock transfer between two GSTINs (INV-08). Such a transfer is a supply (CGST Act s.25(4),
 * Schedule I item 2). Value (Rule 28): the batch's purchase rate, as on the challan; the invoice value is accepted where the
 * receiver takes full input tax credit, so a receiver that can't (composition, unregistered) is refused here and needs a
 * sales invoice. The rate is the medicine's HSN rate on the invoice date. Dated today, numbered from the sending branch's
 * "TTI" series, one live invoice per transfer, posted to the books of both branches, never edited. It can be cancelled only
 * while the goods are still in transit and in the month it was made; after that they go back on a new transfer.
 * The controller checks the permission; posting and cancelling also need the sending branch.
 */
@Service
public class TransferInvoiceService {

    private static final String MANAGE = "inventory.transfer.manage";
    static final String DOC_TYPE = "TTI";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final TransferInvoiceRepository invoices;
    private final TransferInvoiceLineRepository invoiceLines;
    private final TransferInvoiceMapper mapper;
    private final TaxRateDirectory rates;
    private final InputTaxCredit credit;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final BranchAccess branchAccess;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    TransferInvoiceService(TransferInvoiceRepository invoices, TransferInvoiceLineRepository invoiceLines,
            TransferInvoiceMapper mapper, TaxRateDirectory rates, InputTaxCredit credit, FinancialYearLookup years,
            NumberSeriesFacade numbers, BranchAccess branchAccess, PermissionChecker permissions, AuditRecorder audit,
            ApplicationEventPublisher events, Clock clock) {
        this.invoices = invoices;
        this.invoiceLines = invoiceLines;
        this.mapper = mapper;
        this.rates = rates;
        this.credit = credit;
        this.years = years;
        this.numbers = numbers;
        this.branchAccess = branchAccess;
        this.permissions = permissions;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    /** A line with its rate and tax, before the invoice has a number. */
    private record Taxed(Goods goods, BigDecimal gstRate, TransferTax tax) {
    }

    @Transactional(readOnly = true)
    public TransferInvoiceResponse get(UUID transferId) {
        UUID tenantId = TenantContext.requireTenantId();
        Transfer t = transfer(tenantId, transferId, false);
        return view(tenantId, t, ofTransfer(tenantId, transferId).orElseThrow(TransferInvoiceService::none));
    }

    /** Asking twice gives the first invoice: a transfer has one. */
    @Transactional
    public TransferInvoiceResponse post(UUID transferId) {
        UUID tenantId = TenantContext.requireTenantId();
        Transfer t = transfer(tenantId, transferId, true);
        requireSender(tenantId, t);
        Optional<TransferInvoice> earlier = ofTransfer(tenantId, transferId).filter(TransferInvoice::isPosted);
        if (earlier.isPresent()) {
            return view(tenantId, t, earlier.get());
        }
        if ("CANCELLED".equals(t.getStatus())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "TAXATION_TRANSFER_CANCELLED", "This transfer is cancelled, so it needs no tax invoice.");
        }
        Site from = mapper.toSite(invoices.findPlace(tenantId, t.getFromBranchId()));
        Site to = mapper.toSite(invoices.findPlace(tenantId, t.getToBranchId()));
        if (from.gstin() == null || to.gstin() == null || from.gstin().equals(to.gstin())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "TAXATION_TRANSFER_SAME_GSTIN",
                    "Both branches need a GSTIN, and two different ones. A move within one GSTIN goes on the delivery challan alone.");
        }
        if (!credit.claims(tenantId, from.branchId())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "TAXATION_TRANSFER_SENDER_NOT_REGULAR",
                    from.legalName() + " can't charge GST (composition or not registered), so it can't raise a tax invoice.");
        }
        if (!credit.claims(tenantId, to.branchId())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "TAXATION_TRANSFER_RECEIVER_NO_CREDIT",
                    to.legalName() + " can't take input tax credit, so the goods must be billed at their market value. Raise a sales invoice instead.");
        }
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        boolean inter = TransferTax.interState(from.gstin(), to.gstin());
        List<Taxed> lines = new ArrayList<>();
        for (Goods s : invoices.findSent(tenantId, transferId).stream().map(mapper::toGoods).toList()) {
            if (s.hsn() == null || s.hsn().isBlank()) {
                throw rateMissing(s.itemName() + " has no HSN code. Add it on the medicine first.", s);
            }
            TaxRateDirectory.Rate rate = rates.forHsn(s.hsn(), today)
                    .orElseThrow(() -> rateMissing("HSN " + s.hsn() + " (" + s.itemName() + ") has no GST rate for today. Add it under GST rates first.", s));
            if (rate.cess().signum() > 0) {
                throw rateMissing("HSN " + s.hsn() + " (" + s.itemName() + ") carries cess, which a transfer invoice can't show yet.", s);
            }
            lines.add(new Taxed(s, rate.rate(), TransferTax.of(s.qty(), s.rate(), rate.rate(), inter)));
        }
        BigDecimal taxable = sum(lines, TransferTax::taxable);
        if (taxable.signum() <= 0) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "TAXATION_TRANSFER_NO_VALUE",
                    "These batches have no purchase rate, so the goods have no value to invoice.");
        }
        BigDecimal cgst = sum(lines, TransferTax::cgst);
        BigDecimal sgst = sum(lines, TransferTax::sgst);
        BigDecimal igst = sum(lines, TransferTax::igst);
        UUID fyId = years.forBranchOn(from.branchId(), today).orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION,
                "TAXATION_TRANSFER_NO_FINANCIAL_YEAR", "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(from.branchId(), DOC_TYPE, fyId, null).number();
        TransferInvoice v = invoices.saveAndFlush(new TransferInvoice(tenantId, transferId, from, to, fyId, docNo, today, inter,
                new TransferInvoice.Totals(taxable, cgst, sgst, igst), TenantContext.userId().orElse(null), clock.instant()));
        invoiceLines.saveAllAndFlush(lines.stream().map(l -> new TransferInvoiceLine(v, l.goods(), l.gstRate(), l.tax())).toList());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_TRANSFER, transferId, "Tax invoice " + docNo + " for stock transfer " + t.getDocNo())
                .after(Map.of("docNo", docNo, "taxable", money(taxable), "total", money(v.getGrandTotal()))));
        events.publishEvent(event(tenantId, v, false));
        return view(tenantId, t, v);
    }

    @Transactional
    public TransferInvoiceResponse cancel(UUID transferId, CancelTransferInvoiceRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        Transfer t = transfer(tenantId, transferId, true);
        requireSender(tenantId, t);
        TransferInvoice v = ofTransfer(tenantId, transferId).filter(TransferInvoice::isPosted).orElseThrow(TransferInvoiceService::none);
        if (!"IN_TRANSIT".equals(t.getStatus())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "TAXATION_TRANSFER_RECEIVED",
                    "The goods were received, so this invoice stands. Send them back with a new transfer.");
        }
        if (!sameMonth(v)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "TAXATION_TRANSFER_PERIOD_PASSED",
                    "This invoice belongs to an earlier month's GST return. Receive the goods and send them back with a new transfer.");
        }
        String reason = request.reason() == null ? "" : request.reason().trim();
        if (reason.length() < 3 || reason.length() > 200 || reason.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(ErrorKind.INVALID, "TAXATION_TRANSFER_REASON_INVALID", "Give a reason of 3 to 200 characters.").setProperty("field", "reason");
        }
        v.cancel(reason, TenantContext.userId().orElse(null), clock.instant());
        invoices.flush();
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.STOCK_TRANSFER, transferId, "Cancelled tax invoice " + v.getDocNo() + ": " + reason));
        events.publishEvent(event(tenantId, v, true));
        return view(tenantId, t, v);
    }

    // ------------------------------------------------------------------ helpers

    private static TransferInvoicePosted event(UUID tenantId, TransferInvoice v, boolean cancelled) {
        return new TransferInvoicePosted(tenantId, v.getId(), v.getFromBranchId(), v.getToBranchId(), v.getDocNo(), v.getDocDate(), v.getTaxableTotal(), v.getCgstTotal(), v.getSgstTotal(), v.getIgstTotal(), cancelled);
    }

    private Transfer transfer(UUID tenantId, UUID id, boolean forUpdate) {
        return (forUpdate ? invoices.findTransferForUpdate(tenantId, id) : invoices.findTransfer(tenantId, id)).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_TRANSFER_NOT_FOUND", "This stock transfer doesn't exist."));
    }

    private boolean sends(UUID tenantId, Transfer t) {
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), List.of(t.getFromBranchId())).contains(t.getFromBranchId());
    }

    private void requireSender(UUID tenantId, Transfer t) {
        if (!sends(tenantId, t)) {
            throw new MarunthagamException(ErrorKind.FORBIDDEN, "TAXATION_TRANSFER_NOT_YOUR_BRANCH", "Only someone who works at the sending branch can do this.");
        }
    }

    private boolean sameMonth(TransferInvoice v) {
        return YearMonth.from(v.getDocDate()).equals(YearMonth.now(clock.withZone(INDIA)));
    }

    private static MarunthagamException none() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "TAXATION_TRANSFER_INVOICE_NOT_FOUND", "This transfer has no tax invoice.");
    }

    private static MarunthagamException rateMissing(String message, Goods s) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "TAXATION_TRANSFER_RATE_MISSING", message).setProperty("itemId", s.itemId().toString());
    }

    private static BigDecimal sum(List<Taxed> lines, Function<TransferTax, BigDecimal> f) {
        return lines.stream().map(Taxed::tax).map(f).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    private static String money(BigDecimal v) {
        return TaxSum.money(v);
    }

    /** The live invoice of the transfer, else the last cancelled one. */
    private Optional<TransferInvoice> ofTransfer(UUID tenantId, UUID transferId) {
        return invoices.findOfTransfer(tenantId, transferId, Limit.of(1)).stream().findFirst();
    }

    private TransferInvoiceResponse view(UUID tenantId, Transfer t, TransferInvoice v) {
        boolean canCancel = v.isPosted() && "IN_TRANSIT".equals(t.getStatus()) && sameMonth(v) && permissions.has(MANAGE) && sends(tenantId, t);
        return mapper.toResponse(v, t.getDocNo(), invoiceLines.findOfInvoice(tenantId, v.getId()), canCancel);
    }
}
