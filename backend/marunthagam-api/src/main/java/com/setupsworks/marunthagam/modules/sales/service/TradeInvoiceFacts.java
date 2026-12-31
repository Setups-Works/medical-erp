package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import com.setupsworks.marunthagam.modules.party.api.CustomerTerms;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceCharge;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceDispatch;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SalesLine;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTradeChargeResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTradeLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTradeResponse;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceDispatchRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReferenceRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;

import org.springframework.stereotype.Component;

/**
 * What the printed wholesale invoice (DOC-07) shows besides the invoice: the buyer, the salesman, the due date, the dues, the
 * transport, the charges and the totals of the goods. The print page and the PDF both read it here, so they always agree.
 *
 * <p>Rules (docs/product/DOCUMENT_FIELDS.md §3 and §3a): due date = invoice date + the retailer's credit days, and the invoice
 * date itself when no credit days are set; the dues are those right after the invoice was posted, this one included. An invoice
 * posted before these were kept shows today's masters and no dues.
 */
@Component
public class TradeInvoiceFacts {

    static final String WHOLESALE = "WHOLESALE";
    private static final String FREIGHT = "FREIGHT";
    /** As the trade prints makers: the first three letters. */
    private static final int MAKER_LETTERS = 3;

    private static final SalesInvoice.TradeTerms NOTHING_KEPT =
            new SalesInvoice.TradeTerms(null, null, null, null, null, null, null, null, null, null, null);

    private final SalesInvoiceRepository invoices;
    private final InvoiceReadRepository reads;
    private final InvoiceReferenceRepository references;
    private final InvoiceDispatchRepository dispatches;
    private final CustomerTerms terms;
    private final CustomerDues dues;
    private final LookupLists lookups;

    TradeInvoiceFacts(SalesInvoiceRepository invoices, InvoiceReadRepository reads, InvoiceReferenceRepository references,
            InvoiceDispatchRepository dispatches, CustomerTerms terms, CustomerDues dues, LookupLists lookups) {
        this.invoices = invoices;
        this.reads = reads;
        this.references = references;
        this.dispatches = dispatches;
        this.terms = terms;
        this.dues = dues;
        this.lookups = lookups;
    }

    /** What to keep on a wholesale invoice that has just been posted. Call it after the status changed, so the dues include it. */
    SalesInvoice.TradeTerms now(UUID tenantId, UUID partyId, LocalDate docDate) {
        CustomerDues.Dues owed = dues.of(tenantId, partyId);
        return terms(tenantId, partyId, docDate, owed.outstanding(), owed.openBills());
    }

