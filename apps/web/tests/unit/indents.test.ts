import { describe, expect, it } from "vitest";
import { indentFormFor, indentOrderFormFor, indentReasonForm } from "@marunthagam/validation";
import { lineOutcome, statusMeta } from "@/features/indents/utils";

const line = (itemId: string, qty: string) => ({ itemId, qty });
const base = { source: "MANUAL" as const };

describe("indent form (PUR-20)", () => {
  const schema = indentFormFor({ maxLines: 2 });
  it("accepts a medicine and a quantity", () => {
    expect(schema.safeParse({ ...base, lines: [line("a", "10")] }).success).toBe(true);
  });
  it("refuses an empty indent, a zero or long quantity, a repeated medicine and too many lines", () => {
    expect(schema.safeParse({ ...base, lines: [] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [line("a", "0")] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [line("a", "1.2345")] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [line("a", "100000")] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [line("a", "1"), line("a", "2")] }).success).toBe(false);
    expect(schema.safeParse({ ...base, lines: [line("a", "1"), line("b", "1"), line("c", "1")] }).success).toBe(false);
  });
  it("needs an outlet when the person works at several", () => {
    expect(indentFormFor({ branchRequired: true }).safeParse({ ...base, branchId: "", lines: [line("a", "1")] }).success).toBe(false);
  });
});

describe("reasons and the order form", () => {
  it("a reason is 3 to 200 characters", () => {
    expect(indentReasonForm.safeParse({ reason: "no" }).success).toBe(false);
    expect(indentReasonForm.safeParse({ reason: "Out of stock" }).success).toBe(true);
    expect(indentReasonForm.safeParse({ reason: "x".repeat(201) }).success).toBe(false);
  });
  it("a rate is needed for every medicine on the order", () => {
    const form = indentOrderFormFor(["a", "b"]);
    expect(form.safeParse({ supplierId: "s", deliveryBranchId: "d", rates: { a: "2.5" } }).success).toBe(false);
    expect(form.safeParse({ supplierId: "s", deliveryBranchId: "d", rates: { a: "2.5", b: "0" } }).success).toBe(true);
    expect(form.safeParse({ supplierId: "", deliveryBranchId: "d", rates: { a: "1", b: "1" } }).success).toBe(false);
  });
});

describe("status words", () => {
  it("names every status and says what happened to a line", () => {
    expect(statusMeta("PARTIAL").label).toBe("Partly handled");
    expect(lineOutcome({})).toBe("Waiting");
    expect(lineOutcome({ fulfilment: "PURCHASE", purchaseOrder: { docNo: "PO/1" } })).toBe("On purchase order PO/1");
    expect(lineOutcome({ fulfilment: "TRANSFER", stockTransfer: { docNo: "STF/1", status: "IN_TRANSIT" }, qty: "12", qtyFulfilled: "8" })).toBe("Sent by transfer STF/1, in transit (8 of 12)");
    expect(lineOutcome({ fulfilment: "DECLINED", declinedReason: "No stock" })).toBe("Declined: No stock");
  });
});
