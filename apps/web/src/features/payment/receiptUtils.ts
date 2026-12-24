import type { CustomerReceiptSummaryRow } from "@marunthagam/api-client";
import { d, fixed, type Dec } from "@marunthagam/billing-engine";
import type { Tint } from "@marunthagam/ui";

export const RECEIPT_VIEW = "payment.customer.view";
export const RECEIPT_MANAGE = "payment.customer.manage";

/** Where the Receipts page opens, optionally for one customer (static export: the id is a query parameter, ADR-0003). */
export const receiptsHref = (customerId?: string) => (customerId ? `/finance/receipts/?customer=${encodeURIComponent(customerId)}` : "/finance/receipts/");

/** The honest list of what this page does not do (the screen shows it as a note). */
export const NOT_BUILT_NOTE =
  "This records the money and keeps the customer's ledger, outstanding and books right. It does not collect through a payment gateway, match a bank statement, or handle a bounced cheque yet.";

export const STATUS_TABS = [
  { value: "ALL", label: "All" },
  { value: "RECORDED", label: "Recorded" },
  { value: "CLEARED", label: "Cleared" },
  { value: "REVERSED", label: "Reversed" },
] as const;

/** A status in words and colour (never colour alone). A post-dated cheque that is still waiting says so. */
export function receiptStatus(p: Pick<CustomerReceiptSummaryRow, "status" | "pendingClearance">): { label: string; tint: Tint } {
  if (p.status === "REVERSED") return { label: "Reversed", tint: "red" };
  if (p.status === "CLEARED") return { label: "Cleared", tint: "green" };
  if (p.pendingClearance) return { label: "Pending clearance", tint: "amber" };
  return { label: "Recorded", tint: "blue" };
}

/** A plain-text decimal with no trailing zeros: "1000.5" (never a JS number). */
export const plain = (x: Dec): string => x.toString();

/**
 * "Allocate oldest first": the amount is spread over the invoices in the order given (the API sends them oldest due date
 * first), each up to its open amount. Exact decimals; what is left stays on account.
 */
export function allocateOldestFirst(invoices: readonly { invoiceId: string; open: string }[], amount: string): Record<string, string> {
  let left = d(amount || "0");
  const out: Record<string, string> = {};
  for (const b of invoices) {
    const open = d(b.open || "0");
    const take = left.lessThan(open) ? left : open;
    out[b.invoiceId] = take.greaterThan(0) ? plain(take) : "";
    left = left.minus(take);
  }
  return out;
}

/** Allocated and on-account totals for the live summary. Blank or unreadable lines count as zero (the form refuses them). */
export function receiptTotals(amount: string, allocations: readonly { amount: string }[]): { allocated: string; onAccount: string; over: boolean } {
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

/** Friendly words for the API's receipt problems. Anything else shows the API's own sentence (problemMessage). */
export function receiptProblem(code: string | undefined, detail: string | undefined): string | undefined {
  switch (code) {
    case "COMMON_VERSION_CONFLICT":
      return "Someone else changed this receipt just now. Reload to see where it stands.";
    case "RECEIPT_OVER_ALLOCATED":
      return "The invoices add up to more than the receipt. Lower an allocation or raise the amount.";
    case "RECEIPT_ALLOCATION_EXCEEDS_OPEN":
      return detail ? `${detail} Reload the open invoices and try again.` : "A invoice has less open than you allocated. Reload the open invoices and try again.";
    case "RECEIPT_INVOICE_INVALID":
      return "One of the invoices can't be paid here (it is not posted, or not this customer's). Reload the open invoices.";
    case "RECEIPT_INVOICE_BRANCH_MISMATCH":
      return "A invoice belongs to another branch than this receipt. Pick the bill's branch.";
    case "RECEIPT_MODE_UNKNOWN":
      return "That receipt mode isn't available any more. Choose another.";
    case "RECEIPT_CHEQUE_INVALID":
      return detail ?? "Check the cheque number, date and bank.";
    case "RECEIPT_DATE_INVALID":
      return detail ?? "Check the receipt date.";
    case "RECEIPT_STATE_INVALID":
      return detail ?? "This receipt can't be changed that way any more. Reload to see where it stands.";
    case "RECEIPT_NOT_FOUND":
      return "This receipt doesn't exist.";
    case "RECEIPT_SUPPLIER_NOT_FOUND":
      return "This customer doesn't exist.";
    case "RECEIPT_BRANCH_NOT_FOUND":
      return "This branch doesn't exist.";
    case "RECEIPT_NO_FINANCIAL_YEAR":
      return "There is no financial year for that date. Ask the owner to set up the books.";
    case "TENANCY_NUMBER_SERIES_MISSING":
      return "No receipt number series is set up for this branch. Ask the owner to add one in Number series (type Customer receipt).";
    case "TENANCY_NUMBER_SERIES_INACTIVE":
      return "The receipt number series of this branch is switched off. Ask the owner to switch it on in Number series.";
    case "TENANCY_NUMBER_SERIES_EXHAUSTED":
      return "The receipt number series of this branch has run out of numbers. Ask the owner to extend it in Number series.";
    case "COMMON_IDEMPOTENCY_MISMATCH":
      return "This receipt was already sent with different details. Close this form and start again.";
    default:
      return undefined;
  }
}
