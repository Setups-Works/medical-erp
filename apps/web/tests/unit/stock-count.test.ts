import { describe, expect, it } from "vitest";
import { countCancelForm, countedQtyField, newCountFormFor } from "@marunthagam/validation";

describe("stock count forms (INV-09)", () => {
  it("a counted quantity is empty or 0 or more with up to 3 decimals", () => {
    expect(countedQtyField.safeParse("").success).toBe(true);
    expect(countedQtyField.safeParse("0").success).toBe(true);
    expect(countedQtyField.safeParse("12.5").success).toBe(true);
    expect(countedQtyField.safeParse("-1").success).toBe(false);
    expect(countedQtyField.safeParse("1.2345").success).toBe(false);
    expect(countedQtyField.safeParse("100000").success).toBe(false);
  });
  it("a count needs a branch, and a cycle count needs medicines within the limit", () => {
    const schema = newCountFormFor(2);
    expect(schema.safeParse({ branchId: "b", scope: "ALL", itemIds: [] }).success).toBe(true);
    expect(schema.safeParse({ branchId: "", scope: "ALL", itemIds: [] }).success).toBe(false);
    expect(schema.safeParse({ branchId: "b", scope: "ITEMS", itemIds: [] }).success).toBe(false);
    expect(schema.safeParse({ branchId: "b", scope: "ITEMS", itemIds: ["a"] }).success).toBe(true);
    expect(schema.safeParse({ branchId: "b", scope: "ITEMS", itemIds: ["a", "b", "c"] }).success).toBe(false);
  });
  it("a cancel reason is 3 to 200 characters", () => {
    expect(countCancelForm.safeParse({ reason: "no" }).success).toBe(false);
    expect(countCancelForm.safeParse({ reason: "Wrong shelf" }).success).toBe(true);
  });
});
