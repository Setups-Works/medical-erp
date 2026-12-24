import type { PortalItem } from "@marunthagam/api-client";
import { formatMoney, type Tint } from "@marunthagam/ui";

export const portalStock = (i: PortalItem) => (i.stockQty !== undefined ? `${i.stockQty} in stock` : i.inStock ? "In stock" : "Out of stock");

/** One line under a search result: pack, price, offer and stock. */
export const describeItem = (i: PortalItem) =>
  [i.packLabel, i.manufacturer, i.netRate && `${formatMoney(i.netRate)} each`, i.discountName && `${i.discountPct}% off (${i.discountName})`, i.freeScheme, portalStock(i)].filter(Boolean).join(" · ");

export function portalOrderStatus(status?: string): { label: string; tint: Tint } {
  switch (status) {
    case "SENT":
      return { label: "Waiting for an answer", tint: "amber" };
    case "CONFIRMED":
      return { label: "Confirmed", tint: "green" };
    default:
      return { label: "Cancelled", tint: "slate" };
  }
}

export function accessStatus(status?: string): { label: string; tint: Tint } {
  switch (status) {
    case "INVITED":
      return { label: "Link not used yet", tint: "amber" };
    case "EXPIRED":
      return { label: "Link expired", tint: "slate" };
    case "ACTIVE":
      return { label: "Can order", tint: "green" };
    default:
      return { label: "Ended", tint: "slate" };
  }
}
