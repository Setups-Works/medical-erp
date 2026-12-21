import { describe, expect, it } from "vitest";
import { meterInfo, meterPercent } from "@/features/subscription/utils";

describe("meterPercent (PLT-14)", () => {
  it("is how full the bar is, capped at 100", () => {
    expect(meterPercent(3, 10)).toBe(30);
    expect(meterPercent(12, 10)).toBe(100);
  });
  it("shows no limit as an empty bar", () => {
    expect(meterPercent(5, null)).toBe(100);
    expect(meterPercent(0, undefined)).toBe(0);
  });
});

describe("meterInfo", () => {
  it("says which limits block and which only inform", () => {
    expect(meterInfo("USERS").stops).toContain("can't be added");
    expect(meterInfo("INVOICES").stops).toContain("never blocked");
  });
});
