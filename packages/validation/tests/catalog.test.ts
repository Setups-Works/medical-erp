import { describe, expect, it } from "vitest";
import { itemMergeForm, unitForm } from "../src/catalog";

const base = { code: "TAB", name: "Tablet", allowsDecimal: false, active: true };

describe("unitForm", () => {
  it("trims and upper-cases the code and trims the name", () => {
    const r = unitForm.parse({ ...base, code: " tab1 ", name: "  Tablet " });
    expect(r.code).toBe("TAB1");
    expect(r.name).toBe("Tablet");
  });

  it("accepts a 10-character code and refuses 11 or other characters", () => {
    expect(unitForm.safeParse({ ...base, code: "ABCDEFGHIJ" }).success).toBe(true);
    expect(unitForm.safeParse({ ...base, code: "ABCDEFGHIJK" }).success).toBe(false);
    const r = unitForm.safeParse({ ...base, code: "T-B" });
    expect(r.success).toBe(false);
    expect(r.error?.issues[0]?.message).toBe("Use 1 to 10 letters or digits.");
  });

  it("needs a code and a name, reporting both at once", () => {
    const r = unitForm.safeParse({ ...base, code: "  ", name: " " });
    expect(r.success).toBe(false);
    expect(r.error?.issues.map((i) => i.path[0])).toEqual(expect.arrayContaining(["code", "name"]));
    expect(r.error?.issues.find((i) => i.path[0] === "code")?.message).toBe("Enter a code.");
  });

  it("limits the name to 200 characters without control characters", () => {
    expect(unitForm.safeParse({ ...base, name: "x".repeat(200) }).success).toBe(true);
    expect(unitForm.safeParse({ ...base, name: "x".repeat(201) }).success).toBe(false);
    expect(unitForm.safeParse({ ...base, name: "Bad\u0007name" }).success).toBe(false);
  });

  it("needs the decimal and active flags as booleans", () => {
    expect(unitForm.safeParse({ ...base, allowsDecimal: "yes" }).success).toBe(false);
    expect(unitForm.parse({ ...base, allowsDecimal: true }).allowsDecimal).toBe(true);
  });
});

describe("itemMergeForm", () => {
  const keepId = "0190b3a4-7c1e-7a2b-8d3f-4e5a6b7c8d9e";
  const mergeId = "0190b3a4-7c1e-7a2b-8d3f-4e5a6b7c8d9f";
  const ok = { keepId, mergeId, keepVersion: 0, mergeVersion: 3 };

  it("accepts two different ids with versions from zero up", () => {
    expect(itemMergeForm.safeParse(ok).success).toBe(true);
  });

  it("asks for both medicines", () => {
    const r = itemMergeForm.safeParse({ ...ok, keepId: "", mergeId: "not-an-id" });
    expect(r.success).toBe(false);
    const messages = r.success ? [] : r.error.issues.map((i) => i.message);
    expect(messages).toContain("Choose the medicine to keep.");
    expect(messages).toContain("Choose the medicine to merge.");
  });

  it("refuses the same medicine twice, like the API (CATALOG_ITEM_MERGE_SAME)", () => {
    const r = itemMergeForm.safeParse({ ...ok, mergeId: keepId });
    expect(r.success).toBe(false);
    expect(r.success ? "" : r.error.issues[0]?.message).toBe("Pick two different medicines to merge.");
  });

  it("refuses a negative, fractional or missing version", () => {
    expect(itemMergeForm.safeParse({ ...ok, keepVersion: -1 }).success).toBe(false);
    expect(itemMergeForm.safeParse({ ...ok, mergeVersion: 1.5 }).success).toBe(false);
    expect(itemMergeForm.safeParse({ ...ok, keepVersion: undefined }).success).toBe(false);
  });
});
