import { describe, expect, it } from "vitest";
import { approvalDecision, breakGlassAccount, breakGlassLogin, elevationDecision, elevationRequest, privilegedSettingEdit, securityKeyLabel } from "./privileged";

describe("elevationRequest", () => {
  const ok = { actionCode: "TENANT_SUSPEND", minutes: "30", reason: "Customer asked for a pause" };
  it("accepts a reason and a length in range, or no length (the default)", () => {
    expect(elevationRequest.safeParse(ok).success).toBe(true);
    expect(elevationRequest.safeParse({ ...ok, minutes: "" }).success).toBe(true);
  });
  it("needs an action and a reason of 10 to 300 characters", () => {
    expect(elevationRequest.safeParse({ ...ok, actionCode: "" }).success).toBe(false);
    expect(elevationRequest.safeParse({ ...ok, reason: "too short" }).success).toBe(false);
    expect(elevationRequest.safeParse({ ...ok, reason: "x".repeat(301) }).success).toBe(false);
  });
  it("keeps minutes between 5 and 10080", () => {
    expect(elevationRequest.safeParse({ ...ok, minutes: "4" }).success).toBe(false);
    expect(elevationRequest.safeParse({ ...ok, minutes: "10081" }).success).toBe(false);
    expect(elevationRequest.safeParse({ ...ok, minutes: "abc" }).success).toBe(false);
  });
});

describe("decisions", () => {
  it("refusing needs a note, approving does not", () => {
    expect(elevationDecision.safeParse({ approve: false, minutes: "", note: "" }).success).toBe(false);
    expect(elevationDecision.safeParse({ approve: false, minutes: "", note: "Not today" }).success).toBe(true);
    expect(elevationDecision.safeParse({ approve: true, minutes: "15", note: "" }).success).toBe(true);
    expect(approvalDecision.safeParse({ approve: false, note: "" }).success).toBe(false);
    expect(approvalDecision.safeParse({ approve: true, note: "x".repeat(301) }).success).toBe(false);
  });
});

describe("break-glass", () => {
  it("the account needs a long password", () => {
    const ok = { email: "e@meno.test", fullName: "Emergency", password: "x".repeat(20) };
    expect(breakGlassAccount.safeParse(ok).success).toBe(true);
    expect(breakGlassAccount.safeParse({ ...ok, password: "x".repeat(19) }).success).toBe(false);
    expect(breakGlassAccount.safeParse({ ...ok, email: "nope" }).success).toBe(false);
  });
  it("signing in needs a reason", () => {
    const ok = { email: "e@meno.test", password: "secret", reason: "Nobody can sign in" };
    expect(breakGlassLogin.safeParse(ok).success).toBe(true);
    expect(breakGlassLogin.safeParse({ ...ok, reason: "short" }).success).toBe(false);
  });
});

describe("keys and settings", () => {
  it("a key needs a name up to 60 characters", () => {
    expect(securityKeyLabel.safeParse({ label: "" }).success).toBe(false);
    expect(securityKeyLabel.safeParse({ label: "x".repeat(61) }).success).toBe(false);
    expect(securityKeyLabel.safeParse({ label: "Desk key" }).success).toBe(true);
  });
  it("a setting is a whole number from 0 to 100000", () => {
    expect(privilegedSettingEdit.safeParse({ value: "60" }).success).toBe(true);
    expect(privilegedSettingEdit.safeParse({ value: "1.5" }).success).toBe(false);
    expect(privilegedSettingEdit.safeParse({ value: "100001" }).success).toBe(false);
  });
});
