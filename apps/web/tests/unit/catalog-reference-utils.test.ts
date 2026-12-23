import { describe, expect, it } from "vitest";
import { blanksFrom, emptyAddForm, formToCreateRequest, mrpHint, newMasterOptions, referenceToForm } from "@/features/catalog/addUtils";

describe("referenceToForm", () => {
  it("maps the reference product to the form's fields", () => {
    expect(
      referenceToForm({ name: "Dolo 650 Tablet", composition: "Paracetamol (650mg)", manufacturer: "Micro Labs Ltd", dosageForm: "Tablet", packType: "Strip", packQuantity: 15, packaging: "strip of 15 tablets" }),
    ).toEqual({
      name: "Dolo 650 Tablet", printName: "Dolo 650 Tablet", brand: "Dolo 650", genericName: "Paracetamol", composition: "Paracetamol (650mg)", manufacturerName: "Micro Labs Ltd", dosageForm: "Tablet", packType: "Strip", packQuantity: "15", packLabel: "strip of 15 tablets", packUnitId: "NEW:Strip",
    });
  });

  it("takes salts without strengths and the brand without the dosage form", () => {
    const r = referenceToForm({ name: "Crocin Pain Relief Tablet", composition: "Caffeine (50mg) + Paracetamol (650mg)", dosageForm: "Tablet" });
    expect(r.genericName).toBe("Caffeine + Paracetamol");
    expect(r.brand).toBe("Crocin Pain Relief");
  });

  it("picks matching masters and marks the missing ones as new", () => {
    const lists = { categories: [{ id: "g1", name: "Pain analgesics" }], therapeuticClasses: [{ id: "c1", name: "Pain Analgesics" }], units: [{ id: "u1", code: "STRIP", name: "Strip" }] };
    const r = referenceToForm({ name: "Dolo", packType: "Strip", therapeuticClass: "PAIN ANALGESICS", primaryUse: ["Pain relief", "Fever"] }, lists);
    expect(r.therapeuticClassId).toBe("c1");
    expect(r.categoryId).toBe("g1");
    expect(r.packUnitId).toBe("u1");
    expect(r.remarks).toBe("Used for: Pain relief, Fever");
    const none = referenceToForm({ name: "Dolo", packType: "Bottle", therapeuticClass: "Unknown class" }, lists);
    expect(none.packUnitId).toBe("NEW:Bottle");
    expect(none.categoryId).toBe("NEW:Unknown class");
    expect(none.therapeuticClassId).toBe("NEW:Unknown class");
  });

  it("sends a new master by name and an existing one by id", () => {
    const body = formToCreateRequest({ ...emptyAddForm, name: "Dolo", categoryId: "NEW:Analgesics", therapeuticClassId: "c1", packUnitId: "NEW:Strip" });
    expect(body).toMatchObject({ categoryName: "Analgesics", therapeuticClassId: "c1", packUnitName: "Strip" });
    expect(body.categoryId).toBeUndefined();
    expect(body.therapeuticClassName).toBeUndefined();
    expect(body.packUnitId).toBeUndefined();
  });

  it("offers each new name once and never an id", () => {
    expect(newMasterOptions("NEW:Strip", "NEW:Strip", "u1", "", undefined)).toEqual([{ value: "NEW:Strip", label: "Strip (new)" }]);
  });

  it("leaves out what the provider doesn't know, so typed values stay", () => {
    expect(referenceToForm({ name: " Crocin ", composition: "", packQuantity: 0 })).toEqual({ name: "Crocin", printName: "Crocin", brand: "Crocin" });
  });

  it("writes a pack size the way a person does", () => {
    expect(referenceToForm({ packQuantity: "15.0000" }).packQuantity).toBe("15");
    expect(referenceToForm({ packQuantity: 7.5 }).packQuantity).toBe("7.5");
  });

  it("never fills barcode, HSN, GST, schedule or Rx", () => {
    const keys = Object.keys(referenceToForm({ name: "x", composition: "y", manufacturer: "z" }));
    for (const k of ["barcodes", "hsnCode", "taxRateId", "schedule", "rxRequired"]) expect(keys).not.toContain(k);
  });
});

describe("blanksFrom", () => {
  it("fills only what is empty on an existing medicine", () => {
    const current = { brand: "Our brand", genericName: " ", composition: "", manufacturerName: "", dosageForm: "", packType: "", packQuantity: "10", packLabel: "", categoryId: "", therapeuticClassId: "c1", packUnitId: "" };
    expect(blanksFrom({ name: "Dolo", brand: "Dolo", genericName: "Paracetamol", packQuantity: "15", categoryId: "NEW:Pain", therapeuticClassId: "c2" }, current)).toEqual({ genericName: "Paracetamol", categoryId: "NEW:Pain" });
  });
});

describe("mrpHint", () => {
  it("shows a positive MRP and nothing else", () => {
    expect(mrpHint(32.28)).toBe("₹32.28");
    expect(mrpHint(0)).toBeNull();
    expect(mrpHint(undefined)).toBeNull();
  });
});
