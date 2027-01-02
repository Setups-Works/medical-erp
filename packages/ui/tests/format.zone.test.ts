import { describe, expect, it, test } from "vitest";
import { formatTimeInZone, instantFromZone, zonedParts } from "../src/format";

describe("zone date and time", () => {
  it("reads a wall clock in a zone as the instant it means", () => {
    expect(instantFromZone("2026-12-22", "10:30", "Asia/Kolkata")).toBe("2026-12-22T05:00:00.000Z");
    expect(instantFromZone("2026-12-22", "00:00", "UTC")).toBe("2026-12-22T00:00:00.000Z");
    expect(instantFromZone("", "10:30", "Asia/Kolkata")).toBe("");
  });
  it("is the inverse of zonedParts", () => {
    expect(zonedParts("2026-12-22T05:00:00.000Z", "Asia/Kolkata")).toEqual({ date: "2026-12-22", time: "10:30" });
    expect(zonedParts("2026-12-22T20:00:00.000Z", "Asia/Kolkata")).toEqual({ date: "2026-12-23", time: "01:30" });
    expect(zonedParts(null, "Asia/Kolkata")).toEqual({ date: "", time: "" });
  });
});

test("only the time, in the business's zone", () => {
  expect(formatTimeInZone("2027-01-02T03:42:00Z", "Asia/Kolkata")).toMatch(/^9:12\sam$/);
  expect(formatTimeInZone("", "Asia/Kolkata")).toBe("");
});
