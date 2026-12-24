import { describe, expect, it } from "vitest";
import type { MarketplaceItem } from "@marunthagam/api-client";
import { chosenOffer, grandTotal, offerStock, placedStatus, readOfferLine, toLineRequest, totalsBySupplier } from "@/features/trade/marketplaceUtils";

describe("readOfferLine", () => {
  it("reads money, percent and a scheme as they are printed", () => {
    const { line } = readOfferLine({ rowNumber: "2", itemName: "Sample 500", rate: "₹1,234.50", discountPct: "10%", scheme: "10 + 1", stockQty: "1,200" });
    expect(line).toMatchObject({ name: "Sample 500", rate: "1234.50", discountPct: "10", schemeBuy: "10", schemeFree: "1", stockQty: "1200" });
  });
  it("leaves out what the list doesn't say", () => {
    const { line } = readOfferLine({ rowNumber: "2", itemName: "Sample 500", rate: "80", scheme: "Nil", stockQty: "Available" });
    expect(line && toLineRequest(line)).toEqual({ name: "Sample 500", rate: "80" });
  });
  it("says what is wrong instead of guessing", () => {
    expect(readOfferLine({ rowNumber: "3", itemName: "Sample", rate: "" }).problem).toBe("Rate isn't a number above 0");
    expect(readOfferLine({ rowNumber: "4", itemName: "Sample", rate: "10", scheme: "half off" }).problem).toBe("Scheme isn't like 10+1");
  });
});

const item: MarketplaceItem = {
  itemId: "i",
  offers: [
    { key: "a", supplierId: "s1", distributorName: "Beta", amount: "100.1000" },
    { key: "b", supplierId: "s2", distributorName: "Alpha", amount: "110.2000" },
    { key: "c", supplierId: "s3", problem: "NO_RATE" },
  ],
};

describe("the basket", () => {
  it("takes the best offer unless one was chosen, and never swaps a chosen one that is gone", () => {
    expect(chosenOffer({ item, qty: "1", choice: null }, item)?.key).toBe("a");
    expect(chosenOffer({ item, qty: "1", choice: "b" }, item)?.key).toBe("b");
    expect(chosenOffer({ item, qty: "1", choice: "c" }, item)).toBeUndefined();
    expect(chosenOffer({ item, qty: "1", choice: "gone" }, item)).toBeUndefined();
  });
  it("adds up each distributor exactly", () => {
    const [a, b] = item.offers ?? [];
    const totals = totalsBySupplier([a!, b!, a!]);
    expect(totals).toEqual([
      { supplierId: "s2", name: "Alpha", lines: 1, total: "110.2000" },
      { supplierId: "s1", name: "Beta", lines: 2, total: "200.2000" },
    ]);
    expect(grandTotal(totals)).toBe("310.4000");
  });
});

it("says when stock isn't known", () => {
  expect(offerStock({})).toBe("Not known");
  expect(offerStock({ inStock: false })).toBe("Out of stock");
  expect(offerStock({ stockQty: "40", inStock: true })).toBe("40 in stock");
});

it("gives the reason for a failed order", () => {
  expect(placedStatus({ status: "FAILED", problem: "No branch" })).toMatchObject({ label: "Failed", next: "No branch" });
  expect(placedStatus({ status: "ISSUED" }).label).toBe("Ready to send");
});
