import { type Dec, type DecimalString, d, fixed, round, sum } from "./decimal";
import { type PriceMode, calcLineWithCess } from "./invoice";

/**
 * The arithmetic of a counter bill, TypeScript twin of marunthagam-api's `PosMaths` (both pass
 * contracts/test-vectors/pricing/counter.json): the unit price of a loose sale, the item discount then the bill
 * discount on what is left, tax by the shared engine, the MRP ceiling (PRC-08) and the total rounding.
 */
export type CounterLineInput = {
  /** Selling price of one pack as the batch states it, and its printed MRP. */
  packRate: DecimalString;
  packMrp: DecimalString;
  unitsPerPack?: DecimalString;
  /** Packs, or `looseQty` units out of a pack. */
  qty?: DecimalString;
  looseQty?: DecimalString;
  discountPct?: DecimalString;
  billDiscountPct?: DecimalString;
  gstRate: DecimalString;
  cessPct?: DecimalString;
};

export type CounterLine = {
  unitRate: Dec;
  stockPacks: Dec;
  gross: Dec;
  itemDiscount: Dec;
  billDiscount: Dec;
  taxable: Dec;
  cgst: Dec;
  sgst: Dec;
  igst: Dec;
  cess: Dec;
  total: Dec;
  aboveMrp: boolean;
};

export function counterLine(l: CounterLineInput, mode: PriceMode, intraState: boolean): CounterLine {
  const loose = l.looseQty !== undefined;
  const perPack = d(l.unitsPerPack ?? "1");
  const unitRate = loose ? round(d(l.packRate).div(perPack), 4) : d(l.packRate);
  const billed = d((loose ? l.looseQty : l.qty)!);
  const stockPacks = loose ? round(billed.div(perPack), 4) : billed;
  const item = d(l.discountPct ?? "0");
  const bill = d(l.billDiscountPct ?? "0");
  const combined = item.plus(bill).minus(item.times(bill).div(100));
  const r = calcLineWithCess({ rate: unitRate.toFixed(), qty: billed.toFixed(), discountPct: combined.toFixed(), gstRate: l.gstRate, cessPct: l.cessPct }, mode, intraState);
  const exact = round(r.gross.times(item).div(100), 4);
  const itemDiscount = exact.lessThan(r.discount) ? exact : r.discount;
  // A loose unit price is rounded to 4 decimals, so it may pass the exact part-pack price by under a paisa.
  const packs = loose ? round(billed.div(perPack), 10) : billed;
  const ceiling = round(d(l.packMrp).times(packs), 2).plus(loose ? "0.01" : "0");
  const aboveMrp = d(l.packRate).greaterThan(l.packMrp) || round(r.total, 2).greaterThan(ceiling);
  return {
    unitRate,
    stockPacks,
    gross: r.gross,
    itemDiscount,
    billDiscount: r.discount.minus(itemDiscount),
    taxable: r.taxable,
    cgst: r.cgst,
    sgst: r.sgst,
    igst: r.igst,
    cess: r.cess,
    total: r.total,
    aboveMrp,
  };
}

export type CounterBillInput = {
  mode: PriceMode;
  intraState: boolean;
  roundToRupee: boolean;
  /** False when the seller may not collect GST (composition or unregistered, GST-07): no rate or cess is charged. */
  chargesGst?: boolean;
  lines: CounterLineInput[];
};

/** The bill as the API words it: money at 2 decimals, quantities and unit prices without trailing zeros. */
export function counterBill(input: CounterBillInput) {
  const charges = input.chargesGst ?? true;
  const lines = input.lines.map((l) => counterLine(charges ? l : { ...l, gstRate: "0", cessPct: "0" }, input.mode, input.intraState));
  const of = (pick: (l: CounterLine) => Dec) => sum(lines.map(pick));
  const total = of((l) => l.total);
  const grand = round(total, input.roundToRupee ? 0 : 2);
  const money = (x: Dec) => fixed(x, 2);
  return {
    lines: lines.map((l) => ({
      unitRate: l.unitRate.toFixed(),
      stockPacks: l.stockPacks.toFixed(),
      itemDiscount: money(l.itemDiscount),
      billDiscount: money(l.billDiscount),
      taxable: money(l.taxable),
      gst: money(l.cgst.plus(l.sgst).plus(l.igst)),
      cess: money(l.cess),
      total: money(l.total),
      aboveMrp: l.aboveMrp,
    })),
    totals: {
      subTotal: money(of((l) => l.gross)),
      itemDiscount: money(of((l) => l.itemDiscount)),
      billDiscount: money(of((l) => l.billDiscount)),
      taxable: money(of((l) => l.taxable)),
      cgst: money(of((l) => l.cgst)),
      sgst: money(of((l) => l.sgst)),
      igst: money(of((l) => l.igst)),
      cess: money(of((l) => l.cess)),
      roundOff: money(grand.minus(total)),
      grandTotal: money(grand),
    },
  };
}
