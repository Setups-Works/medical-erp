import { describe, expect, it } from "vitest";
import { onboardingNudge } from "./onboardingPipeline";

describe("onboardingNudge", () => {
  it("needs a message and a known channel", () => {
    expect(onboardingNudge.safeParse({ template: "SETUP_REMINDER", channel: "EMAIL" }).success).toBe(true);
    expect(onboardingNudge.safeParse({ template: "", channel: "EMAIL" }).error?.issues[0]?.message).toBe("Choose a message.");
    expect(onboardingNudge.safeParse({ template: "SETUP_REMINDER", channel: "FAX" }).error?.issues[0]?.message).toBe("Choose email or WhatsApp.");
  });
});
