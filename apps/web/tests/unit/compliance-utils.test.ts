import { describe, expect, it } from "vitest";
import { prescriptionBranchName } from "@/features/compliance/utils";

describe("prescription detail labels", () => {
  it("shows a branch name instead of exposing the branch UUID", () => {
    expect(prescriptionBranchName("branch-1", [
      { id: "branch-1", name: "Central Pharmacy" },
    ])).toBe("Central Pharmacy");
  });

  it("handles branches the current user cannot resolve", () => {
    expect(prescriptionBranchName("branch-2", [{ id: "branch-1", name: "Central Pharmacy" }])).toBe("Branch unavailable");
    expect(prescriptionBranchName(undefined, undefined)).toBe("Branch unavailable");
  });
});
