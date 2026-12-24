import { describe, expect, it } from "vitest";
import { choosePlanForm } from "@marunthagam/validation";
import { planSummary } from "@/features/onboarding/utils";

describe("planSummary (PLT-14)", () => {
  it("lists the limits of a plan", () => {
    expect(planSummary({ maxUsers: 5, maxBranches: 2, maxInvoicesPerMonth: 1000 })).toBe("5 users · 2 branches · 1000 invoices a month");
  });
  it("shows a missing limit as unlimited", () => {
    expect(planSummary({ maxUsers: 3 })).toBe("3 users · Unlimited branches · Unlimited invoices a month");
    expect(planSummary({ maxUsers: null, maxBranches: null })).toBe("Unlimited users · Unlimited branches · Unlimited invoices a month");
  });
});

describe("choosePlanForm", () => {
  it("needs a plan", () => {
    const r = choosePlanForm.safeParse({ planId: "" });
    expect(r.success).toBe(false);
    expect(r.error?.issues[0]?.message).toBe("Choose a plan.");
  });
  it("accepts a chosen plan", () => {
    expect(choosePlanForm.safeParse({ planId: "abc" }).success).toBe(true);
  });
});
