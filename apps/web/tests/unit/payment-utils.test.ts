import { describe, expect, it } from "vitest";
import { allocateOldestFirst, paymentProblem, paymentStatus, paymentTotals, paymentsHref } from "@/features/payment/utils";

const bills = [
  { invoiceId: "a", open: "700.0000" },
  { invoiceId: "b", open: "200.0000" },
  { invoiceId: "c", open: "0.3000" },
];

describe("allocateOldestFirst", () => {
  it("fills the oldest bill first and leaves the rest on account", () => {
    expect(allocateOldestFirst(bills, "800")).toEqual({ a: "700", b: "100", c: "" });
    expect(allocateOldestFirst(bills, "2000")).toEqual({ a: "700", b: "200", c: "0.3" });
    expect(allocateOldestFirst(bills, "0")).toEqual({ a: "", b: "", c: "" });
  });
  it("is exact with decimals (0.1 + 0.2 is 0.3, not 0.30000000000000004)", () => {
    const small = [{ invoiceId: "x", open: "0.1" }, { invoiceId: "y", open: "0.2" }, { invoiceId: "z", open: "5" }];
    expect(allocateOldestFirst(small, "0.3")).toEqual({ x: "0.1", y: "0.2", z: "" });
    expect(allocateOldestFirst(small, "0.3001")).toEqual({ x: "0.1", y: "0.2", z: "0.0001" });
  });
});

describe("paymentTotals", () => {
  it("adds the lines exactly and shows what stays on account", () => {
    expect(paymentTotals("0.3", [{ amount: "0.1" }, { amount: "0.2" }])).toEqual({ allocated: "0.3000", onAccount: "0.0000", over: false });
    expect(paymentTotals("1000", [{ amount: "300.5" }, { amount: "" }])).toEqual({ allocated: "300.5000", onAccount: "699.5000", over: false });
  });
  it("flags more allocated than paid and ignores unreadable text", () => {
    expect(paymentTotals("100", [{ amount: "100.0001" }]).over).toBe(true);
    expect(paymentTotals("abc", [{ amount: "x" }])).toEqual({ allocated: "0.0000", onAccount: "0.0000", over: false });
  });
});

describe("words", () => {
  it("says a post-dated cheque is pending clearance, in words", () => {
    expect(paymentStatus({ status: "RECORDED", pendingClearance: true }).label).toBe("Pending clearance");
    expect(paymentStatus({ status: "RECORDED", pendingClearance: false }).label).toBe("Recorded");
    expect(paymentStatus({ status: "CLEARED", pendingClearance: false }).label).toBe("Cleared");
    expect(paymentStatus({ status: "REVERSED", pendingClearance: false }).label).toBe("Reversed");
  });
  it("gives friendly text for the API's problems and none for unknown ones", () => {
    expect(paymentProblem("PAYMENT_OVER_ALLOCATED", undefined)).toMatch(/more than the payment/);
    expect(paymentProblem("TENANCY_NUMBER_SERIES_MISSING", undefined)).toMatch(/No payment number series is set up/);
    expect(paymentProblem("SOMETHING_ELSE", undefined)).toBeUndefined();
  });
  it("links to the page with the supplier when given", () => {
    expect(paymentsHref()).toBe("/finance/payments/");
    expect(paymentsHref("abc")).toBe("/finance/payments/?supplier=abc");
  });
});
