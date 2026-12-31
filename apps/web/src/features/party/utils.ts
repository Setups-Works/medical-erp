import type { Supplier, SupplierDetail } from "@marunthagam/api-client";
import { formatMoney } from "@marunthagam/ui";

/** "30 days credit" from the supplier's credit days; nothing when none is recorded (the API leaves it empty). */
export function creditText(supplier: Pick<Supplier, "creditDays">): string {
  const days = supplier.creditDays;
  if (days == null) return "";
  return days === 1 ? "1 day credit" : `${days} days credit`;
}

/** Where to open a supplier's details. A static export can't pre-render ids, so the id is a query parameter (ADR-0003). */
export const supplierHref = (id: string) => `/masters/suppliers/detail/?id=${encodeURIComponent(id)}`;

/** Where to open a customer's details (same static-export reason as suppliers). */
export const customerHref = (id: string) => `/masters/customers/detail/?id=${encodeURIComponent(id)}`;

/** "Maharashtra (27)" from the state name and GST code; just the code when the name is unknown; nothing when neither. */
export function stateText(supplier: Pick<SupplierDetail, "stateCode" | "stateName">): string {
  const { stateCode, stateName } = supplier;
  if (stateName && stateCode) return `${stateName} (${stateCode})`;
  return stateName || stateCode || "";
}

/** "30 days" for the Business card; "Not set" when no credit period is recorded (0 is a real value: "0 days"). */
export function creditDaysText(supplier: Pick<SupplierDetail, "creditDays">): string {
  const days = supplier.creditDays;
  if (days == null) return "Not set";
  return days === 1 ? "1 day" : `${days} days`;
}

/** Plain words for the party type the API sends (CUSTOMER = retail customer, RETAILER = wholesale buyer). */
export function partyTypeLabel(type: string): string {
  return type === "RETAILER" ? "Retailer" : "Customer";
}

/** Where to open a supplier's purchase history (same static-export reason as the details page). */
export const supplierPurchasesHref = (id: string) => `/masters/suppliers/purchases/?id=${encodeURIComponent(id)}`;
/** Where to open a supplier's ledger (same static-export reason as the details page; PAGES.md route /masters/suppliers/[id]/ledger). */
export const supplierLedgerHref = (id: string) => `/masters/suppliers/ledger/?id=${encodeURIComponent(id)}`;

/** Where to open a statement (PTY-13); the page is a query parameter (?id=) so it suits the static export. */
export const customerStatementHref = (id: string) => `/masters/customers/statement/?id=${encodeURIComponent(id)}`;
export const supplierStatementHref = (id: string) => `/masters/suppliers/statement/?id=${encodeURIComponent(id)}`;

/** Where to open a customer's ledger (same static-export reason as the details page; PAGES.md route /masters/customers/[id]/ledger). */
export const customerLedgerHref = (id: string) => `/masters/customers/ledger/?id=${encodeURIComponent(id)}`;

/** The customer ledger's document kinds in words. */
export function customerLedgerDocLabel(docType: string | undefined): string {
  if (docType === "CREDIT_NOTE") return "Credit note";
  if (docType === "RECEIPT") return "Receipt";
  if (docType === "CONTRA") return "Contra voucher";
  return docType === "INTEREST_NOTE" ? "Interest note" : "Sales invoice";
}

/** What the customer ledger says about receipts: said in plain words, always, even before the data loads. */
export const LEDGER_RECEIPTS_NOTE = "Receipts and money paid when the bill was made are included; reversed receipts are not.";

/** Where to open a supplier's outstanding bills (PAGES.md route /masters/suppliers/[id]/outstanding). */
export const supplierOutstandingHref = (id: string) => `/masters/suppliers/outstanding/?id=${encodeURIComponent(id)}`;

/** Where to open a customer's outstanding invoices (PAGES.md route /masters/customers/[id]/outstanding). */
export const customerOutstandingHref = (id: string) => `/masters/customers/outstanding/?id=${encodeURIComponent(id)}`;

/** What the customer outstanding says about receipts: said in plain words, always, even before the data loads. */
export const OUTSTANDING_RECEIPTS_NOTE = "Receipts and money paid when the bill was made are taken off; reversed receipts are not counted.";

/** One sentence on how the ageing counts days for a customer, from the API's basis code (the invoice has no due date column yet). */
export function customerAgeingBasisText(basis: string | undefined, creditDays: number | null | undefined): string {
  if (basis === "INVOICE_DATE_PLUS_CREDIT_DAYS" && creditDays != null) {
    return `Age is counted from each invoice's due date: the invoice date plus this customer's ${creditDays === 1 ? "1 day" : `${creditDays} days`} of credit.`;
  }
  return "This customer has no credit days recorded, so age is counted from the invoice date.";
}

/** "₹1,250.00 Cr" or "Dr"; a zero balance has no side. Suppliers: Cr = we owe them. Customers: Dr = they owe us. */
export function balanceText(amount: string | undefined, side: string | undefined): string {
  const money = formatMoney(amount);
  if (side === "CR") return `${money} Cr`;
  if (side === "DR") return `${money} Dr`;
  return money;
}

/** The ledger's document kinds in words. */
export function ledgerDocLabel(docType: string | undefined): string {
  return docType === "DEBIT_NOTE" ? "Debit note" : docType === "PAYMENT" ? "Payment" : "Purchase invoice";
}

/** Where to open (and pay) a supplier's payments (ACC-02, /finance/payments?supplier=[id]). */
export const supplierPaymentsHref = (id: string) => `/finance/payments/?supplier=${encodeURIComponent(id)}`;

/** Where to pay a supplier straight away (ACC-02, /finance/payments/new?type=supplier). */
export const supplierNewPaymentHref = (id: string) => `/finance/payments/new/?type=supplier&supplier=${encodeURIComponent(id)}`;

/** What the ledger and outstanding say about payments: said in plain words, always, even before the data loads. */
export const PAYMENTS_INCLUDED = "Payments recorded on the Payments page are included; reversed ones are not.";

/** One sentence on how the ageing counts days, from the API's basis code (the invoice has no due date column yet). */
export function ageingBasisText(basis: string | undefined, creditDays: number | null | undefined): string {
  if (basis === "INVOICE_DATE_PLUS_CREDIT_DAYS" && creditDays != null) {
    return `Age is counted from each bill's due date: the bill date plus this supplier's ${creditDays === 1 ? "1 day" : `${creditDays} days`} of credit.`;
  }
  return "This supplier has no credit days recorded, so age is counted from the bill date.";
}

/** The supplier's returns: Supplier returns (RET-03) filtered to this supplier. */
export const supplierReturnsHref = (id: string) => `/purchase/returns/?supplier=${encodeURIComponent(id)}`;

/** Where to open a supplier's price list (same static-export reason as the details page). */
export const supplierPricesHref = (id: string) => `/masters/suppliers/prices/?id=${encodeURIComponent(id)}`;

/** Structural option codes the API uses for the one primary contact, the one billing address and the licence kinds that need a form / 14 digits. */
export const PARTY_CODES = { primary: "PRIMARY", billing: "BILLING", drug: "DRUG", fssai: "FSSAI" } as const;

/** Where the Add pages live (PAGES.md). */
export const ADD_SUPPLIER_HREF = "/masters/suppliers/new/";
export const ADD_CUSTOMER_HREF = "/masters/customers/new/";

/** The "rules are the builder's" note shown on the form for what is not confirmed (RULES_TO_CONFIRM.md). */
export const PARTY_RULES_NOTE = "Licence, GSTIN and duplicate-name rules on this page are the builder's choices; Prakalya will confirm them.";
