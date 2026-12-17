import { describe, expect, it } from "vitest";
import { REGISTER_MESSAGES as M, inclusiveDays, scheduleRegisterFilter, type ScheduleRegisterFilter } from "../src/scheduleRegister";

const schema = scheduleRegisterFilter({ searchMinChars: 2, maxRangeDays: 30 });
const valid: ScheduleRegisterFilter = { purpose: "PHARMACY_AUDIT", schedule: "H1", from: "", to: "", branchId: "", q: "" };
const errorsOf = (v: Partial<ScheduleRegisterFilter>) => {
  const r = schema.safeParse({ ...valid, ...v });
  return r.success ? {} : Object.fromEntries(r.error.issues.map((i) => [i.path.join("."), i.message]));
};

describe("Schedule H / H1 register filter (CMP-01)", () => {
  it("accepts the defaults and an open date range", () => {
    expect(errorsOf({})).toEqual({});
    expect(errorsOf({ from: "2026-12-01" })).toEqual({});
  });

  it("needs a closed purpose and a schedule", () => {
    expect(errorsOf({ purpose: "CURIOSITY" as never })).toEqual({ purpose: M.purpose });
    expect(errorsOf({ schedule: " " })).toEqual({ schedule: M.schedule });
  });

  it("checks the date order and the longest range from the API limit", () => {
    expect(errorsOf({ from: "2026-12-02", to: "2026-12-01" })).toEqual({ to: M.rangeOrder });
    expect(errorsOf({ from: "2026-12-01", to: "2026-12-30" })).toEqual({});
    expect(errorsOf({ from: "2026-12-01", to: "2026-12-31" })).toEqual({ to: "Choose a date range of 30 days or fewer." });
    expect(errorsOf({ from: "01-12-2026" })).toEqual({ from: M.date });
  });

  it("searches only from the API's shortest length, and tidies the text", () => {
    expect(errorsOf({ q: "a" })).toEqual({ q: "Type at least 2 characters to search." });
    expect(schema.parse({ ...valid, q: "  para   cetamol " }).q).toBe("para cetamol");
    expect(errorsOf({ q: "x".repeat(101) })).toEqual({ q: M.searchLong });
  });

  it("validates the branch as an id", () => {
    expect(errorsOf({ branchId: "main" })).toEqual({ branchId: M.branch });
    expect(inclusiveDays("2026-03-28", "2026-03-30")).toBe(3);
  });
});
