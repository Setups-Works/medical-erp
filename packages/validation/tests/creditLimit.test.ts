import { describe, expect, it } from "vitest";
import { CREDIT_DAYS_MESSAGE, CREDIT_LIMIT_MESSAGE, CREDIT_OVERRIDE_AMOUNT_MESSAGE, CREDIT_REASON_MESSAGE, creditOverrideForm, creditTermsForm } from "../src/creditLimit";

const messages = (r: { success: boolean; error?: { issues: { message: string }[] } }) => (r.success ? [] : (r.error?.issues ?? []).map((i) => i.message));

describe("creditTermsForm", () => {
  it("accepts a limit and days with a reason, and empties (no limit, no days)", () => {
    expect(creditTermsForm.safeParse({ creditLimit: "2500.50", creditDays: "45", reason: "Good payer" }).success).toBe(true);
    expect(creditTermsForm.safeParse({ creditLimit: "", creditDays: "", reason: "Cash only now" }).success).toBe(true);
    expect(creditTermsForm.safeParse({ creditLimit: "0", creditDays: "0", reason: "Stop credit" }).success).toBe(true);
    expect(creditTermsForm.safeParse({ creditLimit: "999999999999.99", creditDays: "365", reason: "abc" }).success).toBe(true);
  });

  it("refuses a bad limit, in the API's words", () => {
    for (const bad of ["abc", "-5", "1.234", "1,000", "1234567890123"]) {
      expect(messages(creditTermsForm.safeParse({ creditLimit: bad, creditDays: "", reason: "Valid reason" }))).toEqual([CREDIT_LIMIT_MESSAGE]);
    }
  });

  it("refuses days outside 0 to 365", () => {
    for (const bad of ["366", "-1", "1.5", "abc", "1000"]) {
      expect(messages(creditTermsForm.safeParse({ creditLimit: "", creditDays: bad, reason: "Valid reason" }))).toEqual([CREDIT_DAYS_MESSAGE]);
    }
  });

  it("needs a reason of 3 to 200 characters", () => {
    for (const bad of ["", "  ", "ab", "x".repeat(201)]) {
      expect(messages(creditTermsForm.safeParse({ creditLimit: "1", creditDays: "", reason: bad }))).toEqual([CREDIT_REASON_MESSAGE]);
    }
    expect(creditTermsForm.safeParse({ creditLimit: "1", creditDays: "", reason: "x".repeat(200) }).success).toBe(true);
  });
});

describe("creditOverrideForm", () => {
  it("accepts a bill value above 0, hours and a reason", () => {
    expect(creditOverrideForm.safeParse({ amount: "500", hours: "24", reason: "Urgent order" }).success).toBe(true);
    expect(creditOverrideForm.safeParse({ amount: "0.50", hours: "1", reason: "Urgent order" }).success).toBe(true);
  });

  it("refuses zero, negative, too many decimals and words", () => {
    for (const bad of ["0", "0.00", "-1", "1.234", "abc", ""]) {
      expect(messages(creditOverrideForm.safeParse({ amount: bad, hours: "4", reason: "Valid reason" }))).toEqual([CREDIT_OVERRIDE_AMOUNT_MESSAGE]);
    }
  });
});
