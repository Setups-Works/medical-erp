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

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.taxation.api.TransferInvoicePosted;
import com.setupsworks.marunthagam.modules.taxation.domain.TransferTax;
import com.setupsworks.marunthagam.modules.taxation.repository.TransferInvoiceStore;
import com.setupsworks.marunthagam.modules.taxation.repository.TransferInvoiceStore.Invoice;
import com.setupsworks.marunthagam.modules.taxation.repository.TransferInvoiceStore.Line;
import com.setupsworks.marunthagam.modules.taxation.repository.TransferInvoiceStore.Site;
import com.setupsworks.marunthagam.modules.taxation.repository.TransferInvoiceStore.Transfer;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.InputTaxCredit;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The GST tax invoice of a stock transfer between two GSTINs (INV-08). Such a transfer is a supply (CGST Act s.25(4),
 * Schedule I item 2). Value (Rule 28): the batch's purchase rate, as on the challan; the invoice value is accepted where the
 * receiver takes full input tax credit, so a receiver that can't (composition, unregistered) is refused here and needs a
 * sales invoice. The rate is the medicine's HSN rate on the invoice date. Dated today, numbered from the sending branch's
 * "TTI" series, one live invoice per transfer, posted to the books of both branches, never edited. It can be cancelled only
 * while the goods are still in transit and in the month it was made; after that they go back on a new transfer.
 * Needs inventory.transfer.manage at the sending branch; reading needs inventory.transfer.view.
 */
@Service
public class TransferInvoiceService {

    static final String VIEW = "inventory.transfer.view";
    static final String MANAGE = "inventory.transfer.manage";
    static final String DOC_TYPE = "TTI";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Schema(name = "TransferInvoiceParty")
    public record PartyView(String name, String gstin, String address) {
    }

    @Schema(name = "TransferInvoiceLine")
    public record LineView(int lineNo, String itemName, String hsn, String batchNo, LocalDate expiry, String qty, String rate,
            String taxable, String gstRate, String cgst, String sgst, String igst) {
    }

    @Schema(name = "TransferInvoice")
    public record View(UUID id, UUID transferId, String transferNo, String docNo, LocalDate docDate, String status, String cancelReason,
            PartyView from, PartyView to, String placeOfSupply, boolean interState, List<LineView> lines, String taxableTotal,
            String cgstTotal, String sgstTotal, String igstTotal, String grandTotal, boolean canCancel) {
    }

