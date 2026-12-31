import { isApiError, type FieldCustomerSheet, type FieldItem, type FieldItemName, type FieldVisitRequest } from "@marunthagam/api-client";
import { d, fixed } from "@marunthagam/billing-engine";
import { formatMoney, type Tint } from "@marunthagam/ui";
import { isTradeQty } from "@marunthagam/validation";
import type { FieldPriceChange, VisitLine, WaitingVisit } from "./device";

/** The API can't be reached, is failing or the sign-in ended: try again later. Anything else is an answer. */
export const isUnreachable = (e: unknown) => !isApiError(e) || e.status === 0 || e.status === 401 || e.status === 429 || e.status >= 500;

/** Search without a connection: the customer's usual medicines first (they have a price), then every name kept on the phone. */
export function searchSaved(sheet: FieldCustomerSheet | undefined, names: FieldItemName[], text: string, limit = 20): FieldItem[] {
  const words = text.toLowerCase().split(/\s+/).filter(Boolean);
  const hit = (i: FieldItemName) => words.every((w) => `${i.name} ${i.code ?? ""}`.toLowerCase().includes(w));
  const usual = (sheet?.usual ?? []).filter(hit);
  const known = new Set(usual.map((i) => i.itemId));
  return [...usual, ...names.filter((i) => !known.has(i.itemId) && hit(i))].slice(0, limit);
}

/** What the order comes to at the prices on the phone. `partial`: a line has no price here, so the API adds it. */
export function estimate(lines: readonly VisitLine[]): { total: string; partial: boolean } {
  const good = lines.filter((l) => isTradeQty(l.qty));
  return { total: fixed(good.reduce((sum, l) => sum.plus(l.item.netRate ? d(l.qty.trim()).times(l.item.netRate) : 0), d(0)), 4), partial: good.some((l) => !l.item.netRate) };
}

export const requestLines = (lines: readonly VisitLine[]): NonNullable<FieldVisitRequest["lines"]> =>
  lines.map((l) => ({ itemId: l.item.itemId ?? "", qty: l.qty.trim(), netRate: l.item.netRate, freeScheme: l.item.netRate ? l.item.freeScheme : undefined }));

/** The customer agreed to the new prices: the same visit, now showing them. */
export function acceptChanges(v: WaitingVisit, changes: readonly FieldPriceChange[]): WaitingVisit {
  const now = new Map<string | undefined, FieldPriceChange>(changes.map((c) => [c.itemId, c]));
  const lines = v.lines.map((l) => {
    const c = now.get(l.item.itemId);
    return c ? { ...l, item: { ...l.item, netRate: c.netRate, freeScheme: c.freeScheme ?? undefined } } : l;
  });
  return { ...v, lines, estimate: estimate(lines).total, problem: undefined, request: { ...v.request, lines: requestLines(lines) } };
}

export const describeFieldItem = (i: FieldItem) =>
  [i.packLabel, i.manufacturer, i.netRate && `${formatMoney(i.netRate)} each`, i.discountPct && i.discountPct !== "0" && `${i.discountPct}% off`, i.freeScheme, i.stockQty && `${i.stockQty} in stock`].filter(Boolean).join(" · ");

export const describeChange = (c: FieldPriceChange) =>
  [
    c.seenNetRate !== c.netRate && `${formatMoney(c.seenNetRate)} is now ${formatMoney(c.netRate)}`,
    (c.seenFreeScheme ?? "") !== (c.freeScheme ?? "") && (c.freeScheme ? `offer is now ${c.freeScheme}` : "the free offer has ended"),
  ]
    .filter(Boolean)
    .join(", ");

export function fieldOrderStatus(status?: string): { label: string; tint: Tint } {
  switch (status) {
    case "SENT":
      return { label: "Waiting for the office", tint: "amber" };
    case "CONFIRMED":
      return { label: "Confirmed", tint: "green" };
    default:
      return { label: "Cancelled", tint: "slate" };
  }
}
