import { describe, expect, it } from "vitest";
import { ApiError } from "@marunthagam/api-client";
import { editionLabel, KEY_NOT_ACTIVATED, limitLines, retryAfterSeconds, waitText } from "@/features/subscription/utils";

describe("license page helpers", () => {
  it("says every limit in words and a missing limit as no limit", () => {
    expect(limitLines({ maxUsers: 5, maxBranches: 1, maxDevices: null })).toEqual([
      { label: "People", text: "Up to 5 people" },
      { label: "Branches", text: "Up to 1 branch" },
      { label: "Devices", text: "No limit" },
      { label: "Bills a month", text: "No limit" },
    ]);
    expect(limitLines(undefined).every((l) => l.text === "No limit")).toBe(true);
  });

  it("rounds the wait up to whole minutes", () => {
    expect(waitText(1)).toBe("1 minute");
    expect(waitText(60)).toBe("1 minute");
    expect(waitText(61)).toBe("2 minutes");
    expect(waitText(420)).toBe("7 minutes");
  });

  it("reads the retry time only from our own 429 answer", () => {
    expect(retryAfterSeconds(new ApiError(429, { code: "SUBSCRIPTION_LICENSE_RATE_LIMITED", retryAfterSeconds: 300 }))).toBe(300);
    expect(retryAfterSeconds(new ApiError(429, { code: "COMMON_RATE_LIMITED" }))).toBeUndefined();
    expect(retryAfterSeconds(new ApiError(422, { code: "SUBSCRIPTION_LICENSE_INVALID", retryAfterSeconds: 300 }))).toBeUndefined();
    expect(retryAfterSeconds(new Error("x"))).toBeUndefined();
  });

  it("names the editions and keeps one neutral sentence for key problems", () => {
    expect(editionLabel("BOTH")).toBe("Retail and wholesale");
    expect(editionLabel("RETAIL")).toBe("Retail");
    expect(KEY_NOT_ACTIVATED).toBe("This license key could not be activated. Check it and try again, or contact support.");
  });
});
