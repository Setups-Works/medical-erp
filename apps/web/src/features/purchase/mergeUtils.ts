import { d, fixed } from "@marunthagam/billing-engine";
import type { PendingOrderLine } from "@marunthagam/api-client";
import { NEW_GRN_HREF } from "./grnUtils";

export const MERGE_HREF = "/purchase/orders/merge/";

/** The new goods received note form, filled from these orders. */
export const receiveOrdersHref = (orderIds: readonly string[]) => `${NEW_GRN_HREF}?orders=${orderIds.map(encodeURIComponent).join(",")}`;

export const orderIdsFrom = (param: string | null | undefined): string[] => [...new Set((param ?? "").split(",").map((v) => v.trim()).filter(Boolean))];

export type PendingOrder = { orderId: string; orderNo: string; orderDate: string; branchId: string; branchName: string; lines: PendingOrderLine[] };

/** Lines grouped by their order, keeping the API's order (oldest order first within a supplier). */
export function groupByOrder(lines: readonly PendingOrderLine[]): PendingOrder[] {
  const orders = new Map<string, PendingOrder>();
  for (const l of lines) {
    const id = l.orderId ?? "";
    const order = orders.get(id) ?? { orderId: id, orderNo: l.orderNo ?? "", orderDate: l.orderDate ?? "", branchId: l.branchId ?? "", branchName: l.branchName ?? "", lines: [] };
    order.lines.push(l);
    orders.set(id, order);
  }
  return [...orders.values()];
}

/** One receipt line per medicine: what the chosen orders still expect of it, added up (decimal.js, never JS numbers). */
export function pendingByMedicine(lines: readonly PendingOrderLine[]): { itemId: string; itemName: string; qty: string }[] {
  const totals = new Map<string, { itemName: string; total: ReturnType<typeof d> }>();
  for (const l of lines) {
    const id = l.itemId ?? "";
    const seen = totals.get(id);
    const qty = d(l.pendingQty ?? "0");
    totals.set(id, { itemName: seen?.itemName ?? l.itemName ?? "", total: seen ? seen.total.plus(qty) : qty });
  }
  return [...totals].map(([itemId, v]) => ({ itemId, itemName: v.itemName, qty: fixed(v.total, 3).replace(/\.?0+$/, "") }));
}

/** Whether an order's expected date (yyyy-MM-dd) is before today on this device's calendar. */
export function isLate(expectedDate: string, now = new Date()): boolean {
  const today = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`;
  return expectedDate < today;
}
