import { z } from "zod";
import { supplierLedgerFilter } from "./supplierLedger";

// ---------------------------------------------------------------- customer ledger filter (PTY-06, /masters/customers/[id]/ledger)

/**
 * The customer ledger filter is the supplier ledger's: dates are blank or a yyyy-MM-dd day, `from` may not be after `to`,
 * a branch is blank (all) or a branch id. One schema, so the two pages can't disagree; the longest period is the API's
 * setting (PARTY_LEDGER_RANGE_TOO_LONG names the limit).
 */
export const customerLedgerFilter = supplierLedgerFilter;
export type CustomerLedgerFilterValues = z.input<typeof customerLedgerFilter>;
