import { describe, expect, it } from "vitest";
import { approvalNoteForm, approvalRejectForm, approvalRuleForm } from "@marunthagam/validation";

describe("approval rule and notes (PLT-19)", () => {
  it("the value is 0 or more with up to 2 decimals", () => {
    const ok = (threshold: string) => approvalRuleForm.safeParse({ enabled: true, threshold, allowSelfApproval: false }).success;
    expect(ok("0")).toBe(true);
    expect(ok("250.50")).toBe(true);
    expect(ok("-5")).toBe(false);
    expect(ok("1.234")).toBe(false);
    expect(ok("")).toBe(false);
    expect(ok("12345678901")).toBe(false);
  });
  it("a rejection needs 3 to 200 characters", () => {
    expect(approvalRejectForm.safeParse({ note: "no" }).success).toBe(false);
    expect(approvalRejectForm.safeParse({ note: "Too much" }).success).toBe(true);
    expect(approvalRejectForm.safeParse({ note: "x".repeat(201) }).success).toBe(false);
  });
  it("a note on an approval is optional but not one letter", () => {
    expect(approvalNoteForm.safeParse({ note: "" }).success).toBe(true);
    expect(approvalNoteForm.safeParse({ note: "ok" }).success).toBe(false);
    expect(approvalNoteForm.safeParse({ note: "Within budget" }).success).toBe(true);
  });
});
