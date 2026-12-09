import { describe, expect, it } from "vitest";
import { batchStatusSchema, ADJUSTMENT_QTY_MESSAGE, RACK_CODE_MESSAGE, adjustmentForm, approveForm, isZeroQty, newRackForm, rackForm, rejectForm } from "../src/inventory";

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

import { REORDER_MAX_BELOW_MIN_MESSAGE, REORDER_QTY_MESSAGE, REORDER_QTY_POSITIVE_MESSAGE, VALUATION_DATE_MESSAGE, reorderLevelForm, valuationFilter } from "../src/inventory";

const level = { itemId: "i1", branchId: "b1", minQty: "10", maxQty: "", reorderQty: "" };
const messages = (v: unknown) => {
  const r = reorderLevelForm.safeParse(v);
  return r.success ? [] : r.error.issues.map((i) => `${i.path.join(".")}:${i.message}`);
};

describe("reorderLevelForm", () => {
  it("takes a minimum alone and trims the boxes", () => {
    const r = reorderLevelForm.parse({ ...level, minQty: " 0 " });
    expect(r.minQty).toBe("0");
    expect(r.maxQty).toBe("");
  });
  it("needs the medicine, the branch and a minimum", () => {
    expect(messages({ ...level, itemId: "" })).toEqual(["itemId:Choose the medicine."]);
    expect(messages({ ...level, branchId: "" })).toEqual(["branchId:Choose the branch."]);
    expect(messages({ ...level, minQty: "" })).toEqual([`minQty:${REORDER_QTY_MESSAGE}`]);
  });
  it("refuses signs, letters and more than 4 decimals, with the API's words", () => {
    for (const minQty of ["-1", "abc", "1.23456", "1e3", "1,5"]) expect(messages({ ...level, minQty }), minQty).toEqual([`minQty:${REORDER_QTY_MESSAGE}`]);
    expect(messages({ ...level, maxQty: "x" })).toEqual([`maxQty:${REORDER_QTY_MESSAGE}`]);
  });
  it("the maximum may equal the minimum but not be below it (exact, no float)", () => {
    expect(messages({ ...level, minQty: "0.3", maxQty: "0.3000" })).toEqual([]);
    expect(messages({ ...level, minQty: "0.1000", maxQty: "0.0999" })).toEqual([`maxQty:${REORDER_MAX_BELOW_MIN_MESSAGE}`]);
    expect(messages({ ...level, minQty: "10", maxQty: "9" })).toEqual([`maxQty:${REORDER_MAX_BELOW_MIN_MESSAGE}`]);
  });
  it("the reorder quantity, when given, is more than zero", () => {
    expect(messages({ ...level, reorderQty: "0" })).toEqual([`reorderQty:${REORDER_QTY_POSITIVE_MESSAGE}`]);
    expect(messages({ ...level, reorderQty: "0.0000" })).toEqual([`reorderQty:${REORDER_QTY_POSITIVE_MESSAGE}`]);
    expect(messages({ ...level, reorderQty: "0.0001" })).toEqual([]);
  });
});

describe("valuationFilter", () => {
  const filter = valuationFilter("2026-12-05");
  it("accepts today and earlier days", () => {
    expect(filter.safeParse({ asOn: "2026-12-05" }).success).toBe(true);
    expect(filter.safeParse({ asOn: "2026-04-01" }).success).toBe(true);
  });
  it("refuses a future day with the API's words, and a blank or malformed date", () => {
    const r = filter.safeParse({ asOn: "2026-12-06" });
    expect(r.success ? "" : r.error.issues[0]?.message).toBe(VALUATION_DATE_MESSAGE);
    expect(filter.safeParse({ asOn: "" }).success).toBe(false);
    expect(filter.safeParse({ asOn: "05/12/2026" }).success).toBe(false);
  });
});

import { MOVEMENT_DATE_MESSAGE, MOVEMENT_FUTURE_MESSAGE, MOVEMENT_RANGE_MESSAGE, MOVEMENT_SEARCH_MESSAGE, movementFilter } from "../src/inventory";

describe("movementFilter", () => {
  const filter = movementFilter("2026-12-05");
  const issues = (v: unknown) => {
    const r = filter.safeParse(v);
    return r.success ? [] : r.error.issues.map((i) => `${i.path.join(".")}:${i.message}`);
  };
  it("takes blank dates (the server's default period) and a blank search", () => {
    expect(issues({ from: "", to: "", q: "" })).toEqual([]);
    expect(issues({ from: " ", to: "", q: "  " })).toEqual([]);
  });
  it("accepts a period of one day, today as the last day, and one end alone", () => {
    expect(issues({ from: "2026-12-05", to: "2026-12-05", q: "" })).toEqual([]);
    expect(issues({ from: "2026-11-06", to: "2026-12-05", q: "" })).toEqual([]);
    expect(issues({ from: "2026-11-06", to: "", q: "" })).toEqual([]);
    expect(issues({ from: "", to: "2026-11-06", q: "" })).toEqual([]);
  });
  it("refuses from after to, with the API's words", () => {
    expect(issues({ from: "2026-12-05", to: "2026-12-04", q: "" })).toEqual([`from:${MOVEMENT_RANGE_MESSAGE}`]);
  });
  it("refuses a future day on either end", () => {
    expect(issues({ from: "", to: "2026-12-06", q: "" })).toEqual([`to:${MOVEMENT_FUTURE_MESSAGE}`]);
    expect(issues({ from: "2026-12-06", to: "", q: "" })).toEqual([`from:${MOVEMENT_FUTURE_MESSAGE}`]);
  });
  it("refuses a malformed date", () => {
    expect(issues({ from: "05/12/2026", to: "", q: "" })).toEqual([`from:${MOVEMENT_DATE_MESSAGE}`]);
    expect(issues({ from: "", to: "2026-12-5", q: "" })).toEqual([`to:${MOVEMENT_DATE_MESSAGE}`]);
  });
  it("a search is blank or 2 letters or more", () => {
    expect(issues({ from: "", to: "", q: "a" })).toEqual([`q:${MOVEMENT_SEARCH_MESSAGE}`]);
    expect(issues({ from: "", to: "", q: "am" })).toEqual([]);
  });
});

describe("batchStatusSchema", () => {
  it("tidies the reason", () => {
    expect(batchStatusSchema.parse({ status: "BLOCKED", reason: "  Seal   broken " }).reason).toBe("Seal broken");
  });
  it("needs a known status and a reason of 3 to 200 characters", () => {
    expect(batchStatusSchema.safeParse({ status: "BLOCKED", reason: " a " }).success).toBe(false);
    expect(batchStatusSchema.safeParse({ status: "RECALLED", reason: "x".repeat(201) }).success).toBe(false);
    expect(batchStatusSchema.safeParse({ status: "GONE", reason: "Seal broken" }).success).toBe(false);
    expect(batchStatusSchema.safeParse({ status: "ACTIVE", reason: "x".repeat(200) }).success).toBe(true);
  });
});
