/**
 * Add supplier / Add customer (PTY-01/02/03, PTY-16 to PTY-19, PTY-24). Same rules and words as `PartyInput` and
 * `PartyAddService` in marunthagam-api (the backend wins when they differ). Option lists (types, registration types and their
 * GSTIN rule, contact / address / licence kinds) come from GET /api/v1/party-options, never from this file (rule 13):
 * the schema is built from them with `partyForm(rules)`.
 */
import { z } from "zod";
import { MONEY_INPUT_PATTERN, PIN_PATTERN, checkGstin, GSTIN_MESSAGES, FSSAI_PATTERN, INDIAN_MOBILE_PATTERN, gstinStateCode } from "./fields";

const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;
const OFFICE = /^[0-9 ()+-]{6,20}$/;
const CODE = /^[A-Za-z0-9/_-]{1,30}$/;
// eslint-disable-next-line no-control-regex
const CONTROL = /[\u0000-\u001f\u007f]/;

export const PARTY_MAX_CONTACTS = 20;
export const PARTY_MAX_ADDRESSES = 20;
export const PARTY_MAX_LICENCES = 30;

/** What a registration type says about the GSTIN (from the API). */
export type GstinRule = "REQUIRED" | "OPTIONAL" | "NOT_ALLOWED";
export type RegistrationRules = Record<string, GstinRule>;

const text = (max: number, tooLong: string) =>
  z
    .string()
    .trim()
    .max(max, tooLong)
    .refine((v) => !CONTROL.test(v), "Name can't contain control characters.");

const contact = z.object({
  type: z.string().min(1, "Choose the contact type."),
  person: text(100, "Keep the name under 100 characters.").pipe(z.string().min(1, "Enter the contact person's name.")),
  designation: text(100, "Keep the designation under 100 characters."),
  email: z.string().trim().toLowerCase().max(254, "Keep the email under 254 characters.").refine((v) => v === "" || EMAIL.test(v), "Enter a valid email address."),
  mobile: z
    .string()
    .transform((v) => v.replace(/[\s-]/g, "").replace(/^(\+91|0)/, ""))
    .refine((v) => v === "" || INDIAN_MOBILE_PATTERN.test(v), "Enter a 10-digit mobile number starting with 6, 7, 8 or 9."),
  officeNo: z.string().trim().refine((v) => v === "" || OFFICE.test(v), "Office number can use digits, spaces, + ( ) - only, 6 to 20 characters."),
});

const address = z.object({
  type: z.string().min(1, "Choose the address type."),
  name: text(100, "Keep the name under 100 characters."),
  line1: text(200, "Keep the address under 200 characters.").pipe(z.string().min(1, "Enter the address.")),
  line2: text(200, "Keep the address under 200 characters."),
  pincode: z.string().trim().refine((v) => PIN_PATTERN.test(v), "Enter a 6-digit PIN code."),
  stateCode: z.string().min(1, "Choose the state."),
  district: text(100, "Keep the district under 100 characters."),
  city: text(100, "Keep the city under 100 characters.").pipe(z.string().min(1, "Enter the city.")),
});

const licence = z.object({
  kind: z.string().min(1, "Choose the licence kind."),
  form: z.string(),
  number: z.string().trim().min(3, "Licence numbers have 3 to 40 characters.").max(40, "Licence numbers have 3 to 40 characters.").refine((v) => !CONTROL.test(v), "Name can't contain control characters."),
  validFrom: z.string(),
  validTo: z.string().min(1, "Enter the date the licence is valid to."),
});

/**
 * The form schema. `rules` maps each registration type code to its GSTIN rule; `drugKind` is the licence kind code
 * that carries a form (the API's DRUG), `fssaiKind` the one with 14 digits, `primaryType` / `billingType` the contact
 * and address types that must appear exactly once. They are passed in because the codes are data, not literals here.
 * `addressOptional` (the POS new-customer form): no address row at all is accepted.
 */
