import { describe, expect, it } from "vitest";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { ageingBasisText, balanceText, creditDaysText, creditText, customerLedgerDocLabel, customerLedgerHref, ledgerDocLabel, partyTypeLabel, stateText, supplierHref, supplierLedgerHref } from "@/features/party/utils";

describe("supplier list helpers", () => {
  it("reuses the shared search rule (2+ letters, like PARTY_SEARCH_TOO_SHORT)", () => {
    expect(MIN_SEARCH).toBe(2);
    expect(searchTerm("s")).toBeUndefined();
    expect(searchTerm("  sam  ple ")).toBe("sam ple");
  });

  it("words the credit days, and shows nothing when none is recorded", () => {
    expect(creditText({ creditDays: 30 })).toBe("30 days credit");
    expect(creditText({ creditDays: 1 })).toBe("1 day credit");
    expect(creditText({ creditDays: 0 })).toBe("0 days credit");
    expect(creditText({})).toBe("");
  });
});

describe("customer list helpers", () => {
  it("words the party type in plain language", () => {
    expect(partyTypeLabel("RETAILER")).toBe("Retailer");
    expect(partyTypeLabel("CUSTOMER")).toBe("Customer");
  });
});

describe("supplier details helpers", () => {
  it("builds the details link with the id as a query parameter", () => {
    expect(supplierHref("abc-1")).toBe("/masters/suppliers/detail/?id=abc-1");
    expect(supplierHref("a b")).toBe("/masters/suppliers/detail/?id=a%20b");
  });

  it("writes the state as name and code, the code alone, or nothing", () => {
    expect(stateText({ stateName: "Maharashtra", stateCode: "27" })).toBe("Maharashtra (27)");
    expect(stateText({ stateCode: "27" })).toBe("27");
    expect(stateText({})).toBe("");
  });

  it("words the credit days, with 'Not set' when none is recorded and 0 kept as a real value", () => {
    expect(creditDaysText({ creditDays: 30 })).toBe("30 days");
    expect(creditDaysText({ creditDays: 1 })).toBe("1 day");
    expect(creditDaysText({ creditDays: 0 })).toBe("0 days");
    expect(creditDaysText({})).toBe("Not set");
  });
});

describe("supplier ledger helpers", () => {
  it("builds the static-export link with the id as a query parameter", () => {
    expect(supplierLedgerHref("a b")).toBe("/masters/suppliers/ledger/?id=a%20b");
  });

  it("words a balance with Cr (we owe) or Dr (they owe us), and nothing for zero", () => {
    expect(balanceText("1250.0000", "CR")).toBe("₹1,250.00 Cr");
    expect(balanceText("40.5000", "DR")).toBe("₹40.50 Dr");
    expect(balanceText("0.0000", "NIL")).toBe("₹0.00");
  });

  it("names the document kinds", () => {
    expect(ledgerDocLabel("DEBIT_NOTE")).toBe("Debit note");
    expect(ledgerDocLabel("PURCHASE_INVOICE")).toBe("Purchase invoice");
  });

  it("states how the ageing counts days", () => {
    expect(ageingBasisText("INVOICE_DATE_PLUS_CREDIT_DAYS", 30)).toContain("30 days of credit");
    expect(ageingBasisText("INVOICE_DATE_PLUS_CREDIT_DAYS", 1)).toContain("1 day of credit");
    expect(ageingBasisText("INVOICE_DATE", undefined)).toContain("no credit days");
  });
});

describe("customer ledger helpers", () => {
  it("builds the ledger link with the id in the query (static export)", () => {
    expect(customerLedgerHref("a b")).toBe("/masters/customers/ledger/?id=a%20b");
  });

  it("names the document kinds in words", () => {
    expect(customerLedgerDocLabel("CREDIT_NOTE")).toBe("Credit note");
    expect(customerLedgerDocLabel("SALES_INVOICE")).toBe("Sales invoice");
  });

  it("says Dr when the customer owes us and Cr when we owe them", () => {
    expect(balanceText("1250.0000", "DR")).toContain("Dr");
    expect(balanceText("10.0000", "CR")).toContain("Cr");
    expect(balanceText("0.0000", "NIL")).not.toMatch(/Dr|Cr/);
  });
});
