package com.setupsworks.marunthagam.contracts;

import static com.setupsworks.marunthagam.common.money.Decimals.fixed;

import com.setupsworks.marunthagam.modules.accounting.api.Interest;
import com.setupsworks.marunthagam.modules.accounting.api.Tds;
import com.setupsworks.marunthagam.modules.inventory.api.Expiry;
import com.setupsworks.marunthagam.modules.inventory.api.Reorder;
import com.setupsworks.marunthagam.modules.inventory.api.Valuation;
import com.setupsworks.marunthagam.modules.party.api.CreditPolicy;
import com.setupsworks.marunthagam.modules.payment.api.PaymentAllocation;
import com.setupsworks.marunthagam.modules.pricing.api.Allocation;
import com.setupsworks.marunthagam.modules.pricing.api.LandedCost;
import com.setupsworks.marunthagam.modules.pricing.api.Margin;
import com.setupsworks.marunthagam.modules.pricing.api.PricingEngine;
import com.setupsworks.marunthagam.modules.sales.api.CombinedBill;
import com.setupsworks.marunthagam.modules.sales.api.Tender;
import com.setupsworks.marunthagam.modules.sales.domain.PosMaths;
import com.setupsworks.marunthagam.common.gst.GstCalculator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Adapts the language-neutral test vectors (all numbers are strings) to the typed Java calculators and back to the vector's
 * result shape. Test-only: production code calls the typed API directly.
 *
 * <p>Conventions that are tenant settings in production (CGST/SGST odd-paisa head, grand-total rounding places) are the
 * defaults the vectors were written with: CGST first, whole rupee.
 */
final class VectorEngine {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final GstCalculator.SplitRounding SPLIT = GstCalculator.SplitRounding.CGST_FIRST;
    private static final int GRAND_TOTAL_PLACES = 0;

    /** Vector function name (input.fn, or "invoice" when absent) to its Java implementation. */
    static final Map<String, Function<JsonNode, JsonNode>> ENGINE = Map.ofEntries(
            Map.entry("invoice", VectorEngine::invoice),
            Map.entry("invoiceCess", VectorEngine::invoiceCess),
            Map.entry("placeOfSupply", VectorEngine::placeOfSupply),
            Map.entry("looseSale", VectorEngine::looseSale),
            Map.entry("counterBill", VectorEngine::counterBill),
            Map.entry("allocateBillDiscount", VectorEngine::allocateBillDiscount),
            Map.entry("landedCost", VectorEngine::landedCost),
            Map.entry("suggestedPtr", VectorEngine::suggestedPtr),
            Map.entry("margin", VectorEngine::margin),
            Map.entry("stockValuation", VectorEngine::stockValuation),
            Map.entry("weightedAverage", VectorEngine::weightedAverage),
            Map.entry("allocatePayment", VectorEngine::allocatePayment),
            Map.entry("changeDue", VectorEngine::changeDue),
            Map.entry("creditCheck", VectorEngine::creditCheck),
            Map.entry("interestSimple", VectorEngine::interestSimple),
            Map.entry("interestCompoundMonthly", VectorEngine::interestCompoundMonthly),
            Map.entry("tds", VectorEngine::tds),
            Map.entry("reorder", VectorEngine::reorder),
            Map.entry("expiryStatus", VectorEngine::expiryStatus),
            Map.entry("combinedBill", VectorEngine::combinedBill));

    private VectorEngine() {
    }

    private static BigDecimal num(JsonNode n, String field) {
        JsonNode v = n.path(field);
        return v.isMissingNode() || v.isNull() ? null : new BigDecimal(v.asString());
    }

    private static GstCalculator.LineInput line(JsonNode l) {
        return new GstCalculator.LineInput(num(l, "rate"), num(l, "qty"), num(l, "discountPct"), num(l, "schemePct"), num(l, "gstRate"),
                num(l, "cashDiscountPct"), num(l, "specialDiscountPct"));
    }

    private static List<BigDecimal> numbers(JsonNode array) {
        List<BigDecimal> out = new ArrayList<>();
        array.forEach(x -> out.add(new BigDecimal(x.asString())));
        return out;
    }

    private static ArrayNode strings(List<BigDecimal> xs, int dp) {
        ArrayNode a = JSON.createArrayNode();
        xs.forEach(x -> a.add(fixed(x, dp)));
        return a;
    }

