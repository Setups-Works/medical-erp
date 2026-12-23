import { describe, expect, it } from "vitest";
import { subStockistForm, subStockistSaleForm, subStockistSettleForm } from "./subStockist";

const profile = { customerId: "c", startDate: "2026-06-01", commissionPercent: "", territory: "", notes: "", active: true };
const line = { itemId: "i", batchNo: "", qty: "1", freeQty: "", rate: "10" };
const sale = { docDate: "2026-06-02", soldTo: "Village Shop", reference: "", notes: "", lines: [line] };

describe("sub-stockist forms", () => {
  it("takes a commission from 0 to 100 or none", () => {
    for (const commissionPercent of ["", "0", "2.5", "100"]) expect(subStockistForm.safeParse({ ...profile, commissionPercent }).success).toBe(true);
    for (const commissionPercent of ["101", "100.5", "-1", "1.234"]) expect(subStockistForm.safeParse({ ...profile, commissionPercent }).success).toBe(false);
  });

  it("needs a quantity or a free quantity on every line", () => {
    expect(subStockistSaleForm.safeParse(sale).success).toBe(true);
    expect(subStockistSaleForm.safeParse({ ...sale, lines: [{ ...line, qty: "0", freeQty: "2" }] }).success).toBe(true);
    expect(subStockistSaleForm.safeParse({ ...sale, lines: [{ ...line, qty: "0" }] }).success).toBe(false);
    expect(subStockistSaleForm.safeParse({ ...sale, lines: [] }).success).toBe(false);
  });

  it("needs a date for a credit note", () => {
    const v = { from: "2026-06-01", to: "2026-06-30", creditNoteNo: "CN-1", creditNoteDate: "", notes: "" };
    expect(subStockistSettleForm.safeParse(v).success).toBe(false);
    expect(subStockistSettleForm.safeParse({ ...v, creditNoteDate: "2026-07-01" }).success).toBe(true);
  });
});
