package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.api.CustomerTerms;
import com.setupsworks.marunthagam.modules.pricing.api.SaleSchemes;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceDraft;
import com.setupsworks.marunthagam.modules.sales.domain.SaleType;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SalesLine;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesInvoiceQuoteRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDraftChargeResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDraftLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDraftResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceQuoteBuyerResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceQuoteLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceQuoteResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceQuoteTaxResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesInvoiceMapper;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.mapper.WholesaleInvoiceMapper;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceDispatchRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReferenceRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the invoice form reads while an invoice is typed: what it comes to so far, and a saved draft to go on with. Writes nothing. */
@Service
public class SalesInvoiceDraftService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final SalesInvoiceService invoices;
    private final SalesInvoiceRepository rows;
    private final InvoiceDispatchRepository dispatches;
    private final InvoiceReferenceRepository references;
    private final SalesInvoiceMapper mapper;
    private final WholesaleInvoiceMapper wholesaleMapper;
    private final DistributorRateService rates;
    private final CustomerTerms terms;
    private final SaleSchemes schemes;
    private final PermissionChecker permissions;

    SalesInvoiceDraftService(SalesInvoiceService invoices, SalesInvoiceRepository rows, InvoiceDispatchRepository dispatches,
            InvoiceReferenceRepository references, SalesInvoiceMapper mapper, WholesaleInvoiceMapper wholesaleMapper, DistributorRateService rates,
            CustomerTerms terms, SaleSchemes schemes, PermissionChecker permissions) {
        this.invoices = invoices;
        this.rows = rows;
        this.dispatches = dispatches;
        this.references = references;
        this.mapper = mapper;
        this.wholesaleMapper = wholesaleMapper;
        this.rates = rates;
        this.terms = terms;
        this.schemes = schemes;
        this.permissions = permissions;
    }

    /** The same sums as posting makes, so what is shown while typing is what is billed. */
    @Transactional(readOnly = true)
    public SalesInvoiceQuoteResponse quote(SalesInvoiceQuoteRequest request) {
        permissions.require(SalesInvoiceService.CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        InvoiceDraft in = mapper.toDraft(request);
        SalesInvoiceService.Priced p = invoices.price(tenantId, in, true);
        boolean wholesale = SaleType.WHOLESALE.name().equalsIgnoreCase(request.saleType().trim());
        var free = wholesale ? schemes.of(tenantId, in.partyId(), in.lines().stream().map(InvoiceDraft.Line::itemId).distinct().toList(), p.day()).free()
                : Map.<UUID, SaleSchemes.FreeSlab>of();
        List<SalesInvoiceQuoteLineResponse> lines = new ArrayList<>();
        Map<BigDecimal, BigDecimal[]> taxes = new TreeMap<>();
        for (SalesInvoiceService.NewLine l : p.rows()) {
            SalesLine.Amounts a = l.amounts();
            add(taxes, a.gstRate(), a.taxable(), a.cgst(), a.sgst(), a.igst());
            if (l.from() < lines.size()) {
                continue; // the free goods of the line before
            }
            SaleSchemes.FreeSlab slab = free.get(l.goods().itemId());
            BigDecimal given = slab == null ? BigDecimal.ZERO : slab.freeFor(l.qty());
            lines.add(new SalesInvoiceQuoteLineResponse(SalesText.rate(a.rate()), SalesText.plain(a.gstRate()), SalesText.amount(a.taxable()),
                    SalesText.amount(a.cgst().add(a.sgst()).add(a.igst())), SalesText.amount(a.lineTotal()), given.signum() > 0 ? SalesText.plain(given) : null));
        }
        SalesInvoice.Totals t = p.totals();
        return new SalesInvoiceQuoteResponse(p.day(), !p.intra(), p.billOfSupply(),
                references.findSellerLicence(tenantId, in.branchId(), wholesale ? "DRUG_WHOLESALE" : "DRUG_RETAIL").orElse(null),
                in.partyId() == null ? null : buyer(tenantId, in.partyId(), p), lines,
                taxes.entrySet().stream().filter(e -> e.getValue()[0].signum() != 0).map(e -> new SalesInvoiceQuoteTaxResponse(SalesText.plain(e.getKey()),
                        SalesText.amount(e.getValue()[0]), SalesText.amount(e.getValue()[1]), SalesText.amount(e.getValue()[2]), SalesText.amount(e.getValue()[3]))).toList(),
                SalesText.amount(t.grossTotal()), SalesText.amount(t.discountTotal()), SalesText.amount(t.taxableTotal()), SalesText.amount(t.cgstTotal()),
                SalesText.amount(t.sgstTotal()), SalesText.amount(t.igstTotal()), SalesText.amount(p.chargesTotal()), SalesText.amount(p.chargesGst()),
                SalesText.amount(t.roundOff()), SalesText.amount(t.grandTotal()));
    }

    private static void add(Map<BigDecimal, BigDecimal[]> taxes, BigDecimal rate, BigDecimal... amounts) {
        BigDecimal[] sum = taxes.computeIfAbsent(rate, r -> new BigDecimal[] { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO });
        for (int i = 0; i < sum.length; i++) {
            sum[i] = sum[i].add(amounts[i]);
        }
    }

    private SalesInvoiceQuoteBuyerResponse buyer(UUID tenantId, UUID partyId, SalesInvoiceService.Priced p) {
        var trade = references.findTradeBuyer(tenantId, partyId, p.day()).orElse(null);
        Integer days = terms.find(tenantId, partyId).map(CustomerTerms.Terms::creditDays).orElse(null);
        LocalDate validTo = references.findRetailerLicence(tenantId, partyId).map(InvoiceReferenceRepository.RetailerLicence::getValidTo).orElse(null);
        return new SalesInvoiceQuoteBuyerResponse(references.findBuyer(tenantId, partyId).map(InvoiceReferenceRepository.BuyerFacts::getGstin).orElse(null),
                trade == null ? null : trade.getLicences(), validTo, p.partyState(), days, days == null ? p.day() : p.day().plusDays(days),
                trade == null ? null : trade.getSalesmanName(), trade == null ? null : trade.getRouteName(), rates.priceListName(tenantId, partyId));
    }

    /** A draft to go on with. An unknown id, another business's and a posted invoice are all the same 404. */
    @Transactional(readOnly = true)
    public SalesInvoiceDraftResponse open(UUID id) {
        permissions.require(SalesInvoiceService.CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        SalesInvoice d = rows.findByTenantIdAndIdAndStatus(tenantId, id, SalesInvoiceStatus.DRAFT).filter(i -> i.getSalesOrderId() == null)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_DRAFT_NOT_FOUND", "This draft doesn't exist. It may have been posted or removed."));
        List<SalesInvoiceDraftLineResponse> lines = new ArrayList<>();
        SalesLine before = null;
        for (SalesLine l : d.getLines().stream().sorted(Comparator.comparingInt(SalesLine::getLineNo)).toList()) {
            if (freeOf(before, l)) {
                lines.set(lines.size() - 1, line(tenantId, d, before, l.getQuantity().qty()));
                before = null;
            } else {
                lines.add(line(tenantId, d, l, null));
                before = l;
            }
        }
        SalesInvoice.Withheld w = d.getWithheld();
        return new SalesInvoiceDraftResponse(d.getId(), d.getPartyId(), d.getCustomerName(), d.getBranchId(), d.getDispenser().pharmacistId(), d.getSaleType().name(),
                d.getPaymentModeLabel(), d.getPrintTemplate(), d.isCompositionScheme(), SalesText.plain(w.tcsPct()), SalesText.plain(w.tcsAmount()), SalesText.plain(w.tdsPct()),
                SalesText.plain(w.tdsAmount()), lines,
                d.getCharges().stream().map(c -> new SalesInvoiceDraftChargeResponse(c.getBilled().kind(), SalesText.plain(c.getBilled().amount()))).toList(),
                dispatches.findByTenantIdAndInvoiceId(tenantId, id).map(wholesaleMapper::toDispatch).orElse(null));
    }

    /** The free goods are written right after the line they came with: same batch, 100% discount. */
    private static boolean freeOf(SalesLine before, SalesLine l) {
        return before != null && before.getGoods().batchId().equals(l.getGoods().batchId())
                && l.getAmounts().discountPct().compareTo(HUNDRED) == 0 && before.getAmounts().discountPct().compareTo(HUNDRED) != 0;
    }

    private SalesInvoiceDraftLineResponse line(UUID tenantId, SalesInvoice d, SalesLine l, BigDecimal free) {
        SalesLine.Goods g = l.getGoods();
        BigDecimal stock = references.findBatch(tenantId, d.getBranchId(), g.batchId()).map(InvoiceReferenceRepository.BatchFacts::getStock).orElse(BigDecimal.ZERO);
        return new SalesInvoiceDraftLineResponse(g.itemId(), g.itemName(), g.batchId(), g.batchNo(), g.expiryDate(), SalesText.amount(g.mrp()), SalesText.plain(stock),
                SalesText.plain(l.getQuantity().qty()), SalesText.plain(free), SalesText.plain(l.getAmounts().discountPct()), SalesText.plain(l.getTerms().cashDiscountPct()),
                SalesText.plain(l.getTerms().specialDiscountPct()), l.getTerms().replacement());
    }
}
