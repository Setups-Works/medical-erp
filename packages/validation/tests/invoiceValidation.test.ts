import { describe, expect, it } from "vitest";
import { validationRangeForm } from "../src/taxation";

describe("validationRangeForm", () => {
  it("takes a range up to 366 days, the same day included", () => {
    for (const r of [
      { from: "2026-06-01", to: "2026-06-01" },
      { from: "2026-06-01", to: "2026-06-30" },
      { from: "2026-04-01", to: "2027-04-01" },
    ]) {
      expect(validationRangeForm.safeParse(r).success, JSON.stringify(r)).toBe(true);
    }
  });

  it("refuses a missing date, To before From and more than 366 days", () => {
    for (const r of [
      { from: "", to: "2026-06-01" },
      { from: "2026-06-01", to: "" },
      { from: "2026-06-30", to: "2026-06-01" },
      { from: "2026-04-01", to: "2027-04-02" },
    ]) {
      expect(validationRangeForm.safeParse(r).success, JSON.stringify(r)).toBe(false);
    }
  });
});
