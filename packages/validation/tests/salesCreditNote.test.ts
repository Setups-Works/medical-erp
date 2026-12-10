import { describe, expect, it } from "vitest";
import { SALES_CREDIT_NOTE_DATE_MESSAGE, SALES_CREDIT_NOTE_RANGE_MESSAGE, SALES_CREDIT_NOTE_SEARCH_MESSAGE, salesCreditNoteFilter } from "../src/salesCreditNote";

describe("salesCreditNoteFilter", () => {
  const issues = (v: unknown) => {
    const r = salesCreditNoteFilter.safeParse(v);
    return r.success ? [] : r.error.issues.map((i) => `${i.path.join(".")}:${i.message}`);
  };
  const base = { q: "", status: "", settleMode: "", from: "", to: "" };
  it("takes blank dates, status, settlement and search", () => {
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
    expect(issues({ ...base, from: "2026-05-02", to: "2026-05-01" })).toEqual([`from:${SALES_CREDIT_NOTE_RANGE_MESSAGE}`]);
  });
  it("refuses a date that is not yyyy-MM-dd", () => {
    expect(issues({ ...base, from: "01-05-2026" })).toEqual([`from:${SALES_CREDIT_NOTE_DATE_MESSAGE}`]);
    expect(issues({ ...base, to: "tomorrow" })).toEqual([`to:${SALES_CREDIT_NOTE_DATE_MESSAGE}`]);
  });
  it("needs 2 characters to search, after trimming", () => {
    expect(issues({ ...base, q: "a" })).toEqual([`q:${SALES_CREDIT_NOTE_SEARCH_MESSAGE}`]);
    expect(issues({ ...base, q: " a " })).toEqual([`q:${SALES_CREDIT_NOTE_SEARCH_MESSAGE}`]);
    expect(issues({ ...base, q: "ab" })).toEqual([]);
  });
  it("does not hard-code the statuses or settlements: the API's lists decide", () => {
    expect(issues({ ...base, status: "POSTED", settleMode: "REFUND" })).toEqual([]);
  });
});
