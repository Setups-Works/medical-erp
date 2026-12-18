import { z } from "zod";

// ---------------------------------------------------------------- supplier outstanding filter (PTY-06 + ACC-09, /masters/suppliers/[id]/outstanding)

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

export const SUPPLIER_OUTSTANDING_DATE_MESSAGE = "Pick a date.";

/**
 * The supplier outstanding filter: the as-of date is blank (today) or a yyyy-MM-dd day, a branch is blank (all) or a branch
 * id. A date in the future is refused by the API (PARTY_LEDGER_ASOF_INVALID, which needs today in India time) and its
 * message is shown instead.
 */
export const supplierOutstandingFilter = z.object({
  asOf: z
    .string()
    .trim()
    .refine((v) => v === "" || ISO_DATE.test(v), SUPPLIER_OUTSTANDING_DATE_MESSAGE),
  branchId: z.string().trim(),
});
export type SupplierOutstandingFilterValues = z.input<typeof supplierOutstandingFilter>;

/** The customer outstanding filter is the same two fields with the same rules. */
export const customerOutstandingFilter = supplierOutstandingFilter;
