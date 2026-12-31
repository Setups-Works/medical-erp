import { describe, expect, it } from "vitest";
import { unitForm } from "@marunthagam/validation";
import { MIN_SEARCH, emptyUnitForm, formToNewUnitRequest, formToUnitUpdateRequest, searchTerm, unitDecimalText, unitToForm } from "@/features/catalog/utils";

const parse = (patch: Partial<typeof emptyUnitForm>) => unitForm.safeParse({ ...emptyUnitForm, code: "STRIP", name: "Strip", ...patch });

describe("unit master helpers", () => {
  it("reuses the shared search rule", () => {
    expect(searchTerm("s")).toBeUndefined();
    expect(searchTerm("  str  ip ")).toBe("str ip");
    expect(MIN_SEARCH).toBe(2);
  });

  it("names how quantities are counted", () => {
    expect(unitDecimalText({ allowsDecimal: false })).toBe("Whole numbers only");
    expect(unitDecimalText({ allowsDecimal: true })).toBe("Allows decimals");
  });

  it("maps form and request both ways", () => {
    expect(formToNewUnitRequest({ code: " strip ", name: " Strip ", allowsDecimal: false })).toEqual({ code: "STRIP", name: "Strip", allowsDecimal: false });
    expect(formToUnitUpdateRequest({ code: "ML", name: "Millilitre", allowsDecimal: true, active: false })).toEqual({ code: "ML", name: "Millilitre", allowsDecimal: true, active: false });
    expect(unitToForm({ code: "ML", name: "Millilitre", allowsDecimal: true, active: false, version: 1 })).toEqual({ code: "ML", name: "Millilitre", allowsDecimal: true, active: false });
  });
});

describe("unit form (same rules as the API)", () => {
  it("upper-cases and trims the code, and limits it to 10 letters or digits", () => {
    const ok = parse({ code: " strip " });
    expect(ok.success && ok.data.code).toBe("STRIP");
    expect(parse({ code: "" }).success).toBe(false);
    expect(parse({ code: "TOO-LONG-CODE" }).success).toBe(false);
    expect(parse({ code: "ABCDEFGHIJK" }).success).toBe(false);
  });

  it("needs a name of up to 200 characters", () => {
    expect(parse({ name: "  " }).success).toBe(false);
    expect(parse({ name: "x".repeat(201) }).success).toBe(false);
  });
});
