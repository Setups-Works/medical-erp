import { describe, expect, it } from "vitest";
import { partyForm, partyMergeForm, toPartyRequest, type PartyFormInput } from "../src/party";

const rules = { REGULAR: "REQUIRED", UNREGISTERED: "NOT_ALLOWED" } as const;
const codes = { primary: "PRIMARY", billing: "BILLING", drug: "DRUG", fssai: "FSSAI" };
const schema = partyForm(rules, codes);

// Synthetic GSTIN with a correct check character (27 = Maharashtra).
const GSTIN = "27AAAAA0000A1Z2";

const base = (): PartyFormInput => ({
  code: "",
  name: "Example Distributors",
  printName: "",
  kind: "DISTRIBUTOR",
  registrationType: "REGULAR",
  gstin: GSTIN,
  rateMode: "EXCLUSIVE",
  creditDays: "30",
  creditLimit: "",
  contacts: [{ type: "PRIMARY", person: "Primary Person", designation: "", email: "", mobile: "9876543210", officeNo: "" }],
  addresses: [{ type: "BILLING", name: "", line1: "1 Example Street", line2: "", pincode: "400001", stateCode: "27", district: "", city: "Example City" }],
  licences: [],
});

const firstMessage = (v: PartyFormInput) => {
  const r = schema.safeParse(v);
  return r.success ? null : r.error.issues[0]?.message;
};

describe("partyForm", () => {
  it("accepts a complete party and builds the request", () => {
    const r = schema.safeParse(base());
    expect(r.success).toBe(true);
    if (r.success) {
      const req = toPartyRequest(r.data);
      expect(req.code).toBeUndefined();
      expect(req.creditDays).toBe(30);
      expect(req.contacts[0]?.mobile).toBe("9876543210");
    }
  });

  it("needs no address only where the form says it is optional (POS new customer)", () => {
    const person: PartyFormInput = { ...base(), registrationType: "UNREGISTERED", gstin: "", addresses: [] };
    expect(firstMessage(person)).toBe("Add the billing address.");
    const r = partyForm(rules, codes, { addressOptional: true }).safeParse(person);
    expect(r.success && toPartyRequest(r.data).addresses).toEqual([]);
  });

  it("follows the GSTIN rule of the registration type", () => {
    expect(firstMessage({ ...base(), gstin: "" })).toMatch(/needs one/);
    expect(firstMessage({ ...base(), registrationType: "UNREGISTERED" })).toMatch(/no GSTIN/);
    expect(firstMessage({ ...base(), gstin: "27AAAAA0000A1Z5" })).toMatch(/typing mistake/);
    expect(schema.safeParse({ ...base(), registrationType: "UNREGISTERED", gstin: "" }).success).toBe(true);
  });

  it("needs one primary contact with a mobile and one billing address in the GSTIN state", () => {
    const b = base();
    expect(firstMessage({ ...b, contacts: [{ ...b.contacts[0]!, type: "ACCOUNTS" }] })).toBe("Add one primary contact.");
    expect(firstMessage({ ...b, contacts: [{ ...b.contacts[0]!, mobile: "" }] })).toBe("The primary contact needs a mobile number.");
    expect(firstMessage({ ...b, contacts: [{ ...b.contacts[0]!, mobile: "1234567890" }] })).toMatch(/10-digit mobile/);
    expect(firstMessage({ ...b, addresses: [{ ...b.addresses[0]!, type: "SHIPPING" }] })).toBe("Add the billing address.");
    expect(firstMessage({ ...b, addresses: [{ ...b.addresses[0]!, stateCode: "33" }] })).toMatch(/doesn't match the GSTIN state/);
    expect(firstMessage({ ...b, addresses: [{ ...b.addresses[0]!, pincode: "040001" }] })).toBe("Enter a 6-digit PIN code.");
  });

  it("checks licence rows", () => {
    const l = { kind: "DRUG", form: "20B", number: "DL-001", validFrom: "2024-01-01", validTo: "2030-01-01" };
    expect(schema.safeParse({ ...base(), licences: [l] }).success).toBe(true);
    expect(firstMessage({ ...base(), licences: [{ ...l, form: "" }] })).toBe("Choose the form of the drug licence.");
    expect(firstMessage({ ...base(), licences: [{ ...l, kind: "FSSAI", form: "" }] })).toBe("FSSAI licence numbers have 14 digits.");
    expect(firstMessage({ ...base(), licences: [{ ...l, validTo: "2023-01-01" }] })).toBe("A licence can't start after it ends.");
    expect(firstMessage({ ...base(), licences: [l, l] })).toBe("This licence is listed twice.");
  });
});

describe("partyMergeForm", () => {
  const keepId = "0190b3a4-7c1e-7a2b-8d3f-4e5a6b7c8d9e";
  const mergeId = "0190b3a4-7c1e-7a2b-8d3f-4e5a6b7c8d9f";
  const ok = { keepId, mergeId, keepVersion: 0, mergeVersion: 3 };
  const messages = (r: ReturnType<typeof partyMergeForm.safeParse>) => (r.success ? [] : r.error.issues.map((i) => i.message));

  it("accepts two different ids with versions from zero up, with or without the GSTIN confirmation", () => {
    expect(partyMergeForm.safeParse(ok).success).toBe(true);
    expect(partyMergeForm.parse({ ...ok, confirmGstinDiffers: true }).confirmGstinDiffers).toBe(true);
  });

  it("asks for both parties in the backend's words", () => {
    const m = messages(partyMergeForm.safeParse({ ...ok, keepId: "", mergeId: "not-an-id" }));
    expect(m).toContain("Choose the party to keep.");
    expect(m).toContain("Choose the party to merge.");
  });

  it("refuses the same party twice", () => {
    const r = partyMergeForm.safeParse({ ...ok, mergeId: keepId });
    expect(messages(r)).toEqual(["Pick two different parties to merge."]);
  });

  it("refuses a negative, fractional or missing version", () => {
    expect(messages(partyMergeForm.safeParse({ ...ok, keepVersion: -1 }))).toContain("Reload the parties and try again.");
    expect(partyMergeForm.safeParse({ ...ok, mergeVersion: 1.5 }).success).toBe(false);
    expect(messages(partyMergeForm.safeParse({ ...ok, keepVersion: undefined }))).toContain("Reload the parties and try again.");
  });

  it("refuses a confirmation that is not a boolean", () => {
    expect(partyMergeForm.safeParse({ ...ok, confirmGstinDiffers: "yes" }).success).toBe(false);
  });
});
