import { calcLine, d, fixed, round } from "@marunthagam/billing-engine";
import type { PickedBatch } from "./stockCheck";

/** A batch on the bill, with what the grid shows and the estimate needs. */
export type BilledBatch = PickedBatch & { expiryDate: string; mrp: string };

type Discounts = { discountPct?: string; cashDiscountPct?: string; specialDiscountPct?: string };
type TypedLine = Required<Discounts> & { batchId: string; qty: string };

export type SaleEstimate = {
  /** One amount per line, GST included; "" when it can't be known here (a wholesale rate). */
  amounts: string[];
  qty: string;
  gross: string;
  discount: string;
  charges: string;
  total: string;
};

/** Typed text as a decimal; blank or half-typed text counts as 0. */
const dec = (v: string | undefined) => {
  const t = (v ?? "").trim();
  return /^\d+(\.\d+)?$/.test(t) ? d(t) : d(0);
};
/** A blank discount means the customer's usual one, the same as on the server. */
const pct = (typed: string, usual: string | undefined) => {
  const x = dec(typed.trim() === "" ? usual : typed);
  return x.gt(100) ? "0" : x.toString();
};

/**
 * What a retail bill adds up to while it is typed: MRP less the discounts, plus the charges. The MRP already holds the GST, so
 * the amount is the same at any GST rate and none is needed here. A wholesale rate (price list, PTR) is only known to the
 * server, so those amounts stay empty. GST on the charges, TCS and the round-off are the server's.
 */
export function estimateSale(lines: readonly TypedLine[], picked: Readonly<Record<string, BilledBatch>>, usual: Discounts, charges: readonly string[], wholesale: boolean): SaleEstimate {
  let qty = d(0), gross = d(0), net = d(0);
  const amounts = lines.map((l) => {
    qty = qty.plus(dec(l.qty));
    if (wholesale) return "";
    const r = calcLine({
      rate: dec(picked[l.batchId]?.mrp).toString(),
      qty: dec(l.qty).toString(),
      discountPct: pct(l.discountPct, usual.discountPct),
      cashDiscountPct: pct(l.cashDiscountPct, usual.cashDiscountPct),
      specialDiscountPct: pct(l.specialDiscountPct, usual.specialDiscountPct),
      gstRate: "0",
    }, "MRP_INCLUSIVE", true);
    gross = gross.plus(r.gross);
    net = net.plus(r.total);
    return fixed(r.total, 2);
  });
  const extra = charges.reduce((sum, c) => sum.plus(dec(c)), d(0));
  return { amounts, qty: round(qty, 3).toString(), gross: fixed(gross, 2), discount: fixed(gross.minus(net), 2), charges: fixed(extra, 2), total: fixed(net.plus(extra), 2) };
}

/** An expiry date as it is on the pack: 03/27. */
export const packExpiry = (iso: string | undefined) => (iso && /^\d{4}-\d{2}/.test(iso) ? `${iso.slice(5, 7)}/${iso.slice(2, 4)}` : "—");

/** A quantity without trailing zeros. */
export const qtyText = (v: string | undefined) => dec(v).toString();
