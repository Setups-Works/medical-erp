import { describe, expect, it } from "vitest";
import { DEVICE_NAME_MAX, deviceRegistration } from "../src/devices";

const branchId = "0192f3a4-0000-7000-8000-000000000001";

describe("deviceRegistration", () => {
  it("takes a branch and a trimmed name", () => {
    const r = deviceRegistration.parse({ branchId, name: "  Counter 1  " });
    expect(r.name).toBe("Counter 1");
  });

  it("needs a branch", () => {
    expect(deviceRegistration.safeParse({ branchId: "", name: "Counter 1" }).success).toBe(false);
  });

  it("refuses empty, blank, too long and control characters", () => {
    for (const name of ["", "   ", "x".repeat(DEVICE_NAME_MAX + 1), "a\u0007b", "a\tb"]) {
      expect(deviceRegistration.safeParse({ branchId, name }).success, JSON.stringify(name)).toBe(false);
    }
    expect(deviceRegistration.safeParse({ branchId, name: "x".repeat(DEVICE_NAME_MAX) }).success).toBe(true);
  });
});
