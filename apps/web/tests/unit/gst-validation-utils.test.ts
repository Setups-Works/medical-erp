import { describe, expect, it } from "vitest";
import { firstIssue, isValidationFilterProblem, monthStart, moreIssues, outcomeBadge, partyTypeLabel, rateDiffers, statusBadge, supplyLabel } from "@/features/gst/validationUtils";

const issue = (message: string) => ({ code: "X", severity: "ERROR", message });

describe("invoice validation utils", () => {
  it("opens on the first of the month", () => {
    expect(monthStart("2026-12-05")).toBe("2026-12-01");
    expect(monthStart("2026-01-31")).toBe("2026-01-01");
  });

  it("shows errors before warnings, else OK", () => {
    expect(outcomeBadge({ errorCount: 2, warningCount: 1 })).toEqual({ tint: "red", label: "2 errors" });
    expect(outcomeBadge({ errorCount: 1, warningCount: 0 })).toEqual({ tint: "red", label: "1 error" });
    expect(outcomeBadge({ errorCount: 0, warningCount: 1 })).toEqual({ tint: "amber", label: "1 warning" });
    expect(outcomeBadge({ errorCount: 0, warningCount: 0 })).toEqual({ tint: "green", label: "OK" });
  });

  it("names the supply type, the status and the party type", () => {
    expect(supplyLabel("INTRA_STATE")).toBe("Same state");
    expect(supplyLabel("INTER_STATE")).toBe("Other state");
    expect(supplyLabel(undefined)).toBe("State unknown");
    expect(statusBadge("DRAFT")).toEqual({ tint: "slate", label: "Draft" });
    expect(statusBadge("REVERSED").tint).toBe("amber");
    expect(partyTypeLabel("SUPPLIER")).toBe("Supplier");
    expect(partyTypeLabel("OTHER")).toBe("OTHER");
  });

  it("puts the first issue in the row and counts the rest", () => {
    expect(firstIssue({ issues: [] })).toBe("");
    expect(firstIssue({ issues: [issue("A"), issue("B"), issue("C")] })).toBe("A");
    expect(moreIssues({ issues: [issue("A"), issue("B"), issue("C")] })).toBe("+2 more");
    expect(moreIssues({ issues: [issue("A")] })).toBe("");
  });

  it("flags a charged rate that differs from the masters only when the masters have one", () => {
    expect(rateDiffers("7.50", "7.50")).toBe(false);
    expect(rateDiffers("7.50", "2.25")).toBe(true);
    expect(rateDiffers("7.50", null)).toBe(false);
  });

  it("keeps filter problems on screen", () => {
    expect(isValidationFilterProblem("TAX_VALIDATION_TOO_MANY")).toBe(true);
    expect(isValidationFilterProblem("COMMON_PERMISSION_DENIED")).toBe(false);
  });
});
