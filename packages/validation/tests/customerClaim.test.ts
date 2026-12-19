import { describe, expect, it } from "vitest";
import { type CustomerClaimPolicy, customerClaimFormFor, resolveCustomerClaimFormFor } from "../src/customerClaim";

const line = { itemId: "i1", itemName: "Sample medicine", batchNo: "B1", expiryDate: "", qty: "10", rate: "12.5", notes: "" };
const claim = { customerId: "c1", branchId: "", claimType: "DAMAGE", invoiceRef: "", invoiceDate: "", notes: "", lines: [line] };
const schema = customerClaimFormFor();
const messages = (s: { safeParse: (v: unknown) => { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } } }, v: unknown) => {
  const r = s.safeParse(v);
  return r.success ? [] : (r.error?.issues ?? []).map((i) => `${i.path.join(".")}: ${i.message}`);
};

describe("customerClaimForm", () => {
  it("accepts a plain claim, with or without a batch", () => {
    expect(schema.safeParse(claim).success).toBe(true);
    expect(schema.safeParse({ ...claim, lines: [{ ...line, batchNo: "" }] }).success).toBe(true);
  });

  it("needs a customer, a type and a line", () => {
    expect(messages(schema, { ...claim, customerId: "", claimType: "", lines: [] })).toEqual([
      "customerId: Choose a customer.",
      "claimType: Choose what the claim is for.",
      "lines: Add at least one medicine to the claim.",
    ]);
  });

  it("checks quantity and rate shape", () => {
    expect(messages(schema, { ...claim, lines: [{ ...line, qty: "0" }] })[0]).toContain("lines.0.qty");
    expect(messages(schema, { ...claim, lines: [{ ...line, qty: "1.2345" }] })[0]).toContain("lines.0.qty");
    expect(messages(schema, { ...claim, lines: [{ ...line, rate: "1000000" }] })[0]).toContain("lines.0.rate");
  });

  it("refuses the same medicine and batch twice, and the same medicine twice with no batch", () => {
    expect(messages(schema, { ...claim, lines: [line, { ...line, batchNo: " b1 " }] })[0]).toContain("lines.1.batchNo");
    expect(messages(schema, { ...claim, lines: [{ ...line, batchNo: "" }, { ...line, batchNo: "  " }] })[0]).toContain("lines.1.batchNo");
    expect(schema.safeParse({ ...claim, lines: [line, { ...line, batchNo: "B2" }, { ...line, batchNo: "" }] }).success).toBe(true);
  });

  it("limits the bill number, notes and batch from the API's own limits", () => {
    const tight = customerClaimFormFor({ invoiceRefMaxLength: 5, notesMaxLength: 10, batchNoMaxLength: 3, maxLines: 1 });
    expect(messages(tight, { ...claim, invoiceRef: "123456", notes: "x".repeat(11), lines: [line, { ...line, batchNo: "B22" }] })).toEqual([
      "invoiceRef: The bill number can be up to 5 characters.",
      "notes: Notes can be up to 10 characters.",
      "lines: A claim can have at most 1 lines. Split it into two claims.",
    ]);
    expect(messages(tight, { ...claim, lines: [{ ...line, batchNo: "B123" }] })[0]).toContain("lines.0.batchNo");
  });

  it("asks for the branch only when the person works at several", () => {
    expect(customerClaimFormFor({ branchRequired: true }).safeParse(claim).success).toBe(false);
    expect(customerClaimFormFor({ branchRequired: true }).safeParse({ ...claim, branchId: "b1" }).success).toBe(true);
  });
});

describe("expiry and breakage returns (RET-05)", () => {
  const on: CustomerClaimPolicy = { expiryEnabled: true, expiryDaysBefore: 90, expiryDaysAfter: 30, breakageEnabled: true, breakageDays: 7 };
  const today = "2026-12-19";
  const form = (policy: CustomerClaimPolicy | undefined) => customerClaimFormFor({ policy, today });
  const expiry = (date: string) => ({ ...claim, claimType: "EXPIRY_RETURN", lines: [{ ...line, expiryDate: date }] });
  const breakage = (date: string) => ({ ...claim, claimType: "BREAKAGE_RETURN", invoiceDate: date });

  it("needs the expiry date of every line and keeps it inside the tenant's window", () => {
    expect(messages(form(on), expiry(""))).toEqual(["lines.0.expiryDate: Enter the expiry date of the batch."]);
    expect(form(on).safeParse(expiry("2027-03-19")).success).toBe(true); // 90 days ahead
    expect(messages(form(on), expiry("2027-03-20"))[0]).toContain("expires within 90 days");
    expect(form(on).safeParse(expiry("2026-11-19")).success).toBe(true); // 30 days ago
    expect(messages(form(on), expiry("2026-11-18"))[0]).toContain("expired up to 30 days ago");
  });

  it("needs the bill date of a breakage return, within the window and never in the future", () => {
    expect(messages(form(on), breakage(""))).toEqual(["invoiceDate: Enter the date of the retailer's bill."]);
    expect(form(on).safeParse(breakage("2026-12-12")).success).toBe(true); // 7 days ago
    expect(messages(form(on), breakage("2026-12-11"))[0]).toContain("within 7 days of the bill");
    expect(messages(form(on), breakage("2026-12-20"))[0]).toContain("can't be after today");
  });

  it("refuses the type while the policy is off", () => {
    const off = { ...on, expiryEnabled: false, breakageEnabled: false };
    expect(messages(form(off), expiry("2026-12-30"))).toEqual(["claimType: Expiry returns from retailers are not switched on. Ask the owner to turn them on in Settings."]);
    expect(messages(form(off), breakage("2026-12-18"))).toEqual(["claimType: Breakage returns from retailers are not switched on. Ask the owner to turn them on in Settings."]);
  });
});

describe("resolveCustomerClaimForm", () => {
  const s = resolveCustomerClaimFormFor({ claimDate: "2026-12-10", today: "2026-12-19" });
  it("accepts a credit note dated between the claim and today", () => expect(s.safeParse({ creditNoteNo: "CN-1", creditNoteDate: "2026-12-15", creditAmount: "100.5" }).success).toBe(true));
  it("refuses a date outside that range, an empty number and a zero amount", () => {
    expect(messages(s, { creditNoteNo: "CN-1", creditNoteDate: "2026-12-20", creditAmount: "1" })).toEqual(["creditNoteDate: The credit note date can't be after today."]);
    expect(messages(s, { creditNoteNo: "CN-1", creditNoteDate: "2026-12-09", creditAmount: "1" })).toEqual(["creditNoteDate: The credit note date can't be before the claim was recorded."]);
    expect(messages(s, { creditNoteNo: " ", creditNoteDate: "2026-12-15", creditAmount: "0" })).toHaveLength(2);
  });
});
