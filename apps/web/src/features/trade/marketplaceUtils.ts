import { d, fixed } from "@marunthagam/billing-engine";
import type { MarketplaceItem, MarketplaceOffer, MarketplaceOrder } from "@marunthagam/api-client";
import { formatDate, type Tint } from "@marunthagam/ui";
import { supplierOfferLine, type SupplierOfferLineValues } from "@marunthagam/validation";

/** The columns a distributor's price list can have. Only the name and the rate are needed. */
export const OFFER_FIELDS = [
  { key: "itemName", label: "Medicine name", required: true },
  { key: "rate", label: "Rate", required: true },
  { key: "supplierCode", label: "Item code", required: false },
  { key: "packLabel", label: "Pack", required: false },
  { key: "manufacturer", label: "Company", required: false },
  { key: "discountPct", label: "Discount %", required: false },
  { key: "scheme", label: "Scheme (like 10+1)", required: false },
  { key: "stockQty", label: "Stock", required: false },
] as const;

const SCHEME = /^(\d+(?:\.\d+)?)\s*\+\s*(\d+(?:\.\d+)?)/;
/** "₹1,234.50" and "10%" as plain digits. */
const digits = (v: string | undefined) => (v ?? "").replace(/[₹,%\s]/g, "");

export type ReadLine = { rowNumber: string; name: string; line?: SupplierOfferLineValues; problem?: string };

/** One file row as a price list line, or what is wrong with it. Stock in words ("Available") is left as not known. */
export function readOfferLine(row: Record<string, string>): ReadLine {
  const scheme = (row.scheme ?? "").trim();
  const slab = SCHEME.exec(scheme);
  const noScheme = scheme === "" || /^(0|-|nil|net)$/i.test(scheme);
  const stock = digits(row.stockQty);
  const read = supplierOfferLine.safeParse({
    code: row.supplierCode ?? "",
    name: row.itemName ?? "",
    packLabel: row.packLabel ?? "",
    manufacturer: row.manufacturer ?? "",
    rate: digits(row.rate),
    discountPct: digits(row.discountPct),
    schemeBuy: slab?.[1] ?? (noScheme ? "" : scheme),
    schemeFree: slab?.[2] ?? "",
    stockQty: /^[a-z]/i.test(stock) ? "" : stock,
  });
  const base = { rowNumber: row.rowNumber ?? "", name: row.itemName ?? "" };
  return read.success ? { ...base, line: read.data } : { ...base, problem: read.error.issues[0]?.message ?? "Can't be read" };
}

/** Blank fields are left out: the list doesn't say. */
export const toLineRequest = (l: SupplierOfferLineValues) => ({ ...(Object.fromEntries(Object.entries(l).filter(([, v]) => v !== "")) as Partial<SupplierOfferLineValues>), name: l.name, rate: l.rate });

export const offerStock = (o: MarketplaceOffer) => (o.stockQty !== undefined ? `${o.stockQty} in stock` : o.inStock === undefined ? "Not known" : o.inStock ? "In stock" : "Out of stock");

export function offerSource(o: MarketplaceOffer): { label: string; tint: Tint } {
  if (o.source === "MENO") return { label: "Live", tint: "green" };
  if (o.source === "CONTRACT") return { label: "Agreed rate", tint: "blue" };
  return { label: o.asOf ? `List of ${formatDate(o.asOf)}` : "Price list", tint: "slate" };
}

export type BasketLine = { item: MarketplaceItem; qty: string; /** null: the best offer, whichever that is for the quantity. */ choice: string | null };

export const offerKeys = (i: MarketplaceItem) => (i.offers ?? []).filter((o) => !o.problem).map((o) => o.key ?? "");

/** The offer a basket line would be ordered from. A chosen offer that is gone is not replaced silently. */
export function chosenOffer(line: BasketLine, priced: MarketplaceItem | undefined): MarketplaceOffer | undefined {
  const usable = (priced?.offers ?? []).filter((o) => !o.problem);
  return line.choice ? usable.find((o) => o.key === line.choice) : usable[0];
}

export type SupplierTotal = { supplierId: string; name: string; lines: number; total: string };

/** What goes to each distributor, before GST. */
export function totalsBySupplier(offers: MarketplaceOffer[]): SupplierTotal[] {
  const out = new Map<string, SupplierTotal>();
  for (const o of offers) {
    const id = o.connectionId ?? o.supplierId ?? "";
    const t = out.get(id) ?? { supplierId: id, name: o.distributorName ?? "", lines: 0, total: "0" };
    out.set(id, { ...t, lines: t.lines + 1, total: fixed(d(t.total).plus(o.amount ?? "0"), 4) });
  }
  return [...out.values()].sort((a, b) => a.name.localeCompare(b.name));
}

export const grandTotal = (totals: SupplierTotal[]) => fixed(totals.reduce((sum, t) => sum.plus(t.total), d(0)), 4);

export function placedStatus(o: MarketplaceOrder): { label: string; tint: Tint; next?: string } {
  switch (o.status) {
    case "SENT":
      return { label: "Sent", tint: "green", next: o.salesOrderNo ? `Their number is ${o.salesOrderNo}.` : undefined };
    case "ISSUED":
      return { label: "Ready to send", tint: "blue", next: "They are not on Marunthagam. Open the order to send it to them." };
    case "APPROVAL":
      return { label: "Needs approval", tint: "amber", next: "It is above the approval limit. Issue it once it is approved." };
    case "WAITING":
      return { label: "Not sent yet", tint: "amber", next: "Saved, but the distributor couldn't take it. Send it again under Distributor orders." };
    default:
      return { label: "Failed", tint: "red", next: o.problem };
  }
}
