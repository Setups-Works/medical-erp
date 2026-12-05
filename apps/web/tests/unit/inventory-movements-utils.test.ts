import { describe, expect, it } from "vitest";
import { ALL_TYPES, DIRECTION_OPTIONS, MOVEMENTS_HREF, MOVEMENT_EMPTY, directionWord, movementSourceText, movementTypeOptions, netText } from "@/features/inventory/utils";

describe("stock movement helpers", () => {
  it("the type choices are 'All types' then the API's types in words", () => {
    const options = movementTypeOptions(["PURCHASE", "SALE", "TRANSFER_IN", "NEW_KIND"]);
    expect(options[0]).toEqual({ value: ALL_TYPES, label: "All types" });
    expect(options.slice(1).map((o) => o.label)).toEqual(["Purchase received", "Sale", "Transfer in", "New kind"]);
    expect(options.slice(1).map((o) => o.value)).toEqual(["PURCHASE", "SALE", "TRANSFER_IN", "NEW_KIND"]);
  });
  it("with no types yet there is only 'All types'", () => {
    expect(movementTypeOptions(undefined)).toHaveLength(1);
    expect(movementTypeOptions([])).toHaveLength(1);
  });
  it("In or Out comes from the sign of the quantity", () => {
    expect(directionWord("20.0000")).toBe("In");
    expect(directionWord("-5.0000")).toBe("Out");
    expect(directionWord("0.0001")).toBe("In");
  });
  it("the net quantity is signed, with a real minus, and zero has no sign", () => {
    expect(netText("477.0000")).toBe("+477");
    expect(netText("-2.5000")).toBe("−2.5");
    expect(netText("0.0000")).toBe("0");
    expect(netText("1234567.0000")).toBe("+12,34,567");
    expect(netText(undefined)).toBe("0");
  });
  it("the source reads as words with the document number when there is one", () => {
    expect(movementSourceText({ sourceType: "STOCK_ADJUSTMENT", sourceNo: "ADJ/26-27/000001" })).toBe("Stock adjustment ADJ/26-27/000001");
    expect(movementSourceText({ sourceType: "PURCHASE_INVOICE" })).toBe("Purchase invoice");
    expect(movementSourceText({})).toBe("");
  });
  it("the direction choices and the empty words are fixed text, not data", () => {
    expect(DIRECTION_OPTIONS.map((o) => o.label)).toEqual(["All", "Inward", "Outward"]);
    expect(DIRECTION_OPTIONS.map((o) => o.value)).toEqual(["ALL", "IN", "OUT"]);
    expect(MOVEMENT_EMPTY).toBe("No stock movements in this period. Movements appear when stock is received, sold, adjusted or counted.");
    expect(MOVEMENTS_HREF).toBe("/inventory/movements/");
  });
});