    /** Null for a retail bill. */
    SalesPrintTradeResponse of(UUID tenantId, SalesInvoiceDetailResponse inv) {
        if (!WHOLESALE.equals(inv.saleType())) {
            return null;
        }
        UUID partyId = inv.customer() == null ? null : inv.customer().partyId();
        SalesInvoice invoice = invoice(tenantId, inv);
        SalesInvoice.TradeTerms kept = invoice.getTradeTerms();
        if (kept == null || kept.dueDate() == null) {
            kept = partyId == null ? NOTHING_KEPT : terms(tenantId, partyId, inv.docDate(), null, null);
        }
        var dispatch = dispatches.findByTenantIdAndInvoiceId(tenantId, inv.id()).map(InvoiceDispatch::getDetails).orElse(null);
        List<InvoiceCharge.Billed> charged = invoice.getCharges().stream().map(InvoiceCharge::getBilled).toList();
        Map<String, String> labels = lookups.options("invoice_charge_kind").stream()
                .collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
        BigDecimal freight = charged.stream().filter(c -> FREIGHT.equals(c.kind())).map(InvoiceCharge.Billed::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        List<SalesPrintTradeChargeResponse> others = charged.stream().filter(c -> !FREIGHT.equals(c.kind()))
                .map(c -> new SalesPrintTradeChargeResponse(c.kind(), labels.getOrDefault(c.kind(), c.kind()), money(c.amount()))).toList();
        BigDecimal credited = reads.findCreditNotes(tenantId, inv.id()).stream().map(InvoiceReadRepository.CreditNote::getTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<Integer, SalesLine.Goods> goods = invoice.getLines().stream()
                .collect(Collectors.toMap(SalesLine::getLineNo, SalesLine::getGoods));
        List<SalesPrintTradeLineResponse> lines = inv.lines().stream().map(l -> {
            SalesLine.Goods x = goods.get(l.lineNo());
            String maker = x == null ? null : x.manufacturerName();
            return new SalesPrintTradeLineResponse(l.lineNo(), x == null ? null : x.packLabel(), shortMaker(maker), maker,
                    money(new BigDecimal(l.taxable()).add(new BigDecimal(l.discount()))));
        }).toList();
        BigDecimal quantity = inv.lines().stream().map(l -> new BigDecimal(l.qty()).add(new BigDecimal(l.freeQty())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new SalesPrintTradeResponse(kept.buyerCode(), kept.buyerAddress(), kept.buyerPincode(), kept.buyerPhone(),
                kept.buyerLicences() == null ? inv.buyerDl() : kept.buyerLicences(),
                inv.counter() == null ? null : inv.counter().placeOfSupply(), kept.salesmanName(), localPhone(kept.salesmanMobile()),
                kept.dueDate() == null ? inv.docDate() : kept.dueDate(),
                dispatch == null ? null : dispatch.orderNo(), dispatch == null ? null : dispatch.orderDate(),
                dispatch == null ? null : dispatch.transporterName(), dispatch == null ? null : dispatch.vehicleNo(),
                dispatch == null ? null : dispatch.lrNo(), dispatch == null ? null : dispatch.lrDate(),
                dispatch == null ? null : dispatch.cases(), quantity.stripTrailingZeros().toPlainString(), lines.size(), lines,
                gstRates(tenantId, inv), money(freight), others, inv.tcsAmount(), money(credited),
                money(new BigDecimal(inv.totals().net()).subtract(credited)),
                kept.outstandingTotal() == null ? null : money(kept.outstandingTotal()), kept.dueBillCount());
    }

    /** The charges of an invoice that carry GST, for its GST summary; empty for a bill without any. */
    List<InvoiceCharge.Billed> taxedCharges(UUID tenantId, SalesInvoiceDetailResponse inv) {
        return WHOLESALE.equals(inv.saleType())
                ? invoice(tenantId, inv).getCharges().stream().map(InvoiceCharge::getBilled).filter(c -> c.gstAmount().signum() != 0).toList() : List.of();
    }

    private SalesInvoice invoice(UUID tenantId, SalesInvoiceDetailResponse inv) {
        return invoices.findByTenantIdAndIdAndStatusNot(tenantId, inv.id(), SalesInvoiceStatus.DRAFT).orElseThrow();
    }

    private SalesInvoice.TradeTerms terms(UUID tenantId, UUID partyId, LocalDate docDate, BigDecimal outstanding, Integer dueBills) {
        LocalDate due = dueDate(tenantId, partyId, docDate);
        return references.findTradeBuyer(tenantId, partyId, docDate)
                .map(b -> new SalesInvoice.TradeTerms(due, b.getSalesmanId(), b.getSalesmanName(), b.getSalesmanMobile(), b.getCode(), b.getAddress(),
                        b.getPincode(), b.getPhone(), b.getLicences(), outstanding, dueBills))
                .orElse(new SalesInvoice.TradeTerms(due, null, null, null, null, null, null, null, null, outstanding, dueBills));
    }

    private LocalDate dueDate(UUID tenantId, UUID partyId, LocalDate docDate) {
        Integer days = terms.find(tenantId, partyId).map(CustomerTerms.Terms::creditDays).orElse(null);
        return days == null ? docDate : docDate.plusDays(days);
    }

    /** The business's own rates on that date plus any on the invoice, lowest first; a bill of supply has none. */
    private List<String> gstRates(UUID tenantId, SalesInvoiceDetailResponse inv) {
        if (inv.billOfSupply()) {
            return List.of();
        }
        TreeSet<BigDecimal> rates = new TreeSet<>(references.findGstRates(tenantId, inv.docDate()));
        inv.lines().forEach(l -> rates.add(new BigDecimal(l.gstRate())));
        return rates.stream().map(r -> r.setScale(2, RoundingMode.HALF_UP).toPlainString()).toList();
    }

    static String shortMaker(String name) {
        String letters = name == null ? "" : name.replaceAll("[^\\p{L}\\p{N}]", "");
        return letters.isEmpty() ? null : letters.substring(0, Math.min(MAKER_LETTERS, letters.length())).toUpperCase(Locale.ROOT);
    }

    private static String localPhone(String mobile) {
        return mobile == null ? null : mobile.replaceFirst("^\\+91", "");
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
