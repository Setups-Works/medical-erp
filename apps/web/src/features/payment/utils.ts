import type { SupplierPaymentSummaryRow } from "@marunthagam/api-client";
import { d, fixed, type Dec } from "@marunthagam/billing-engine";
import type { Tint } from "@marunthagam/ui";

export const PAYMENT_VIEW = "payment.supplier.view";
export const PAYMENT_MANAGE = "payment.supplier.manage";

/** Where the Payments page opens, optionally for one supplier (static export: the id is a query parameter, ADR-0003). */
export const paymentsHref = (supplierId?: string) => (supplierId ? `/finance/payments/?supplier=${encodeURIComponent(supplierId)}` : "/finance/payments/");

/** The honest list of what this page does not do (the screen shows it as a note). */
export const NOT_BUILT_NOTE =
  "This records the payment and keeps the supplier's ledger and outstanding right. It does not post to accounts or vouchers, match a bank statement, or handle a bounced cheque yet.";

export const STATUS_TABS = [
  { value: "ALL", label: "All" },
  { value: "RECORDED", label: "Recorded" },
  { value: "CLEARED", label: "Cleared" },
  { value: "REVERSED", label: "Reversed" },
] as const;

/** A status in words and colour (never colour alone). A post-dated cheque that is still waiting says so. */
export function paymentStatus(p: Pick<SupplierPaymentSummaryRow, "status" | "pendingClearance">): { label: string; tint: Tint } {
  if (p.status === "REVERSED") return { label: "Reversed", tint: "red" };
  if (p.status === "CLEARED") return { label: "Cleared", tint: "green" };
  if (p.pendingClearance) return { label: "Pending clearance", tint: "amber" };
  return { label: "Recorded", tint: "blue" };
}

/** A plain-text decimal with no trailing zeros: "1000.5" (never a JS number). */
export const plain = (x: Dec): string => x.toString();

/**
 * "Allocate oldest first": the amount is spread over the bills in the order given (the API sends them oldest due date
 * first), each up to its open amount. Exact decimals; what is left stays on account.
 */
export function allocateOldestFirst(bills: readonly { invoiceId: string; open: string }[], amount: string): Record<string, string> {
  let left = d(amount || "0");
  const out: Record<string, string> = {};
  for (const b of bills) {
    const open = d(b.open || "0");
    const take = left.lessThan(open) ? left : open;
    out[b.invoiceId] = take.greaterThan(0) ? plain(take) : "";
    left = left.minus(take);
  }
  return out;
}

/** Allocated and on-account totals for the live summary. Blank or unreadable lines count as zero (the form refuses them). */
export function paymentTotals(amount: string, allocations: readonly { amount: string }[]): { allocated: string; onAccount: string; over: boolean } {
  const total = safe(amount);
  const allocated = allocations.reduce((sum, a) => sum.plus(safe(a.amount)), d(0));
  const rest = total.minus(allocated);
  return { allocated: fixed(allocated, 4), onAccount: fixed(rest.lessThan(0) ? d(0) : rest, 4), over: rest.lessThan(0) };
}

function safe(text: string): Dec {
  try {
    return d(text.trim() === "" ? "0" : text.trim());
  } catch {
    return d(0);
  }
}

/** True when the typed text is something to search for but too short (the API wants 2+). */
export const isSearchTooShort = (text: string) => text.trim().length === 1;

/** Friendly words for the API's payment problems. Anything else shows the API's own sentence (problemMessage). */
export function paymentProblem(code: string | undefined, detail: string | undefined): string | undefined {
  switch (code) {
    case "COMMON_VERSION_CONFLICT":
      return "Someone else changed this payment just now. Reload to see where it stands.";
    case "PAYMENT_OVER_ALLOCATED":
      return "The bills add up to more than the payment. Lower an allocation or raise the amount.";
    case "PAYMENT_ALLOCATION_EXCEEDS_OPEN":
      return detail ? `${detail} Reload the open bills and try again.` : "A bill has less open than you allocated. Reload the open bills and try again.";
    case "PAYMENT_INVOICE_INVALID":
      return "One of the bills can't be paid here (it is not posted, or not this supplier's). Reload the open bills.";
    case "PAYMENT_INVOICE_BRANCH_MISMATCH":
      return "A bill belongs to another branch than this payment. Pick the bill's branch.";
    case "PAYMENT_MODE_UNKNOWN":
      return "That payment mode isn't available any more. Choose another.";
    case "PAYMENT_CHEQUE_INVALID":
      return detail ?? "Check the cheque number, date and bank.";
    case "PAYMENT_DATE_INVALID":
      return detail ?? "Check the payment date.";
    case "PAYMENT_STATE_INVALID":
      return detail ?? "This payment can't be changed that way any more. Reload to see where it stands.";
    case "PAYMENT_NOT_FOUND":
      return "This payment doesn't exist.";
    case "PAYMENT_SUPPLIER_NOT_FOUND":
      return "This supplier doesn't exist.";
    case "PAYMENT_BRANCH_NOT_FOUND":
      return "This branch doesn't exist.";
    case "PAYMENT_NO_FINANCIAL_YEAR":
      return "There is no financial year for that date.";
    case "TENANCY_NUMBER_SERIES_MISSING":
      return "No payment number series is set up for this branch.";
    case "TENANCY_NUMBER_SERIES_INACTIVE":
      return "The payment number series of this branch is switched off.";
    case "TENANCY_NUMBER_SERIES_EXHAUSTED":
      return "The payment number series of this branch has run out of numbers.";
    case "COMMON_IDEMPOTENCY_MISMATCH":
      return "This payment was already sent with different details. Close this form and start again.";
    default:
      return undefined;
  }
}

/** The page that records money: paid to a supplier or received from a customer, with that party chosen when known. */
export const newPaymentHref = (type: "supplier" | "customer", id?: string) => `/finance/payments/new/?type=${type}${id ? `&${type}=${encodeURIComponent(id)}` : ""}`;
