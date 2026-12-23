import { describe, expect, it } from "vitest";
import { parse2b } from "@/features/gst/parse2b";

describe("parse2b", () => {
  it("reads supplier invoices and adds the tax heads", () => {
    const file = JSON.stringify({ data: { docdata: { b2b: [{ ctin: "33ABCDE1234F1Z5", trdnm: "Acme", inv: [{ inum: "INV-1", dt: "05-12-2026", txval: 100, cgst: 2.5, sgst: 2.5 }] }] } } });
    expect(parse2b(file)).toEqual([{ gstin: "33ABCDE1234F1Z5", name: "Acme", invoiceNo: "INV-1", invoiceDate: "2026-12-05", taxable: "100.00", tax: "5.00" }]);
  });
  it("refuses other files", () => {
    expect(parse2b("nonsense")).toBeNull();
    expect(parse2b("{}")).toBeNull();
  });
});
