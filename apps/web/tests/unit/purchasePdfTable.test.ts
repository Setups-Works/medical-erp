import { describe, expect, it } from "vitest";
import { rowsFromItems, tableFromRows, type TextItem } from "@/features/purchase/pdfTable";

// Made-up bill text laid out like a distributor's table: x grows to the right, y falls down the page.
const at = (str: string, x: number, y: number): TextItem => ({ str, x, y, width: str.length * 5 });

describe("rowsFromItems", () => {
  it("joins words of one line and splits cells at wide gaps", () => {
    const rows = rowsFromItems([at("Product", 0, 700), at("Name", 40, 700), at("Batch", 200, 700), at("Qty", 300, 700)]);
    expect(rows).toEqual([["Product Name", "Batch", "Qty"]]);
  });

  it("reads lines top to bottom and tolerates a slightly different baseline", () => {
    const rows = rowsFromItems([at("B", 0, 680), at("A", 0, 701), at("x", 100, 679)]);
    expect(rows).toEqual([["A"], ["B", "x"]]);
  });
});

describe("tableFromRows", () => {
  const rows = [
    ["Test Distributors Pvt Ltd"],
    ["Item", "Batch", "Exp", "Qty", "Rate", "MRP"],
    ["Paracetamol 500", "B1", "12/27", "10", "12.5", "20"],
    ["Cetirizine 10", "B2", "06/28", "5", "8", "14"],
    ["Total", "15"],
  ];

  it("takes the row with the bill's headings and the item rows under it", () => {
    expect(tableFromRows(rows)).toEqual([
      ["Item", "Batch", "Exp", "Qty", "Rate", "MRP"],
      ["Paracetamol 500", "B1", "12/27", "10", "12.5", "20"],
      ["Cetirizine 10", "B2", "06/28", "5", "8", "14"],
    ]);
  });

  it("gives a repeated heading its own name and pads a short row", () => {
    const t = tableFromRows([["Item", "Batch", "Qty", "Disc", "Disc"], ["A", "B1", "1", "2"]]);
    expect(t?.[0]).toEqual(["Item", "Batch", "Qty", "Disc", "Disc (2)"]);
    expect(t?.[1]).toEqual(["A", "B1", "1", "2", ""]);
  });

  it("returns null when no row looks like headings", () => {
    expect(tableFromRows([["Dear customer"], ["Thank you"]])).toBeNull();
  });
});