export function partyForm(rules: RegistrationRules, codes: { primary: string; billing: string; drug: string; fssai: string }, { addressOptional = false } = {}) {
  return z
    .object({
      code: z.string().trim().refine((v) => v === "" || CODE.test(v), "Code can use letters, digits, / _ - only, up to 30 characters."),
      name: text(200, "Name can be up to 200 characters.").pipe(z.string().min(1, "Name is required.")),
      printName: text(200, "Print name can be up to 200 characters."),
      kind: z.string().min(1, "Choose the type."),
      registrationType: z.string().min(1, "Choose the GST registration type."),
      gstin: z.string().transform((v) => v.trim().toUpperCase()),
      rateMode: z.string(),
      creditDays: z.string().trim().refine((v) => v === "" || /^[0-9]{1,4}$/.test(v), "Credit days is a whole number from 0 to 9999."),
      creditLimit: z.string().trim().refine((v) => v === "" || MONEY_INPUT_PATTERN.test(v), "Enter an amount like 2500 or 2500.50."),
      contacts: z.array(contact).min(1, "Add at least one contact.").max(PARTY_MAX_CONTACTS, "Up to 20 contacts."),
      addresses: z.array(address).min(addressOptional ? 0 : 1, "Add the billing address.").max(PARTY_MAX_ADDRESSES, "Up to 20 addresses."),
      licences: z.array(licence).max(PARTY_MAX_LICENCES, "Up to 30 licences."),
    })
    .superRefine((v, ctx) => {
      const add = (path: (string | number)[], message: string) => ctx.addIssue({ code: z.ZodIssueCode.custom, path, message });
      const rule = rules[v.registrationType];
      if (v.gstin === "") {
        if (rule === "REQUIRED") add(["gstin"], "Enter the GSTIN: this registration type needs one.");
      } else if (rule === "NOT_ALLOWED") {
        add(["gstin"], "This registration type has no GSTIN. Clear it or change the registration type.");
      } else {
        const problem = checkGstin(v.gstin);
        if (problem) add(["gstin"], GSTIN_MESSAGES[problem]);
      }
      const primaries = v.contacts.map((c, i) => [c, i] as const).filter(([c]) => c.type === codes.primary);
      if (primaries.length === 0 && v.contacts.length > 0) add(["contacts"], "Add one primary contact.");
      if (primaries.length > 1) add(["contacts"], "Only one contact can be the primary contact.");
      primaries.forEach(([c, i]) => {
        if (c.mobile === "") add(["contacts", i, "mobile"], "The primary contact needs a mobile number.");
      });
      const billings = v.addresses.map((a, i) => [a, i] as const).filter(([a]) => a.type === codes.billing);
      if (billings.length === 0 && v.addresses.length > 0) add(["addresses"], "Add the billing address.");
      if (billings.length > 1) add(["addresses"], "A party has one billing address.");
      if (v.gstin !== "" && checkGstin(v.gstin) === null) {
        billings.forEach(([a, i]) => {
          if (a.stateCode && a.stateCode !== gstinStateCode(v.gstin)) add(["addresses", i, "stateCode"], "The billing address state doesn't match the GSTIN state.");
        });
      }
      const seen = new Set<string>();
      v.licences.forEach((l, i) => {
        if (l.kind === codes.drug && l.form === "") add(["licences", i, "form"], "Choose the form of the drug licence.");
        if (l.kind !== codes.drug && l.form !== "") add(["licences", i, "form"], "Only a drug licence has a form.");
        if (l.kind === codes.fssai && !FSSAI_PATTERN.test(l.number)) add(["licences", i, "number"], "FSSAI licence numbers have 14 digits.");
        if (l.validFrom && l.validTo && l.validFrom > l.validTo) add(["licences", i, "validTo"], "A licence can't start after it ends.");
        const key = `${l.kind}|${l.form}|${l.number.toLowerCase()}`;
        if (seen.has(key)) add(["licences", i, "number"], "This licence is listed twice.");
        seen.add(key);
      });
    });
}

export type PartyFormInput = z.input<ReturnType<typeof partyForm>>;
export type PartyFormValues = z.output<ReturnType<typeof partyForm>>;

/** Empty box = not sent (the API reads an absent field as not given). */
const orNull = (v: string) => (v === "" ? undefined : v);

