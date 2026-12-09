import { describe, expect, it } from "vitest";
import { SALES_RETURN_DATE_MESSAGE, SALES_RETURN_LINES_MESSAGE, SALES_RETURN_QTY_MESSAGE, isUnreturned, salesReturnFormFor, SALES_RETURN_RANGE_MESSAGE, SALES_RETURN_SEARCH_MESSAGE, salesReturnFilter } from "../src/salesReturn";

describe("salesReturnFilter", () => {
  const issues = (v: unknown) => {
    const r = salesReturnFilter.safeParse(v);
    return r.success ? [] : r.error.issues.map((i) => `${i.path.join(".")}:${i.message}`);
  };
  const base = { q: "", status: "", reason: "", from: "", to: "" };
  it("takes blank dates, status, reason and search", () => {
    expect(issues(base)).toEqual([]);
    expect(issues({ ...base, q: "  ", from: " " })).toEqual([]);
  });
  it("accepts one day, a period, and one end alone", () => {
    expect(issues({ ...base, from: "2026-05-10", to: "2026-05-10" })).toEqual([]);
    expect(issues({ ...base, from: "2025-01-01", to: "2026-12-07" })).toEqual([]);
    expect(issues({ ...base, from: "2026-04-01" })).toEqual([]);
    expect(issues({ ...base, to: "2026-04-01" })).toEqual([]);
  });
  it("refuses from after to, in the API's words", () => {
    expect(issues({ ...base, from: "2026-05-02", to: "2026-05-01" })).toEqual([`from:${SALES_RETURN_RANGE_MESSAGE}`]);
  });
  it("refuses a date that is not yyyy-MM-dd", () => {
    expect(issues({ ...base, from: "01-05-2026" })).toEqual([`from:${SALES_RETURN_DATE_MESSAGE}`]);
    expect(issues({ ...base, to: "tomorrow" })).toEqual([`to:${SALES_RETURN_DATE_MESSAGE}`]);
  });
  it("needs 2 characters to search, after trimming", () => {
    expect(issues({ ...base, q: "a" })).toEqual([`q:${SALES_RETURN_SEARCH_MESSAGE}`]);
    expect(issues({ ...base, q: " a " })).toEqual([`q:${SALES_RETURN_SEARCH_MESSAGE}`]);
    expect(issues({ ...base, q: "ab" })).toEqual([]);
  });
  it("does not hard-code the statuses or reasons: the API's lists decide", () => {
    expect(issues({ ...base, status: "POSTED", reason: "WRONG_ITEM" })).toEqual([]);
  });
});

describe("salesReturnFormFor", () => {
  const line = { salesLineId: "l1", itemName: "Sample Tablet", batchNo: "B1", returnableQty: "5.0000", qty: "2", restockState: "PENDING" };
  const draft = { salesInvoiceId: "i1", reasonCode: "DAMAGED", notes: "", lines: [line, { ...line, salesLineId: "l2", qty: "" }] };
  const issues = (v: unknown, limits = {}) => {
    const r = salesReturnFormFor(limits).safeParse(v);
    return r.success ? [] : r.error.issues.map((i) => `${i.path.join(".")}:${i.message}`);
  };
  it("accepts a quantity within what is returnable and ignores blank or zero lines", () => {
    expect(issues(draft)).toEqual([]);
    expect(issues({ ...draft, lines: [line, { ...line, salesLineId: "l2", qty: "0.0000" }] })).toEqual([]);
    expect(issues({ ...draft, lines: [{ ...line, qty: "5" }] })).toEqual([]);
    expect(issues({ ...draft, lines: [{ ...line, qty: "0.0001" }] })).toEqual([]);
  });
  it("refuses more than returnable, in plain words", () => {
    expect(issues({ ...draft, lines: [{ ...line, qty: "5.0001" }] })).toEqual(["lines.0.qty:Only 5 can still be returned."]);
    expect(issues({ ...draft, lines: [{ ...line, returnableQty: "0.0000", qty: "1" }] })).toEqual(["lines.0.qty:Nothing is left to return on this line."]);
  });
  it("refuses more than 4 decimals, negatives and text", () => {
    for (const qty of ["1.00001", "-1", "abc", "100000", "1,5"]) expect(issues({ ...draft, lines: [{ ...line, qty }] })).toEqual([`lines.0.qty:${SALES_RETURN_QTY_MESSAGE}`]);
  });
  it("needs at least one returned line and respects the maximum", () => {
    expect(issues({ ...draft, lines: [{ ...line, qty: "" }, { ...line, qty: "0" }] })).toEqual([`lines:${SALES_RETURN_LINES_MESSAGE}`]);
    expect(issues({ ...draft, lines: [line, { ...line, salesLineId: "l2" }, { ...line, salesLineId: "l3" }] }, { maxLines: 2 })).toEqual(["lines:A return can have at most 2 lines. Split it into two returns."]);
  });
  it("needs an invoice and a reason, and keeps notes within the limit", () => {
    expect(issues({ ...draft, salesInvoiceId: "", reasonCode: "" })).toEqual(["salesInvoiceId:Choose the invoice to return.", "reasonCode:Choose a reason from the list."]);
    expect(issues({ ...draft, notes: "x".repeat(501) })).toEqual(["notes:Notes can be up to 500 characters."]);
    expect(issues({ ...draft, notes: "x".repeat(20) }, { notesMaxLength: 10 })).toEqual(["notes:Notes can be up to 10 characters."]);
  });
  it("knows an unreturned quantity", () => {
    expect(["", " ", "0", "0.0000"].every(isUnreturned)).toBe(true);
    expect(["1", "0.0001"].some(isUnreturned)).toBe(false);
  });
});
