import { describe, expect, it } from "vitest";
import { orderInvoiceForm } from "@marunthagam/validation";

describe("invoice from an order (WHS-02)", () => {
  const row = { orderLineId: "l", batchId: "b", qty: "6", freeQty: "" };
  it("needs a pharmacist and a quantity somewhere", () => {
    expect(orderInvoiceForm.safeParse({ pharmacistId: "p", rows: [row] }).success).toBe(true);
    expect(orderInvoiceForm.safeParse({ pharmacistId: "", rows: [row] }).success).toBe(false);
    expect(orderInvoiceForm.safeParse({ pharmacistId: "p", rows: [{ ...row, qty: "", freeQty: "" }] }).success).toBe(false);
    expect(orderInvoiceForm.safeParse({ pharmacistId: "p", rows: [{ ...row, qty: "0", freeQty: "2" }] }).success).toBe(true);
  });
  it("a quantity has up to 3 decimals and no sign", () => {
    expect(orderInvoiceForm.safeParse({ pharmacistId: "p", rows: [{ ...row, qty: "1.2345" }] }).success).toBe(false);
    expect(orderInvoiceForm.safeParse({ pharmacistId: "p", rows: [{ ...row, qty: "-1" }] }).success).toBe(false);
  });
});
