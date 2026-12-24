import type { DocumentMaster, DocumentMasterUpdateRequest, NewDocumentMasterRequest } from "@marunthagam/api-client";
import { DOCUMENT_MASTER_FIELDS, emptyDocumentMasterForm, masterMobileDigits, type DocumentMasterFormInput, type DocumentMasterKind } from "@marunthagam/validation";

/** What each kind is called on screen, and the words for its empty list. Field limits and rules live in @marunthagam/validation. */
export type MasterKindInfo = {
  kind: DocumentMasterKind;
  tab: string;
  /** "salesman or agent": used in "Add …" and "No … yet". */
  noun: string;
  nameLabel: string;
  nameHint?: string;
  empty: string;
};

export const MASTER_KINDS: readonly MasterKindInfo[] = [
  { kind: "salesmen", tab: "Salesmen and agents", noun: "salesman or agent", nameLabel: "Name", empty: "Add the people who sell for you, or the agents who bring orders, with the commission each one earns." },
  { kind: "transporters", tab: "Transporters", noun: "transporter", nameLabel: "Name", empty: "Add the transporters you send goods with or receive goods from." },
  { kind: "terms-and-conditions", tab: "Terms and conditions", noun: "terms entry", nameLabel: "Title", nameHint: "For example Return policy.", empty: "Add the terms a purchase order or invoice can carry, such as the return policy." },
  { kind: "narrations", tab: "Narrations", noun: "narration", nameLabel: "Narration", nameHint: "The line a voucher can start from.", empty: "Add the standard lines vouchers can use, so nobody retypes them." },
  { kind: "payment-modes", tab: "Payment modes", noun: "payment mode", nameLabel: "Name", empty: "Add the ways customers pay and you pay: your pharmacy's own list. Nothing is pre-loaded." },
  { kind: "agents", tab: "Agents", noun: "agent", nameLabel: "Name", empty: "Add the commission agents who bring you business, with the commission each one earns." },
  { kind: "routes", tab: "Routes", noun: "route", nameLabel: "Name", nameHint: "A delivery round or beat, for example North side.", empty: "Add your delivery routes, then set one on each wholesale customer." },
];

export const masterInfo = (kind: DocumentMasterKind): MasterKindInfo => MASTER_KINDS.find((k) => k.kind === kind) ?? MASTER_KINDS[0]!;

/** The stored +91 number back to the ten digits a person types. */
const bareMobile = (m?: string) => (m ? masterMobileDigits(m) : "");

export function masterToForm(m: DocumentMaster): DocumentMasterFormInput {
  return {
    code: m.code ?? "",
    name: m.name ?? "",
    mobile: bareMobile(m.mobile),
    email: m.email ?? "",
    commissionPercent: m.commissionPercent ?? "",
    gstin: m.gstin ?? "",
    body: m.body ?? "",
    pan: m.pan ?? "",
    active: m.active ?? true,
  };
}

export const blankMasterForm = (): DocumentMasterFormInput => ({ ...emptyDocumentMasterForm });

/** Only the fields this kind carries; blank optional text is left out (the API reads it as "not set"). */
export function formToRequest(kind: DocumentMasterKind, v: DocumentMasterFormInput): NewDocumentMasterRequest {
  const carries = DOCUMENT_MASTER_FIELDS[kind];
  const text = (field: (typeof DOCUMENT_MASTER_FIELDS)[DocumentMasterKind][number]) => (carries.includes(field) && v[field].trim() ? v[field].trim() : undefined);
  return { name: v.name.trim(), code: text("code"), mobile: text("mobile"), email: text("email"), commissionPercent: text("commissionPercent"), gstin: text("gstin"), body: text("body"), pan: text("pan") };
}

export const formToUpdateRequest = (kind: DocumentMasterKind, v: DocumentMasterFormInput): DocumentMasterUpdateRequest => ({ ...formToRequest(kind, v), active: v.active });

/** "98765 43210" for a stored +919876543210. */
export const mobileText = (m?: string) => {
  const d = bareMobile(m);
  return d.length === 10 ? `+91 ${d.slice(0, 5)} ${d.slice(5)}` : (m ?? "");
};

/** "2.5%" from the exact text "2.50"; nothing for "not set". */
export const commissionText = (c?: string) => (c ? `${Number(c)}%` : "");
