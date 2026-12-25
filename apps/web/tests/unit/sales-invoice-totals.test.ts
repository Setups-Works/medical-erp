import { describe, expect, it } from "vitest";
import { estimateSale, packExpiry } from "@/features/sales/invoiceTotals";

const picked = { a: { itemName: "Med", batchNo: "B1", onHand: "10", label: "Med · B1", expiryDate: "2027-03-31", mrp: "112.00" } };
const line = { batchId: "a", qty: "2", discountPct: "", cashDiscountPct: "", specialDiscountPct: "" };

describe("estimateSale", () => {
  it("bills retail at the MRP less the discounts, plus charges", () => {
    const e = estimateSale([{ ...line, discountPct: "10" }], picked, {}, ["50", ""], false);
    expect(e).toEqual({ amounts: ["201.60"], qty: "2", gross: "224.00", discount: "22.40", charges: "50.00", total: "251.60" });
  });
  it("uses the customer's usual discount for a blank cell, and a typed 0 instead of it", () => {
    expect(estimateSale([line], picked, { discountPct: "10" }, [], false).total).toBe("201.60");
    expect(estimateSale([{ ...line, discountPct: "0" }], picked, { discountPct: "10" }, [], false).total).toBe("224.00");
  });
  it("leaves wholesale amounts to the server", () => {
    expect(estimateSale([line], picked, {}, [], true).amounts).toEqual([""]);
  });
});

it("shows an expiry as on the pack", () => {
  expect(packExpiry("2027-03-31")).toBe("03/27");
  expect(packExpiry(undefined)).toBe("—");
});
