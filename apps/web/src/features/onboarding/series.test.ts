import { describe, expect, it } from "vitest";
import { suggestSeries, suggestedPadding } from "./series";

describe("suggestSeries", () => {
  it("skips types that have a series and never repeats a prefix", () => {
    const out = suggestSeries(
      [{ code: "INV" }, { code: "SC" }, { code: "SUPPLIER_CLAIM" }, { code: "CN" }],
      [{ docType: "INV", prefix: "CN" }],
    );
    expect(out.map((s) => [s.docType, s.prefix])).toEqual([
      ["SC", "SC"],
      ["SUPPLIER_CLAIM", "SC2"],
      ["CN", "CN2"],
    ]);
  });

  it("keeps the full number within the limit", () => {
    expect(suggestedPadding("INV")).toBe(5);
    expect(suggestedPadding("ABCD", 14)).toBeLessThan(5);
  });
});
