import { describe, expect, it } from "vitest";
import { cancelGoodsReceiptForm, goodsReceiptFormFor, milli } from "../src/goodsReceipt";

const TODAY = "2026-12-04";
const schema = goodsReceiptFormFor({ today: TODAY });
const line = { itemId: "item-1", itemName: "Sample medicine", batchNo: "B1", mfgDate: "2026-01-01", expiryDate: "2028-01-31", mrp: "125.5", receivedQty: "10", freeQty: "", shortQty: "", excessQty: "", damagedQty: "", notes: "" };
const note = { supplierId: "s1", branchId: "", challanNo: "", challanDate: "", notes: "", lines: [line] };
const messages = (v: unknown) => {
  const r = schema.safeParse(v);
  return r.success ? [] : r.error.issues.map((i) => `${i.path.join(".")}: ${i.message}`);
};

describe("goodsReceiptForm", () => {
  it("accepts a plain note", () => expect(schema.safeParse(note).success).toBe(true));

  it("needs a supplier and at least one line", () => {
    expect(messages({ ...note, supplierId: "", lines: [] })).toEqual(["supplierId: Choose a supplier.", "lines: Add at least one medicine to the goods received note."]);
  });

  it("limits lines to the API's maxLines", () => {
    const small = goodsReceiptFormFor({ today: TODAY, maxLines: 1 });
    const r = small.safeParse({ ...note, lines: [line, { ...line, batchNo: "B2" }] });
    expect(r.success).toBe(false);
  });

  it("checks quantity and MRP shape", () => {
    expect(messages({ ...note, lines: [{ ...line, receivedQty: "1.2345" }] })).toContain("lines.0.receivedQty: " + "Enter a quantity of 0 or more and below 100000, with up to 3 decimals.");
    expect(messages({ ...note, lines: [{ ...line, mrp: "0" }] })[0]).toContain("lines.0.mrp");
    expect(messages({ ...note, lines: [{ ...line, mrp: "1000000" }] })[0]).toContain("lines.0.mrp");
  });

  it("needs something to arrive, damaged within received, and not short with excess", () => {
    expect(messages({ ...note, lines: [{ ...line, receivedQty: "0" }] })).toEqual(["lines.0.receivedQty: Enter a received, free or damaged quantity above 0 for this medicine."]);
    expect(messages({ ...note, lines: [{ ...line, damagedQty: "10.001" }] })).toEqual(["lines.0.damagedQty: Damaged quantity can't be more than the quantity received."]);
    expect(messages({ ...note, lines: [{ ...line, shortQty: "1", excessQty: "2" }] })).toEqual(["lines.0.excessQty: A medicine can be short or excess, not both. Clear one of them."]);
    expect(schema.safeParse({ ...note, lines: [{ ...line, freeQty: "2", receivedQty: "", damagedQty: "" }] }).success).toBe(true);
  });

  it("checks the dates", () => {
    expect(messages({ ...note, lines: [{ ...line, expiryDate: "2026-01-01" }] })).toEqual(["lines.0.expiryDate: The expiry date must be after the manufacturing date."]);
    expect(messages({ ...note, lines: [{ ...line, mfgDate: "2026-12-05", expiryDate: "2028-01-01" }] })).toEqual(["lines.0.mfgDate: The manufacturing date can't be after today."]);
    expect(messages({ ...note, lines: [{ ...line, expiryDate: "" }] })).toEqual(["lines.0.expiryDate: Enter the expiry date."]);
    expect(messages({ ...note, challanDate: "2026-12-05" })).toEqual(["challanDate: The challan date can't be after today."]);
    // A past expiry is allowed (it is flagged, not refused).
    expect(schema.safeParse({ ...note, lines: [{ ...line, mfgDate: "", expiryDate: "2020-01-31" }] }).success).toBe(true);
  });

  it("refuses the same medicine, batch and expiry twice (batch case ignored)", () => {
    expect(messages({ ...note, lines: [line, { ...line, batchNo: " b1 " }] })).toEqual(["lines.1.batchNo: This medicine with the same batch and expiry is already on the note. Add its quantities to that line instead."]);
    expect(schema.safeParse({ ...note, lines: [line, { ...line, expiryDate: "2028-02-29" }] }).success).toBe(true);
  });

  it("checks lengths and the branch", () => {
    expect(messages({ ...note, challanNo: "x".repeat(41) })[0]).toContain("challanNo");
    expect(messages({ ...note, notes: "x".repeat(501) })[0]).toContain("notes");
    expect(messages({ ...note, lines: [{ ...line, batchNo: "x".repeat(31) }] })[0]).toContain("batchNo");
    expect(messages({ ...note, lines: [{ ...line, notes: "x".repeat(201) }] })[0]).toContain("notes");
    const two = goodsReceiptFormFor({ today: TODAY, branchRequired: true });
    expect(two.safeParse(note).success).toBe(false);
  });
});

describe("milli", () => {
  it("reads quantities as whole thousandths", () => {
    expect(milli("2.5")).toBe(2500n);
    expect(milli("0.001")).toBe(1n);
    expect(milli("")).toBe(0n);
    expect(milli("abc")).toBe(0n);
  });
});

describe("cancelGoodsReceiptForm", () => {
  it("needs a reason", () => expect(cancelGoodsReceiptForm.safeParse({ reason: "  " }).success).toBe(false));
});
