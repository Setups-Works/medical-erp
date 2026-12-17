import { describe, expect, it } from "vitest";
import { SUPPLIER_OUTSTANDING_DATE_MESSAGE, supplierOutstandingFilter } from "../src/supplierOutstanding";

describe("supplierOutstandingFilter", () => {
  it("accepts blanks and a good date", () => {
    expect(supplierOutstandingFilter.safeParse({ asOf: "", branchId: "" }).success).toBe(true);
    expect(supplierOutstandingFilter.safeParse({ asOf: "2026-12-15", branchId: "b1" }).success).toBe(true);
  });

  it("refuses a date that is not yyyy-MM-dd", () => {
    const r = supplierOutstandingFilter.safeParse({ asOf: "15/12/2026", branchId: "" });
    expect(r.success).toBe(false);
    if (!r.success) expect(r.error.issues[0]?.message).toBe(SUPPLIER_OUTSTANDING_DATE_MESSAGE);
  });
});
