package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import com.setupsworks.marunthagam.modules.party.api.CustomerTerms;
import com.setupsworks.marunthagam.modules.sales.repository.TradeInvoiceStore;
import com.setupsworks.marunthagam.modules.sales.repository.TradeInvoiceStore.Buyer;
import com.setupsworks.marunthagam.modules.sales.repository.TradeInvoiceStore.LineExtra;
import com.setupsworks.marunthagam.modules.sales.repository.TradeInvoiceStore.Snapshot;
import com.setupsworks.marunthagam.modules.sales.repository.WholesaleInvoiceStore;
import com.setupsworks.marunthagam.modules.sales.service.SalesInvoiceService.InvoiceDetail;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;

import io.swagger.v3.oas.annotations.media.Schema;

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

    @Schema(name = "SalesPrintTradeLine")
    public record TradeLine(int lineNo, String pack, String maker, String makerName, String amount) {
    }

    @Schema(name = "SalesPrintTradeCharge")
    public record TradeCharge(String kind, String label, String amount) {
    }

    /**
     * {@code amount} on a line is quantity times rate, before discount and GST, so the lines add up to the sub total.
     * {@code freight} is always given; {@code charges} are the other kinds billed. {@code creditNotes} is the total of the posted
     * credit notes against this invoice and {@code payable} the invoice less them; the invoice's own total never changes.
     * {@code outstanding} and {@code dueBills} are null on an invoice posted before they were kept.
     */
    @Schema(name = "SalesPrintTrade")
    public record Trade(String buyerCode, String buyerAddress, String buyerPincode, String buyerPhone, String buyerLicences,
            String placeOfSupply, String salesAgent, String salesAgentPhone, LocalDate dueDate, String orderNo, LocalDate orderDate,
            String transporter, String vehicleNo, String lrNo, LocalDate lrDate, Integer cases, String totalQty, int totalItems,
            List<TradeLine> lines, List<String> gstRates, String freight, List<TradeCharge> charges, String tcs, String creditNotes,
            String payable, String outstanding, Integer dueBills) {
    }

    private final TradeInvoiceStore store;
    private final WholesaleInvoiceStore wholesale;
    private final CustomerTerms terms;
    private final CustomerDues dues;
    private final LookupLists lookups;

    TradeInvoiceFacts(TradeInvoiceStore store, WholesaleInvoiceStore wholesale, CustomerTerms terms, CustomerDues dues, LookupLists lookups) {
        this.store = store;
        this.wholesale = wholesale;
        this.terms = terms;
        this.dues = dues;
        this.lookups = lookups;
    }

    /** What to keep on a wholesale invoice that has just been posted. Call it after the status changed, so the dues include it. */
    Snapshot now(UUID tenantId, UUID partyId, LocalDate docDate) {
        CustomerDues.Dues owed = dues.of(tenantId, partyId);
        return new Snapshot(buyer(tenantId, partyId, docDate), dueDate(tenantId, partyId, docDate), owed.outstanding(), owed.openBills());
    }

    /** Null for a retail bill. */
    Trade of(UUID tenantId, InvoiceDetail inv) {
        if (!WHOLESALE.equals(inv.saleType())) {
            return null;
        }
        UUID partyId = inv.customer() == null ? null : inv.customer().partyId();
        Snapshot kept = store.kept(tenantId, inv.id()).orElseThrow();
        if (kept.dueDate() == null && partyId != null) {
            kept = new Snapshot(buyer(tenantId, partyId, inv.docDate()), dueDate(tenantId, partyId, inv.docDate()), null, null);
        }
        Buyer b = kept.buyer();
        var dispatch = wholesale.dispatch(tenantId, inv.id()).orElse(null);
        var charged = wholesale.charges(tenantId, inv.id());
        Map<String, String> labels = lookups.options("invoice_charge_kind").stream()
                .collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
        BigDecimal freight = charged.stream().filter(c -> FREIGHT.equals(c.kind())).map(WholesaleInvoiceStore.Charge::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        List<TradeCharge> others = charged.stream().filter(c -> !FREIGHT.equals(c.kind()))
                .map(c -> new TradeCharge(c.kind(), labels.getOrDefault(c.kind(), c.kind()), money(c.amount()))).toList();
        BigDecimal credited = wholesale.creditNotes(tenantId, inv.id()).stream().map(WholesaleInvoiceStore.CreditNote::total)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<Integer, LineExtra> extras = store.lines(tenantId, inv.id()).stream()
                .collect(Collectors.toMap(LineExtra::lineNo, Function.identity()));
        List<TradeLine> lines = inv.lines().stream().map(l -> {
            LineExtra x = extras.get(l.lineNo());
            String maker = x == null ? null : x.manufacturerName();
            return new TradeLine(l.lineNo(), x == null ? null : x.packLabel(), shortMaker(maker), maker,
                    money(new BigDecimal(l.taxable()).add(new BigDecimal(l.discount()))));
        }).toList();
        BigDecimal quantity = inv.lines().stream().map(l -> new BigDecimal(l.qty()).add(new BigDecimal(l.freeQty())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Trade(b.code(), b.address(), b.pincode(), b.phone(), b.licences() == null ? inv.buyerDl() : b.licences(),
                inv.counter() == null ? null : inv.counter().placeOfSupply(), b.salesmanName(), localPhone(b.salesmanMobile()),
                kept.dueDate() == null ? inv.docDate() : kept.dueDate(),
                dispatch == null ? null : dispatch.orderNo(), dispatch == null ? null : dispatch.orderDate(),
                dispatch == null ? null : dispatch.transporterName(), dispatch == null ? null : dispatch.vehicleNo(),
                dispatch == null ? null : dispatch.lrNo(), dispatch == null ? null : dispatch.lrDate(),
                dispatch == null ? null : dispatch.cases(), quantity.stripTrailingZeros().toPlainString(), lines.size(), lines,
                gstRates(tenantId, inv), money(freight), others, inv.tcsAmount(), money(credited),
                money(new BigDecimal(inv.totals().net()).subtract(credited)),
                kept.outstanding() == null ? null : money(kept.outstanding()), kept.dueBills());
    }

    /** The charges of an invoice that carry GST, for its GST summary; empty for a bill without any. */
    List<WholesaleInvoiceStore.Charge> taxedCharges(UUID tenantId, InvoiceDetail inv) {
        return WHOLESALE.equals(inv.saleType())
                ? wholesale.charges(tenantId, inv.id()).stream().filter(c -> c.gstAmount().signum() != 0).toList() : List.of();
    }

    private Buyer buyer(UUID tenantId, UUID partyId, LocalDate on) {
        return store.buyer(tenantId, partyId, on).orElse(new Buyer(null, null, null, null, null, null, null, null));
    }

    private LocalDate dueDate(UUID tenantId, UUID partyId, LocalDate docDate) {
        Integer days = terms.find(tenantId, partyId).map(CustomerTerms.Terms::creditDays).orElse(null);
        return days == null ? docDate : docDate.plusDays(days);
    }

    /** The business's own rates on that date plus any on the invoice, lowest first; a bill of supply has none. */
    private List<String> gstRates(UUID tenantId, InvoiceDetail inv) {
        if (inv.billOfSupply()) {
            return List.of();
        }
        TreeSet<BigDecimal> rates = new TreeSet<>(store.gstRates(tenantId, inv.docDate()));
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
