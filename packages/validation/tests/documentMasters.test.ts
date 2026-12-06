import { describe, expect, it } from "vitest";
import { documentMasterForm, emptyDocumentMasterForm, masterMobileDigits } from "../src/documentMasters";

const form = (over: Partial<typeof emptyDocumentMasterForm>) => ({ ...emptyDocumentMasterForm, ...over });
const firstMessage = (kind: Parameters<typeof documentMasterForm>[0], over: Partial<typeof emptyDocumentMasterForm>) => {
  const r = documentMasterForm(kind).safeParse(form(over));
  return r.success ? null : `${String(r.error.issues[0]?.path[0])}: ${r.error.issues[0]?.message}`;
};

describe("document masters (DOC-04)", () => {
  it("salesman needs a code and a name; mobile, email and commission are optional", () => {
    expect(firstMessage("salesmen", { name: "Ravi" })).toBe("code: Enter a code.");
    expect(firstMessage("salesmen", { code: "bad code", name: "Ravi" })).toBe("code: Use 1 to 10 letters or digits.");
    expect(firstMessage("salesmen", { code: "rv1", name: "Ravi" })).toBeNull();
    expect(firstMessage("salesmen", { code: "RV1", name: "" })).toBe("name: Enter a name.");
    expect(firstMessage("salesmen", { code: "RV1", name: "x".repeat(101) })).toBe("name: Keep it under 100 characters, with no special characters.");
  });

  it("commission is 0 to 100 with up to 2 decimals", () => {
    for (const ok of ["", "0", "2.5", "100", "100.00", "99.99"]) expect(firstMessage("salesmen", { code: "A", name: "A", commissionPercent: ok })).toBeNull();
    for (const bad of ["100.01", "-1", "1.234", "ten", "1,5", "1000"]) expect(firstMessage("salesmen", { code: "A", name: "A", commissionPercent: bad })).toBe("commissionPercent: Enter a percent from 0 to 100, with up to 2 decimals.");
  });

  it("mobile accepts the usual ways of typing a number", () => {
    expect(masterMobileDigits("+91 98765-43210")).toBe("9876543210");
    expect(masterMobileDigits("09876543210")).toBe("9876543210");
    expect(firstMessage("salesmen", { code: "A", name: "A", mobile: "98765 43210" })).toBeNull();
    expect(firstMessage("salesmen", { code: "A", name: "A", mobile: "12345" })).toBe("mobile: Enter a 10-digit mobile number starting with 6, 7, 8 or 9.");
    expect(firstMessage("salesmen", { code: "A", name: "A", email: "nope" })).toBe("email: Enter a valid email address.");
  });

  it("a transporter's GSTIN is optional but checked", () => {
    expect(firstMessage("transporters", { name: "Speed Cargo" })).toBeNull();
    expect(firstMessage("transporters", { name: "Speed Cargo", gstin: "33abcde1234f1z7" })).toBeNull();
    expect(firstMessage("transporters", { name: "Speed Cargo", gstin: "33ABCDE1234F1Z8" })).toBe("gstin: This GSTIN has a typing mistake: the last character doesn't match.");
    expect(firstMessage("transporters", { name: "Speed Cargo", gstin: "123" })).toBe("gstin: Enter the 15-character GSTIN, for example 33AAJCN0778N1ZZ.");
  });

  it("terms need a title and a text; narrations only a text; payment modes a code and a short name", () => {
    expect(firstMessage("terms-and-conditions", { name: "Returns" })).toBe("body: Enter the terms.");
    expect(firstMessage("terms-and-conditions", { name: "Returns", body: "y".repeat(2001) })).toBe("body: Keep it under 2000 characters.");
    expect(firstMessage("terms-and-conditions", { name: "", body: "x" })).toBe("name: Enter a title.");
    expect(firstMessage("narrations", { name: "" })).toBe("name: Enter the narration.");
    expect(firstMessage("narrations", { name: "Being goods sold on credit" })).toBeNull();
    expect(firstMessage("payment-modes", { code: "UPI", name: "p".repeat(61) })).toBe("name: Keep it under 60 characters, with no special characters.");
    expect(firstMessage("payment-modes", { name: "UPI" })).toBe("code: Enter a code.");
  });

  it("ignores fields a kind doesn't carry", () => {
    expect(firstMessage("narrations", { name: "Cash sale", code: "!!", mobile: "x", commissionPercent: "999", gstin: "bad" })).toBeNull();
  });
});
