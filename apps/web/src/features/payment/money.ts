import { zodResolver } from "@hookform/resolvers/zod";
import type { Resolver } from "react-hook-form";
import type { ZodType } from "zod";
import type { CustomerReceiptOptions, SupplierPaymentOptions } from "@marunthagam/api-client";
import { d, fixed } from "@marunthagam/billing-engine";
import { customerReceiptFormFor, supplierPaymentFormFor } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useCustomer, useCustomers, useSupplier, useSuppliers } from "@/features/party/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { OPEN_BILLS_SIZE, useOpenBills, useRecordPayment } from "./queries";
import { OPEN_INVOICES_SIZE, useCollectionCustomers, useCollectionInvoices, useOpenInvoices, useRecordReceipt } from "./receiptQueries";
import { receiptProblem } from "./receiptUtils";
import { paymentProblem } from "./utils";

/** Paying a supplier, a customer's receipt and field collection are one screen (`MoneyScreen`). This file holds what differs. */
export type MoneyOptions = SupplierPaymentOptions | CustomerReceiptOptions;
export type MoneyForm = {
  partyId: string;
  branchId: string;
  date: string;
  amount: string;
  modeCode: string;
  reference: string;
  chequeNo: string;
  chequeDate: string;
  chequeBank: string;
  allocations: { invoiceId: string; docNo: string; open: string; amount: string }[];
};
export type Party = { id: string; name: string; code?: string; detail?: string };
export type OpenBill = { id: string; docNo: string; dueDate?: string; open: string };
type Read = { isError: boolean; error: unknown; isPending: boolean; isFetching: boolean; refetch: () => unknown };
type Bills = Read & { rows: OpenBill[] | undefined; /** The list stops here when there are more. */ limit?: number; allowed: boolean };
type Send = { body: Omit<MoneyForm, "chequeNo" | "chequeDate" | "chequeBank" | "reference" | "allocations"> & { reference?: string; chequeNo?: string; chequeDate?: string; chequeBank?: string; allocations: { invoiceId: string; amount: string }[] }; idempotencyKey: string };

export type MoneySpec = {
  /** Test ids start with it. */
  id: "payment" | "receipt" | "collect";
  title: string;
  party: "supplier" | "customer";
  noun: "payment" | "receipt";
  bill: "bill" | "invoice";
  amountLabel: string;
  modeLabel: string;
  chequeLabel: string;
  payLabel: string;
  confirm: string;
  billInputLabel: (docNo: string) => string;
  /** What the API calls the party and the date. */
  fields: { party: "supplierId" | "customerId"; date: "paymentDate" | "receiptDate" };
  schema: (limits: Parameters<typeof supplierPaymentFormFor>[0]) => ZodType;
  problem: (code: string | undefined, detail: string | undefined) => string | undefined;
  /** Said when there is nobody to choose at all. */
  noParties?: string;
  useParties: (text: string) => Read & { rows: Party[] | undefined };
  usePreset: (id: string) => Party | undefined;
  useBills: (partyId: string, branchId: string) => Bills;
  useRecord: () => (send: Send) => Promise<{ id?: string; docNo?: string }>;
};

const toParty = (p: { id?: string; name?: string; code?: string; gstin?: string; phone?: string }): Party => ({ id: p.id ?? "", name: p.name ?? "", code: p.code, detail: [p.gstin, p.phone].filter(Boolean).join(" · ") || undefined });
const noPreset = () => undefined;

const customerSide = {
  party: "customer",
  noun: "receipt",
  bill: "invoice",
  amountLabel: "Amount received",
  modeLabel: "Received by",
  chequeLabel: "Received by cheque",
  payLabel: "Receive",
  fields: { party: "customerId", date: "receiptDate" },
  schema: customerReceiptFormFor,
  problem: receiptProblem,
  useParties: (text) => {
    const q = useCustomers({ q: searchTerm(text), active: true }, 0);
    return { ...q, rows: q.data?.items?.map(toParty) };
  },
  useRecord: () => {
    const record = useRecordReceipt();
    return ({ body: { partyId, date, ...body }, idempotencyKey }) => record.mutateAsync({ body: { ...body, customerId: partyId, receiptDate: date }, idempotencyKey });
  },
} satisfies Partial<MoneySpec>;

