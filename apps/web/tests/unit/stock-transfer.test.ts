import { describe, expect, it } from "vitest";
import { transferFormFor, transferReasonForm } from "@marunthagam/validation";

const base = { fromBranchId: "a", toBranchId: "b", lines: [{ itemId: "i", qty: "4" }] };

describe("stock transfer form (INV-08)", () => {
  const schema = transferFormFor(2);
  it("accepts two branches and a medicine with a quantity", () => {
    expect(schema.safeParse(base).success).toBe(true);
  });
  it("needs two different branches", () => {
    expect(schema.safeParse({ ...base, toBranchId: "a" }).success).toBe(false);
    expect(schema.safeParse({ ...base, fromBranchId: "" }).success).toBe(false);
  });
  it("checks the quantity, repeats and the number of lines", () => {
    expect(schema.safeParse({ ...base, lines: [{ itemId: "i", qty: "0" }] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [{ itemId: "i", qty: "1.2345" }] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [{ itemId: "i", qty: "1" }, { itemId: "i", qty: "2" }] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: ["a", "b", "c"].map((itemId) => ({ itemId, qty: "1" })) }).success).toBe(false);
  });
  it("a cancel reason is 3 to 200 characters", () => {
    expect(transferReasonForm.safeParse({ reason: "no" }).success).toBe(false);
    expect(transferReasonForm.safeParse({ reason: "Sent to the wrong outlet" }).success).toBe(true);
  });
});
