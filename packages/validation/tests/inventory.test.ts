import { describe, expect, it } from "vitest";
import { ADJUSTMENT_QTY_MESSAGE, RACK_CODE_MESSAGE, adjustmentForm, approveForm, isZeroQty, newRackForm, rackForm, rejectForm } from "../src/inventory";

const rack = { branchId: "b1", code: "a-1", name: "Front shelf", note: "", active: true };

describe("rackForm", () => {
  it("upper-cases and trims the code", () => {
    const r = rackForm.parse({ ...rack, code: "  a-1/b " });
    expect(r.code).toBe("A-1/B");
  });
  it("refuses a bad code with the API's words", () => {
    for (const code of ["", "A B", "A_1", "X".repeat(21)]) {
      const r = rackForm.safeParse({ ...rack, code });
      expect(r.success, code).toBe(false);
    }
    const r = rackForm.safeParse({ ...rack, code: "A_1" });
    if (!r.success) expect(r.error.issues[0]?.message).toBe(RACK_CODE_MESSAGE);
  });
  it("limits name 1-80 and note 0-200", () => {
    expect(rackForm.safeParse({ ...rack, name: " " }).success).toBe(false);
    expect(rackForm.safeParse({ ...rack, name: "n".repeat(81) }).success).toBe(false);
    expect(rackForm.safeParse({ ...rack, note: "n".repeat(200) }).success).toBe(true);
    expect(rackForm.safeParse({ ...rack, note: "n".repeat(201) }).success).toBe(false);
  });
  it("a new rack needs a branch", () => {
    expect(newRackForm.safeParse({ ...rack, branchId: "" }).success).toBe(false);
    expect(newRackForm.safeParse(rack).success).toBe(true);
  });
});

const line = { batchId: "x1", qtyChange: "-3" };
const adj = { reasonCode: "DAMAGE", note: "Broken in transit", lines: [line] };

describe("adjustmentForm", () => {
  it("takes signed decimals", () => {
    for (const q of ["-3", "12.5", "-0.0001", "+1".slice(1)]) expect(adjustmentForm.safeParse({ ...adj, lines: [{ ...line, qtyChange: q }] }).success, q).toBe(true);
  });
  it("refuses text, too many decimals and zero", () => {
    for (const q of ["", "abc", "1.23456", "1,5", "+2", "0", "-0.0000"]) expect(adjustmentForm.safeParse({ ...adj, lines: [{ ...line, qtyChange: q }] }).success, q).toBe(false);
    const r = adjustmentForm.safeParse({ ...adj, lines: [{ ...line, qtyChange: "x" }] });
    if (!r.success) expect(r.error.issues[0]?.message).toBe(ADJUSTMENT_QTY_MESSAGE);
    expect(isZeroQty("0.00")).toBe(true);
    expect(isZeroQty("x")).toBe(false);
  });
  it("needs a reason, a 3-200 character note and 1-100 lines", () => {
    expect(adjustmentForm.safeParse({ ...adj, reasonCode: "" }).success).toBe(false);
    expect(adjustmentForm.safeParse({ ...adj, note: "ab" }).success).toBe(false);
    expect(adjustmentForm.safeParse({ ...adj, note: "a  b" }).success).toBe(true); // 3 after collapsing: "a b"
    expect(adjustmentForm.safeParse({ ...adj, note: "n".repeat(201) }).success).toBe(false);
    expect(adjustmentForm.safeParse({ ...adj, lines: [] }).success).toBe(false);
    const many = Array.from({ length: 101 }, (_, i) => ({ batchId: `b${i}`, qtyChange: "1" }));
    expect(adjustmentForm.safeParse({ ...adj, lines: many }).success).toBe(false);
    expect(adjustmentForm.safeParse({ ...adj, lines: many.slice(0, 100) }).success).toBe(true);
  });
  it("refuses the same batch twice", () => {
    const r = adjustmentForm.safeParse({ ...adj, lines: [line, { ...line, qtyChange: "-1" }] });
    expect(r.success).toBe(false);
  });
});

describe("decision notes", () => {
  it("reject needs 3-200 characters, approve's is optional", () => {
    expect(rejectForm.safeParse({ decisionNote: "" }).success).toBe(false);
    expect(rejectForm.safeParse({ decisionNote: "No" }).success).toBe(false);
    expect(rejectForm.safeParse({ decisionNote: "Count again" }).success).toBe(true);
    expect(approveForm.safeParse({ decisionNote: "" }).success).toBe(true);
    expect(approveForm.safeParse({ decisionNote: "ok" }).success).toBe(false);
  });
});
