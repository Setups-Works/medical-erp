import { describe, expect, it } from "vitest";
import { receiptShareText, whatsappHref } from "@/features/payment/collect";

const receipt = { docNo: "RCT000001", receiptDate: "2026-12-24", customerName: "Demo Shop", branchName: "Main shop", amount: "250.0000", modeLabel: "Cash", onAccount: "50.0000", status: "RECORDED", allocations: [{ docNo: "INV-1", amount: "200.0000" }] };

describe("receiptShareText (MOB-03)", () => {
  it("names the business, the amount, the invoices and what is on account", () => {
    const text = receiptShareText(receipt, "Demo Distributors");
    expect(text).toContain("Receipt RCT000001");
    expect(text).toContain("Demo Distributors, Main shop");
    expect(text).toContain("Invoice INV-1");
    expect(text).toContain("On account");
    expect(text).not.toContain("CANCELLED");
  });
  it("says when a receipt was reversed and when a cheque is not yet money", () => {
    const text = receiptShareText({ ...receipt, status: "REVERSED", chequeNo: "004512", chequeBank: "Sample Bank" });
    expect(text).toContain("CANCELLED");
    expect(text).toContain("subject to clearance");
  });
  it("escapes the WhatsApp link", () => {
    expect(whatsappHref("a & b")).toBe("https://wa.me/?text=a%20%26%20b");
  });
});
