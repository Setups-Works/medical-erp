import { describe, expect, it } from "vitest";
import { moneyUnits, reversePaymentForm, supplierPaymentFilter, supplierPaymentFormFor, unitsText } from "../src";

const base = { supplierId: "s1", branchId: "b1", paymentDate: "2026-12-15", amount: "1000", modeCode: "BANK", reference: "", chequeNo: "", chequeDate: "", chequeBank: "", allocations: [] as { invoiceId: string; docNo: string; open: string; amount: string }[] };
const limits = { today: "2026-12-15", maxFutureDays: 0, maxPdcDays: 365 };

describe("supplier payment money", () => {
  it("reads exact units with no floating point", () => {
    expect(moneyUnits("0.1")).toBe(1000n);
    expect(moneyUnits("0.2")).toBe(2000n);
    expect(moneyUnits("0.1")! + moneyUnits("0.2")!).toBe(moneyUnits("0.3"));
    expect(moneyUnits("1250.5050")).toBe(12505050n);
    expect(moneyUnits("1.23456")).toBeNull();
    expect(moneyUnits("-1")).toBeNull();
    expect(moneyUnits("1e3")).toBeNull();
    expect(unitsText(12505000n)).toBe("1250.5000");
    expect(unitsText(1n)).toBe("0.0001");
  });
});

describe("supplier payment form", () => {
  const schema = supplierPaymentFormFor(limits);
  it("accepts a plain payment", () => expect(schema.safeParse(base).success).toBe(true));
  it("refuses zero, negative and too many decimals", () => {
    for (const amount of ["0", "0.0000", "-5", "1.00001", ""]) expect(schema.safeParse({ ...base, amount }).success).toBe(false);
  });
  it("refuses a date in the future", () => expect(schema.safeParse({ ...base, paymentDate: "2026-12-16" }).success).toBe(false));
  it("keeps the allocations within the amount and each bill's open amount", () => {
    const bill = (amount: string, open = "800") => ({ invoiceId: "i1", docNo: "PI/1", open, amount });
    expect(schema.safeParse({ ...base, allocations: [bill("800")] }).success).toBe(true);
    expect(schema.safeParse({ ...base, allocations: [bill("800.0001")] }).success).toBe(false);
    expect(schema.safeParse({ ...base, amount: "0.3", allocations: [bill("0.1", "1"), { ...bill("0.2", "1"), invoiceId: "i2" }] }).success).toBe(true);
    expect(schema.safeParse({ ...base, amount: "0.3", allocations: [bill("0.1", "1"), { ...bill("0.2001", "1"), invoiceId: "i2" }] }).success).toBe(false);
    expect(schema.safeParse({ ...base, allocations: [bill("")] }).success).toBe(true); // blank = not allocated
  });
  it("wants the cheque details all together or not at all", () => {
    expect(schema.safeParse({ ...base, chequeNo: "123" }).success).toBe(false);
    expect(schema.safeParse({ ...base, chequeNo: "123", chequeDate: "2027-01-10", chequeBank: "Test Bank" }).success).toBe(true);
    expect(schema.safeParse({ ...base, chequeNo: "123", chequeDate: "2030-01-10", chequeBank: "Test Bank" }).success).toBe(false);
  });
  it("needs the cheque details for a cheque mode when the master marks them", () => {
    const marked = supplierPaymentFormFor({ ...limits, chequeModesConfigured: true, chequeModeCodes: ["CHQ"] });
    expect(marked.safeParse({ ...base, modeCode: "CHQ" }).success).toBe(false);
    expect(marked.safeParse({ ...base, modeCode: "BANK" }).success).toBe(true);
  });
});

describe("reverse and filter", () => {
  it("needs a reason", () => {
    expect(reversePaymentForm.safeParse({ reason: "  " }).success).toBe(false);
    expect(reversePaymentForm.safeParse({ reason: "Wrong supplier" }).success).toBe(true);
    expect(reversePaymentForm.safeParse({ reason: "x".repeat(201) }).success).toBe(false);
  });
  it("checks the dates", () => {
    expect(supplierPaymentFilter.safeParse({ from: "", to: "" }).success).toBe(true);
    expect(supplierPaymentFilter.safeParse({ from: "2026-12-02", to: "2026-12-01" }).success).toBe(false);
    expect(supplierPaymentFilter.safeParse({ from: "x", to: "" }).success).toBe(false);
  });
});