/** The request body of POST /api/v1/suppliers and /api/v1/customers from the validated form. */
export function toPartyRequest(v: PartyFormValues) {
  return {
    code: orNull(v.code),
    name: v.name,
    printName: orNull(v.printName),
    kind: v.kind,
    registrationType: v.registrationType,
    gstin: orNull(v.gstin),
    rateMode: orNull(v.rateMode),
    creditDays: v.creditDays === "" ? undefined : Number(v.creditDays),
    creditLimit: orNull(v.creditLimit),
    contacts: v.contacts.map((c) => ({ type: c.type, person: c.person, designation: orNull(c.designation), email: orNull(c.email), mobile: orNull(c.mobile), officeNo: orNull(c.officeNo) })),
    addresses: v.addresses.map((a) => ({ type: a.type, name: orNull(a.name), line1: a.line1, line2: orNull(a.line2), pincode: a.pincode, stateCode: a.stateCode, district: orNull(a.district), city: a.city })),
    licences: v.licences.map((l) => ({ kind: l.kind, form: orNull(l.form), number: l.number, validFrom: orNull(l.validFrom), validTo: l.validTo })),
  };
}

/**
 * Correcting a customer at the counter (POS-31): mirrors CustomerContactRequest. A customer saved without an address may stay
 * without one, but a started address must be complete.
 */
export const customerContactForm = z
  .object({
    name: text(200, "Name can be up to 200 characters.").pipe(z.string().min(1, "Name is required.")),
    mobile: contact.shape.mobile.refine((v) => v !== "", "Enter the customer's mobile number."),
    line1: text(200, "Keep the address under 200 characters."),
    line2: address.shape.line2,
    pincode: z.string().trim().refine((v) => v === "" || PIN_PATTERN.test(v), "Enter a 6-digit PIN code."),
    stateCode: z.string(),
    district: address.shape.district,
    city: text(100, "Keep the city under 100 characters."),
  })
  .superRefine((v, ctx) => {
    if (!(v.line1 || v.pincode || v.stateCode || v.city)) return;
    const need = (path: "line1" | "pincode" | "stateCode" | "city", message: string) => {
      if (!v[path]) ctx.addIssue({ code: z.ZodIssueCode.custom, path: [path], message });
    };
    need("line1", "Enter the address.");
    need("pincode", "Enter a 6-digit PIN code.");
    need("stateCode", "Choose the state.");
    need("city", "Enter the city.");
  });

export type CustomerContactValues = z.output<typeof customerContactForm>;

export const toCustomerContact = (v: CustomerContactValues, billingType: string) => ({
  name: v.name,
  mobile: v.mobile,
  address: v.line1 ? { type: billingType, line1: v.line1, line2: orNull(v.line2), pincode: v.pincode, stateCode: v.stateCode, district: orNull(v.district), city: v.city } : undefined,
});

/**
 * Party merge (PTY-31): mirrors PartyMergeRequest in marunthagam-api, with the same messages. The versions are the ones the
 * person saw (optimistic lock). `confirmGstinDiffers` is the owner's tick when both parties carry a different GSTIN;
 * whether it is needed is the API's answer (PARTY_MERGE_GSTIN_MISMATCH). Same kind, active, not merged before and no
 * clashing supplier invoice numbers are the API's answers (PARTY_MERGE_*).
 */
const partyMergeVersion = z
  .number({ required_error: "Reload the parties and try again.", invalid_type_error: "Reload the parties and try again." })
  .int("Reload the parties and try again.")
  .min(0, "Reload the parties and try again.");

export const partyMergeForm = z
  .object({
    keepId: z.string().min(1, "Choose the party to keep.").uuid("Choose the party to keep."),
    mergeId: z.string().min(1, "Choose the party to merge.").uuid("Choose the party to merge."),
    keepVersion: partyMergeVersion,
    mergeVersion: partyMergeVersion,
    confirmGstinDiffers: z.boolean().optional(),
  })
  .refine((v) => v.keepId !== v.mergeId, { message: "Pick two different parties to merge.", path: ["mergeId"] });
export type PartyMergeForm = z.infer<typeof partyMergeForm>;