    private final TransferInvoiceStore store;
    private final TaxRateDirectory rates;
    private final InputTaxCredit credit;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final BranchAccess branchAccess;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    TransferInvoiceService(TransferInvoiceStore store, TaxRateDirectory rates, InputTaxCredit credit, FinancialYearLookup years,
            NumberSeriesFacade numbers, BranchAccess branchAccess, PermissionChecker permissions, AuditRecorder audit,
            ApplicationEventPublisher events, Clock clock) {
        this.store = store;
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

    @Transactional(readOnly = true)
    public View get(UUID transferId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Transfer t = transfer(tenantId, transferId, false);
        return view(tenantId, t, store.ofTransfer(tenantId, transferId).orElseThrow(TransferInvoiceService::none));
    }

    /** Asking twice gives the first invoice: a transfer has one. */
    @Transactional
    public View post(UUID transferId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Transfer t = transfer(tenantId, transferId, true);
        requireSender(tenantId, t);
        Optional<Invoice> earlier = store.ofTransfer(tenantId, transferId).filter(v -> "POSTED".equals(v.status()));
        if (earlier.isPresent()) {
            return view(tenantId, t, earlier.get());
        }
        if ("CANCELLED".equals(t.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TAXATION_TRANSFER_CANCELLED", "This transfer is cancelled, so it needs no tax invoice.");
        }
        Site from = store.site(tenantId, t.fromBranchId());
        Site to = store.site(tenantId, t.toBranchId());
        if (from.gstin() == null || to.gstin() == null || from.gstin().equals(to.gstin())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TAXATION_TRANSFER_SAME_GSTIN",
                    "Both branches need a GSTIN, and two different ones. A move within one GSTIN goes on the delivery challan alone.");
        }
        if (!credit.claims(tenantId, from.branchId())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TAXATION_TRANSFER_SENDER_NOT_REGULAR",
                    from.legalName() + " can't charge GST (composition or not registered), so it can't raise a tax invoice.");
        }
        if (!credit.claims(tenantId, to.branchId())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TAXATION_TRANSFER_RECEIVER_NO_CREDIT",
                    to.legalName() + " can't take input tax credit, so the goods must be billed at their market value. Raise a sales invoice instead.");
        }
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        boolean inter = TransferTax.interState(from.gstin(), to.gstin());
        List<Line> lines = new ArrayList<>();
        for (TransferInvoiceStore.Sent s : store.lines(tenantId, transferId)) {
            if (s.hsn() == null || s.hsn().isBlank()) {
                throw rateMissing(s.itemName() + " has no HSN code. Add it on the medicine first.", s);
            }
            TaxRateDirectory.Rate rate = rates.forHsn(s.hsn(), today)
                    .orElseThrow(() -> rateMissing("HSN " + s.hsn() + " (" + s.itemName() + ") has no GST rate for today. Add it under GST rates first.", s));
            if (rate.cess().signum() > 0) {
                throw rateMissing("HSN " + s.hsn() + " (" + s.itemName() + ") carries cess, which a transfer invoice can't show yet.", s);
            }
            TransferTax tax = TransferTax.of(s.qty(), s.purchaseRate(), rate.rate(), inter);
            lines.add(new Line(s.lineNo(), s.itemId(), s.itemName(), s.hsn(), s.batchNo(), s.expiry(), s.qty(), s.purchaseRate(), tax.taxable(),
                    rate.rate(), tax.cgst(), tax.sgst(), tax.igst()));
        }
        BigDecimal taxable = sum(lines, Line::taxable);
        if (taxable.signum() <= 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TAXATION_TRANSFER_NO_VALUE",
                    "These batches have no purchase rate, so the goods have no value to invoice.");
        }
        BigDecimal cgst = sum(lines, Line::cgst);
        BigDecimal sgst = sum(lines, Line::sgst);
        BigDecimal igst = sum(lines, Line::igst);
        UUID fyId = years.forBranchOn(from.branchId(), today).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY,
                "TAXATION_TRANSFER_NO_FINANCIAL_YEAR", "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(from.branchId(), DOC_TYPE, fyId, null).number();
        Invoice v = new Invoice(Uuids.v7(), transferId, from.companyId(), to.companyId(), from.branchId(), to.branchId(), fyId, docNo, today,
                from.legalName(), from.gstin(), from.address(), to.legalName(), to.gstin(), to.address(), to.gstin().substring(0, 2), inter, taxable,
                cgst, sgst, igst, taxable.add(cgst).add(sgst).add(igst), "POSTED", null, null);
        store.insert(tenantId, v, lines, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_TRANSFER, transferId, "Tax invoice " + docNo + " for stock transfer " + t.docNo())
                .after(Map.of("docNo", docNo, "taxable", money(taxable), "total", money(v.grandTotal()))));
        events.publishEvent(event(tenantId, v, false));
        return view(tenantId, t, v);
    }

    @Transactional
    public View cancel(UUID transferId, String reasonText) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Transfer t = transfer(tenantId, transferId, true);
        requireSender(tenantId, t);
        Invoice v = store.ofTransfer(tenantId, transferId).filter(x -> "POSTED".equals(x.status())).orElseThrow(TransferInvoiceService::none);
        if (!"IN_TRANSIT".equals(t.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TAXATION_TRANSFER_RECEIVED",
                    "The goods were received, so this invoice stands. Send them back with a new transfer.");
        }
        if (!sameMonth(v)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TAXATION_TRANSFER_PERIOD_PASSED",
                    "This invoice belongs to an earlier month's GST return. Receive the goods and send them back with a new transfer.");
        }
        String reason = reasonText == null ? "" : reasonText.trim();
        if (reason.length() < 3 || reason.length() > 200 || reason.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAXATION_TRANSFER_REASON_INVALID", "Give a reason of 3 to 200 characters.").setProperty("field", "reason");
        }
        store.cancel(tenantId, v.id(), reason, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.STOCK_TRANSFER, transferId, "Cancelled tax invoice " + v.docNo() + ": " + reason));
        events.publishEvent(event(tenantId, v, true));
        return view(tenantId, t, store.ofTransfer(tenantId, transferId).orElseThrow());
    }

    // ------------------------------------------------------------------ helpers

    private static TransferInvoicePosted event(UUID tenantId, Invoice v, boolean cancelled) {
        return new TransferInvoicePosted(tenantId, v.id(), v.fromBranchId(), v.toBranchId(), v.docNo(), v.docDate(), v.taxable(), v.cgst(), v.sgst(), v.igst(), cancelled);
    }

    private Transfer transfer(UUID tenantId, UUID id, boolean forUpdate) {
        return store.transfer(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_TRANSFER_NOT_FOUND", "This stock transfer doesn't exist."));
    }

    private boolean sends(UUID tenantId, Transfer t) {
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), List.of(t.fromBranchId())).contains(t.fromBranchId());
    }

    private void requireSender(UUID tenantId, Transfer t) {
        if (!sends(tenantId, t)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "TAXATION_TRANSFER_NOT_YOUR_BRANCH", "Only someone who works at the sending branch can do this.");
        }
    }

    private boolean sameMonth(Invoice v) {
        return YearMonth.from(v.docDate()).equals(YearMonth.now(clock.withZone(INDIA)));
    }

    private static MarunthagamException none() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "TAXATION_TRANSFER_INVOICE_NOT_FOUND", "This transfer has no tax invoice.");
    }

    private static MarunthagamException rateMissing(String message, TransferInvoiceStore.Sent s) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TAXATION_TRANSFER_RATE_MISSING", message).setProperty("itemId", s.itemId().toString());
    }

    private static BigDecimal sum(List<Line> lines, Function<Line, BigDecimal> f) {
        return lines.stream().map(f).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    private static String money(BigDecimal v) {
        return TaxSum.money(v);
    }

    private static String plain(BigDecimal v) {
        return v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }

    private View view(UUID tenantId, Transfer t, Invoice v) {
        List<LineView> lines = store.invoiceLines(tenantId, v.id()).stream().map(l -> new LineView(l.lineNo(), l.itemName(), l.hsn(), l.batchNo(), l.expiry(),
                plain(l.qty()), plain(l.rate()), money(l.taxable()), plain(l.gstRate()), money(l.cgst()), money(l.sgst()), money(l.igst()))).toList();
        boolean canCancel = "POSTED".equals(v.status()) && "IN_TRANSIT".equals(t.status()) && sameMonth(v) && permissions.has(MANAGE) && sends(tenantId, t);
        return new View(v.id(), t.id(), t.docNo(), v.docNo(), v.docDate(), v.status(), v.cancelReason(), new PartyView(v.fromName(), v.fromGstin(), v.fromAddress()),
                new PartyView(v.toName(), v.toGstin(), v.toAddress()), v.placeOfSupply(), v.interState(), lines, money(v.taxable()), money(v.cgst()), money(v.sgst()),
                money(v.igst()), money(v.grandTotal()), canCancel);
    }
}
