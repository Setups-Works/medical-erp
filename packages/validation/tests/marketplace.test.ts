import { describe, expect, it } from "vitest";
import { marketplaceOrderForm, supplierOfferLine, supplierOfferListForm } from "../src/marketplace";

const line = { code: "", name: "Sample 500", packLabel: "", manufacturer: "", rate: "78.50", discountPct: "", schemeBuy: "", schemeFree: "", stockQty: "" };
const message = (v: object) => supplierOfferLine.safeParse({ ...line, ...v }).error?.issues[0]?.message;

describe("a price list line", () => {
  it("needs only a name and a rate above 0", () => {
    expect(message({})).toBeUndefined();
    expect(message({ name: " " })).toBe("No medicine name");
    for (const rate of ["0", "0.00", "", "abc", "1000000", "1.23456"]) expect(message({ rate })).toBe("Rate isn't a number above 0");
  });
  it("checks discount, scheme and stock when the list gives them", () => {
    expect(message({ discountPct: "100", schemeBuy: "10", schemeFree: "1", stockQty: "0" })).toBeUndefined();
    expect(message({ discountPct: "100.5" })).toBe("Discount isn't 0 to 100");
    expect(message({ schemeBuy: "10" })).toBe("Scheme isn't like 10+1");
    expect(message({ stockQty: "-1" })).toBe("Stock isn't a number");
  });
});

it("a list can't end before its date", () => {
  expect(supplierOfferListForm.safeParse({ supplierId: "s", asOf: "2026-12-23", validTo: "2026-12-22" }).success).toBe(false);
  expect(supplierOfferListForm.safeParse({ supplierId: "s", asOf: "2026-12-23", validTo: "" }).success).toBe(true);
});

it("every medicine in the basket needs a quantity and a distributor", () => {
  const order = (l: object) => marketplaceOrderForm.safeParse({ branchId: "b", expectedDate: "", notes: "", lines: [{ itemId: "i", qty: "1", offerKey: "k", ...l }] }).success;
  expect(order({})).toBe(true);
  expect(order({ qty: "0" })).toBe(false);
  expect(order({ offerKey: "" })).toBe(false);
});
