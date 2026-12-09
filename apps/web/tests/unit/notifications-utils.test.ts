import { describe, expect, it } from "vitest";
import { severityTint, thresholdField, thresholdText, whenText } from "@/features/notifications/utils";

describe("notification helpers", () => {
  it("tints by severity and treats unknown as quiet", () => {
    expect(severityTint("CRITICAL")).toBe("red");
    expect(severityTint("WARNING")).toBe("amber");
    expect(severityTint("INFO")).toBe("slate");
    expect(severityTint(undefined)).toBe("slate");
  });

  it("writes a threshold in words, singular for one", () => {
    expect(thresholdText({ thresholdUnit: "DAYS", threshold: 30 })).toBe("30 days");
    expect(thresholdText({ thresholdUnit: "HOURS", threshold: 1 })).toBe("1 hour");
    expect(thresholdText({ thresholdUnit: undefined, threshold: undefined })).toBe("");
  });

  it("starts the threshold field from the stored number, empty when there is none", () => {
    expect(thresholdField({ threshold: 90 })).toBe("90");
    expect(thresholdField({ threshold: undefined })).toBe("");
  });

  it("writes the arrival day with the one date format, nothing for a missing time", () => {
    expect(whenText("2026-12-06T09:30:00.000Z")).toBe("06 Dec 2026");
    expect(whenText(undefined)).toBe("");
  });
});
