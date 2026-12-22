import { describe, expect, it } from "vitest";
import { STATUS, ageText, headline, statusOf, untilText } from "@/features/health/utils";

const NOW = new Date("2026-12-22T12:00:00Z");

describe("tenant health utils", () => {
  it("gives every status a word and an unknown value falls back to 'could not check'", () => {
    expect(statusOf("CRITICAL")).toBe("CRITICAL");
    expect(statusOf("SOMETHING_NEW")).toBe("UNKNOWN");
    expect(statusOf(undefined)).toBe("UNKNOWN");
    expect(Object.values(STATUS).map((s) => s.label)).toEqual(["Healthy", "Needs attention", "Act now", "Not in use", "Couldn’t check"]);
  });

  it("says how long ago in whole units", () => {
    expect(ageText("2026-12-22T11:59:30Z", NOW)).toBe("just now");
    expect(ageText("2026-12-22T11:59:00Z", NOW)).toBe("1 minute ago");
    expect(ageText("2026-12-22T11:15:00Z", NOW)).toBe("45 minutes ago");
    expect(ageText("2026-12-22T11:00:00Z", NOW)).toBe("1 hour ago");
    expect(ageText("2026-12-21T12:00:00Z", NOW)).toBe("24 hours ago");
    expect(ageText("2026-12-19T12:00:00Z", NOW)).toBe("3 days ago");
    expect(ageText(null, NOW)).toBe("");
    // a time slightly in the future (clock skew) never reads as negative
    expect(ageText("2026-12-22T12:00:30Z", NOW)).toBe("just now");
  });

  it("says how long until a plan ends, or how long ago it ended", () => {
    expect(untilText("2026-12-27T12:00:00Z", NOW)).toBe("in 5 days");
    expect(untilText("2026-12-22T18:00:00Z", NOW)).toBe("in 1 day");
    expect(untilText("2026-12-19T12:00:00Z", NOW)).toBe("3 days ago");
  });

  it("writes the headline from the worst status", () => {
    expect(headline("OK", 0)).toBe("Everything is in order.");
    expect(headline("WARNING", 1)).toBe("1 area needs your attention.");
    expect(headline("CRITICAL", 3)).toBe("3 areas need your attention.");
    expect(headline("UNKNOWN", 0)).toBe("Some areas could not be checked just now.");
  });
});
