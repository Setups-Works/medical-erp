import type { TradeCatalogueItem } from "@marunthagam/api-client";
import type { Tint } from "@marunthagam/ui";

export function tradeStatus(status?: string, waitingFor?: string): { label: string; tint: Tint } {
  switch (status) {
    case "WAITING":
      return { label: waitingFor === "APPROVAL" ? "Needs approval" : "Not sent yet", tint: "amber" };
    case "SENT":
      return { label: "Sent", tint: "blue" };
    case "ACCEPTED":
      return { label: "Confirmed", tint: "green" };
    case "REFUSED":
      return { label: "Refused", tint: "red" };
    default:
      return { label: "Withdrawn", tint: "slate" };
  }
}

/** The retailer can take it back until the distributor confirms it; a refused one still has its purchase order open. */
export const withdrawLabel = (status?: string, purchaseOrderStatus?: string): string | null => {
  if (status === "WAITING" || status === "SENT") return "Withdraw order";
  if ((status === "REFUSED" || status === "WITHDRAWN") && purchaseOrderStatus !== "CANCELLED") return "Cancel the purchase order";
  return null;
};

export const stockText = (i: TradeCatalogueItem) => (i.stockQty !== undefined && i.inStock ? `${i.stockQty} in stock` : i.inStock ? "In stock" : "Out of stock");

/** What a person should check about the match; the retailer's own HSN and GST are the ones used in its books. */
export function matchNote(i: TradeCatalogueItem): string | null {
  const m = i.match;
  if (!m || (!m.hsnDiffers && !m.gstDiffers)) return null;
  const theirs = [i.hsnCode ? `HSN ${i.hsnCode}` : "no HSN", i.gstRate ? `GST ${i.gstRate}%` : "no GST rate"].join(", ");
  const ours = [m.hsnCode ? `HSN ${m.hsnCode}` : "no HSN", m.gstRate ? `GST ${m.gstRate}%` : "no GST rate"].join(", ");
  return `Check the tax: they have ${theirs}; you have ${ours}.`;
}
