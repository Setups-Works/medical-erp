import { describe, expect, it } from "vitest";
import { closeShiftForm, openShiftForm } from "@marunthagam/validation";

describe("counter closing forms (POS-14)", () => {
  it("the float is 0 or more with up to 2 decimals", () => {
    expect(openShiftForm.safeParse({ branchId: "b", openingFloat: "1000" }).success).toBe(true);
    expect(openShiftForm.safeParse({ branchId: "b", openingFloat: "0.5" }).success).toBe(true);
    expect(openShiftForm.safeParse({ branchId: "b", openingFloat: "-1" }).success).toBe(false);
    expect(openShiftForm.safeParse({ branchId: "b", openingFloat: "1.234" }).success).toBe(false);
    expect(openShiftForm.safeParse({ branchId: "", openingFloat: "1" }).success).toBe(false);
  });
  it("a count is a whole number or empty", () => {
    expect(closeShiftForm.safeParse({ counts: { "500": "2", "100": "" }, note: "" }).success).toBe(true);
    expect(closeShiftForm.safeParse({ counts: { "500": "2.5" }, note: "" }).success).toBe(false);
    expect(closeShiftForm.safeParse({ counts: { "500": "-1" }, note: "" }).success).toBe(false);
    expect(closeShiftForm.safeParse({ counts: { "500": "1000001" }, note: "" }).success).toBe(false);
  });
  it("a note is empty or 3 to 200 characters", () => {
    expect(closeShiftForm.safeParse({ counts: {}, note: "ab" }).success).toBe(false);
    expect(closeShiftForm.safeParse({ counts: {}, note: "Two over" }).success).toBe(true);
  });
});
