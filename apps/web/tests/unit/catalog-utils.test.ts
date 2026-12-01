import { describe, expect, it } from "vitest";
import { itemForm } from "@meno/validation";
import { editItemHref, itemHref, changeLines, formToItemRequest, itemToForm, packText, rangeLabel, scheduleBadge, searchTerm } from "@/features/catalog/utils";

describe("medicine list utils", () => {
  it("sends a search only once it is 2+ letters, tidied", () => {
    expect(searchTerm("")).toBeUndefined();
    expect(searchTerm(" p ")).toBeUndefined();
    expect(searchTerm("  para   650 ")).toBe("para 650");
  });

  it("shows the pack the way the shelf reads it", () => {
    expect(packText({ packType: "Strip", packQuantity: "15", packLabel: "strip of 15 tablets" })).toBe("Strip of 15");
    expect(packText({ packType: "Bottle" })).toBe("Bottle");
    expect(packText({ packLabel: "bottle of 100 ml syrup" })).toBe("bottle of 100 ml syrup");
    expect(packText({})).toBe("");
  });

  it("flags a medicine whose schedule isn't confirmed yet", () => {
    expect(scheduleBadge({})).toEqual({ label: "Schedule not set", tint: "amber" });
    expect(scheduleBadge({ schedule: "H", scheduleLabel: "Schedule H" })).toEqual({ label: "Schedule H", tint: "violet" });
    expect(scheduleBadge({ schedule: "OTC", scheduleLabel: "OTC (no prescription)" }).tint).toBe("slate");
  });

  it("describes the page in view", () => {
    expect(rangeLabel(0, 50, 0)).toBe("No medicines");
    expect(rangeLabel(1, 50, 120)).toBe("Showing 51–100 of 120");
  });

  it("fills the edit form from a medicine and sends blanks back as not set", () => {
    const form = itemToForm({ id: "i1", name: "Paracip 650", code: "P650", packQuantity: "15", rxRequired: undefined, active: true, version: 3 });
    expect(form).toMatchObject({ name: "Paracip 650", code: "P650", packQuantity: "15", schedule: "", rxRequired: "UNSET", brand: "", active: true });
    expect(itemToForm({ rxRequired: false, active: false }).rxRequired).toBe("NO");

    const body = formToItemRequest({ ...form, name: "  Paracip 650 Tablet ", brand: "  ", schedule: "H", rxRequired: "YES", hsnCode: " 300490 " });
    expect(body).toMatchObject({ name: "Paracip 650 Tablet", code: "P650", schedule: "H", rxRequired: true, hsnCode: "300490", active: true });
    expect(body.brand).toBeUndefined();
    expect(formToItemRequest({ ...form, rxRequired: "UNSET" }).rxRequired).toBeUndefined();
  });

  it("links to the edit page with the id as a query parameter (static export)", () => {
    expect(editItemHref("0190-ab")).toBe("/masters/items/edit/?id=0190-ab");
  });
});

describe("medicine form schema", () => {
  const valid = itemToForm({ name: "Paracip 650", active: true });

  it("accepts a medicine with only a name", () => {
    expect(itemForm.safeParse(valid).success).toBe(true);
  });

  it("mirrors the API's limits", () => {
    const bad = (patch: Partial<typeof valid>) => itemForm.safeParse({ ...valid, ...patch }).success;
    expect(bad({ name: "  " })).toBe(false);
    expect(bad({ code: "A B" })).toBe(false);
    expect(bad({ code: "PCM/650_A-1" })).toBe(true);
    expect(bad({ packQuantity: "0" })).toBe(false);
    expect(bad({ packQuantity: "0.000" })).toBe(false);
    expect(bad({ packQuantity: "1.2345" })).toBe(false);
    expect(bad({ packQuantity: "2.5" })).toBe(true);
    expect(bad({ hsnCode: "12345" })).toBe(false);
    expect(bad({ hsnCode: "30049099" })).toBe(true);
    expect(bad({ brand: "x".repeat(121) })).toBe(false);
  });
});

describe("itemHref / changeLines (Medicine details)", () => {
  it("opens a medicine by query parameter", () => {
    expect(itemHref("0190-ab")).toBe("/masters/items/detail/?id=0190-ab");
  });

  it("words each changed value, with empty and yes/no spelled out", () => {
    expect(changeLines({ schedule: null, active: true, rxRequired: false }, { schedule: "H", active: false, rxRequired: true })).toEqual([
      { field: "Schedule", from: "empty", to: "H" },
      { field: "Status", from: "Active", to: "Inactive" },
      { field: "Prescription required", from: "No", to: "Yes" },
    ]);
  });

  it("shows nothing for a creation without values", () => {
    expect(changeLines(undefined, undefined)).toEqual([]);
  });
});
