import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { salesOrderFormFor } from "@marunthagam/validation";
import { canCancel, canConfirm, isNumberSeriesMissing, isStale, salesLineAmount, salesOrderErrorMessage, salesOrderStatus, salesOrderSubtotal, statusFromQuery, trimDecimal } from "@/features/sales-orders/utils";

const problem = (code: string, detail = "raw server text", status = 409) => new ApiError(status, { code, detail });

describe("sales order utils", () => {
  it("works a line amount (qty x rate less discount) at 4 decimals without float drift", () => {
    expect(salesLineAmount("10", "12.5", "")).toBe("125.0000");
    expect(salesLineAmount("10", "12.5", "10")).toBe("112.5000");
    expect(salesLineAmount("2.5", "3.3333", "0.01")).toBe("8.3324");
    expect(salesLineAmount("5", "9.9999", "100")).toBe("0.0000");
    expect(salesLineAmount("0.1", "0.2", "0")).toBe("0.0200");
    expect(salesLineAmount("", "1", "")).toBe("");
    expect(salesLineAmount("1", "abc", "")).toBe("");
    expect(salesLineAmount("1", "1", "x")).toBe("");
  });

  it("sums the line amounts, skipping lines not filled in yet", () => {
    expect(salesOrderSubtotal([{ qty: "10", rate: "12.5", discountPct: "10" }, { qty: "2.5", rate: "98.5", discountPct: "" }, { qty: "", rate: "", discountPct: "" }])).toBe("358.7500");
    expect(salesOrderSubtotal([])).toBe("0.0000");
  });

  it("trims trailing zeros of an API decimal for editing", () => {
    expect(trimDecimal("5.00")).toBe("5");
    expect(trimDecimal("98.5000")).toBe("98.5");
    expect(trimDecimal("100")).toBe("100");
  });

  it("names the statuses and what can be done with them", () => {
    expect(salesOrderStatus("DRAFT").label).toBe("Draft");
    expect(salesOrderStatus("CONFIRMED").label).toBe("Confirmed");
    expect(salesOrderStatus("CANCELLED").label).toBe("Cancelled");
    expect(salesOrderStatus("PARTLY").label).toBe("Partly");
    expect(canConfirm("DRAFT")).toBe(true);
    expect(canConfirm("CONFIRMED")).toBe(false);
    expect(canCancel("CONFIRMED")).toBe(true);
    expect(canCancel("CANCELLED")).toBe(false);
  });

  it("opens the list on the status in the query; pending means confirmed", () => {
    expect(statusFromQuery(null)).toBeUndefined();
    expect(statusFromQuery("pending")).toBe("CONFIRMED");
    expect(statusFromQuery("Draft")).toBe("DRAFT");
    expect(statusFromQuery("shipped")).toBeUndefined();
  });

  it("maps known codes to friendly words and shows server text only for the named ones", () => {
    expect(salesOrderErrorMessage(problem("TENANCY_NUMBER_SERIES_MISSING"), "x")).toMatch(/Numbering for sales orders isn't set up/);
    expect(salesOrderErrorMessage(problem("COMMON_VERSION_CONFLICT"), "x")).toMatch(/Someone else changed/);
    expect(salesOrderErrorMessage(problem("SOMETHING_NEW"), "Couldn't save.")).toBe("Couldn't save.");
    expect(salesOrderErrorMessage(problem("SALES_CREDIT_LIMIT_EXCEEDED", "Example Medicals is over their credit limit.", 422), "x")).toBe("Example Medicals is over their credit limit.");
    expect(isNumberSeriesMissing(problem("TENANCY_NUMBER_SERIES_MISSING"))).toBe(true);
    expect(isStale(problem("SALES_ORDER_NOT_DRAFT"))).toBe(true);
    expect(isStale(problem("SALES_CREDIT_LIMIT_EXCEEDED"))).toBe(false);
  });
});

describe("sales order form schema", () => {
  const line = { itemId: "i1", itemName: "Amoxycillin", qty: "2", freeQty: "", rate: "10", discountPct: "" };
  const base = { customerId: "c1", branchId: "", source: "PHONE", expectedDate: "", notes: "", lines: [line] };

  it("accepts a plain order", () => {
    expect(salesOrderFormFor({ today: "2026-12-21" }).safeParse(base).success).toBe(true);
  });

  it("checks the quantity, free quantity, rate and discount patterns", () => {
    const bad = (patch: Partial<typeof line>) => salesOrderFormFor().safeParse({ ...base, lines: [{ ...line, ...patch }] }).success;
    expect(bad({ qty: "0" })).toBe(false);
    expect(bad({ qty: "1.2345" })).toBe(false);
    expect(bad({ freeQty: "-1" })).toBe(false);
    expect(bad({ freeQty: "2" })).toBe(true);
    expect(bad({ rate: "1000000" })).toBe(false);
    expect(bad({ discountPct: "100.5" })).toBe(false);
    expect(bad({ discountPct: "100" })).toBe(true);
  });

  it("holds the discount to the customer's cap and refuses a repeated medicine", () => {
    const capped = salesOrderFormFor({ maxDiscountPct: "10.00" });
    expect(capped.safeParse({ ...base, lines: [{ ...line, discountPct: "10" }] }).success).toBe(true);
    const over = capped.safeParse({ ...base, lines: [{ ...line, discountPct: "10.01" }] });
    expect(over.success).toBe(false);
    expect(salesOrderFormFor().safeParse({ ...base, lines: [line, line] }).success).toBe(false);
  });

  it("needs a customer, a source, a lines list and a branch when the person has several", () => {
    expect(salesOrderFormFor().safeParse({ ...base, customerId: "" }).success).toBe(false);
    expect(salesOrderFormFor().safeParse({ ...base, source: "" }).success).toBe(false);
    expect(salesOrderFormFor().safeParse({ ...base, lines: [] }).success).toBe(false);
    expect(salesOrderFormFor({ branchRequired: true }).safeParse(base).success).toBe(false);
    expect(salesOrderFormFor({ today: "2026-12-21" }).safeParse({ ...base, expectedDate: "2026-12-20" }).success).toBe(false);
  });
});
