import { describe, expect, it } from "vitest";
import { matchNote, stockText, tradeStatus, withdrawLabel } from "./utils";

describe("online ordering helpers", () => {
  it("says what a waiting order waits for", () => {
    expect(tradeStatus("WAITING", "APPROVAL").label).toBe("Needs approval");
    expect(tradeStatus("WAITING", "DISTRIBUTOR").label).toBe("Not sent yet");
    expect(tradeStatus("ACCEPTED").label).toBe("Confirmed");
  });
  it("offers to withdraw only what can be", () => {
    expect(withdrawLabel("SENT", "ISSUED")).toBe("Withdraw order");
    expect(withdrawLabel("ACCEPTED", "ISSUED")).toBeNull();
    expect(withdrawLabel("REFUSED", "ISSUED")).toBe("Cancel the purchase order");
    expect(withdrawLabel("REFUSED", "CANCELLED")).toBeNull();
  });
  it("shows a quantity only when the distributor does", () => {
    expect(stockText({ inStock: true, stockQty: "40" })).toBe("40 in stock");
    expect(stockText({ inStock: true })).toBe("In stock");
    expect(stockText({ inStock: false, stockQty: "0" })).toBe("Out of stock");
  });
  it("warns when HSN or GST differ", () => {
    expect(matchNote({ match: { itemId: "1" } })).toBeNull();
    expect(matchNote({ hsnCode: "3004", gstRate: "5", match: { hsnDiffers: true, gstDiffers: true } })).toBe("Check the tax: they have HSN 3004, GST 5%; you have no HSN, no GST rate.");
  });
});
