import { describe, expect, it } from "vitest";
import type { Category } from "@marunthagam/api-client";
import { categoryForm, storageConditionForm } from "@marunthagam/validation";
import { emptyStorageForm, formToStorageRequest, groupTree, storageToForm, temperatureText } from "@/features/catalog/utils";

const g = (id: string, name: string, kind = "CATEGORY", parentId?: string, active = true): Category => ({ id, kind, name, parentId, active, version: 0 });

describe("category tree", () => {
  const rows = [g("a", "Tablets"), g("a1", "Coated", "CATEGORY", "a"), g("a2", "Old", "CATEGORY", "a", false), g("b", "Syrups", "CATEGORY", undefined, false), g("t", "Antibiotics", "THERAPEUTIC_CLASS")];

  it("groups sub-groups under their parent, one kind at a time, hiding inactive ones by default", () => {
    const tree = groupTree(rows, "CATEGORY", "ACTIVE");
    expect(tree.map((n) => n.group.name)).toEqual(["Tablets"]);
    expect(tree[0]!.children.map((c) => c.name)).toEqual(["Coated"]);
    expect(groupTree(rows, "THERAPEUTIC_CLASS", "ACTIVE").map((n) => n.group.name)).toEqual(["Antibiotics"]);
  });

  it("shows inactive groups when asked", () => {
    const tree = groupTree(rows, "CATEGORY", "ALL");
    expect(tree.map((n) => n.group.name)).toEqual(["Tablets", "Syrups"]);
    expect(tree[0]!.children.map((c) => c.name)).toEqual(["Coated", "Old"]);
  });
});

describe("storage condition helpers", () => {
  it("says the temperature range in words", () => {
    expect(temperatureText(2, 8)).toBe("2–8 °C");
    expect(temperatureText(undefined, 25)).toBe("up to 25 °C");
    expect(temperatureText(2, undefined)).toBe("from 2 °C");
    expect(temperatureText()).toBe("");
  });

  it("sends blank temperatures as not set and numbers as numbers", () => {
    expect(formToStorageRequest({ ...emptyStorageForm, name: " Cold ", maxTempC: "8", coldChain: true })).toEqual({ name: "Cold", minTempC: undefined, maxTempC: 8, coldChain: true, active: true });
    expect(storageToForm({ name: "Cold", minTempC: 2, maxTempC: 8, coldChain: true, active: false, version: 0 })).toEqual({ name: "Cold", minTempC: "2", maxTempC: "8", coldChain: true, active: false });
  });
});

describe("category and storage forms (same rules as the API)", () => {
  it("needs a name of 1–100 characters", () => {
    expect(categoryForm.safeParse({ name: "  ", maxDiscountPct: "" }).success).toBe(false);
    expect(categoryForm.safeParse({ name: "x".repeat(101), maxDiscountPct: "" }).success).toBe(false);
    expect(categoryForm.safeParse({ name: "Tablets", maxDiscountPct: "" }).success).toBe(true);
  });

  it("accepts an optional maximum discount only from 0 to 100 with up to 2 decimals", () => {
    expect(categoryForm.safeParse({ name: "Tablets", maxDiscountPct: "12.5" }).success).toBe(true);
    expect(categoryForm.safeParse({ name: "Tablets", maxDiscountPct: "100.01" }).success).toBe(false);
    expect(categoryForm.safeParse({ name: "Tablets", maxDiscountPct: "1.234" }).success).toBe(false);
  });

  it("checks temperatures: a number with one decimal from -100 to 100, lowest not above highest", () => {
    const ok = { ...emptyStorageForm, name: "Cold" };
    expect(storageConditionForm.safeParse({ ...ok, minTempC: "2", maxTempC: "8" }).success).toBe(true);
    expect(storageConditionForm.safeParse({ ...ok, minTempC: "-20.5" }).success).toBe(true);
    expect(storageConditionForm.safeParse({ ...ok, maxTempC: "2.55" }).success).toBe(false);
    expect(storageConditionForm.safeParse({ ...ok, maxTempC: "150" }).success).toBe(false);
    const range = storageConditionForm.safeParse({ ...ok, minTempC: "9", maxTempC: "3" });
    expect(range.success).toBe(false);
    expect(range.error?.issues[0]?.message).toBe("The lowest temperature can't be above the highest.");
  });
});
