import { describe, expect, it } from "vitest";
import { customerHistoryHref, invoiceHref, prescriptionHref, settleModeText, typicalGapText } from "@/features/crm/utils";

describe("crm utils", () => {
  it("links use the query-string id of the static export", () => {
    expect(customerHistoryHref("a b")).toBe("/crm/customers/detail/?id=a%20b");
    expect(invoiceHref("i1")).toBe("/sales/invoices/detail/?id=i1");
    expect(prescriptionHref("r1", "CUSTOMER_REQUEST")).toBe("/compliance/prescriptions/detail/?id=r1&purpose=CUSTOMER_REQUEST");
  });

  it("describes the typical gap as the past, never a promise", () => {
    expect(typicalGapText(30)).toBe("about every 30 days");
    expect(typicalGapText(1)).toBe("about every day");
    expect(typicalGapText(undefined)).toBe("");
  });

  it("shows a settlement code in words and leaves nothing blank as text", () => {
    expect(settleModeText("ADJUST_OUTSTANDING")).toBe("Adjust outstanding");
    expect(settleModeText("REFUND")).toBe("Refund");
    expect(settleModeText(undefined)).toBe("");
  });
});
