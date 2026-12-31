import { describe, expect, it } from "vitest";
import { stockVoucherFormFor, voucherReverseForm } from "@marunthagam/validation";

const future = `${new Date().getFullYear() + 1}-06-30`;
const inLine = { itemId: "i", batchNo: "FG-1", expiry: future, mrp: "50", unitCost: "", qty: "20" };
const base = { branchId: "b", direction: "IN" as const, reasonCode: "FREE_GOODS" };

describe("stock voucher form (IJX-01)", () => {
  const schema = stockVoucherFormFor(2);
  it("accepts an inward voucher with free goods (no cost)", () => {
    expect(schema.safeParse({ ...base, lines: [inLine] }).success).toBe(true);
  });
  it("an inward line needs a medicine, batch, a future expiry, an MRP and a quantity", () => {
    expect(schema.safeParse({ ...base, lines: [{ ...inLine, itemId: "" }] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [{ ...inLine, batchNo: "" }] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [{ ...inLine, expiry: "2020-01-01" }] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [{ ...inLine, mrp: "0" }] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [{ ...inLine, qty: "0" }] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [{ ...inLine, unitCost: "1.23456" }] }).success).toBe(false);
  });
  it("an outward line needs a batch, once", () => {
    const out = { ...base, direction: "OUT" as const, reasonCode: "SAMPLE_GIVEN" };
    expect(schema.safeParse({ ...out, lines: [{ batchId: "x", qty: "2" }] }).success).toBe(true);
    expect(schema.safeParse({ ...out, lines: [{ batchId: "", qty: "2" }] }).success).toBe(false);
    expect(schema.safeParse({ ...out, lines: [{ batchId: "x", qty: "2" }, { batchId: "x", qty: "1" }] }).success).toBe(false);
  });
  it("needs a branch, a reason and at least one line, within the limit", () => {
    expect(schema.safeParse({ ...base, branchId: "", lines: [inLine] }).success).toBe(false);
    expect(schema.safeParse({ ...base, reasonCode: "", lines: [inLine] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [inLine, { ...inLine, batchNo: "B" }, { ...inLine, batchNo: "C" }] }).success).toBe(false);
  });
  it("a reversal needs a reason of 3 to 200 characters", () => {
    expect(voucherReverseForm.safeParse({ reason: "no" }).success).toBe(false);
    expect(voucherReverseForm.safeParse({ reason: "Wrong batch" }).success).toBe(true);
  });
});