    private static JsonNode invoice(JsonNode in) {
        List<GstCalculator.LineInput> lines = new ArrayList<>();
        in.path("lines").forEach(l -> lines.add(line(l)));
        GstCalculator.InvoiceResult r = GstCalculator.invoice(lines, GstCalculator.PriceMode.valueOf(in.path("mode").asString()),
                in.path("intraState").asBoolean(), SPLIT, GRAND_TOTAL_PLACES,
                "TRADE_FIRST".equals(in.path("discountOrder").asString("")) ? GstCalculator.DiscountOrder.TRADE_FIRST
                        : GstCalculator.DiscountOrder.SCHEME_FIRST);
        ObjectNode out = JSON.createObjectNode();
        ArrayNode ls = out.putArray("lines");
        for (GstCalculator.LineResult l : r.lines()) {
            ls.addObject().put("gross", fixed(l.gross(), 4)).put("scheme", fixed(l.scheme(), 4)).put("discount", fixed(l.discount(), 4))
                    .put("taxable", fixed(l.taxable(), 4)).put("gst", fixed(l.gst(), 2)).put("cgst", fixed(l.cgst(), 2))
                    .put("sgst", fixed(l.sgst(), 2)).put("igst", fixed(l.igst(), 2)).put("total", fixed(l.total(), 4));
        }
        return out.put("taxable", fixed(r.taxable(), 4)).put("cgst", fixed(r.cgst(), 2)).put("sgst", fixed(r.sgst(), 2))
                .put("igst", fixed(r.igst(), 2)).put("total", fixed(r.total(), 4)).put("roundOff", fixed(r.roundOff(), 2))
                .put("grandTotal", fixed(r.grandTotal(), 2));
    }

    private static JsonNode invoiceCess(JsonNode in) {
        List<GstCalculator.CessInput> lines = new ArrayList<>();
        in.path("lines").forEach(l -> lines.add(new GstCalculator.CessInput(line(l), num(l, "cessPct"))));
        GstCalculator.CessInvoiceResult r = GstCalculator.invoiceWithCess(lines,
                GstCalculator.PriceMode.valueOf(in.path("mode").asString()), in.path("intraState").asBoolean(), SPLIT,
                GRAND_TOTAL_PLACES);
        ObjectNode out = JSON.createObjectNode();
        ArrayNode ls = out.putArray("lines");
        for (GstCalculator.CessLineResult l : r.lines()) {
            ls.addObject().put("gross", fixed(l.gross(), 4)).put("scheme", fixed(l.scheme(), 4)).put("discount", fixed(l.discount(), 4))
                    .put("taxable", fixed(l.taxable(), 4)).put("gst", fixed(l.gst(), 2)).put("cgst", fixed(l.cgst(), 2))
                    .put("sgst", fixed(l.sgst(), 2)).put("igst", fixed(l.igst(), 2)).put("cess", fixed(l.cess(), 2))
                    .put("total", fixed(l.total(), 4));
        }
        return out.put("taxable", fixed(r.taxable(), 4)).put("cgst", fixed(r.cgst(), 2)).put("sgst", fixed(r.sgst(), 2))
                .put("igst", fixed(r.igst(), 2)).put("cess", fixed(r.cess(), 2)).put("total", fixed(r.total(), 4))
                .put("roundOff", fixed(r.roundOff(), 2)).put("grandTotal", fixed(r.grandTotal(), 2));
    }

    private static JsonNode placeOfSupply(JsonNode in) {
        String gstin = in.path("gstin").isMissingNode() ? null : in.path("gstin").asString();
        String state = in.path("stateCode").isMissingNode() ? null : in.path("stateCode").asString();
        var r = com.setupsworks.marunthagam.common.gst.PlaceOfSupply.determine(in.path("branchState").asString(), gstin, state);
        return JSON.createObjectNode().put("supplyState", r.supplyState()).put("supplyType", r.supplyType());
    }

    private static JsonNode looseSale(JsonNode in) {
        PricingEngine.LooseSaleResult r = PricingEngine.looseSale(num(in, "mrp"), num(in, "unitsPerPack"), num(in, "looseQty"),
                num(in, "discountPct"), num(in, "gstRate"), in.path("intraState").asBoolean(), SPLIT);
        return JSON.createObjectNode().put("looseMrp", fixed(r.looseMrp(), 4)).put("stockOutPacks", fixed(r.stockOutPacks(), 4))
                .put("gross", fixed(r.gross(), 4)).put("taxable", fixed(r.taxable(), 4)).put("gst", fixed(r.gst(), 2))
                .put("cgst", fixed(r.cgst(), 2)).put("sgst", fixed(r.sgst(), 2)).put("total", fixed(r.total(), 4));
    }

    private static Allocation.TieBreak tieBreak(JsonNode in) {
        return Allocation.TieBreak.valueOf(in.path("options").path("tieBreak").asString("earlier_line").toUpperCase(Locale.ROOT));
    }

    private static JsonNode allocateBillDiscount(JsonNode in) {
        Allocation.BillDiscountShares r = Allocation.billDiscount(numbers(in.path("amounts")), num(in, "discount"), tieBreak(in));
        ObjectNode out = JSON.createObjectNode();
        out.set("shares", strings(r.shares(), 2));
        return out.put("sum", fixed(r.sum(), 2));
    }

