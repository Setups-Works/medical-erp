import { describe, expect, it } from "vitest";
import { daysHereText, progressText, trialText } from "@/features/platform/onboardingLabels";

describe("onboarding pipeline words", () => {
  it("says how long a business has been at a step", () => {
    expect(daysHereText(0)).toBe("Moved today");
    expect(daysHereText(1)).toBe("1 day here");
    expect(daysHereText(12)).toBe("12 days here");
  });

  it("says what is left of a trial, and nothing without one", () => {
    expect(trialText(undefined)).toBeNull();
    expect(trialText(null)).toBeNull();
    expect(trialText(4)).toBe("4 days of trial left");
    expect(trialText(0)).toBe("Trial ends today");
    expect(trialText(-1)).toBe("Trial ended 1 day ago");
  });

  it("counts steps before go-live and bills after", () => {
    expect(progressText({ stage: "BOOKS", stepsDone: 4, stepsTotal: 6 })).toBe("4 of 6 steps");
    expect(progressText({ stage: "LIVE", bills: 1 })).toBe("1 bill");
    expect(progressText({ stage: "FIRST_BILLS", bills: 100 })).toBe("100 bills");
  });
});
