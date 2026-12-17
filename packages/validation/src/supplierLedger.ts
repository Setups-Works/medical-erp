import { z } from "zod";

// ---------------------------------------------------------------- supplier ledger filter (PTY-06, /masters/suppliers/[id]/ledger)

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The API's own words for a period the wrong way round (PARTY_LEDGER_RANGE_INVALID). */
export const SUPPLIER_LEDGER_RANGE_MESSAGE = "The 'from' date can't be after the 'to' date.";
export const SUPPLIER_LEDGER_DATE_MESSAGE = "Pick a date.";

const day = z
  .string()
  .trim()
  .refine((v) => v === "" || ISO_DATE.test(v), SUPPLIER_LEDGER_DATE_MESSAGE);

/**
 * The supplier ledger filter: dates are blank or a yyyy-MM-dd day, `from` may not be after `to`, a branch is blank (all) or
 * a branch id. The longest period is a server setting (meno.party.ledger.max-range-days), so it is not repeated here: the
 * API's PARTY_LEDGER_RANGE_TOO_LONG message (it names the limit) is shown instead.
 */
export const supplierLedgerFilter = z
  .object({ from: day, to: day, branchId: z.string().trim() })
  .superRefine((v, ctx) => {
    if (ISO_DATE.test(v.from) && ISO_DATE.test(v.to) && v.from > v.to) {
      ctx.addIssue({ code: "custom", path: ["from"], message: SUPPLIER_LEDGER_RANGE_MESSAGE });
    }
  });
export type SupplierLedgerFilterValues = z.input<typeof supplierLedgerFilter>;
