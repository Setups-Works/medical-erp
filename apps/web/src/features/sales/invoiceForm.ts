import type { SalesInvoiceDraft, SalesInvoiceQuoteRequest } from "@marunthagam/api-client";
import { d } from "@marunthagam/billing-engine";
import type { DispatchForm, SalesInvoiceCreateValues } from "@marunthagam/validation";
import { qtyText, type BilledBatch } from "./invoiceTotals";
import type { CreateSalesInvoiceBody } from "./queries";

const QTY = /^\d{1,9}(\.\d{1,3})?$/;
const PCT = /^\d{1,3}(\.\d{1,2})?$/;
const MONEY = /^\d{1,9}(\.\d{1,2})?$/;

export const EMPTY_DISPATCH: DispatchForm = { orderNo: "", orderDate: "", lrNo: "", lrDate: "", transporterName: "", vehicleNo: "", cases: "", weightKg: "" };

type Line = SalesInvoiceCreateValues["lines"][number];
export const newInvoiceLine = (itemId: string, batchId: string): Line => ({ itemId, batchId, qty: "", freeQty: "", discountPct: "", cashDiscountPct: "", specialDiscountPct: "", replacement: false });

/** The form as it opens: empty, or a saved draft to go on with. */
export function invoiceFormValues(saleType: "RETAIL" | "WHOLESALE", draft?: SalesInvoiceDraft): SalesInvoiceCreateValues {
  const some = (v: string | undefined) => (v && /[1-9]/.test(v) ? qtyText(v) : "");
  const sent = draft?.dispatch;
  return {
    partyId: draft?.partyId ?? "",
    branchId: draft?.branchId ?? "",
    pharmacistId: draft?.pharmacistId ?? "",
    saleType: draft ? (draft.saleType === "WHOLESALE" ? "WHOLESALE" : "RETAIL") : saleType,
    paymentMode: draft?.paymentMode ?? "",
    printTemplate: (draft?.printTemplate ?? "A4") as SalesInvoiceCreateValues["printTemplate"],
    compositionScheme: draft?.compositionScheme ?? false,
    tcsPct: some(draft?.tcsPct),
    tcsAmount: some(draft?.tcsAmount),
    tdsPct: some(draft?.tdsPct),
    tdsAmount: some(draft?.tdsAmount),
    lines: (draft?.lines ?? []).map((l) => ({
      ...newInvoiceLine(l.itemId ?? "", l.batchId ?? ""),
      qty: qtyText(l.qty),
      freeQty: some(l.freeQty),
      // 0 is kept: a blank discount would mean the customer's usual one.
      discountPct: qtyText(l.discountPct),
      cashDiscountPct: qtyText(l.cashDiscountPct),
      specialDiscountPct: qtyText(l.specialDiscountPct),
      replacement: Boolean(l.replacement),
    })),
    charges: Object.fromEntries((draft?.charges ?? []).map((c) => [c.kind ?? "", some(c.amount)])),
    dispatch: {
      orderNo: sent?.orderNo ?? "",
      orderDate: sent?.orderDate ?? "",
      lrNo: sent?.lrNo ?? "",
      lrDate: sent?.lrDate ?? "",
      transporterName: sent?.transporterName ?? "",
      vehicleNo: sent?.vehicleNo ?? "",
      cases: sent?.cases ? String(sent.cases) : "",
      weightKg: some(sent?.weightKg),
    },
  };
}

/** The batches of a draft's lines, as the search would have shown them. */
export const draftBatches = (draft?: SalesInvoiceDraft): Record<string, BilledBatch> =>
  Object.fromEntries((draft?.lines ?? []).map((l) => {
    const { itemName = "", batchNo = "", mrp = "0", expiryDate = "" } = l;
    return [l.batchId ?? "", { itemName, batchNo, mrp, expiryDate, onHand: qtyText(l.onHand), label: `${itemName} · ${batchNo}` }];
  }));

/** Billed and free goods of a line together: both leave the batch. */
export const qtyWithFree = (l: { qty: string; freeQty?: string }): string => {
  const n = (v: string | undefined) => (QTY.test((v ?? "").trim()) ? d((v ?? "").trim()) : d(0));
  return n(l.qty).plus(n(l.freeQty)).toString();
};

const chargesOf = (charges: SalesInvoiceCreateValues["charges"], ok: (v: string) => boolean) =>
  Object.entries(charges ?? {}).map(([kind, amount]) => ({ kind, amount: (amount ?? "").trim() })).filter((c) => c.amount !== "" && ok(c.amount));

/** What the API saves. Blank boxes are left out, so the customer's usual discounts apply. */
export function invoiceBody(v: SalesInvoiceCreateValues): CreateSalesInvoiceBody {
  const sent = v.dispatch;
  const dispatch = sent && Object.values(sent).some((x) => x !== "") ? {
    orderNo: sent.orderNo || undefined,
    orderDate: sent.orderDate || undefined,
    lrNo: sent.lrNo || undefined,
    lrDate: sent.lrDate || undefined,
    transporterName: sent.transporterName || undefined,
    vehicleNo: sent.vehicleNo || undefined,
    cases: sent.cases ? Number(sent.cases) : undefined,
    weightKg: sent.weightKg || undefined,
  } : undefined;
  return {
    partyId: v.partyId || undefined,
    branchId: v.branchId,
    pharmacistId: v.pharmacistId,
    saleType: v.saleType,
    paymentMode: v.paymentMode || undefined,
    printTemplate: v.printTemplate,
    compositionScheme: v.compositionScheme,
    tcsPct: v.tcsPct || undefined,
    tcsAmount: v.tcsAmount || undefined,
    tdsPct: v.tdsPct || undefined,
    tdsAmount: v.tdsAmount || undefined,
    lines: v.lines.map((l) => ({
      itemId: l.itemId,
      batchId: l.batchId,
      qty: l.qty,
      freeQty: l.freeQty || undefined,
      discountPct: l.discountPct || undefined,
      cashDiscountPct: l.cashDiscountPct || undefined,
      specialDiscountPct: l.specialDiscountPct || undefined,
      replacement: l.replacement ? true : undefined,
    })),
    charges: chargesOf(v.charges, () => true),
    dispatch,
  };
}

/** The same invoice while it is typed: a half-typed figure counts as not typed yet. Null until there is a branch. */
export function quoteBody(v: SalesInvoiceCreateValues): SalesInvoiceQuoteRequest | null {
  if (!v.branchId) return null;
  const qty = (x: string | undefined) => (QTY.test((x ?? "").trim()) ? (x ?? "").trim() : undefined);
  const pct = (x: string | undefined) => (PCT.test((x ?? "").trim()) && d((x ?? "").trim()).lte(100) ? (x ?? "").trim() : undefined);
  return {
    branchId: v.branchId,
    partyId: v.partyId || undefined,
    saleType: v.saleType,
    tcsAmount: MONEY.test(v.tcsAmount) ? v.tcsAmount : undefined,
    lines: v.lines.map((l) => ({
      itemId: l.itemId,
      batchId: l.batchId,
      qty: qty(l.qty) ?? "0",
      freeQty: qty(l.freeQty),
      discountPct: pct(l.discountPct),
      cashDiscountPct: pct(l.cashDiscountPct),
      specialDiscountPct: pct(l.specialDiscountPct),
      replacement: Boolean(l.replacement),
    })),
    charges: chargesOf(v.charges, (x) => MONEY.test(x)),
  } as SalesInvoiceQuoteRequest;
}
