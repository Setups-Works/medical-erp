import type { PurchaseEntryDetail } from "@marunthagam/api-client";
import { calcLine, d, fixed, round, type Dec } from "@marunthagam/billing-engine";

/** The typed parts of a line that the totals need. Money and quantities stay decimal text. */
export type EstimateLine = { qty: string; freeQty: string; rate: string; schemePct: string; discountPct: string; cashDiscountPct?: string; specialDiscountPct?: string };

export type LineEstimate = { taxable: string; /** "" while the GST rate is not known. */ gst: string; amount: string };

export type EntryEstimate = {
  lines: LineEstimate[];
  qty: string;
  free: string;
  gross: string;
  discount: string;
  taxable: string;
  gst: string;
  rates: { rate: string; taxable: string; gst: string }[];
  charges: string;
  total: string;
  /** False while any line's GST rate is not known: `total` then leaves that line's GST out. */
  complete: boolean;
};

/** Typed text as a decimal; blank or half-typed text counts as 0. */
const dec = (v: string): Dec => {
  const t = v.trim();
  return /^\d+(\.\d+)?$/.test(t) ? d(t) : d(0);
};
const pct = (v: string) => {
  const x = dec(v);
  return x.gt(100) ? "0" : x.toString();
};
/** A quantity without trailing zeros. */
const qtyText = (x: Dec) => round(x, 3).toString();

/**
 * What the bill adds up to while it is being typed, with the same maths as the server (billing-engine: rate before GST,
 * scheme, trade, cash then special discount, GST per line). An estimate: the server's figures, tax split and round-off replace it on save.
 * `gstRates` is per line; undefined means not known yet.
 */
export function estimateEntry(lines: readonly EstimateLine[], gstRates: readonly (string | undefined)[], charges: readonly string[]): EntryEstimate {
  let qty = d(0), free = d(0), gross = d(0), discount = d(0), taxable = d(0), gst = d(0);
  let complete = true;
  const groups = new Map<string, { taxable: Dec; gst: Dec }>();
  const out = lines.map((l, i) => {
    const known = gstRates[i];
    const rate = known === undefined ? undefined : d(known).toString();
    const r = calcLine({ rate: dec(l.rate).toString(), qty: dec(l.qty).toString(), schemePct: pct(l.schemePct), discountPct: pct(l.discountPct), cashDiscountPct: pct(l.cashDiscountPct ?? ""), specialDiscountPct: pct(l.specialDiscountPct ?? ""), gstRate: rate ?? "0" }, "EXCLUSIVE", true);
    qty = qty.plus(dec(l.qty));
    free = free.plus(dec(l.freeQty));
    gross = gross.plus(r.gross);
    discount = discount.plus(r.gross).minus(r.taxable);
    taxable = taxable.plus(r.taxable);
    if (rate === undefined) complete = false;
    else {
      gst = gst.plus(r.gst);
      const g = groups.get(rate) ?? { taxable: d(0), gst: d(0) };
      groups.set(rate, { taxable: g.taxable.plus(r.taxable), gst: g.gst.plus(r.gst) });
    }
    return { taxable: fixed(r.taxable, 2), gst: rate === undefined ? "" : fixed(r.gst, 2), amount: fixed(r.total, 2) };
  });
  const extra = charges.reduce((sum, c) => sum.plus(dec(c)), d(0));
  return {
    lines: out,
    qty: qtyText(qty),
    free: qtyText(free),
    gross: fixed(gross, 2),
    discount: fixed(discount, 2),
    taxable: fixed(taxable, 2),
    gst: fixed(gst, 2),
    rates: [...groups].sort(([a], [b]) => d(a).comparedTo(d(b))).map(([rate, g]) => ({ rate, taxable: fixed(g.taxable, 2), gst: fixed(g.gst, 2) })),
    charges: fixed(extra, 2),
    total: fixed(taxable.plus(gst).plus(extra), 2),
    complete,
  };
}

export type BillCheck = { state: "empty" | "invalid" | "match" } | { state: "differs"; by: string };

/** The total printed on the supplier's bill against the estimate: equal, or equal after rounding to the rupee, is a match. */
export function checkBillTotal(typed: string, estimate: string): BillCheck {
  const t = typed.trim();
  if (t === "") return { state: "empty" };
  if (!/^\d{1,12}(\.\d{1,2})?$/.test(t)) return { state: "invalid" };
  const bill = d(t);
  const est = d(estimate);
  if (bill.eq(est) || bill.eq(round(est, 0))) return { state: "match" };
  return { state: "differs", by: fixed(bill.minus(est).abs(), 2) };
}

/** yyyy-mm-dd plus whole days (a due date from the credit days); "" when the date is not set. */
export function addDays(iso: string, days: number): string {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(iso)) return "";
  const t = new Date(`${iso}T00:00:00Z`);
  t.setUTCDate(t.getUTCDate() + days);
  return t.toISOString().slice(0, 10);
}

export const DEVIATION: Record<string, string> = {
  RATE_ABOVE_CONTRACT: "rate is above the contract rate",
  DISCOUNT_BELOW_CONTRACT: "discount % is below the contract discount",
  FREE_QTY_BELOW_CONTRACT: "free quantity is below the contract scheme",
};

/** What the server found wrong with a saved bill, one sentence each. */
export function billFindings(bill: PurchaseEntryDetail): string[] {
  return [
    ...(bill.supplierGstWarning ? [bill.supplierGstWarning] : []),
    ...((bill.possibleDuplicates ?? []).length ? [`This looks like a bill already entered: ${(bill.possibleDuplicates ?? []).join(", ")}.`] : []),
    ...(bill.deviations ?? []).map((v) => `Line ${v.lineNo}: ${DEVIATION[v.kind ?? ""] ?? v.kind} (contract ${v.expected}, bill ${v.actual}).`),
  ];
}
