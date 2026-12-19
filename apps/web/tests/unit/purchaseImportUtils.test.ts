import { describe, expect, it } from "vitest";
import { codeKey, entryExpiry, guessColumns, lineProblems, mapRows, parseCsv, templateCsv, toEntryLine } from "@/features/purchase/importUtils";

const FIELDS = ["supplierCode", "itemName", "batchNo", "expiry", "qty", "freeQty", "rate", "mrp", "discountPct"];

describe("parseCsv", () => {
  it("reads quotes, commas in cells, a byte order mark and Windows line ends", () => {
    expect(parseCsv('﻿Code,Name\r\nA1,"Dolo, 650"\r\n\r\nA2,"5"" gauze"\r\n')).toEqual([["Code", "Name"], ["A1", "Dolo, 650"], ["A2", '5" gauze']]);
  });

  it("keeps the last line without a line end", () => {
    expect(parseCsv("a,b\n1,2")).toEqual([["a", "b"], ["1", "2"]]);
  });
});

describe("guessColumns", () => {
  it("prefers what was saved for this supplier and guesses the rest, using a header once", () => {
    const headers = ["Item Code", "Product", "Batch No", "Exp Date", "Qty", "Free", "PTR", "MRP", "My Qty"];
    expect(guessColumns(headers, { qty: "My Qty", batchNo: "Gone" }, FIELDS)).toEqual({
      qty: "My Qty", supplierCode: "Item Code", itemName: "Product", batchNo: "Batch No", expiry: "Exp Date", freeQty: "Free", rate: "PTR", mrp: "MRP",
    });
  });
});

describe("mapRows and lineProblems", () => {
  const table = [["Code", "Batch", "Exp", "Qty", "Rate", "MRP"], ["A1", "B1", "12/27", "10", "20.5", "30"], ["", "", "2027", "0", "x", ""]];
  const lines = mapRows(table, { supplierCode: "Code", batchNo: "Batch", expiry: "Exp", qty: "Qty", rate: "Rate", mrp: "MRP" });

  it("maps by the chosen columns with the file's row numbers", () => {
    expect(lines[0]).toEqual({ rowNumber: "2", supplierCode: "A1", batchNo: "B1", expiry: "12/27", qty: "10", rate: "20.5", mrp: "30" });
  });

  it("says what is wrong with a line, and nothing for a good one", () => {
    expect(lineProblems(lines[0]!)).toEqual([]);
    expect(lineProblems(lines[1]!)).toEqual(["No item code", "No batch number", "Expiry isn't MM/YY or MM/YYYY", "Quantity isn't a number above 0", "Rate isn't a number", "MRP isn't a number"]);
  });

  it("matches codes without case or space", () => {
    expect(codeKey("  ANA-1 ")).toBe("ana-1");
  });
});

describe("entryExpiry and toEntryLine (PUR-16)", () => {
  it("writes the expiry as MM/YYYY", () => {
    expect(entryExpiry("3/27")).toBe("03/2027");
    expect(entryExpiry("12-2028")).toBe("12/2028");
    expect(entryExpiry("06/2026")).toBe("06/2026");
  });

  it("turns a read line into an entry line, leaving blanks out", () => {
    const line = { rowNumber: "2", supplierCode: "A1", batchNo: " B7 ", expiry: "08/27", qty: "10", freeQty: "", rate: "12.5", mrp: "20", discountPct: "2" };
    expect(toEntryLine(line, "item-1")).toEqual({ itemId: "item-1", batchNo: "B7", expiry: "08/2027", qty: "10", freeQty: undefined, rate: "12.5", mrp: "20", discountPct: "2" });
  });
});

describe("templateCsv (INT-04)", () => {
  it("writes the column names as one header line, quoting what needs it", () => {
    expect(templateCsv(["Item code", "Batch, no", 'Say "x"'])).toBe('Item code,"Batch, no","Say ""x"""\n');
  });
});
