import { describe, expect, it } from "vitest";
import { numberSeriesForm } from "../src/numbering";

const base = { branchId: "b1", docType: "INV", fyId: "f1", prefix: "AM", padding: 6, nextValue: 1, active: true };

describe("numberSeriesForm", () => {
  it("trims and upper-cases the prefix", () => {
    expect(numberSeriesForm.parse({ ...base, prefix: " am/ " }).prefix).toBe("AM/");
  });

  it("allows letters, digits, hyphen and slash only, up to 10", () => {
    expect(numberSeriesForm.safeParse({ ...base, prefix: "A-1/B", padding: 4 }).success).toBe(true);
    for (const prefix of ["A_B", "A B", "AB.", "ABCDEFGHIJK"]) {
      const r = numberSeriesForm.safeParse({ ...base, prefix, padding: 1 });
      expect(r.success).toBe(false);
      expect(r.error?.issues[0]?.message).toBe("Use up to 10 letters, digits, hyphens or slashes.");
    }
    expect(numberSeriesForm.safeParse({ ...base, prefix: "  " }).error?.issues[0]?.message).toBe("Enter a prefix.");
  });

  it("keeps the whole number within 16 characters", () => {
    // prefix + "/yy-yy/" (7) + digits
    expect(numberSeriesForm.safeParse({ ...base, prefix: "ABC", padding: 6 }).success).toBe(true); // 16
    const r = numberSeriesForm.safeParse({ ...base, prefix: "ABC", padding: 7 }); // 17
    expect(r.success).toBe(false);
    expect(r.error?.issues).toContainEqual(expect.objectContaining({ path: ["prefix"], message: "This format is longer than 16 characters, the GST limit." }));
    expect(numberSeriesForm.safeParse({ ...base, prefix: "ABCDEFGHIJ", padding: 1 }).success).toBe(false); // 18
  });

  it("takes 1 to 9 digits and whole numbers from 1", () => {
    expect(numberSeriesForm.safeParse({ ...base, prefix: "A", padding: 0 }).success).toBe(false);
    expect(numberSeriesForm.safeParse({ ...base, prefix: "A", padding: 8 }).success).toBe(true); // 1 + 7 + 8 = 16
    expect(numberSeriesForm.safeParse({ ...base, prefix: "A", padding: 9 }).success).toBe(false); // 17: too long for any prefix
    expect(numberSeriesForm.safeParse({ ...base, prefix: "A", padding: 10 }).success).toBe(false);
    expect(numberSeriesForm.safeParse({ ...base, padding: 2.5 }).success).toBe(false);
    expect(numberSeriesForm.safeParse({ ...base, nextValue: 0 }).error?.issues[0]?.message).toBe("Start at 1 or more.");
    expect(numberSeriesForm.safeParse({ ...base, nextValue: 1.5 }).success).toBe(false);
  });

  it("needs the number to fit in the digits", () => {
    expect(numberSeriesForm.safeParse({ ...base, padding: 3, prefix: "A", nextValue: 999 }).success).toBe(true);
    const r = numberSeriesForm.safeParse({ ...base, padding: 3, prefix: "A", nextValue: 1000 });
    expect(r.error?.issues[0]?.path).toEqual(["nextValue"]);
  });

  it("reports every empty choice at once", () => {
    const r = numberSeriesForm.safeParse({ ...base, branchId: "", docType: "", fyId: "", prefix: "" });
    expect(r.error?.issues.map((i) => i.path[0])).toEqual(expect.arrayContaining(["branchId", "docType", "fyId", "prefix"]));
  });
});
