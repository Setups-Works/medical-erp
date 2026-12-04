import { describe, expect, it } from "vitest";
import { AGREED_RATE_MESSAGE, agreedRateForm } from "../src/purchase";

// Placeholder amounts only: these tests check the shape rules.
const ok = { itemId: "item-1", agreedRate: "93.5" };

describe("agreedRateForm", () => {
  it("takes a rate above 0 with up to 4 decimals and 10 whole digits", () => {
    for (const v of ["1", "93.5", "0.5", "0.0001", "98.5000", "9999999999.9999"]) {
      expect(agreedRateForm.safeParse({ ...ok, agreedRate: v }).success, v).toBe(true);
    }
  });

  it("refuses zero, negatives, too many decimals or digits and text", () => {
    for (const v of ["0", "0.0000", "-1", "1.23456", "12345678901", "abc", "", "1,5", "01"]) {
      const r = agreedRateForm.safeParse({ ...ok, agreedRate: v });
      expect(r.success, v).toBe(false);
      if (!r.success) expect(r.error.issues[0]?.message).toBe(AGREED_RATE_MESSAGE);
    }
  });

  it("needs a medicine", () => {
    const r = agreedRateForm.safeParse({ itemId: "", agreedRate: "5" });
    expect(r.success).toBe(false);
    if (!r.success) expect(r.error.issues[0]?.message).toBe("Choose a medicine.");
  });
});

import { cancelOrderFormFor, ORDER_QTY_MESSAGE, ORDER_RATE_MESSAGE, purchaseOrderFormFor } from "../src/purchase";

const order = (over: Record<string, unknown> = {}) => ({
  supplierId: "sup-1",
  branchId: "",
  expectedDate: "",
  notes: "",
  lines: [{ itemId: "item-1", itemName: "Sample medicine", qty: "10", rate: "12.5" }],
  ...over,
});
const form = purchaseOrderFormFor({ maxLines: 3, notesMaxLength: 20, today: "2026-12-04" });
const firstMessage = (v: unknown) => {
  const r = form.safeParse(v);
  return r.success ? null : r.error.issues[0]?.message;
};

describe("purchaseOrderForm", () => {
  it("takes a supplier and a line with a quantity and a rate", () => {
    expect(form.safeParse(order()).success).toBe(true);
    expect(form.safeParse(order({ expectedDate: "2026-12-04", notes: "Deliver by noon" })).success).toBe(true);
  });

  it("needs a supplier and at least one line", () => {
    expect(firstMessage(order({ supplierId: "" }))).toBe("Choose a supplier.");
    expect(firstMessage(order({ lines: [] }))).toBe("Add at least one medicine to the order.");
  });

  it("limits the number of lines to the API's maximum", () => {
    const line = (n: number) => ({ itemId: `i${n}`, itemName: "x", qty: "1", rate: "1" });
    expect(form.safeParse(order({ lines: [line(1), line(2), line(3)] })).success).toBe(true);
    expect(firstMessage(order({ lines: [line(1), line(2), line(3), line(4)] }))).toMatch(/at most 3 medicines/);
  });

  it("checks the quantity: above 0, below 100000, up to 3 decimals", () => {
    for (const q of ["1", "0.5", "0.001", "99999.999", "12.25"]) expect(form.safeParse(order({ lines: [{ itemId: "a", itemName: "", qty: q, rate: "1" }] })).success, q).toBe(true);
    for (const q of ["0", "0.000", "-1", "100000", "1.2345", "abc", "", "1,5"]) expect(firstMessage(order({ lines: [{ itemId: "a", itemName: "", qty: q, rate: "1" }] })), q).toBe(ORDER_QTY_MESSAGE);
  });

  it("checks the rate: 0 or more, below 1000000, up to 4 decimals", () => {
    for (const r of ["0", "0.0001", "98.5", "999999.9999"]) expect(form.safeParse(order({ lines: [{ itemId: "a", itemName: "", qty: "1", rate: r }] })).success, r).toBe(true);
    for (const r of ["", "-1", "1000000", "1.23456", "x"]) expect(firstMessage(order({ lines: [{ itemId: "a", itemName: "", qty: "1", rate: r }] })), r).toBe(ORDER_RATE_MESSAGE);
  });

  it("blocks the same medicine twice, on the second line", () => {
    const l = { itemId: "a", itemName: "x", qty: "1", rate: "1" };
    const r = form.safeParse(order({ lines: [l, l] }));
    expect(r.success).toBe(false);
    if (!r.success) expect(r.error.issues[0]?.path).toEqual(["lines", 1, "itemId"]);
  });

  it("asks which branch only when the person works at several", () => {
    const several = purchaseOrderFormFor({ today: "2026-12-04", branchRequired: true });
    expect(several.safeParse(order()).success).toBe(false);
    expect(several.safeParse(order({ branchId: "b1" })).success).toBe(true);
    expect(form.safeParse(order()).success).toBe(true);
  });

  it("keeps notes within the limit and the expected date from the past", () => {
    expect(firstMessage(order({ notes: "x".repeat(21) }))).toBe("Notes can be at most 20 characters.");
    expect(firstMessage(order({ expectedDate: "2026-12-03" }))).toBe("The expected date can't be before the order date.");
  });
});

describe("cancelOrderForm", () => {
  const cancel = cancelOrderFormFor(10);
  it("needs a reason within the limit", () => {
    expect(cancel.safeParse({ reason: "Wrong supplier" }).success).toBe(false);
    expect(cancel.safeParse({ reason: "Duplicate" }).success).toBe(true);
    expect(cancel.safeParse({ reason: "   " }).success).toBe(false);
  });
});