export const SUPPLIER_PAYMENT: MoneySpec = {
  id: "payment",
  title: "Record payment",
  party: "supplier",
  noun: "payment",
  bill: "bill",
  amountLabel: "Amount paid",
  modeLabel: "Paid by",
  chequeLabel: "Paid by cheque",
  payLabel: "Pay now",
  confirm: "Once recorded, a payment can’t be edited. If it is wrong, reverse it and record it again.",
  billInputLabel: (docNo) => `Amount to pay on bill ${docNo}`,
  fields: { party: "supplierId", date: "paymentDate" },
  schema: supplierPaymentFormFor,
  problem: paymentProblem,
  useParties: (text) => {
    const q = useSuppliers({ q: searchTerm(text), active: true }, 0);
    return { ...q, rows: q.data?.items?.map(toParty) };
  },
  usePreset: (id) => {
    const { data } = useSupplier(id);
    return data && toParty(data);
  },
  useBills: (partyId, branchId) => {
    const allowed = usePermissions().has("party.outstanding.view");
    const q = useOpenBills(partyId, branchId, allowed);
    return { ...q, allowed, limit: (q.data?.totalItems ?? 0) > OPEN_BILLS_SIZE ? OPEN_BILLS_SIZE : undefined, rows: q.data && (q.data.bills ?? []).map((b) => ({ id: b.docId ?? "", docNo: b.docNo ?? "", dueDate: b.dueDate, open: b.openAmount ?? "0" })) };
  },
  useRecord: () => {
    const record = useRecordPayment();
    return ({ body: { partyId, date, ...body }, idempotencyKey }) => record.mutateAsync({ body: { ...body, supplierId: partyId, paymentDate: date }, idempotencyKey });
  },
};

export const CUSTOMER_RECEIPT: MoneySpec = {
  ...customerSide,
  id: "receipt",
  title: "Record receipt",
  confirm: "Once recorded, a receipt can’t be edited. If it is wrong, reverse it and record it again.",
  billInputLabel: (docNo) => `Amount received for invoice ${docNo}`,
  usePreset: (id) => {
    const { data } = useCustomer(id);
    return data && toParty(data);
  },
  useBills: (partyId, branchId) => {
    const allowed = usePermissions().has("party.outstanding.view");
    const q = useOpenInvoices(partyId, branchId, allowed);
    return { ...q, allowed, limit: (q.data?.totalItems ?? 0) > OPEN_INVOICES_SIZE ? OPEN_INVOICES_SIZE : undefined, rows: q.data && (q.data.invoices ?? []).map((b) => ({ id: b.docId ?? "", docNo: b.docNo ?? "", dueDate: b.dueDate, open: b.openAmount ?? "0" })) };
  },
};

/** Office staff collecting: they search every customer. */
export const COLLECTION: MoneySpec = {
  ...customerSide,
  id: "collect",
  title: "Collect payment",
  confirm: "A receipt can’t be edited; if it is wrong, the office reverses it.",
  billInputLabel: (docNo) => `Amount for invoice ${docNo}`,
  usePreset: noPreset,
  useBills: (partyId, branchId) => {
    const q = useCollectionInvoices(partyId, branchId);
    return { ...q, allowed: true, rows: q.data?.map((b) => ({ id: b.invoiceId ?? "", docNo: b.docNo ?? "", dueDate: b.dueDate, open: b.open ?? "0" })) };
  },
};

/** A field login collecting: only the customers of its own salesman. */
export const OWN_COLLECTION: MoneySpec = {
  ...COLLECTION,
  noParties: "No customers are on your list. Ask the office to link your login to a salesman and put customers on it.",
  useParties: (text) => {
    const q = useCollectionCustomers(true);
    const find = text.trim().toLowerCase();
    return { ...q, rows: q.data?.filter((c) => (c.name ?? "").toLowerCase().includes(find)).map((c) => ({ id: c.id ?? "", name: c.name ?? "", detail: [c.route, c.phone].filter(Boolean).join(" · ") || undefined })) };
  },
};

