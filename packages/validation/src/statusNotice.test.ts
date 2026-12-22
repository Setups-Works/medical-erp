import { describe, expect, it } from "vitest";
import { statusNotice, statusUpdate } from "./statusNotice";

const incident = { kind: "INCIDENT", title: "Slow billing", impact: "MINOR", startDate: "2026-12-22", startTime: "10:00", endDate: "", endTime: "", published: false, message: "Looking into it.", isNew: true };
const maintenance = { ...incident, kind: "MAINTENANCE", endDate: "2026-12-30", endTime: "04:00", startDate: "2026-12-30", startTime: "02:00" };

describe("statusNotice", () => {
  it("accepts an incident with no end", () => {
    expect(statusNotice.safeParse(incident).success).toBe(true);
  });
  it("a new notice needs its opening words, an edit does not", () => {
    expect(statusNotice.safeParse({ ...incident, message: "" }).success).toBe(false);
    expect(statusNotice.safeParse({ ...incident, message: "", isNew: false }).success).toBe(true);
  });
  it("maintenance needs an end after its start", () => {
    expect(statusNotice.safeParse(maintenance).success).toBe(true);
    expect(statusNotice.safeParse({ ...maintenance, endDate: "" }).success).toBe(false);
    expect(statusNotice.safeParse({ ...maintenance, endTime: "01:00" }).success).toBe(false);
  });
  it("times are 24-hour", () => {
    expect(statusNotice.safeParse({ ...incident, startTime: "25:00" }).success).toBe(false);
    expect(statusNotice.safeParse({ ...maintenance, endTime: "4pm" }).success).toBe(false);
  });
  it("limits the title", () => {
    expect(statusNotice.safeParse({ ...incident, title: "ab" }).success).toBe(false);
    expect(statusNotice.safeParse({ ...incident, title: "x".repeat(121) }).success).toBe(false);
  });
});

describe("statusUpdate", () => {
  it("needs a state and a few words", () => {
    expect(statusUpdate.safeParse({ state: "RESOLVED", message: "Fixed." }).success).toBe(true);
    expect(statusUpdate.safeParse({ state: "", message: "Fixed." }).success).toBe(false);
    expect(statusUpdate.safeParse({ state: "RESOLVED", message: "ok" }).success).toBe(false);
  });
});
