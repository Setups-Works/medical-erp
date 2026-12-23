import { describe, expect, it } from "vitest";
import { BRANCH_RANGE_ORDER_MESSAGE, branchPeriodFor, branchRangeLengthMessage } from "./branchDashboard";

const message = (from: string, to: string, maxRangeDays?: number) => branchPeriodFor({ maxRangeDays }).safeParse({ from, to }).error?.issues[0]?.message;

describe("branch dashboard period", () => {
  it("accepts an open or ordered period", () => {
    expect(message("", "")).toBeUndefined();
    expect(message("2026-12-01", "")).toBeUndefined();
    expect(message("2026-12-01", "2026-12-01", 1)).toBeUndefined();
  });

  it("refuses From after To", () => {
    expect(message("2026-12-02", "2026-12-01")).toBe(BRANCH_RANGE_ORDER_MESSAGE);
  });

  it("refuses a period longer than the limit, counting both ends", () => {
    expect(message("2026-12-01", "2026-12-02", 1)).toBe(branchRangeLengthMessage(1));
  });
});
