import { describe, expect, it } from "vitest";
import { brandForm } from "@marunthagam/validation";
import { brandCompanies, brandToForm, emptyBrandForm, formToBrandUpdate, formToNewBrand } from "@/features/catalog/utils";

describe("brand master helpers", () => {
  it("says who makes and who sells a brand", () => {
    expect(brandCompanies({ manufacturerName: "Alpha", marketerName: "Beta" })).toBe("Made by Alpha · Sold by Beta");
    expect(brandCompanies({ manufacturerName: "Alpha", marketerName: "Alpha" })).toBe("Made and sold by Alpha");
    expect(brandCompanies({ manufacturerName: "Alpha" })).toBe("Made by Alpha");
    expect(brandCompanies({ marketerName: "Beta" })).toBe("Sold by Beta");
    expect(brandCompanies({})).toBe("");
  });

  it("sends no company as left out, and the whole set on update", () => {
    expect(formToNewBrand({ ...emptyBrandForm, name: " Dolo 650 " })).toEqual({ name: "Dolo 650", manufacturerId: undefined, marketerId: undefined });
    expect(formToBrandUpdate({ name: "Dolo", manufacturerId: "m1", marketerId: "", active: false })).toEqual({ name: "Dolo", manufacturerId: "m1", marketerId: undefined, active: false });
    expect(brandToForm({ name: "Dolo", manufacturerId: "m1", active: true, version: 0 })).toEqual({ name: "Dolo", manufacturerId: "m1", marketerId: "", active: true });
  });

  it("needs a brand name of 1–120 characters (same as the API)", () => {
    expect(brandForm.safeParse({ ...emptyBrandForm, name: "  " }).success).toBe(false);
    expect(brandForm.safeParse({ ...emptyBrandForm, name: "x".repeat(121) }).success).toBe(false);
    expect(brandForm.safeParse({ ...emptyBrandForm, name: "Dolo 650" }).success).toBe(true);
  });
});
