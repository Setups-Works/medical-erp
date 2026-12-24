import { describe, expect, it } from "vitest";
import { purchaseEntryForm, rateContractForm } from "../src/purchaseEntry";

// Placeholder values only: these tests check the shape rules.
const ok = { itemId: "i1", itemName: "Test", agreedRate: "90", discountPct: "", schemeBuy: "10", schemeFree: "1", creditDays: "30", validFrom: "2026-01-01", validTo: "" };
const message = (v: object) => {
  const r = rateContractForm.safeParse(v);
  return r.success ? null : r.error.issues[0]?.message;
};

describe("rateContractForm", () => {
  it("accepts a full contract and one with a single term", () => {
    expect(message(ok)).toBeNull();
    expect(message({ ...ok, agreedRate: "", schemeBuy: "", schemeFree: "", creditDays: "7" })).toBeNull();
  });
  it("needs at least one term", () => {
    expect(message({ ...ok, agreedRate: "", schemeBuy: "", schemeFree: "", creditDays: "" })).toBe("Agree at least one term.");
    expect(message({ ...ok, agreedRate: "", schemeBuy: "", schemeFree: "", creditDays: "", discountPct: "0" })).toBe("Agree at least one term.");
  });
  it("takes a scheme as a pair and dates in order", () => {
    expect(message({ ...ok, schemeFree: "" })).toBe("Enter both the quantity bought and the free quantity.");
    expect(message({ ...ok, validTo: "2025-12-31" })).toBe("Not before the start.");
  });
  it("bounds the rate, discount and credit days", () => {
    expect(message({ ...ok, agreedRate: "0" })).toBe("Above 0, up to 4 decimals.");
    expect(message({ ...ok, discountPct: "101" })).toBe("0 to 100.");
    expect(message({ ...ok, creditDays: "366" })).toBe("0 to 365.");
  });
});

describe("purchaseEntryForm charges", () => {
  const base = { supplierId: "s", branchId: "", supplierInvoiceNo: "A1", supplierInvoiceDate: "2026-01-01", notes: "", freight: "", otherCharges: "", lines: [{ itemId: "i", itemName: "T", batchNo: "B", expiry: "12/2030", qty: "1", freeQty: "", rate: "1", mrp: "2", ptr: "", pts: "", sellingRate: "", schemePct: "", discountPct: "", cashDiscountPct: "", specialDiscountPct: "" }] };
  it("takes rupees to 2 decimals or nothing", () => {
    expect(purchaseEntryForm.safeParse({ ...base, freight: "60.50" }).success).toBe(true);
    expect(purchaseEntryForm.safeParse({ ...base, freight: "60.555" }).success).toBe(false);
    expect(purchaseEntryForm.safeParse({ ...base, otherCharges: "-1" }).success).toBe(false);
  });
});
