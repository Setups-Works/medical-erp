import { describe, expect, it } from "vitest";
import { branchStillValid, branchesFor, defaultRange, isHsnFilterProblem, missingHsnMessage, qtyText, unitText } from "../../src/features/gst/hsnSummaryUtils";

const branches = [
  { id: "b1", companyId: "c1" },
  { id: "b2", companyId: "c2" },
];

describe("HSN summary helpers", () => {
  it("opens on the first of the month to today", () => {
    expect(defaultRange("2026-12-09")).toEqual({ from: "2026-12-01", to: "2026-12-09" });
  });

  it("offers every branch, or only the chosen company's", () => {
    expect(branchesFor(branches, "")).toHaveLength(2);
    expect(branchesFor(branches, "c2").map((b) => b.id)).toEqual(["b2"]);
  });

  it("drops a branch that does not belong to the chosen company", () => {
    expect(branchStillValid(branches, "c1", "b2")).toBe(false);
    expect(branchStillValid(branches, "c1", "b1")).toBe(true);
    expect(branchStillValid(branches, "c1", "")).toBe(true);
  });

  it("knows the filter problems from the API", () => {
    expect(isHsnFilterProblem("TAX_HSN_SUMMARY_WINDOW_TOO_LONG")).toBe(true);
    expect(isHsnFilterProblem("TAX_HSN_SUMMARY_BRANCH_NOT_FOUND")).toBe(true);
    expect(isHsnFilterProblem("COMMON_PERMISSION_DENIED")).toBe(false);
  });

  it("words the missing-HSN callout and the empty unit", () => {
    expect(missingHsnMessage(1)).toBe("1 line has no HSN. Add it on the medicine.");
    expect(missingHsnMessage(3)).toBe("3 lines have no HSN. Add it on the medicine.");
    expect(unitText(null)).toBe("—");
    expect(unitText("STRIP")).toBe("STRIP");
  });

  it("shows a quantity without trailing zeros, never through a number", () => {
    expect(qtyText("16.0000")).toBe("16");
    expect(qtyText("2.5000")).toBe("2.5");
    expect(qtyText("0.1250")).toBe("0.125");
    expect(qtyText("100")).toBe("100");
    expect(qtyText(undefined)).toBe("");
  });
});
