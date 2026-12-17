import { describe, expect, it } from "vitest";
import { addDaysIso, durationWords, formatInstantInZone, formatPhone, secondsUntil, timeLeftWords } from "@/features/onboarding/help";

describe("set-up help words", () => {
  it("says a duration in days and hours", () => {
    expect(durationWords(1)).toBe("1 hour");
    expect(durationWords(5)).toBe("5 hours");
    expect(durationWords(24)).toBe("1 day (24 hours)");
    expect(durationWords(36)).toBe("1 day 12 hours (36 hours)");
    expect(durationWords(168)).toBe("7 days (168 hours)");
    expect(durationWords(0)).toBe("");
    expect(durationWords(1.5)).toBe("");
  });

  it("says the time left", () => {
    expect(timeLeftWords(0)).toBe("No time left");
    expect(timeLeftWords(30)).toBe("Less than a minute left");
    expect(timeLeftWords(61)).toBe("1 minute left");
    expect(timeLeftWords(23 * 3600 + 41 * 60)).toBe("23 hours 41 minutes left");
    expect(timeLeftWords(86400 + 3 * 3600)).toBe("1 day 3 hours left");
  });

  it("counts seconds to the expiry by the given clock and never goes below zero", () => {
    const now = Date.parse("2026-12-17T10:00:00Z");
    expect(secondsUntil("2026-12-17T11:00:00Z", now)).toBe(3600);
    expect(secondsUntil("2026-12-17T09:00:00Z", now)).toBe(0);
    expect(secondsUntil(undefined, now)).toBe(0);
  });

  it("adds calendar days and shows an instant in India time", () => {
    expect(addDaysIso("2026-12-17", 30)).toBe("2027-01-16");
    expect(formatInstantInZone("2026-12-17T12:30:00Z", "Asia/Kolkata")).toBe("17 Dec 2026, 6:00 pm India time");
    expect(formatInstantInZone(undefined, "Asia/Kolkata")).toBe("");
  });

  it("groups a stored phone number", () => {
    expect(formatPhone("+919876543210")).toBe("+91 98765 43210");
    expect(formatPhone(undefined)).toBe("");
  });
});
