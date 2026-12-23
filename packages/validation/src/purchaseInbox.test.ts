import { describe, expect, it } from "vitest";
import { INBOX_INVOICE_NO_MAX, inboxReviewForm } from "./purchaseInbox";

describe("inboxReviewForm", () => {
  it("needs a supplier; number and date may be empty", () => {
    expect(inboxReviewForm.safeParse({ supplierId: "s", invoiceNo: "", invoiceDate: "" }).success).toBe(true);
    expect(inboxReviewForm.safeParse({ supplierId: "", invoiceNo: "", invoiceDate: "" }).success).toBe(false);
  });
  it("limits the number and checks the date shape", () => {
    expect(inboxReviewForm.safeParse({ supplierId: "s", invoiceNo: "x".repeat(INBOX_INVOICE_NO_MAX + 1), invoiceDate: "" }).success).toBe(false);
    expect(inboxReviewForm.safeParse({ supplierId: "s", invoiceNo: "A-1", invoiceDate: "01/02/2026" }).success).toBe(false);
  });
});