    private static JsonNode landedCost(JsonNode in) {
        List<LandedCost.LineInput> lines = new ArrayList<>();
        in.path("lines").forEach(l -> lines.add(new LandedCost.LineInput(num(l, "taxable"), num(l, "billedQty"), num(l, "freeQty"), num(l, "nonClaimableTax"))));
        ObjectNode out = JSON.createObjectNode();
        ArrayNode ls = out.putArray("lines");
        for (LandedCost.LineResult r : LandedCost.compute(lines, num(in, "freight"), tieBreak(in))) {
            ls.addObject().put("freightShare", fixed(r.freightShare(), 2)).put("landedValue", fixed(r.landedValue(), 4))
                    .put("landedCostPerUnit", fixed(r.landedCostPerUnit(), 4));
        }
        return out;
    }

    private static JsonNode suggestedPtr(JsonNode in) {
        return JSON.createObjectNode().put("ptr", fixed(PricingEngine.suggestedPtr(num(in, "mrp"), num(in, "gstRate"), num(in, "marginPct")), 2));
    }

    private static JsonNode margin(JsonNode in) {
        Margin.Result r = Margin.compute(num(in, "saleExGst"), num(in, "cost"));
        return JSON.createObjectNode().put("marginPct", fixed(r.marginPct(), 2)).put("markupPct", fixed(r.markupPct(), 2));
    }

    private static JsonNode weightedAverage(JsonNode in) {
        return JSON.createObjectNode().put("newAvg",
                fixed(Valuation.weightedAverage(num(in, "oldQty"), num(in, "oldAvg"), num(in, "inQty"), num(in, "inCost")), 4));
    }

    private static JsonNode stockValuation(JsonNode in) {
        java.util.List<Valuation.Movement> moves = new java.util.ArrayList<>();
        in.path("movements").forEach(m -> moves.add(new Valuation.Movement(num(m, "qty"), num(m, "cost"))));
        BigDecimal qty = moves.stream().map(Valuation.Movement::qty).reduce(BigDecimal.ZERO, BigDecimal::add);
        return JSON.createObjectNode().put("qty", fixed(qty, 4)).put("value",
                fixed("FIFO".equals(in.path("method").asString()) ? Valuation.byFifo(moves) : Valuation.byWeightedAverage(moves), 4));
    }

    private static JsonNode allocatePayment(JsonNode in) {
        List<PaymentAllocation.OpenInvoice> invoices = new ArrayList<>();
        in.path("invoices").forEach(i -> invoices.add(new PaymentAllocation.OpenInvoice(i.path("id").asString(), num(i, "outstanding"))));
        PaymentAllocation.Result r = PaymentAllocation.fifo(invoices, num(in, "amount"), PaymentAllocation.Order.FIFO);
        ObjectNode out = JSON.createObjectNode();
        ArrayNode a = out.putArray("allocations");
        r.allocations().forEach(x -> a.addObject().put("id", x.id()).put("amount", fixed(x.amount(), 2)));
        return out.put("onAccount", fixed(r.onAccount(), 2));
    }

    private static JsonNode changeDue(JsonNode in) {
        return JSON.createObjectNode().put("change", fixed(Tender.change(numbers(in.path("tenderedCash")), num(in, "billTotal")), 2));
    }

    private static JsonNode creditCheck(JsonNode in) {
        CreditPolicy.Result r = CreditPolicy.check(num(in, "outstanding"), num(in, "unposted"), num(in, "bill"), num(in, "limit"));
        return JSON.createObjectNode().put("exposure", fixed(r.exposure(), 2)).put("withinLimit", r.withinLimit());
    }

    private static JsonNode interestSimple(JsonNode in) {
        return JSON.createObjectNode().put("interest",
                fixed(Interest.simple(num(in, "amount"), num(in, "ratePct"), num(in, "days"), num(in, "basisDays")), 2));
    }

    private static JsonNode interestCompoundMonthly(JsonNode in) {
        return JSON.createObjectNode().put("interest",
                fixed(Interest.compoundMonthly(num(in, "amount"), num(in, "ratePct"), num(in, "months").intValueExact()), 2));
    }

    private static JsonNode tds(JsonNode in) {
        Tds.Result r = Tds.compute(num(in, "cumulativeBefore"), num(in, "amount"), num(in, "threshold"), num(in, "ratePct"));
        return JSON.createObjectNode().put("taxableAboveThreshold", fixed(r.taxableAboveThreshold(), 2)).put("tds", fixed(r.tds(), 2));
    }

