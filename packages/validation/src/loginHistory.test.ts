import { describe, expect, it } from "vitest";
import { loginHistoryPeriod } from "./loginHistory";

describe("loginHistoryPeriod", () => {
  it("accepts open ends and one day, and refuses an end before the start", () => {
    expect(loginHistoryPeriod.safeParse({ from: "", to: "" }).success).toBe(true);
    expect(loginHistoryPeriod.safeParse({ from: "2026-12-01", to: "2026-12-01" }).success).toBe(true);
    expect(loginHistoryPeriod.safeParse({ from: "2026-12-02", to: "2026-12-01" }).success).toBe(false);
  });
});
