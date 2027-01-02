import type { AdjustmentView, ApprovalDetail, CreditStanding, PurchaseOrderDetail, SalesReturnDetail } from "@marunthagam/api-client";
import { formatDate, formatMoney, formatQty } from "@marunthagam/ui/format";
import { api } from "@/api/client";

/** The document behind a request, as the screen shows it. Every figure is the server's. */
export type RequestDocument = {
  /** The supplier or customer. */
  party?: string;
  branch?: string;
  facts: readonly (readonly [label: string, value: string])[];
  lines: readonly { title: string; sub: string; value: string }[];
};
type Ask = (id: string, signal: AbortSignal) => Promise<RequestDocument>;

const joined = (...parts: (string | false | undefined)[]) => parts.filter(Boolean).join(" · ");
const facts = (...all: [string, string | undefined][]) => all.filter((f): f is [string, string] => !!f[1]);

export const purchaseOrder = (o: PurchaseOrderDetail): RequestDocument => ({
  party: o.supplier?.name,
  branch: o.branchName,
  facts: facts(["Supplier", o.supplier?.name], ["Order date", formatDate(o.docDate)], ["Expected", formatDate(o.expectedDate)], ["Notes", o.notes]),
  lines: (o.lines ?? []).map((l) => ({ title: l.itemName ?? "", sub: `${formatQty(l.qty)} × ${formatMoney(l.rate)}`, value: formatMoney(l.amount) })),
});

export const salesReturn = (r: SalesReturnDetail): RequestDocument => ({
  party: r.customerName,
  branch: r.branchName,
  facts: facts(["Customer", r.customerName], ["Invoice", joined(r.invoice?.docNo, formatDate(r.invoice?.docDate))], ["Reason", r.reasonLabel], ["Notes", r.notes]),
  lines: (r.lines ?? []).map((l) => ({ title: l.itemName ?? "", sub: joined(l.batchNo, `${formatQty(l.qty)} × ${formatMoney(l.rate)}`), value: formatMoney(l.lineTotal) })),
});

export const stockAdjustment = (a: AdjustmentView): RequestDocument => ({
  branch: a.branchName,
  facts: facts(["Reason", a.reasonLabel], ["Note", a.note]),
  lines: (a.lines ?? []).map((l) => ({ title: l.itemName ?? "", sub: joined(l.batchNo, !!l.qtyBefore && !!l.qtyAfter && `${formatQty(l.qtyBefore)} → ${formatQty(l.qtyAfter)}`), value: formatQty(l.qtyChange) })),
});

export const creditStanding = (c: CreditStanding): RequestDocument => ({
  facts: facts(["Credit limit", formatMoney(c.creditLimit)], ["Outstanding", formatMoney(c.outstanding)], ["Overdue", formatMoney(c.overdue)]),
  lines: [],
});

/** Who may open each document: the same permissions its own page asks for. */
const KINDS: Record<string, { permissions: readonly string[]; id: (r: ApprovalDetail) => string | undefined; ask: Ask }> = {
  PURCHASE: { permissions: ["purchase.order.view"], id: (r) => r.entityId, ask: async (id, signal) => purchaseOrder(await api.get("/api/v1/purchase-orders/{id}", { params: { id }, signal })) },
  RETURN: { permissions: ["returns.sales.view"], id: (r) => r.entityId, ask: async (id, signal) => salesReturn(await api.get("/api/v1/sales-returns/{id}", { params: { id }, signal })) },
  STOCK_ADJUSTMENT: { permissions: ["inventory.adjustment.view"], id: (r) => r.entityId, ask: async (id, signal) => stockAdjustment(await api.get("/api/v1/stock-adjustments/{id}", { params: { id }, signal })) },
  CREDIT_OVERRIDE: {
    permissions: ["party.outstanding.view", "sales.order.manage", "sales.invoice.create"],
    id: (r) => r.subjectId,
    ask: async (id, signal) => creditStanding(await api.get("/api/v1/credit/customers/{id}/standing", { params: { id }, signal })),
  },
};

/** Nothing for a changed setting, and for a discount: its bill is not saved before it is approved. */
export function documentOf(request: ApprovalDetail) {
  const kind = KINDS[request.type ?? ""];
  const id = kind?.id(request);
  return kind && id ? { ...kind, id } : undefined;
}
