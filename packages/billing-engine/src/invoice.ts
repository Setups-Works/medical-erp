import { type Dec, type DecimalString, ZERO, d, fixed, round, sum } from "./decimal";

/** How a line's rate is stated: MRP including GST (retail) or exclusive of GST (PTR / purchase). */
export type PriceMode = "MRP_INCLUSIVE" | "EXCLUSIVE";

/** Tenant setting `gst.split_rounding` (RESEARCHED_ANSWERS R-10): which head takes the odd paisa. */
export type SplitRounding = "cgst_first" | "sgst_first";

export type LineInput = {
  rate: DecimalString;
  qty: DecimalString;
  discountPct?: DecimalString;
  schemePct?: DecimalString;
  /** Cash then special discount (PTY-27), each off what scheme and trade discount leave. */
  cashDiscountPct?: DecimalString;
  specialDiscountPct?: DecimalString;
  gstRate: DecimalString;
};

export type LineResult = { gross: Dec; scheme: Dec; discount: Dec; taxable: Dec; gst: Dec; cgst: Dec; sgst: Dec; igst: Dec; total: Dec };

/** Tenant setting `pricing.discount_order` (PRC-05): which percentage is taken off the gross first. */
export type DiscountOrder = "SCHEME_FIRST" | "TRADE_FIRST";

export type CalcOptions = { splitRounding?: SplitRounding; discountOrder?: DiscountOrder };

/** The scheme and trade discount amounts, 4 dp: the first percentage on the gross, the second on what is left. */
function discountsOf(gross: Dec, l: LineInput, order: DiscountOrder = "SCHEME_FIRST") {
  if (order === "TRADE_FIRST") {
    const discount = round(gross.times(l.discountPct ?? "0").div(100), 4);
    return { scheme: round(gross.minus(discount).times(l.schemePct ?? "0").div(100), 4), discount };
  }
  const scheme = round(gross.times(l.schemePct ?? "0").div(100), 4);
  return { scheme, discount: round(gross.minus(scheme).times(l.discountPct ?? "0").div(100), 4) };
}

function afterCashAndSpecial(amount: Dec, l: LineInput) {
  const left = amount.minus(round(amount.times(l.cashDiscountPct ?? "0").div(100), 4));
  return left.minus(round(left.times(l.specialDiscountPct ?? "0").div(100), 4));
}

/**
 * One line, CALCULATIONS.md §2–§4: scheme % first, then trade discount on what is left (order is a tenant
 * setting applied by the caller), 4-dp intermediates, GST rounded to 2 dp per line, CGST/SGST split per setting.
 */
export function calcLine(l: LineInput, mode: PriceMode, intraState: boolean, opts: CalcOptions = {}): LineResult {
  const g = d(l.gstRate);
  const gross = round(d(l.rate).times(l.qty), 4);
  const { scheme, discount } = discountsOf(gross, l, opts.discountOrder);
  const amount = afterCashAndSpecial(gross.minus(scheme).minus(discount), l);
  let taxable: Dec;
  let gst: Dec;
  if (mode === "MRP_INCLUSIVE") {
    // Back-calculate the taxable value; GST is the rest, rounded to 2 dp.
    const taxable4 = round(amount.times(100).div(g.plus(100)), 4);
    gst = round(amount.minus(taxable4), 2);
    taxable = amount.minus(gst);
  } else {
    taxable = amount;
    gst = round(taxable.times(g).div(100), 2);
  }
  const half = round(gst.div(2), 2);
  const first = (opts.splitRounding ?? "cgst_first") === "cgst_first" ? half : gst.minus(half);
  const cgst = intraState ? first : ZERO;
  const sgst = intraState ? gst.minus(first) : ZERO;
  const igst = intraState ? ZERO : gst;
  return { gross, scheme, discount, taxable, gst, cgst, sgst, igst, total: taxable.plus(gst) };
}

export type InvoiceInput = { mode: PriceMode; intraState: boolean; lines: LineInput[]; discountOrder?: DiscountOrder };

/** Whole invoice: sum stored 4-dp values, then round the grand total once (tenant setting: nearest rupee). */
export function calcInvoice(inv: InvoiceInput, opts: CalcOptions & { roundToPlaces?: number } = {}) {
  const lines = inv.lines.map((l) => calcLine(l, inv.mode, inv.intraState, { ...opts, discountOrder: opts.discountOrder ?? inv.discountOrder }));
  const total = sum(lines.map((l) => l.total));
  const grand = round(total, opts.roundToPlaces ?? 0);
  return {
    lines,
    taxable: sum(lines.map((l) => l.taxable)),
    cgst: sum(lines.map((l) => l.cgst)),
    sgst: sum(lines.map((l) => l.sgst)),
    igst: sum(lines.map((l) => l.igst)),
    total,
    roundOff: grand.minus(total),
    grandTotal: grand,
  };
}

