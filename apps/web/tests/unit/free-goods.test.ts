import { describe, expect, it } from "vitest";
import { withFreeGoods } from "@/features/sales/freeGoods";

const line = (lineNo: number, qty: string, discountPct = "0", discount = "0.0000", batchNo = "B1") => ({ id: String(lineNo), lineNo, itemId: "i1", batchNo, expiryDate: "2027-12-31", qty, freeQty: "0.0000", discountPct, discount });

describe("withFreeGoods", () => {
  it("puts free units on the line they came with and takes their worth out of gross and discount", () => {
    const inv = withFreeGoods({ lines: [line(1, "20.0000"), line(2, "2.0000", "100.0000", "78.2476")], totals: { gross: "860.7236", discount: "78.2476", net: "822.0000" } });
    expect(inv.lines).toHaveLength(1);
    expect(inv.lines?.[0]).toMatchObject({ lineNo: 1, qty: "20.0000", freeQty: "2.0000", discount: "0.0000" });
    expect(inv.totals).toMatchObject({ gross: "782.4760", discount: "0.0000", net: "822.0000" });
  });
  it("leaves a free line of another batch, or one that stands alone, where it is", () => {
    const lines = [line(1, "1", "100", "10"), line(2, "5"), line(3, "1", "100", "10", "B2")];
    const inv = withFreeGoods({ lines, totals: { gross: "70.0000", discount: "20.0000" } });
    expect(inv.lines).toEqual(lines);
    expect(inv.totals?.gross).toBe("70.0000");
  });
});
