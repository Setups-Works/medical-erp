import { describe, expect, it } from "vitest";
import { PAPER_PAGE, amountInWords, billTitle, expiryMonth, isThermal, printHref, tradePages, verifyPath } from "@/features/sales/printUtils";

describe("amountInWords (Indian grouping, exact decimals)", () => {
  it.each([
    ["0", "Rupees Zero Only"],
    ["1.0000", "Rupees One Only"],
    ["118.0000", "Rupees One Hundred Eighteen Only"],
    ["1000", "Rupees One Thousand Only"],
    ["12345.50", "Rupees Twelve Thousand Three Hundred Forty Five and Fifty Paise Only"],
    ["100000", "Rupees One Lakh Only"],
    ["2550000.07", "Rupees Twenty Five Lakh Fifty Thousand and Seven Paise Only"],
    ["10000000", "Rupees One Crore Only"],
    ["123456789.99", "Rupees Twelve Crore Thirty Four Lakh Fifty Six Thousand Seven Hundred Eighty Nine and Ninety Nine Paise Only"],
    ["15000000000", "Rupees One Thousand Five Hundred Crore Only"],
  ])("%s", (amount, words) => expect(amountInWords(amount)).toBe(words));

  it("reads paise from the first two decimals and never rounds up a rupee", () => {
    expect(amountInWords("99.9999")).toBe("Rupees Ninety Nine and Ninety Nine Paise Only");
  });

  it("gives nothing for text that isn't a plain non-negative decimal", () => {
    for (const bad of ["", "abc", "-5", "1e3", "1,000", "12.", undefined, null]) expect(amountInWords(bad as string | undefined | null)).toBe("");
  });
});

describe("print helpers", () => {
  it("builds the print and QR links", () => {
    expect(printHref("a b")).toBe("/sales/invoices/print/?id=a%20b");
    expect(verifyPath("0123456789abcdef0123456789abcdef")).toBe("/invoice-check/?token=0123456789abcdef0123456789abcdef");
  });
  it("tells rolls from sheets and maps every layout to a named page", () => {
    expect(isThermal("THERMAL_2") && isThermal("THERMAL_3")).toBe(true);
    expect(isThermal("A4") || isThermal("A5")).toBe(false);
    expect(Object.keys(PAPER_PAGE).sort()).toEqual(["A4", "A5", "THERMAL_2", "THERMAL_3"]);
  });
});

describe("wholesale A4 form", () => {
  it("prints the expiry as month and year", () => {
    expect(expiryMonth("2028-07-31")).toBe("07/28");
    expect(expiryMonth(null)).toBe("");
  });
  it("shares the goods out over pages, counts long names as more rows and loses no line", () => {
    const lines = Array.from({ length: 45 }, (_, i) => ({ itemName: i === 0 ? "A".repeat(50) : "Short" }));
    const pages = tradePages(lines, 20);
    expect(pages.map((p) => p.lines.length)).toEqual([18, 20, 7]);
    expect(pages.map((p) => p.free)).toEqual([0, 0, 13]);
    expect(pages.flatMap((p) => p.lines)).toEqual(lines);
    expect(tradePages([])).toHaveLength(1);
  });
});

describe("billTitle", () => {
  const view = (invoice: object, gstin?: string, practice = false) => ({ practice, invoice, letterhead: { gstin } });
  it("is a tax invoice when GST is charged", () => expect(billTitle(view({}, "33ABCDE1234F1Z5"))).toBe("TAX INVOICE"));
  it("is a bill of supply for a composition dealer", () => expect(billTitle(view({ billOfSupply: true, compositionScheme: true }, "33ABCDE1234F1Z5"))).toBe("BILL OF SUPPLY"));
  it("is a plain invoice for a firm without a GSTIN", () => expect(billTitle(view({ billOfSupply: true }))).toBe("INVOICE"));
  it("never passes a practice bill off as a real one", () => expect(billTitle(view({ billOfSupply: true }, undefined, true))).toBe("PRACTICE - NOT A TAX INVOICE"));
});
