import { describe, expect, it } from "vitest";
import { counterForm, DEVICE_NAME_MAX, deviceRegistration, POS_LINE_COLUMNS, printerProfileForm } from "../src/devices";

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

const BRANCH = "0192f3a4-5b6c-7d8e-9f01-23456789abcd";
const profile = printerProfileForm(5);
const ok = { branchId: BRANCH, name: "Receipt", paperSize: "THERMAL_3IN", copies: "1", autoCut: false, active: true };

describe("printerProfileForm", () => {
  it("accepts a valid profile and turns copies into a number", () => {
    const r = profile.safeParse({ ...ok, name: "  Receipt  ", copies: "2" });
    expect(r.success).toBe(true);
    expect(r.data).toMatchObject({ name: "Receipt", copies: 2 });
  });

  it.each([["", "Enter a name"], ["a\u0007b", "Remove special characters."], ["x".repeat(61), "Use 60 characters or fewer."]])("rejects the name %j", (name, message) => {
    const r = profile.safeParse({ ...ok, name });
    expect(r.error?.issues[0]?.message).toContain(message);
  });

  it("needs a paper size", () => {
    expect(profile.safeParse({ ...ok, paperSize: "" }).error?.issues[0]?.message).toBe("Choose a paper size.");
  });

  it.each(["0", "6", "", "1.5", "abc", "-1"])("rejects %j copies when the limit is 5", (copies) => {
    expect(profile.safeParse({ ...ok, copies }).error?.issues[0]?.message).toBe("Copies must be between 1 and 5.");
  });

  it("takes the copies limit from configuration, not from the code", () => {
    expect(printerProfileForm(10).safeParse({ ...ok, copies: "9" }).success).toBe(true);
    expect(printerProfileForm(3).safeParse({ ...ok, copies: "4" }).success).toBe(false);
  });
});

describe("counterForm", () => {
  const good = { branchId: BRANCH, name: "Counter 1", printerProfileId: "none", hasCashDrawer: false, visibleLineColumns: [...POS_LINE_COLUMNS], active: true };

  it("accepts a counter with no printer profile", () => {
    expect(counterForm.safeParse(good).success).toBe(true);
  });

  it("needs a branch and a name of 1 to 60 characters", () => {
    expect(counterForm.safeParse({ ...good, branchId: "" }).error?.issues[0]?.message).toBe("Choose a branch.");
    expect(counterForm.safeParse({ ...good, name: "   " }).error?.issues[0]?.message).toContain("Enter a name");
    expect(counterForm.safeParse({ ...good, name: "y".repeat(61) }).success).toBe(false);
  });

  it("accepts a configured column subset but rejects duplicate or unknown columns", () => {
    expect(counterForm.safeParse({ ...good, visibleLineColumns: ["MRP", "GST"] }).success).toBe(true);
    expect(counterForm.safeParse({ ...good, visibleLineColumns: ["MRP", "MRP"] }).error?.issues[0]?.message)
      .toBe("Choose each optional POS column at most once.");
    expect(counterForm.safeParse({ ...good, visibleLineColumns: ["UNKNOWN"] }).success).toBe(false);
  });
});
