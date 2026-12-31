import { describe, expect, it } from "vitest";
import { SALES_INVOICE_DATE_MESSAGE, SALES_INVOICE_RANGE_MESSAGE, SALES_INVOICE_SEARCH_MESSAGE, salesInvoiceFilter, salesInvoiceCreate } from "../src/salesInvoice";

describe("salesInvoiceFilter", () => {
  const issues = (v: unknown) => {
    const r = salesInvoiceFilter.safeParse(v);
    return r.success ? [] : r.error.issues.map((i) => `${i.path.join(".")}:${i.message}`);
  };
  it("takes blank dates and a blank search", () => {
    expect(issues({ q: "", status: "ALL", from: "", to: "" })).toEqual([]);
    expect(issues({ q: "  ", status: "POSTED", from: " ", to: "" })).toEqual([]);
  });

  describe("salesInvoiceCreate", () => {
    const base = {
      partyId: "",
      branchId: "00000000-0000-4000-8000-000000000001",
      pharmacistId: "00000000-0000-4000-8000-000000000002",
      saleType: "RETAIL",
      paymentMode: "",
      printTemplate: "A4",
      compositionScheme: false,
      tcsPct: "",
      tcsAmount: "",
      tdsPct: "",
      tdsAmount: "",
      lines: [{
        itemId: "00000000-0000-4000-8000-000000000003",
        batchId: "00000000-0000-4000-8000-000000000004",
        qty: "1",
        discountPct: "",
        cashDiscountPct: "",
        specialDiscountPct: "",
      }],
    };
    it("requires a pharmacist on duty", () => {
      expect(salesInvoiceCreate.safeParse({ ...base, pharmacistId: "" }).success).toBe(false);
    });
    it("accepts a pharmacist and a valid invoice line", () => {
      expect(salesInvoiceCreate.safeParse(base).success).toBe(true);
    });
  });
  it("accepts one day, a period, and one end alone", () => {
    expect(issues({ q: "", status: "ALL", from: "2026-05-10", to: "2026-05-10" })).toEqual([]);
    expect(issues({ q: "", status: "CANCELLED", from: "2026-04-01", to: "2026-12-07" })).toEqual([]);
    expect(issues({ q: "", status: "ALL", from: "2026-04-01", to: "" })).toEqual([]);
    expect(issues({ q: "", status: "ALL", from: "", to: "2026-04-01" })).toEqual([]);
  });
  it("refuses from after to, in the API's words", () => {
    expect(issues({ q: "", status: "ALL", from: "2026-05-02", to: "2026-05-01" })).toEqual([`from:${SALES_INVOICE_RANGE_MESSAGE}`]);
  });
  it("refuses a date that is not yyyy-MM-dd", () => {
    expect(issues({ q: "", status: "ALL", from: "01-05-2026", to: "" })).toEqual([`from:${SALES_INVOICE_DATE_MESSAGE}`]);
    expect(issues({ q: "", status: "ALL", from: "", to: "tomorrow" })).toEqual([`to:${SALES_INVOICE_DATE_MESSAGE}`]);
  });
  it("needs 2 characters to search, after trimming", () => {
    expect(issues({ q: "a", status: "ALL", from: "", to: "" })).toEqual([`q:${SALES_INVOICE_SEARCH_MESSAGE}`]);
    expect(issues({ q: " a ", status: "ALL", from: "", to: "" })).toEqual([`q:${SALES_INVOICE_SEARCH_MESSAGE}`]);
    expect(issues({ q: "ab", status: "ALL", from: "", to: "" })).toEqual([]);
  });
  it("accepts DRAFT, so drafts can be asked for, and refuses an unknown status", () => {
    expect(issues({ q: "", status: "DRAFT", from: "", to: "" })).toEqual([]);
    expect(issues({ q: "", status: "SOMETHING_ELSE", from: "", to: "" })).toHaveLength(1);
  });
});
