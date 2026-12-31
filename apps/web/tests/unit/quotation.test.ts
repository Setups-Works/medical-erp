import { describe, expect, it } from "vitest";
import { cancelQuotationForm, newQuotationFormFor } from "@marunthagam/validation";

describe("quotation form (POS-19)", () => {
  const schema = newQuotationFormFor("2026-12-22", 90, 3);
  const ok = { branchId: "b", customerName: "", notes: "", validUntil: "", billDiscountPct: "", lines: [{ itemId: "i", qty: "2", discountPct: "" }] };
  it("accepts a quotation with one priced line", () => {
    expect(schema.safeParse(ok).success).toBe(true);
  });
  it("needs a branch and at least one line, within the limit", () => {
    expect(schema.safeParse({ ...ok, branchId: "" }).success).toBe(false);
    expect(schema.safeParse({ ...ok, lines: [] }).success).toBe(false);
    expect(schema.safeParse({ ...ok, lines: Array(4).fill(ok.lines[0]) }).success).toBe(false);
  });
  it("checks quantity and discount", () => {
    expect(schema.safeParse({ ...ok, lines: [{ itemId: "i", qty: "0", discountPct: "" }] }).success).toBe(false);
    expect(schema.safeParse({ ...ok, lines: [{ itemId: "i", qty: "1.5", discountPct: "10.5" }] }).success).toBe(true);
    expect(schema.safeParse({ ...ok, lines: [{ itemId: "i", qty: "1", discountPct: "101" }] }).success).toBe(false);
  });
  it("the valid-until date is empty or within today and the limit", () => {
    expect(schema.safeParse({ ...ok, validUntil: "2026-12-22" }).success).toBe(true);
    expect(schema.safeParse({ ...ok, validUntil: "2026-12-21" }).success).toBe(false);
    expect(schema.safeParse({ ...ok, validUntil: "2027-03-23" }).success).toBe(false);
  });
  it("a cancel reason is 3 to 200 characters", () => {
    expect(cancelQuotationForm.safeParse({ reason: "no" }).success).toBe(false);
    expect(cancelQuotationForm.safeParse({ reason: "Customer declined" }).success).toBe(true);
  });
});
