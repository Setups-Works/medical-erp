import { describe, expect, it } from "vitest";
import { HELD_DEFAULT_MAX_LINES, heldBillFilterSchema, holdBillFormFor } from "../src/heldBill";

const messages = (s: { safeParse: (v: unknown) => { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } } }, v: unknown) => {
  const r = s.safeParse(v);
  return r.success ? [] : (r.error?.issues ?? []).map((i) => `${i.path.join(".")}: ${i.message}`);
};

describe("heldBillFilter", () => {
  it("accepts an empty search and a search of two letters", () => {
    expect(heldBillFilterSchema.safeParse({ q: "", status: "HELD", mine: false }).success).toBe(true);
    expect(heldBillFilterSchema.safeParse({ q: " am ", status: "ALL", mine: true }).success).toBe(true);
  });

  it("refuses one letter, a long search and an unknown status", () => {
    expect(messages(heldBillFilterSchema, { q: "a", status: "HELD", mine: false })).toEqual(["q: Type at least 2 letters to search."]);
    expect(messages(heldBillFilterSchema, { q: "x".repeat(101), status: "HELD", mine: false })[0]).toContain("q:");
    expect(heldBillFilterSchema.safeParse({ q: "", status: "RESUMED", mine: false }).success).toBe(false);
  });
});

describe("holdBillForm", () => {
  const line = { itemId: "i1", batchId: "", qty: "10", freeQty: "", mrp: "", rate: "", discountPct: "" };
  const bill = { branchId: "", label: "", partyId: "", customerName: "", notes: "", lines: [line] };
  const schema = holdBillFormFor();

  it("accepts a plain bill and one with every optional number", () => {
    expect(schema.safeParse(bill).success).toBe(true);
    const full = { ...line, batchId: "b1", qty: "99999.9999", freeQty: "0", mrp: "12.5", rate: "11.25", discountPct: "100" };
    expect(schema.safeParse({ ...bill, label: "Counter 2 / lady in red", notes: "n", lines: [full] }).success).toBe(true);
  });

  it("needs at least one line and at most the API's limit", () => {
    expect(messages(schema, { ...bill, lines: [] })).toEqual(["lines: Add at least one medicine to the bill."]);
    expect(holdBillFormFor({ maxLines: 1 }).safeParse({ ...bill, lines: [line, line] }).success).toBe(false);
    expect(schema.safeParse({ ...bill, lines: Array.from({ length: HELD_DEFAULT_MAX_LINES }, () => line) }).success).toBe(true);
    expect(schema.safeParse({ ...bill, lines: Array.from({ length: HELD_DEFAULT_MAX_LINES + 1 }, () => line) }).success).toBe(false);
  });

  it("checks quantity above 0 and below 100000 with 4 decimals", () => {
    for (const qty of ["0", "0.0000", "100000", "1.00001", "-1", "abc", ""]) {
      expect(messages(schema, { ...bill, lines: [{ ...line, qty }] })[0], qty).toContain("lines.0.qty");
    }
    expect(schema.safeParse({ ...bill, lines: [{ ...line, qty: "0.0001" }] }).success).toBe(true);
  });

  it("checks free quantity, MRP, rate and discount ranges", () => {
    expect(messages(schema, { ...bill, lines: [{ ...line, freeQty: "-1" }] })[0]).toContain("lines.0.freeQty");
    expect(messages(schema, { ...bill, lines: [{ ...line, mrp: "10000000" }] })[0]).toContain("lines.0.mrp");
    expect(messages(schema, { ...bill, lines: [{ ...line, rate: "-5" }] })[0]).toContain("lines.0.rate");
    expect(messages(schema, { ...bill, lines: [{ ...line, discountPct: "100.5" }] })[0]).toContain("lines.0.discountPct");
    expect(schema.safeParse({ ...bill, lines: [{ ...line, discountPct: "0" }] }).success).toBe(true);
  });

  it("limits the label, notes and customer name and refuses control characters", () => {
    expect(messages(schema, { ...bill, label: "x".repeat(61) })[0]).toContain("label");
    expect(schema.safeParse({ ...bill, label: "x".repeat(60), notes: "n".repeat(200) }).success).toBe(true);
    expect(messages(schema, { ...bill, notes: "n".repeat(201) })[0]).toContain("notes");
    expect(messages(schema, { ...bill, customerName: "c".repeat(201) })[0]).toContain("customerName");
    expect(messages(schema, { ...bill, label: "a\tb" })).toEqual(["label: Remove special characters."]);
  });
});
