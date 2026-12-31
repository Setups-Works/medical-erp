import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { itemForm, itemMergeForm } from "@marunthagam/validation";
import { compareRows, fieldWords, mergeBlockReason, mergeMismatches, mergeProblem, editItemHref, itemHref, changeLines, formToItemRequest, itemToForm, packText, rangeLabel, scheduleBadge, searchTerm } from "@/features/catalog/utils";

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

  it("sends the category, class and pack unit by id, or by name when new", () => {
    const form = itemToForm({ name: "Dolo", category: { id: "c1", name: "Pain" }, packUnit: { id: "u1", code: "STRIP", name: "Strip" } });
    expect(form).toMatchObject({ categoryId: "c1", therapeuticClassId: "", packUnitId: "u1" });
    expect(formToItemRequest({ ...form, therapeuticClassId: "NEW:Analgesics" }).classification).toEqual({ categoryId: "c1", therapeuticClassName: "Analgesics", packUnitId: "u1" });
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

describe("item merge helpers (CAT-11)", () => {
  const base = { manufacturerId: "m1", manufacturerName: "Demo Remedies Ltd", dosageForm: "Tablet", schedule: "H", scheduleLabel: "Schedule H" };

  it("finds nothing to warn about when manufacturer, dosage form and schedule match (case and spaces ignored)", () => {
    expect(mergeMismatches(base, { ...base, dosageForm: " tablet " })).toEqual([]);
  });

  it("names each differing field in a fixed order", () => {
    expect(mergeMismatches(base, { ...base, manufacturerId: "m2", schedule: "OTC" })).toEqual(["manufacturer", "schedule"]);
    expect(mergeMismatches(base, { ...base, dosageForm: "Capsule" })).toEqual(["dosageForm"]);
  });

  it("an unset schedule only matches an unset one", () => {
    expect(mergeMismatches(base, { ...base, schedule: undefined })).toEqual(["schedule"]);
    expect(mergeMismatches({ ...base, schedule: undefined }, { ...base, schedule: "" })).toEqual([]);
  });

  it("says the fields in words", () => {
    expect(fieldWords(["manufacturer"])).toBe("manufacturer");
    expect(fieldWords(["manufacturer", "schedule"])).toBe("manufacturer and schedule");
    expect(fieldWords(["manufacturer", "dosageForm", "schedule"])).toBe("manufacturer, dosage form and schedule");
  });

  it("builds the comparison rows, marking only the must-match rows that differ", () => {
    const rows = compareRows({ ...base, name: "A" }, { ...base, name: "B", schedule: "OTC", scheduleLabel: "OTC (no prescription)", code: "X1" });
    expect(rows.map((r) => r.key)).toEqual(["name", "code", "printName", "brand", "genericName", "composition", "manufacturer", "dosageForm", "pack", "schedule", "hsnCode", "rxRequired"]);
    expect(rows.filter((r) => r.differs).map((r) => r.key)).toEqual(["schedule"]);
    expect(rows.find((r) => r.key === "code")).toMatchObject({ keep: "—", merge: "X1", mustMatch: false, differs: false });
    expect(rows.find((r) => r.key === "rxRequired")?.keep).toBe("Not set yet");
  });

  it("the Zod form wants two different medicines and the versions seen", () => {
    const id = "0190a1b2-0000-7000-8000-000000000001";
    const other = "0190a1b2-0000-7000-8000-000000000002";
    expect(itemMergeForm.safeParse({ keepId: id, mergeId: other, keepVersion: 0, mergeVersion: 2 }).success).toBe(true);
    expect(itemMergeForm.safeParse({ keepId: id, mergeId: id, keepVersion: 0, mergeVersion: 0 }).success).toBe(false);
    expect(itemMergeForm.safeParse({ keepId: id, mergeId: other, mergeVersion: 0 }).success).toBe(false);
  });

  it("blocks the same or an inactive medicine in the picker", () => {
    expect(mergeBlockReason({ active: true }, "a", "a")).toMatch(/Already chosen/);
    expect(mergeBlockReason({ active: false }, undefined, "b")).toMatch(/Inactive/);
    expect(mergeBlockReason({ active: true }, "a", "b")).toBeUndefined();
  });

  const problem = (status: number, code: string, extra: Record<string, unknown> = {}) => new ApiError(status, { code, status, ...extra });

  it("turns each API answer into words", () => {
    expect(mergeProblem(problem(409, "COMMON_VERSION_CONFLICT"))).toMatchObject({ reload: true, message: expect.stringContaining("Someone changed") });
    expect(mergeProblem(problem(404, "CATALOG_ITEM_NOT_FOUND")).message).toMatch(/doesn’t exist/);
    expect(mergeProblem(problem(422, "CATALOG_ITEM_MERGE_SAME")).message).toMatch(/two different/);
    expect(mergeProblem(problem(422, "CATALOG_ITEM_MERGE_ALREADY_MERGED")).message).toMatch(/already merged/);
    expect(mergeProblem(problem(422, "CATALOG_ITEM_MERGE_INACTIVE")).message).toMatch(/active/);
    expect(mergeProblem(problem(403, "COMMON_PERMISSION_DENIED"))).toMatchObject({ denied: true });
    expect(mergeProblem(problem(500, "HTTP_500")).message).toBe("Couldn’t merge the medicines.");
    expect(mergeProblem(new Error("boom")).message).toBe("Couldn’t merge the medicines.");
  });

  it("puts the mismatch on the differing fields only", () => {
    const p = mergeProblem(problem(422, "CATALOG_ITEM_MERGE_MISMATCH", { detail: "These medicines differ in manufacturer.", errors: [{ field: "manufacturer", code: "MERGE_MISMATCH", message: "Different maker." }, { field: "other", code: "X" }] }));
    expect(p.fields).toEqual({ manufacturer: "Different maker." });
    expect(p.message).toBe("These medicines differ in manufacturer.");
  });
});
