import { describe, expect, it } from "vitest";
import { endDateForm, hsnRateForm, parseHsnList, rateChangeForm, taxRateForm } from "../src/taxation";

// Placeholder numbers only: these tests check the shape rules, not any statutory rate.
const rate = { rate: "7.5", cess: "", validFrom: "2026-01-01" };
const mapping = { hsn: "3004", taxRateId: "r1", validFrom: "2026-01-01" };
const percentMessage = "Enter a percentage from 0 to 100 with up to 2 decimals.";

describe("taxRateForm", () => {
  it("takes 0 to 100 with up to 2 decimals", () => {
    for (const v of ["0", "0.0", "7", "7.5", "7.55", "99.99", "100", "100.00"]) {
      expect(taxRateForm.safeParse({ ...rate, rate: v }).success, v).toBe(true);
    }
  });

  it("rejects out of range, 3 decimals, negatives and text, with the API's message", () => {
    for (const v of ["", "-1", "100.01", "101", "7.555", "7.", ".5", "abc", "1e1", "7,5"]) {
      const r = taxRateForm.safeParse({ ...rate, rate: v });
      expect(r.success, v).toBe(false);
      expect(r.error?.issues[0]?.message).toBe(percentMessage);
    }
  });

  it("trims, and an empty cess means 0", () => {
    const r = taxRateForm.parse({ ...rate, rate: " 7.5 " });
    expect(r.rate).toBe("7.5");
    expect(r.cess).toBe("0");
    expect(taxRateForm.parse({ ...rate, cess: "1.25" }).cess).toBe("1.25");
  });

  it("applies the same limits to cess", () => {
    const r = taxRateForm.safeParse({ ...rate, cess: "100.01" });
    expect(r.error?.issues[0]).toMatchObject({ path: ["cess"], message: percentMessage });
  });

  it("needs a start date; the end date is optional but not before the start", () => {
    expect(taxRateForm.safeParse({ ...rate, validFrom: "" }).success).toBe(false);
    expect(taxRateForm.safeParse({ ...rate, validTo: "" }).success).toBe(true);
    expect(taxRateForm.parse({ ...rate, validTo: "" }).validTo).toBeUndefined();
    expect(taxRateForm.safeParse({ ...rate, validTo: "2026-01-01" }).success).toBe(true);
    const r = taxRateForm.safeParse({ ...rate, validTo: "2025-12-31" });
    expect(r.error?.issues).toContainEqual(expect.objectContaining({ path: ["validTo"], message: "The end date can't be before the start date." }));
  });
});

describe("hsnRateForm", () => {
  it("takes 4, 6 or 8 digits", () => {
    for (const hsn of ["3004", "300490", "30049099", " 3004 "]) {
      expect(hsnRateForm.safeParse({ ...mapping, hsn }).success, hsn).toBe(true);
    }
  });

  it("rejects other lengths and non-digits", () => {
    for (const hsn of ["", "300", "30049", "3004909", "300490999", "30A4", "3004.9"]) {
      const r = hsnRateForm.safeParse({ ...mapping, hsn });
      expect(r.success, hsn).toBe(false);
      expect(r.error?.issues[0]?.message).toBe("Enter a 4, 6 or 8 digit HSN code.");
    }
  });

  it("needs a tax rate and a start date, and keeps the end date after the start", () => {
    expect(hsnRateForm.safeParse({ ...mapping, taxRateId: "" }).error?.issues[0]?.message).toBe("Choose a tax rate.");
    expect(hsnRateForm.safeParse({ ...mapping, validFrom: "" }).success).toBe(false);
    expect(hsnRateForm.safeParse({ ...mapping, validTo: "2025-12-31" }).success).toBe(false);
    expect(hsnRateForm.safeParse({ ...mapping, validTo: "2026-12-31" }).success).toBe(true);
  });
});

describe("endDateForm", () => {
  it("needs a date", () => {
    expect(endDateForm.safeParse({ validTo: "2026-12-31" }).success).toBe(true);
    expect(endDateForm.safeParse({ validTo: "" }).error?.issues[0]?.message).toBe("Pick a date.");
    expect(endDateForm.safeParse({}).success).toBe(false);
  });
});

describe("rateChangeForm (GST-15)", () => {
  const base = { hsnText: "3004, 300490\n3003", taxRateId: "r1", effectiveFrom: "2026-12-20", notes: "  As notified " };

  it("reads a pasted list of HSN codes", () => {
    expect(parseHsnList(" 3004,300490 ;\n 3003  ")).toEqual(["3004", "300490", "3003"]);
    const v = rateChangeForm.parse(base);
    expect(v).toEqual({ hsns: ["3004", "300490", "3003"], taxRateId: "r1", effectiveFrom: "2026-12-20", notes: "As notified" });
  });

  it("refuses an empty, bad, duplicated or too long list, and a missing rate or date", () => {
    const issue = (over: Partial<typeof base>) => rateChangeForm.safeParse({ ...base, ...over }).error?.issues[0]?.message;
    expect(issue({ hsnText: "  " })).toBe("Choose 1 to 200 HSN codes.");
    expect(issue({ hsnText: "3004 300" })).toBe("300: Enter a 4, 6 or 8 digit HSN code.");
    expect(issue({ hsnText: "3004 3003 3004" })).toBe("HSN 3004 is in the list twice. Keep it once.");
    expect(issue({ hsnText: Array.from({ length: 201 }, (_, i) => String(10000000 + i)).join(" ") })).toBe("Choose 1 to 200 HSN codes.");
    expect(issue({ taxRateId: "" })).toBe("Choose the new tax rate.");
    expect(issue({ effectiveFrom: "" })).toBe("Pick a date.");
    expect(issue({ notes: "x".repeat(201) })).toBe("Keep notes to 200 characters.");
  });
});
