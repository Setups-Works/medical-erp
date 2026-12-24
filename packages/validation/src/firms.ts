/**
 * Firms (/admin/firms, PLT-02) and branch settings (/admin/branches, PLT-03): mirror FirmController.FirmRequest and
 * BranchController.BranchSettingsRequest / BranchLicencesRequest in marunthagam-api and the company / branch / licence
 * constraints (V202611262300, V202612073000). Which registration type needs a GSTIN, the editions and the month the
 * financial year starts come from the API (GET /firms/options), never from here. Whether a GSTIN or branch code is
 * already used is the API's answer (TENANCY_FIRM_GSTIN_TAKEN, TENANCY_BRANCH_CODE_TAKEN).
 */
import { z } from "zod";
import { FSSAI_PATTERN, INDIAN_MOBILE_PATTERN, PAN_PATTERN, PIN_PATTERN, checkGstin, GSTIN_MESSAGES, panFromGstin } from "./fields";

// eslint-disable-next-line no-control-regex
const noControl = (s: string) => !/[\u0000-\u001f\u007f]/.test(s);
const text = (max: number, required?: string) => {
  const base = z.string().trim().max(max, `Keep it under ${max} characters.`).refine(noControl, "Remove special characters.");
  return required ? base.refine((v) => v !== "", required) : base;
};
const optionalMobile = z
  .string()
  .transform((v) => v.replace(/[\s-]/g, "").replace(/^(\+91|0)/, ""))
  .refine((v) => v === "" || INDIAN_MOBILE_PATTERN.test(v), "Enter a 10-digit mobile number starting with 6, 7, 8 or 9.");
const optionalEmail = z
  .string()
  .trim()
  .toLowerCase()
  .max(254, "Keep it under 254 characters.")
  .refine((v) => v === "" || z.string().email().safeParse(v).success, "Enter a valid email address.");

const firmShape = {
  registrationType: z.string().min(1, "Choose the GST registration type."),
  gstin: z.string().transform((v) => v.trim().toUpperCase()),
  legalName: text(200, "Enter the legal name exactly as on the GST registration."),
  tradeName: text(200),
  pan: z.string().transform((v) => v.trim().toUpperCase()).refine((v) => PAN_PATTERN.test(v), "Enter a 10-character PAN, for example AAAAA0000A."),
  addressLine1: text(200, "Enter the address."),
  addressLine2: text(200),
  pin: z.string().trim().refine((v) => PIN_PATTERN.test(v), "Enter a 6-digit PIN code that doesn't start with 0."),
  city: text(100, "Enter the city."),
  district: text(100),
  stateCode: z.string().regex(/^[0-9]{2}$/, "Choose the state."),
  phone: optionalMobile,
  email: optionalEmail,
  edition: z.string().min(1, "Choose Retail, Wholesale or both."),
};

type GstinFields = { gstin: string; pan: string; stateCode: string };

/** The GSTIN lines of CompanyRules: shape, check character, then its PAN and state must be the form's. */
function refineGstin(v: GstinFields, ctx: z.RefinementCtx) {
  if (!v.gstin) return;
  const problem = checkGstin(v.gstin);
  if (problem) {
    ctx.addIssue({ code: "custom", path: ["gstin"], message: GSTIN_MESSAGES[problem] });
    return;
  }
  if (v.pan && v.pan !== panFromGstin(v.gstin)) ctx.addIssue({ code: "custom", path: ["pan"], message: "PAN must match characters 3–12 of the GSTIN." });
  if (v.stateCode && v.stateCode !== v.gstin.slice(0, 2)) ctx.addIssue({ code: "custom", path: ["stateCode"], message: "The state must match the GSTIN (its first two digits)." });
}

/** Changing a firm: the company details and the edition. */
export const firmEditForm = z.object(firmShape).superRefine(refineGstin);
export type FirmEditForm = z.input<typeof firmEditForm>;
export type FirmEditValues = z.output<typeof firmEditForm>;