/** String view used by contracts/test-vectors (4 dp amounts, 2 dp taxes). */
export function invoiceToStrings(r: ReturnType<typeof calcInvoice>) {
  return {
    lines: r.lines.map((l) => ({
      gross: fixed(l.gross, 4),
      scheme: fixed(l.scheme, 4),
      discount: fixed(l.discount, 4),
      taxable: fixed(l.taxable, 4),
      gst: fixed(l.gst, 2),
      cgst: fixed(l.cgst, 2),
      sgst: fixed(l.sgst, 2),
      igst: fixed(l.igst, 2),
      total: fixed(l.total, 4),
    })),
    taxable: fixed(r.taxable, 4),
    cgst: fixed(r.cgst, 2),
    sgst: fixed(r.sgst, 2),
    igst: fixed(r.igst, 2),
    total: fixed(r.total, 4),
    roundOff: fixed(r.roundOff, 2),
    grandTotal: fixed(r.grandTotal, 2),
  };
}

// ---------------------------------------------------------------- cess (GST-01, CALCULATIONS.md section 3a)

export type CessLineInput = LineInput & { cessPct?: DecimalString };
export type CessLineResult = Omit<LineResult, "total"> & { cess: Dec; total: Dec };

/**
 * One line with compensation cess on the same taxable value as GST. Exclusive prices add cess on top; MRP-inclusive
 * prices hold both: the taxable value is back-calculated at GST % + cess %, then the tax is split GST : cess. With
 * cess 0 this equals `calcLine`. Cess is never split between CGST and SGST.
 */
export function calcLineWithCess(l: CessLineInput, mode: PriceMode, intraState: boolean, opts: CalcOptions = {}): CessLineResult {
  const c = d(l.cessPct ?? "0");
  if (c.isZero() || mode === "EXCLUSIVE") {
    const r = calcLine(l, mode, intraState, opts);
    const cess = c.isZero() ? ZERO : round(r.taxable.times(c).div(100), 2);
    return { ...r, cess, total: r.total.plus(cess) };
  }
  const g = d(l.gstRate);
  const gross = round(d(l.rate).times(l.qty), 4);
  const scheme = round(gross.times(l.schemePct ?? "0").div(100), 4);
  const discount = round(gross.minus(scheme).times(l.discountPct ?? "0").div(100), 4);
  const amount = afterCashAndSpecial(gross.minus(scheme).minus(discount), l);
  const taxable4 = round(amount.times(100).div(g.plus(c).plus(100)), 4);
  const tax = round(amount.minus(taxable4), 2);
  const cess = round(tax.times(c).div(g.plus(c)), 2);
  const gst = tax.minus(cess);
  const taxable = amount.minus(tax);
  const half = round(gst.div(2), 2);
  const first = (opts.splitRounding ?? "cgst_first") === "cgst_first" ? half : gst.minus(half);
  return { gross, scheme, discount, taxable, gst, cgst: intraState ? first : ZERO, sgst: intraState ? gst.minus(first) : ZERO, igst: intraState ? ZERO : gst, cess, total: amount };
}

export type CessInvoiceInput = { mode: PriceMode; intraState: boolean; lines: CessLineInput[] };

export function calcInvoiceWithCess(inv: CessInvoiceInput, opts: CalcOptions & { roundToPlaces?: number } = {}) {
  const lines = inv.lines.map((l) => calcLineWithCess(l, inv.mode, inv.intraState, opts));
  const total = sum(lines.map((l) => l.total));
  const grand = round(total, opts.roundToPlaces ?? 0);
  return {
    lines,
    taxable: sum(lines.map((l) => l.taxable)),
    cgst: sum(lines.map((l) => l.cgst)),
    sgst: sum(lines.map((l) => l.sgst)),
    igst: sum(lines.map((l) => l.igst)),
    cess: sum(lines.map((l) => l.cess)),
    total,
    roundOff: grand.minus(total),
    grandTotal: grand,
  };
}

/** String view used by contracts/test-vectors (4 dp amounts, 2 dp taxes and cess). */
export function cessInvoiceToStrings(r: ReturnType<typeof calcInvoiceWithCess>) {
  return {
    lines: r.lines.map((l) => ({
      gross: fixed(l.gross, 4), scheme: fixed(l.scheme, 4), discount: fixed(l.discount, 4), taxable: fixed(l.taxable, 4),
      gst: fixed(l.gst, 2), cgst: fixed(l.cgst, 2), sgst: fixed(l.sgst, 2), igst: fixed(l.igst, 2), cess: fixed(l.cess, 2), total: fixed(l.total, 4),
    })),
    taxable: fixed(r.taxable, 4), cgst: fixed(r.cgst, 2), sgst: fixed(r.sgst, 2), igst: fixed(r.igst, 2), cess: fixed(r.cess, 2),
    total: fixed(r.total, 4), roundOff: fixed(r.roundOff, 2), grandTotal: fixed(r.grandTotal, 2),
  };
}
