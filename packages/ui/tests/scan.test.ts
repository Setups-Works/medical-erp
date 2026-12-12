import { describe, expect, it } from "vitest";
import { cleanCode, isScan } from "../src/scan";

const run = (n: number, gap: number, start = 1000) => Array.from({ length: n }, (_, i) => start + i * gap);

describe("isScan", () => {
  it("is a scan when every character follows within the gap", () => {
    expect(isScan(run(13, 8))).toBe(true);
    expect(isScan(run(13, 50))).toBe(true);
  });

  it("is typing when any pause is longer than the gap", () => {
    expect(isScan(run(13, 120))).toBe(false);
    expect(isScan([...run(6, 8), 2000, 2008, 2016])).toBe(false);
  });

  it("needs a minimum length: one or two fast keys are not a barcode", () => {
    expect(isScan(run(3, 5))).toBe(false);
    expect(isScan(run(4, 5))).toBe(true);
    expect(isScan(run(8, 5), { minLength: 10 })).toBe(false);
  });

  it("takes its own limits", () => {
    expect(isScan(run(8, 80), { maxGapMs: 100 })).toBe(true);
    expect(isScan([])).toBe(false);
  });
});

describe("cleanCode", () => {
  it("removes spaces and control characters a scanner may add", () => {
    expect(cleanCode("  8901234567890\t")).toBe("8901234567890");
    expect(cleanCode("89012\u000034567")).toBe("8901234567");
    expect(cleanCode("   ")).toBe("");
  });
});
