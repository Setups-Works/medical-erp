/**
 * Document masters (DOC-04, /masters/salesmen): salesmen and agents, transporters, terms and conditions, narrations and
 * payment modes. Mirrors DocumentMasterController / DocumentMasterService and the tables of V202612074000 in marunthagam-api:
 * same limits, same words. One form shape for every kind; `documentMasterForm(kind)` applies the rules of that kind and
 * ignores the fields it doesn't carry. Blank optional text means "not set". Whether a code or name is free is the API's
 * answer (SALES_<KIND>_CODE_TAKEN / _NAME_TAKEN).
 */
import { z } from "zod";
import { GSTIN_MESSAGES, INDIAN_MOBILE_PATTERN, checkGstin } from "./fields";

export const DOCUMENT_MASTER_KINDS = ["salesmen", "transporters", "terms-and-conditions", "narrations", "payment-modes", "routes", "agents"] as const;
export type DocumentMasterKind = (typeof DOCUMENT_MASTER_KINDS)[number];

/** The longest name (title, text) per kind: the width of its column. */
export const DOCUMENT_MASTER_NAME_MAX: Record<DocumentMasterKind, number> = {
  salesmen: 100,
  transporters: 200,
  "terms-and-conditions": 100,
  narrations: 200,
  "payment-modes": 60,
  routes: 100,
  agents: 100,
};

/** Which optional fields a kind carries. */
export const DOCUMENT_MASTER_FIELDS: Record<DocumentMasterKind, readonly ("code" | "mobile" | "email" | "commissionPercent" | "gstin" | "body" | "pan")[]> = {
  salesmen: ["code", "mobile", "email", "commissionPercent"],
  transporters: ["gstin", "mobile"],
  "terms-and-conditions": ["body"],
  narrations: [],
  "payment-modes": ["code"],
  routes: [],
  agents: ["code", "mobile", "email", "commissionPercent", "gstin", "pan"],
};

export const DOCUMENT_MASTER_BODY_MAX = 2000;
export const MASTER_CODE_PATTERN = /^[A-Z0-9]{1,10}$/;
export const COMMISSION_PATTERN = /^\d{1,3}(\.\d{1,2})?$/;
export const COMMISSION_MESSAGE = "Enter a percent from 0 to 100, with up to 2 decimals.";
export const MASTER_PAN_PATTERN = /^[A-Z]{5}[0-9]{4}[A-Z]$/;
export const MASTER_PAN_MESSAGE = "Enter the 10-character PAN, for example AAJCN0778N.";
export const MASTER_MOBILE_MESSAGE = "Enter a 10-digit mobile number starting with 6, 7, 8 or 9.";

// eslint-disable-next-line no-control-regex
const CONTROL = /[\u0000-\u001f\u007f]/;
const EMAIL_SHAPE = /^[^@\s]+@[^@\s]+$/;

/** A phone as typed: spaces, hyphens, a leading +91 or 0 are dropped, then ten digits starting 6 to 9 remain. */
export const masterMobileDigits = (v: string) => v.replace(/[\s-]/g, "").replace(/^(\+91|0)/, "");

const nameLabel = (kind: DocumentMasterKind) => (kind === "terms-and-conditions" ? "a title" : kind === "narrations" ? "the narration" : "a name");

/** The form as the screen holds it: every field is text, `active` a checkbox. Unused fields stay "". */
export const documentMasterFormShape = z.object({
  code: z.string(),
  name: z.string(),
  mobile: z.string(),
  email: z.string(),
  commissionPercent: z.string(),
  gstin: z.string(),
  body: z.string(),
  pan: z.string(),
  active: z.boolean(),
});
export type DocumentMasterFormInput = z.input<typeof documentMasterFormShape>;
export type DocumentMasterFormValues = z.output<typeof documentMasterFormShape>;

export const emptyDocumentMasterForm: DocumentMasterFormInput = { code: "", name: "", mobile: "", email: "", commissionPercent: "", gstin: "", body: "", pan: "", active: true };

/** The rules of one kind; the same words as the API. */
export function documentMasterForm(kind: DocumentMasterKind) {
  const carries = (f: (typeof DOCUMENT_MASTER_FIELDS)[DocumentMasterKind][number]) => DOCUMENT_MASTER_FIELDS[kind].includes(f);
  const max = DOCUMENT_MASTER_NAME_MAX[kind];
  return documentMasterFormShape.superRefine((v, ctx) => {
    const issue = (path: string, message: string) => ctx.addIssue({ code: "custom", path: [path], message });
    const name = v.name.trim().replace(/\s+/g, " ");
    if (!name) issue("name", `Enter ${nameLabel(kind)}.`);
    else if (name.length > max || CONTROL.test(name)) issue("name", `Keep it under ${max} characters, with no special characters.`);
    if (carries("code")) {
      const code = v.code.trim().toUpperCase();
      if (!code) issue("code", "Enter a code.");
      else if (!MASTER_CODE_PATTERN.test(code)) issue("code", "Use 1 to 10 letters or digits.");
    }
    const mobile = v.mobile.trim();
    if (carries("mobile") && mobile && !INDIAN_MOBILE_PATTERN.test(masterMobileDigits(mobile))) issue("mobile", MASTER_MOBILE_MESSAGE);
    const email = v.email.trim();
    if (carries("email") && email && (email.length > 254 || !EMAIL_SHAPE.test(email))) issue("email", "Enter a valid email address.");
    const commission = v.commissionPercent.trim();
    if (carries("commissionPercent") && commission && (!COMMISSION_PATTERN.test(commission) || Number(commission) > 100)) issue("commissionPercent", COMMISSION_MESSAGE);
    const gstin = v.gstin.trim().toUpperCase();
    if (carries("gstin") && gstin) {
      const problem = checkGstin(gstin);
      if (problem) issue("gstin", GSTIN_MESSAGES[problem]);
    }
    const pan = v.pan.trim().toUpperCase();
    if (carries("pan") && pan) {
      if (!MASTER_PAN_PATTERN.test(pan)) issue("pan", MASTER_PAN_MESSAGE);
      else if (gstin.length === 15 && gstin.slice(2, 12) !== pan) issue("pan", "The PAN doesn't match the one inside the GSTIN.");
    }
    if (carries("body")) {
      const body = v.body.trim();
      if (!body) issue("body", "Enter the terms.");
      else if (body.length > DOCUMENT_MASTER_BODY_MAX) issue("body", `Keep it under ${DOCUMENT_MASTER_BODY_MAX} characters.`);
    }
  });
}
