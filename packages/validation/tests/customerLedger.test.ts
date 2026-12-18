import { describe, expect, it } from "vitest";
import { SUPPLIER_LEDGER_RANGE_MESSAGE } from "../src/supplierLedger";
import { customerLedgerFilter } from "../src/customerLedger";

describe("customerLedgerFilter", () => {
  it("accepts blanks and a good period", () => {
    expect(customerLedgerFilter.safeParse({ from: "", to: "", branchId: "" }).success).toBe(true);
    expect(customerLedgerFilter.safeParse({ from: "2026-04-01", to: "2026-04-01", branchId: "b1" }).success).toBe(true);
  });

  it("refuses a period the wrong way round, in the API's words", () => {
    const r = customerLedgerFilter.safeParse({ from: "2026-05-01", to: "2026-04-01", branchId: "" });
    expect(r.success).toBe(false);
    if (!r.success) expect(r.error.issues[0]?.message).toBe(SUPPLIER_LEDGER_RANGE_MESSAGE);
  });

  it("refuses a date that is not yyyy-MM-dd", () => {
    expect(customerLedgerFilter.safeParse({ from: "01/04/2026", to: "", branchId: "" }).success).toBe(false);
  });
});
