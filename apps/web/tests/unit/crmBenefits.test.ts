import { describe, expect, it } from "vitest";
import { pointsDiscount, pointsUsed } from "@/features/crm/benefits";

describe("points on a bill", () => {
  it("turns points into a bill discount", () => {
    expect(pointsDiscount(100, "0.50", "200.00", "")).toEqual({ points: 100, pct: "25.00" });
  });
  it("adds them on top of the member discount", () => {
    expect(pointsDiscount(100, "0.50", "190.00", "5")).toEqual({ points: 100, pct: "30.00" });
  });
  it("never offers more than the bill", () => {
    expect(pointsDiscount(1000, "1", "50.00", "")).toEqual({ points: 50, pct: "100.00" });
  });
  it("redeems what the total dropped by", () => {
    expect(pointsUsed(100, 10, "0.50", "200.00", "150.00")).toBe(100);
    expect(pointsUsed(100, 10, "0.50", "200.00", "200.00")).toBe(0);
  });
});
