import { describe, expect, it } from "vitest";
import { isHistoryFilterProblem, showBranchColumn } from "@/features/reports/purchaseHistoryUtils";

describe("purchase history helpers", () => {
  it("shows the branch column only when the page has more than one branch", () => {
    expect(showBranchColumn([])).toBe(false);
    expect(showBranchColumn([{ branchName: "Main shop" }, { branchName: "Main shop" }])).toBe(false);
    expect(showBranchColumn([{ branchName: "Main shop" }, { branchName: "Second shop" }])).toBe(true);
  });
  it("knows the filter problems", () => {
    expect(isHistoryFilterProblem("REPORTING_RANGE_INVALID")).toBe(true);
    expect(isHistoryFilterProblem("REPORTING_SEARCH_TOO_SHORT")).toBe(true);
    expect(isHistoryFilterProblem("HTTP_500")).toBe(false);
    expect(isHistoryFilterProblem(undefined)).toBe(false);
  });
});
