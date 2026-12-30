import { describe, expect, it } from "vitest";
import { challanInvoiceForm } from "./orderInvoice";

const form = challanInvoiceForm([{ orderLineId: "l1", itemName: "Amoxicillin 250", qty: "6", freeQty: "1" }]);
const row = (batchId: string, qty: string, freeQty: string) => ({ orderLineId: "l1", batchId, qty, freeQty });

describe("challanInvoiceForm", () => {
  it("accepts batches that add up to exactly what was sent", () => {
    expect(form.safeParse({ pharmacistId: "p", rows: [row("a", "4.5", "1"), row("b", "1.5", "")] }).success).toBe(true);
  });
  it.each([["5", "1"], ["7", "1"], ["6", "0"], ["6", "2"]])("refuses %s paid and %s free", (qty, free) => {
    const r = form.safeParse({ pharmacistId: "p", rows: [row("a", qty, free)] });
    expect(r.error?.issues[0]?.message).toBe("Amoxicillin 250: the challans carried 6 and 1 free. The batches must add up to exactly that.");
  });
  it("needs a pharmacist and a real quantity", () => {
    expect(form.safeParse({ pharmacistId: "", rows: [row("a", "6", "1")] }).success).toBe(false);
    expect(form.safeParse({ pharmacistId: "p", rows: [row("a", "six", "1")] }).success).toBe(false);
  });
});
