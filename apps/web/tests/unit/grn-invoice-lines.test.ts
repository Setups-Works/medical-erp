import { describe, expect, it } from "vitest";
import type { GoodsReceiptDetail } from "@marunthagam/api-client";
import { invoiceLinesFromGrn } from "@/features/purchase/grnUtils";

type Line = NonNullable<GoodsReceiptDetail["lines"]>[number];
const line = (over: Partial<Line>): Line => ({ lineNo: 1, itemId: "i1", itemName: "Sample 500", batchNo: "B1", expiryDate: "2028-03-15", expired: false, mrp: "125.5000", receivedQty: "90.000", freeQty: "0.000", damagedQty: "0.000", ...over });
const from = (...lines: Line[]) => invoiceLinesFromGrn({ lines }, "2026-12-23");

describe("invoiceLinesFromGrn", () => {
  it("bills the good packs and leaves the rate to the person", () => {
    const { lines, leftOut } = from(line({ receivedQty: "10.500", damagedQty: "0.250", freeQty: "2.000" }));
    expect(lines).toEqual([expect.objectContaining({ itemId: "i1", batchNo: "B1", expiry: "03/2028", qty: "10.25", freeQty: "2", mrp: "125.5", rate: "" })]);
    expect(leftOut).toEqual([]);
  });

  it("sends free as 0 when none came, so a scheme can't add packs", () => {
    expect(from(line({})).lines[0]).toMatchObject({ qty: "90", freeQty: "0" });
  });

  it("leaves out expired and fully damaged lines by name", () => {
    const r = from(
      line({ itemName: "Flagged", expired: true }),
      line({ itemName: "Expired since, same month", expiryDate: "2026-12-15" }),
      line({ itemName: "All damaged", receivedQty: "5.000", damagedQty: "5.000" }),
      line({ itemName: "Good" }),
    );
    expect(r.lines.map((l) => l.itemName)).toEqual(["Good"]);
    expect(r.leftOut).toEqual(["Flagged", "Expired since, same month", "All damaged"]);
  });
});
