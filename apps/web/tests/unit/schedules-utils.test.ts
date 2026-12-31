import { describe, expect, it } from "vitest";
import { scheduleRuleForm } from "@marunthagam/validation";
import { formToScheduleRequest, scheduleRuleText, scheduleToForm } from "@/features/catalog/utils";

describe("drug classification helpers", () => {
  it("says nothing is confirmed until something is recorded", () => {
    expect(scheduleRuleText({})).toBe("Not confirmed yet");
    expect(scheduleRuleText({ rxRequired: true, registerRequired: false, retentionYears: 3 })).toBe("Prescription required · Register not required · Keep records 3 years");
    expect(scheduleRuleText({ retentionYears: 1 })).toBe("Keep records 1 year");
  });

  it("turns recorded values into the form and back, leaving unconfirmed ones out", () => {
    expect(scheduleToForm({ code: "H", version: 0 })).toEqual({ rxRequired: "UNSET", registerRequired: "UNSET", retentionYears: "", source: "" });
    expect(scheduleToForm({ code: "H", rxRequired: false, registerRequired: true, retentionYears: 3, source: "Pharmacist", version: 2 })).toEqual({ rxRequired: "NO", registerRequired: "YES", retentionYears: "3", source: "Pharmacist" });
    expect(formToScheduleRequest({ rxRequired: "YES", registerRequired: "UNSET", retentionYears: " 3 ", source: "  " })).toEqual({ rxRequired: true, registerRequired: undefined, retentionYears: 3, source: undefined });
  });

  it("checks the form like the API: whole years 0–100, source up to 300", () => {
    const base = { rxRequired: "UNSET", registerRequired: "UNSET", retentionYears: "", source: "" } as const;
    expect(scheduleRuleForm.safeParse(base).success).toBe(true);
    expect(scheduleRuleForm.safeParse({ ...base, retentionYears: "0" }).success).toBe(true);
    expect(scheduleRuleForm.safeParse({ ...base, retentionYears: "100" }).success).toBe(true);
    expect(scheduleRuleForm.safeParse({ ...base, retentionYears: "101" }).error?.issues[0]?.message).toBe("Use 0 to 100 years.");
    expect(scheduleRuleForm.safeParse({ ...base, retentionYears: "2.5" }).success).toBe(false);
    expect(scheduleRuleForm.safeParse({ ...base, retentionYears: "-1" }).success).toBe(false);
    expect(scheduleRuleForm.safeParse({ ...base, source: "x".repeat(301) }).success).toBe(false);
  });
});
