import { describe, expect, it } from "vitest";
import { shares, barHeights } from "@/features/dashboard/trend";

describe("barHeights", () => {
  it("scales to the largest value", () => {
    expect(barHeights(["50.00", "200.00", "100.00"])).toEqual([25, 100, 50]);
  });

  it("keeps a small value visible and shows nothing for zero, negative or unreadable ones", () => {
    expect(barHeights(["1.00", "1000.00", "0.00", "-5.00", "x"])).toEqual([2, 100, 0, 0, 0]);
  });

  it("is all zero when nothing was sold", () => {
    expect(barHeights(["0.00", "0.00"])).toEqual([0, 0]);
    expect(barHeights([])).toEqual([]);
  });
});

describe("shares", () => {
  it("gives whole percents of the total", () => expect(shares(["46.00", "28.00", "14.00", "12.00"])).toEqual([46, 28, 14, 12]));
  it("is zero without a total", () => expect(shares(["0.00", "0"])).toEqual([0, 0]));
});
