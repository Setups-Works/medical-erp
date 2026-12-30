import { describe, expect, it } from "vitest";
import { BULK_ITEM_FIELDS, bulkUpdateForm, discontinueForm, itemForm, itemMergeForm, unitForm } from "../src/catalog";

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

describe("bulkUpdateForm", () => {
  it("needs at least one field and says so on the changes", () => {
    const r = bulkUpdateForm.safeParse({ filter: {}, changes: {} });
    expect(r.success).toBe(false);
    expect(r.error?.issues[0]?.message).toBe("Choose at least one field to change.");
    expect(r.error?.issues[0]?.path).toEqual(["changes"]);
  });

  it("accepts one to three allowed fields, trims, and keeps a blank as 'clear'", () => {
    const r = bulkUpdateForm.parse({ filter: { dosageForm: "Tablet" }, changes: { hsnCode: " 300490 ", brand: "", dosageForm: " Syrup " } });
    expect(r.changes).toEqual({ hsnCode: "300490", brand: "", dosageForm: "Syrup" });
    expect(bulkUpdateForm.safeParse({ filter: {}, changes: { brand: "Acme" } }).success).toBe(true);
    expect(BULK_ITEM_FIELDS).toEqual(["hsnCode", "brand", "dosageForm", "category", "maxDiscountPct"]);
  });

  it("refuses regulatory fields and anything else outside the allow-list", () => {
    for (const key of ["schedule", "rxRequired", "manufacturerName", "name", "code", "active"]) {
      const r = bulkUpdateForm.safeParse({ filter: {}, changes: { brand: "Acme", [key]: "x" } });
      expect(r.success, key).toBe(false);
    }
  });

  it("uses the Edit medicine form's value rules and messages", () => {
    for (const bad of ["123", "12345", "3004909", "30A4"]) {
      const r = bulkUpdateForm.safeParse({ filter: {}, changes: { hsnCode: bad } });
      expect(r.success, bad).toBe(false);
      expect(r.error?.issues[0]?.message).toBe("HSN codes have 4, 6 or 8 digits.");
      expect(itemForm.shape.hsnCode.safeParse(bad).success).toBe(false);
    }
    for (const ok of ["3004", "300490", "30049099"]) {
      expect(bulkUpdateForm.safeParse({ filter: {}, changes: { hsnCode: ok } }).success, ok).toBe(true);
    }
    expect(bulkUpdateForm.safeParse({ filter: {}, changes: { brand: "x".repeat(120) } }).success).toBe(true);
    const long = bulkUpdateForm.safeParse({ filter: {}, changes: { brand: "x".repeat(121) } });
    expect(long.error?.issues[0]?.message).toBe("Use up to 120 characters.");
    expect(bulkUpdateForm.safeParse({ filter: {}, changes: { dosageForm: "y".repeat(61) } }).success).toBe(false);
    expect(bulkUpdateForm.safeParse({ filter: {}, changes: { dosageForm: "Bad\u0007form" } }).success).toBe(false);
  });

  it("checks the filter like the Medicine list: a search needs 2 letters", () => {
    expect(bulkUpdateForm.safeParse({ filter: { q: "a" }, changes: { brand: "Acme" } }).success).toBe(false);
    expect(bulkUpdateForm.safeParse({ filter: { q: "pa", status: "ALL" }, changes: { brand: "Acme" } }).success).toBe(true);
    expect(bulkUpdateForm.safeParse({ filter: { status: "DELETED" }, changes: { brand: "Acme" } }).success).toBe(false);
  });
});

describe("discontinueForm", () => {
  const pad = (n: number) => String(n).padStart(2, "0");
  const ymd = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
  const today = ymd(new Date());
  const ok = { discontinuedAt: "2026-01-15", reason: "Maker stopped making it", replacementItemId: "" };

  it("accepts a past date, today and no replacement", () => {
    expect(discontinueForm.safeParse(ok).success).toBe(true);
    expect(discontinueForm.safeParse({ ...ok, discontinuedAt: today }).success).toBe(true);
  });

  it("needs a date and refuses a future one", () => {
    const missing = discontinueForm.safeParse({ ...ok, discontinuedAt: "" });
    expect(missing.success).toBe(false);
    expect(missing.error?.issues[0]?.message).toBe("Choose the date it was discontinued.");
    const future = discontinueForm.safeParse({ ...ok, discontinuedAt: ymd(new Date(Date.now() + 3 * 86400000)) });
    expect(future.success).toBe(false);
    expect(future.error?.issues[0]?.message).toBe("The date can't be in the future.");
  });

  it("refuses a date that is not yyyy-MM-dd", () => {
    expect(discontinueForm.safeParse({ ...ok, discontinuedAt: "03/12/2026" }).success).toBe(false);
  });

  it("trims the reason and keeps it between 3 and 200 characters", () => {
    expect(discontinueForm.parse({ ...ok, reason: "  abc  " }).reason).toBe("abc");
    expect(discontinueForm.safeParse({ ...ok, reason: "x".repeat(200) }).success).toBe(true);
    for (const bad of ["ab", "   ", "", "x".repeat(201)]) {
      const r = discontinueForm.safeParse({ ...ok, reason: bad });
      expect(r.success).toBe(false);
      expect(r.error?.issues[0]?.message).toBe("Give a reason of 3 to 200 characters.");
    }
  });

  it("takes a replacement id or nothing", () => {
    expect(discontinueForm.safeParse({ ...ok, replacementItemId: "0198a5c2-7b1e-7c3a-9d41-5e6f7a8b9c0d" }).success).toBe(true);
    const r = discontinueForm.safeParse({ ...ok, replacementItemId: "not-an-id" });
    expect(r.success).toBe(false);
    expect(r.error?.issues[0]?.message).toBe("Choose a replacement from your medicines.");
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
