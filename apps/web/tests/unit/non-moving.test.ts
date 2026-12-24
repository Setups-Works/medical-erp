import { describe, expect, it } from "vitest";
import { nonMovingThresholds } from "@marunthagam/validation";

describe("non-moving thresholds (INV-13)", () => {
  it("each threshold is empty or within the API's range", () => {
    expect(nonMovingThresholds.safeParse({ deadDays: "", coverDays: "" }).success).toBe(true);
    expect(nonMovingThresholds.safeParse({ deadDays: "30", coverDays: "3650" }).success).toBe(true);
    expect(nonMovingThresholds.safeParse({ deadDays: "29", coverDays: "" }).success).toBe(false);
    expect(nonMovingThresholds.safeParse({ deadDays: "1096", coverDays: "" }).success).toBe(false);
    expect(nonMovingThresholds.safeParse({ deadDays: "", coverDays: "3651" }).success).toBe(false);
    expect(nonMovingThresholds.safeParse({ deadDays: "1e2", coverDays: "" }).success).toBe(false);
  });
});
