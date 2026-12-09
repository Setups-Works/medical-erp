import { describe, expect, it } from "vitest";
import { settleSupplierClaimFormFor, supplierClaimFormFor, supplierClaimReasonFormFor } from "../src/supplierClaim";

const line = { itemId: "i1", itemName: "Sample medicine", batchNo: "B1", expiryDate: "2026-10-31", qty: "10", rate: "12.5", notes: "" };
const claim = { supplierId: "s1", branchId: "", claimType: "EXPIRY", notes: "", lines: [line] };
const schema = supplierClaimFormFor();
const messages = (s: { safeParse: (v: unknown) => { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } } }, v: unknown) => {
  const r = s.safeParse(v);
  return r.success ? [] : (r.error?.issues ?? []).map((i) => `${i.path.join(".")}: ${i.message}`);
};

describe("supplierClaimForm", () => {
  it("accepts a plain claim", () => expect(schema.safeParse(claim).success).toBe(true));

  it("needs a supplier, a type and a line", () => {
    expect(messages(schema, { ...claim, supplierId: "", claimType: "", lines: [] })).toEqual([
      "supplierId: Choose a supplier.",
      "claimType: Choose what the claim is for.",
      "lines: Add at least one batch to the claim.",
    ]);
  });

  it("checks quantity and rate shape", () => {
    expect(messages(schema, { ...claim, lines: [{ ...line, qty: "0" }] })[0]).toContain("lines.0.qty");
    expect(messages(schema, { ...claim, lines: [{ ...line, qty: "1.2345" }] })[0]).toContain("lines.0.qty");
    expect(messages(schema, { ...claim, lines: [{ ...line, rate: "1000000" }] })[0]).toContain("lines.0.rate");
  });

  it("refuses the same medicine, batch and expiry twice (batch ignores case and spaces)", () => {
    const m = messages(schema, { ...claim, lines: [line, { ...line, batchNo: " b1 " }] });
    expect(m).toEqual([expect.stringContaining("lines.1.batchNo")]);
  });

  it("limits lines to the API's maxLines and asks for a branch when required", () => {
    expect(supplierClaimFormFor({ maxLines: 1 }).safeParse({ ...claim, lines: [line, { ...line, batchNo: "B2" }] }).success).toBe(false);
    expect(messages(supplierClaimFormFor({ branchRequired: true }), claim)).toEqual(["branchId: Choose the branch the claim is raised from."]);
  });
});

describe("settleSupplierClaimForm", () => {
  const s = settleSupplierClaimFormFor({ claimDate: "2026-12-01", today: "2026-12-06" });
  const ok = { creditNoteNo: "CN-1", creditNoteDate: "2026-12-05", creditAmount: "100.5" };
  it("accepts a credit note that differs from the claim", () => expect(s.safeParse(ok).success).toBe(true));
  it("needs every field", () => expect(messages(s, { creditNoteNo: " ", creditNoteDate: "", creditAmount: "" })).toHaveLength(3));
  it("keeps the date between the claim date and today", () => {
    expect(messages(s, { ...ok, creditNoteDate: "2026-12-07" })).toEqual(["creditNoteDate: The credit note date can't be after today."]);
    expect(messages(s, { ...ok, creditNoteDate: "2026-11-30" })).toEqual(["creditNoteDate: The credit note date can't be before the claim was raised."]);
  });
  it("refuses a zero amount", () => expect(messages(s, { ...ok, creditAmount: "0" })[0]).toContain("creditAmount"));
});

describe("supplierClaimReasonForm", () => {
  const s = supplierClaimReasonFormFor(10, "refusing this claim");
  it("needs a reason within the limit", () => {
    expect(s.safeParse({ reason: "Past return window" }).success).toBe(false);
    expect(messages(s, { reason: " " })).toEqual(["reason: Say why you are refusing this claim."]);
    expect(s.safeParse({ reason: "Too late" }).success).toBe(true);
  });
});
