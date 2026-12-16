import type { Pharmacist, PharmacistRequest } from "@meno/api-client";
import type { PharmacistForm, PharmacistValues } from "@meno/validation";

export type PharmacistTab = "ACTIVE" | "INACTIVE" | "ALL";

/** The search as the API takes it: nothing until there are enough characters (the limit comes from /options). */
export const pharmacistSearchTerm = (search: string, min: number) => {
  const q = search.trim();
  return q.length >= min ? q : undefined;
};

export const PHARMACIST_MIN_SEARCH = 2;

export function pharmacistToForm(p?: Pharmacist): PharmacistForm {
  return {
    name: p?.name ?? "",
    regNo: p?.regNo ?? "",
    councilState: p?.councilState ?? "",
    qualification: p?.qualification ?? "",
    phone: p?.phone ?? "",
    branchId: p?.branchId ?? "",
    validUntil: p?.validUntil ?? "",
    notes: p?.notes ?? "",
    active: p?.status ? p.status === "ACTIVE" : true,
  };
}

/** Empty text is left out: the API stores it as not given (no branch = every branch). */
export function formToPharmacistRequest(v: PharmacistValues): PharmacistRequest {
  const given = (s: string) => s || undefined;
  return {
    name: v.name,
    regNo: v.regNo,
    councilState: v.councilState,
    qualification: given(v.qualification),
    phone: given(v.phone),
    branchId: given(v.branchId),
    validUntil: given(v.validUntil),
    notes: given(v.notes),
    active: v.active,
  };
}

/** "TNPC 1001 · Tamil Nadu". */
export const pharmacistRegistration = (p: Pharmacist) => `${p.regNo ?? ""} · ${p.councilStateName ?? p.councilState ?? ""}`;

/** The branch the person usually works at, or that they work at every branch. */
export const pharmacistWorksAt = (p: Pharmacist) => (p.branchId ? (p.branchName ?? "One branch") : "All branches");

/** The mark in words (never a block): the API computes it from the configured warning window. */
export function expiryMark(p: Pharmacist, warningDays: number | undefined): { text: string; tint: "red" | "amber" } | null {
  if (p.expiry === "EXPIRED") return { text: "Expired", tint: "red" };
  if (p.expiry === "EXPIRING") return { text: warningDays ? `Expires within ${warningDays} days` : "Expires soon", tint: "amber" };
  return null;
}

/** Counts for the tab labels from the summary the list answers with. */
export function pharmacistTabCounts(s: { active?: number; inactive?: number } | undefined) {
  const active = s?.active ?? 0;
  const inactive = s?.inactive ?? 0;
  return { ACTIVE: active, INACTIVE: inactive, ALL: active + inactive } satisfies Record<PharmacistTab, number>;
}

/** Problem codes of this page that belong under one field of the form (the API also sends `field`). */
export const PHARMACIST_FIELD_FOR_CODE: Record<string, keyof PharmacistForm> = {
  COMPLIANCE_PHARMACIST_REGISTRATION_TAKEN: "regNo",
  COMPLIANCE_PHARMACIST_DATE_INVALID: "validUntil",
  COMPLIANCE_BRANCH_UNAVAILABLE: "branchId",
  COMPLIANCE_STATE_UNKNOWN: "councilState",
};

export const PHARMACIST_BANNER =
  "Counter billing is not built yet, so the pharmacist on duty is not recorded on bills yet. This list is what billing will choose from. Whether the registration number must be printed on the bill is not confirmed.";
export const PHARMACIST_NOT_BUILT = "Not built yet: recording the pharmacist on a bill, linking a pharmacist to a login, printing on bills, signatures, and matching with the pharmacist in charge entered at onboarding.";
export const PHARMACIST_VERSION_CONFLICT_TEXT = "Someone else changed this pharmacist. The list has been refreshed; close this form and try again.";