/** Checks the form with the rules of its own document; the party and date go by one name on screen and another in the rules. */
export function moneyResolver(spec: MoneySpec, options: MoneyOptions): Resolver<MoneyForm> {
  const { limits, today } = options;
  const check = zodResolver(
    spec.schema({
      today,
      maxFutureDays: limits?.maxFutureDays,
      maxPdcDays: limits?.maxPdcDays,
      maxAllocations: limits?.maxAllocations,
      referenceMax: limits?.referenceMax,
      chequeNoMax: limits?.chequeNoMax,
      chequeBankMax: limits?.chequeBankMax,
      chequeModesConfigured: Boolean(options.chequeModesConfigured),
      chequeModeCodes: (options.modes ?? []).filter((m) => m.cheque).map((m) => m.code ?? ""),
    }) as never,
  ) as unknown as Resolver<Record<string, unknown>>;
  const back = ({ [spec.fields.party]: partyId, [spec.fields.date]: date, ...rest }: Record<string, unknown>) => ({ ...rest, ...(partyId === undefined ? {} : { partyId }), ...(date === undefined ? {} : { date }) });
  return async ({ partyId, date, ...rest }, context, resolverOptions) => {
    const result = await check({ ...rest, [spec.fields.party]: partyId, [spec.fields.date]: date }, context, resolverOptions as never);
    return { values: back(result.values), errors: back(result.errors) } as Awaited<ReturnType<Resolver<MoneyForm>>>;
  };
}

/** Which field of the form an API refusal belongs to; undefined = it is about the whole document. */
export function moneyField(spec: MoneySpec, code: string | undefined): "modeCode" | "date" | "chequeNo" | "amount" | "branchId" | "partyId" | undefined {
  switch (code?.replace(/^(PAYMENT|RECEIPT)_/, "")) {
    case "MODE_UNKNOWN": return "modeCode";
    case "DATE_INVALID": return "date";
    case "CHEQUE_INVALID": return "chequeNo";
    case "OVER_ALLOCATED": return "amount";
    case "BRANCH_NOT_FOUND": return "branchId";
    case "SUPPLIER_NOT_FOUND":
    case "CUSTOMER_NOT_FOUND": return "partyId";
    default: return undefined;
  }
}

export type DueSummary = { total: string; overdue: string; overdueCount: number; later: string; laterCount: number };

/** What the open bills come to: past their due date, and still to come. Exact decimals. */
export function dueSummary(bills: readonly OpenBill[], today: string): DueSummary {
  const late = bills.filter((b) => isOverdue(b, today));
  const sum = (rows: readonly OpenBill[]) => rows.reduce((a, b) => a.plus(b.open || "0"), d(0));
  const total = sum(bills);
  const overdue = sum(late);
  return { total: fixed(total, 4), overdue: fixed(overdue, 4), overdueCount: late.length, later: fixed(total.minus(overdue), 4), laterCount: bills.length - late.length };
}

export const isOverdue = (b: Pick<OpenBill, "dueDate">, today: string) => Boolean(b.dueDate && today && b.dueDate < today);

/** "3 days overdue", "Due today", "Due in 5 days". */
export function dueText(dueDate: string | undefined, today: string): string {
  if (!dueDate || !today) return "";
  const days = Math.round((Date.parse(today) - Date.parse(dueDate)) / 86_400_000);
  if (days === 0) return "Due today";
  const n = Math.abs(days);
  const count = `${n} ${n === 1 ? "day" : "days"}`;
  return days > 0 ? `${count} overdue` : `Due in ${count}`;
}

/** Money text as typed, or "0" while it can't be read yet. */
export const moneyOrZero = (text: string) => (/^[0-9]{1,14}(\.[0-9]{1,4})?$/.test(text.trim()) ? text.trim() : "0");
