import { describe, expect, it } from "vitest";
import { alertThreshold, alertThresholdMessage } from "../src/notifications";

const days = { thresholdUnit: "DAYS", minValue: 1, maxValue: 365 };

describe("alert rule threshold", () => {
  it("accepts a whole number inside the range and returns it as a number", () => {
    expect(alertThreshold(days).parse(" 90 ")).toBe(90);
    expect(alertThreshold(days).parse("1")).toBe(1);
    expect(alertThreshold(days).parse("365")).toBe(365);
  });

  it("rejects empty, out of range, decimals and text", () => {
    expect(alertThreshold(days).safeParse("").error?.issues[0]?.message).toBe("Enter how many days.");
    for (const bad of ["0", "366", "1.5", "-3", "abc", "1e2"]) {
      expect(alertThreshold(days).safeParse(bad).error?.issues[0]?.message).toBe(alertThresholdMessage(days));
    }
  });

  it("uses the unit in the missing-number message", () => {
    expect(alertThreshold({ thresholdUnit: "HOURS", minValue: 1, maxValue: 720 }).safeParse("").error?.issues[0]?.message).toBe("Enter how many hours.");
  });

  it("a rule without a unit has no number: empty is fine, anything else is not", () => {
    expect(alertThreshold({}).parse("")).toBeNull();
    expect(alertThreshold({}).safeParse("5").success).toBe(false);
  });
});