/** Adding a firm also starts its books: the financial year (starting on the 1st of the configured month) and the books start date inside it. */
export function firmNewForm(fyStartMonth: number) {
  return z
    .object({
      ...firmShape,
      financialYearStart: z.string().min(1, "Enter when the financial year starts."),
      booksStartDate: z.string().min(1, "Enter the date the books start."),
    })
    .superRefine((v, ctx) => {
      refineGstin(v, ctx);
      if (!v.financialYearStart) return;
      const [y, m, d] = v.financialYearStart.split("-").map(Number);
      if (d !== 1 || m !== fyStartMonth) {
        ctx.addIssue({ code: "custom", path: ["financialYearStart"], message: `The financial year starts on the 1st of month ${fyStartMonth}.` });
        return;
      }
      const end = `${(y ?? 0) + 1}-${String(m).padStart(2, "0")}-01`;
      if (v.booksStartDate && (v.booksStartDate < v.financialYearStart || v.booksStartDate >= end)) {
        ctx.addIssue({ code: "custom", path: ["booksStartDate"], message: "The books start date must be inside the financial year." });
      }
    });
}
export type FirmNewForm = z.input<ReturnType<typeof firmNewForm>>;
export type FirmNewValues = z.output<ReturnType<typeof firmNewForm>>;

/** A branch (BranchSettingsRequest). Its state is its firm's, so it isn't asked for. */
export const BRANCH_CODE_PATTERN = /^[A-Z0-9]{1,10}$/;
export const branchSettingsForm = z.object({
  companyId: z.string(),
  name: text(100, "Enter the branch name."),
  code: z
    .string()
    .transform((v) => v.trim().toUpperCase())
    .refine((v) => BRANCH_CODE_PATTERN.test(v), "Use 1 to 10 capital letters or digits."),
  addressLine1: text(200, "Enter the address."),
  addressLine2: text(200),
  pin: z.string().trim().refine((v) => PIN_PATTERN.test(v), "Enter a 6-digit PIN code that doesn't start with 0."),
  city: text(100, "Enter the city."),
  district: text(100),
  phone: optionalMobile,
  email: optionalEmail,
});
export type BranchSettingsForm = z.input<typeof branchSettingsForm>;
export type BranchSettingsValues = z.output<typeof branchSettingsForm>;

/**
 * A branch's own licences: one row per kind of licence; a row with no number means the branch doesn't hold it.
 * `expiryRequired` and `today` (yyyy-MM-dd, the server's date) come from the API.
 */
export function branchLicencesForm(kinds: readonly { kind: string; label: string; expiryRequired: boolean }[], today: string) {
  const row = z.object({ kind: z.string(), number: z.string().trim(), validTo: z.string() });
  return z.object({ licences: z.array(row) }).superRefine((v, ctx) => {
    v.licences.forEach((l, i) => {
      if (!l.number) return;
      const info = kinds.find((k) => k.kind === l.kind);
      const label = (info?.label ?? "licence").toLowerCase();
      if (l.number.length < 3 || l.number.length > 40 || !noControl(l.number)) {
        ctx.addIssue({ code: "custom", path: ["licences", i, "number"], message: "Enter the licence number (3 to 40 characters)." });
      } else if (l.kind === "FSSAI" && !FSSAI_PATTERN.test(l.number)) {
        ctx.addIssue({ code: "custom", path: ["licences", i, "number"], message: "FSSAI licence number has 14 digits." });
      }
      if (info?.expiryRequired && !l.validTo) ctx.addIssue({ code: "custom", path: ["licences", i, "validTo"], message: `Enter the expiry date of the ${label}.` });
      else if (l.validTo && l.validTo <= today) ctx.addIssue({ code: "custom", path: ["licences", i, "validTo"], message: `The ${label} has expired. Renew it first.` });
    });
  });
}
export type BranchLicencesForm = { licences: { kind: string; number: string; validTo: string }[] };
