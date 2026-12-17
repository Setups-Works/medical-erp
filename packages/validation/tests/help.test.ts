import { describe, expect, it } from "vitest";
import { callRequestForm, supportAccessForm } from "../src/help";

const call = callRequestForm({ windowCodes: ["MORNING", "EVENING"], minDate: "2026-12-17", maxDate: "2027-01-16" });
const okCall = { preferredDate: "2026-12-20", window: "MORNING", phone: "98765 43210", language: "", note: "" };

describe("callRequestForm", () => {
  it("accepts a day inside the window, a configured time and a mobile number (spaces and +91 are dropped)", () => {
    const r = call.safeParse({ ...okCall, phone: "+91 98765-43210", note: "  after 5  " });
    expect(r.success).toBe(true);
    if (r.success) {
      expect(r.data.phone).toBe("9876543210");
      expect(r.data.note).toBe("after 5");
    }
  });
  it("takes the first and the last allowed day, and refuses the days outside", () => {
    expect(call.safeParse({ ...okCall, preferredDate: "2026-12-17" }).success).toBe(true);
    expect(call.safeParse({ ...okCall, preferredDate: "2027-01-16" }).success).toBe(true);
    expect(call.safeParse({ ...okCall, preferredDate: "2026-12-16" }).success).toBe(false);
    expect(call.safeParse({ ...okCall, preferredDate: "2027-01-17" }).success).toBe(false);
    expect(call.safeParse({ ...okCall, preferredDate: "" }).success).toBe(false);
  });
  it("refuses a time that is not offered, a bad phone and a long or control-character note", () => {
    expect(call.safeParse({ ...okCall, window: "NIGHT" }).success).toBe(false);
    expect(call.safeParse({ ...okCall, phone: "1234567890" }).success).toBe(false);
    expect(call.safeParse({ ...okCall, note: "a".repeat(301) }).success).toBe(false);
    expect(call.safeParse({ ...okCall, note: "a".repeat(300) }).success).toBe(true);
    expect(call.safeParse({ ...okCall, note: "one\ntwo" }).success).toBe(false);
  });
});

const access = supportAccessForm({ minHours: 1, maxHours: 168 });
const okAccess = { scope: "VIEW", grantedToKind: "SUPPORT", hours: "24", note: "" };

describe("supportAccessForm", () => {
  it("needs an explicit scope and recipient and whole hours inside the configured limits", () => {
    const r = access.safeParse(okAccess);
    expect(r.success).toBe(true);
    if (r.success) expect(r.data.hours).toBe(24);
    expect(access.safeParse({ ...okAccess, scope: "" }).success).toBe(false);
    expect(access.safeParse({ ...okAccess, scope: "EDIT" }).success).toBe(false);
    expect(access.safeParse({ ...okAccess, grantedToKind: "" }).success).toBe(false);
    for (const hours of ["0", "169", "1.5", "-3", "abc", ""]) expect(access.safeParse({ ...okAccess, hours }).success).toBe(false);
    for (const hours of ["1", "168"]) expect(access.safeParse({ ...okAccess, hours }).success).toBe(true);
  });
  it("keeps the note to 200 characters without control characters", () => {
    expect(access.safeParse({ ...okAccess, note: "a".repeat(200) }).success).toBe(true);
    expect(access.safeParse({ ...okAccess, note: "a".repeat(201) }).success).toBe(false);
    expect(access.safeParse({ ...okAccess, note: "tab\there" }).success).toBe(false);
  });
});