    private static JsonNode reorder(JsonNode in) {
        Reorder.Result r = Reorder.compute(num(in, "soldUnits"), num(in, "days"), num(in, "leadTimeDays"), num(in, "safetyStock"),
                num(in, "maxQty"), num(in, "onHand"), num(in, "onOrder"), num(in, "reserved"));
        return JSON.createObjectNode().put("avgDailySale", fixed(r.avgDailySale(), 4)).put("reorderPoint", fixed(r.reorderPoint(), 0))
                .put("available", fixed(r.available(), 0)).put("suggestedQty", fixed(r.suggestedQty(), 0));
    }

    private static JsonNode expiryStatus(JsonNode in) {
        Expiry.Result r = Expiry.status(in.path("expiry").asString(), LocalDate.parse(in.path("today").asString()), num(in, "nearExpiryDays"));
        return JSON.createObjectNode().put("expiryDate", r.expiryDate().toString()).put("daysLeft", String.valueOf(r.daysLeft()))
                .put("status", r.status().name().toLowerCase(Locale.ROOT));
    }

    private static JsonNode combinedBill(JsonNode in) {
        List<CombinedBill.Line> lines = new ArrayList<>();
        in.path("lines").forEach(l -> lines.add(new CombinedBill.Line(CombinedBill.Section.valueOf(l.path("section").asString()), line(l))));
        CombinedBill.Result r = CombinedBill.compute(lines, num(in, "freight"), num(in, "insurance"), num(in, "chargesGstRate"),
                in.path("intraState").asBoolean(), SPLIT);
        return JSON.createObjectNode().put("taxableOut", fixed(r.taxableOut(), 4)).put("taxableReturns", fixed(r.taxableReturns(), 4))
                .put("charges", fixed(r.charges(), 2)).put("chargesGst", fixed(r.chargesGst(), 2)).put("cgst", fixed(r.cgst(), 2))
                .put("sgst", fixed(r.sgst(), 2)).put("igst", fixed(r.igst(), 2)).put("total", fixed(r.total(), 4))
                .put("roundOff", fixed(r.roundOff(), 2)).put("grandTotal", fixed(r.grandTotal(), 2));
    }

    private static JsonNode counterBill(JsonNode in) {
        boolean intra = in.path("intraState").asBoolean();
        GstCalculator.PriceMode mode = GstCalculator.PriceMode.valueOf(in.path("mode").asString(""));
        boolean chargesGst = in.path("chargesGst").asBoolean(true);
        ObjectNode out = JSON.createObjectNode();
        ArrayNode lines = out.putArray("lines");
        List<PosMaths.Priced> priced = new ArrayList<>();
        for (JsonNode l : in.path("lines")) {
            PosMaths.Priced p = PosMaths.price(new PosMaths.Line(decimal(l, "packRate"), decimal(l, "packMrp"), decimal(l, "unitsPerPack"),
                    decimal(l, "qty"), decimal(l, "looseQty"), zeroIfAbsent(l, "discountPct"), zeroIfAbsent(l, "billDiscountPct"),
                    GstCalculator.chargedRate(decimal(l, "gstRate"), chargesGst),
                    GstCalculator.chargedRate(zeroIfAbsent(l, "cessPct"), chargesGst)), mode, intra);
            priced.add(p);
            lines.addObject().put("unitRate", p.unitRate().stripTrailingZeros().toPlainString())
                    .put("stockPacks", p.stockPacks().stripTrailingZeros().toPlainString())
                    .put("itemDiscount", fixed(p.itemDiscount(), 2)).put("billDiscount", fixed(p.billDiscount(), 2))
                    .put("taxable", fixed(p.taxable(), 2)).put("gst", fixed(p.cgst().add(p.sgst()).add(p.igst()), 2))
                    .put("cess", fixed(p.cess(), 2)).put("total", fixed(p.total(), 2)).put("aboveMrp", p.aboveMrp());
        }
        PosMaths.Totals t = PosMaths.totals(priced, in.path("roundToRupee").asBoolean());
        out.putObject("totals").put("subTotal", fixed(t.gross(), 2)).put("itemDiscount", fixed(t.itemDiscount(), 2))
                .put("billDiscount", fixed(t.billDiscount(), 2)).put("taxable", fixed(t.taxable(), 2)).put("cgst", fixed(t.cgst(), 2))
                .put("sgst", fixed(t.sgst(), 2)).put("igst", fixed(t.igst(), 2)).put("cess", fixed(t.cess(), 2))
                .put("roundOff", fixed(t.roundOff(), 2)).put("grandTotal", fixed(t.grandTotal(), 2));
        return out;
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        return node.hasNonNull(field) ? new BigDecimal(node.get(field).asString()) : null;
    }

    private static BigDecimal zeroIfAbsent(JsonNode node, String field) {
        BigDecimal v = decimal(node, field);
        return v == null ? BigDecimal.ZERO : v;
    }
}
