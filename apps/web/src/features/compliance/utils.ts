import type { CeilingBatchResult, CeilingEntry, Doctor, DoctorRequest, NewCeilingPriceRequest } from "@marunthagam/api-client";
import { formatMoney } from "@marunthagam/ui";
import type { CeilingPriceForm, CeilingPriceValues, DoctorForm, DoctorValues } from "@marunthagam/validation";

export const MIN_SEARCH = 2;

/** Prescription detail responses keep branch identifiers; show the configured name when it is available. */
export function prescriptionBranchName(branchId: string | undefined, branches: { id?: string; name?: string }[] | undefined): string {
  if (!branchId || !branches) return "Branch unavailable";
  return branches.find((branch) => branch.id === branchId)?.name || "Branch unavailable";
}

/** The search as the API takes it: nothing until there are enough characters. */
export const doctorSearchTerm = (search: string) => {
  const q = search.trim();
  return q.length >= MIN_SEARCH ? q : undefined;
};

export function doctorToForm(d?: Doctor): DoctorForm {
  return {
    name: d?.name ?? "",
    qualification: d?.qualification ?? "",
    regNo: d?.regNo ?? "",
    councilState: d?.councilState ?? "",
    specialisation: d?.specialisation ?? "",
    clinic: d?.clinic ?? "",
    phone: d?.phone ?? "",
    line1: d?.line1 ?? "",
    line2: d?.line2 ?? "",
    pincode: d?.pincode ?? "",
    stateCode: d?.stateCode ?? "",
    district: d?.district ?? "",
    city: d?.city ?? "",
    active: d?.active ?? true,
  };
}

/** Empty text is left out: the API stores it as not given. */
export function formToDoctorRequest(v: DoctorValues): DoctorRequest {
  const given = (s: string) => s || undefined;
  return {
    name: v.name,
    qualification: given(v.qualification),
    regNo: given(v.regNo),
    councilState: given(v.councilState),
    specialisation: given(v.specialisation),
    clinic: given(v.clinic),
    phone: given(v.phone),
    line1: given(v.line1),
    line2: given(v.line2),
    pincode: given(v.pincode),
    stateCode: given(v.stateCode),
    district: given(v.district),
    city: given(v.city),
    active: v.active,
  };
}

/** "TN 1001 · Tamil Nadu", or a dash when none is recorded. */
export const registrationText = (d: Doctor) => (d.regNo ? `${d.regNo} · ${d.councilStateName ?? d.councilState}` : "—");

export const doctorSubtitle = (d: Doctor) => [d.qualification, d.specialisation].filter(Boolean).join(" · ");

export const clinicText = (d: Doctor) => [d.clinic, d.city].filter(Boolean).join(", ") || "—";

// ---------------------------------------------------------------- NPPA ceiling prices (CMP-12)


/** The words the page uses for what it is, kept in one place so the banners and the empty states agree. */
export const CEILING_SOURCE_NOTE = "Ceiling prices are entered by your pharmacy from NPPA notifications. Marunthagam does not supply or update them.";
export const CEILING_ADVISORY_NOTE = "For checking only: purchase and billing don't stop a price above the ceiling. Use the MRP check to find them.";
export const CEILING_EMPTY = "No ceiling prices recorded.";
export const MRP_EMPTY = "Nothing to check yet.";

export const emptyCeilingForm: CeilingPriceForm = { itemId: "", ceilingPrice: "", validFrom: "", notificationNo: "", notificationDate: "", note: "" };

/** Empty note is left out: the API stores it as not given. */
export function formToCeilingRequest(v: CeilingPriceValues): NewCeilingPriceRequest {
  return { itemId: v.itemId, ceilingPrice: v.ceilingPrice, validFrom: v.validFrom, notificationNo: v.notificationNo, notificationDate: v.notificationDate, note: v.note || undefined };
}

/**
 * A price as the API holds it (4 decimals): rupees and paise as usual, the extra decimals only when they are not zero,
 * so an entry copied as 12.5050 is not shown as 12.50.
 */
export function formatPrice(value: string | undefined): string {
  if (!value) return "—";
  const [whole = "0", frac = ""] = value.split(".");
  const extra = frac.slice(2).replace(/0+$/, "");
  const base = formatMoney(`${whole}.${frac.slice(0, 2).padEnd(2, "0")}`);
  return extra ? `${base}${extra}` : base;
}

export type EntryStatus = "ACTIVE" | "UPCOMING" | "ENDED";
export const ENTRY_STATUS: Record<EntryStatus, { label: string; tint: "green" | "amber" | "slate" }> = {
  ACTIVE: { label: "In force", tint: "green" },
  UPCOMING: { label: "Not started", tint: "amber" },
  ENDED: { label: "Ended", tint: "slate" },
};
export const entryStatus = (e: CeilingEntry) => ENTRY_STATUS[(e.status as EntryStatus | undefined) ?? "ACTIVE"] ?? ENTRY_STATUS.ACTIVE;

/** "01 Apr 2026 to 31 Mar 2027", or "from 01 Apr 2026" while open-ended. */
export const periodText = (e: CeilingEntry, date: (d: string | undefined) => string) => (e.validTo ? `${date(e.validFrom)} to ${date(e.validTo)}` : `from ${date(e.validFrom)}`);

export type MrpResult = "OVER" | "WITHIN" | "NO_RATE";
export const MRP_RESULT: Record<MrpResult, { label: string; tint: "red" | "green" | "amber" }> = {
  OVER: { label: "Over ceiling", tint: "red" },
  WITHIN: { label: "Within ceiling", tint: "green" },
  NO_RATE: { label: "No GST rate", tint: "amber" },
};
export const mrpResult = (r: CeilingBatchResult) => MRP_RESULT[(r.result as MrpResult | undefined) ?? "NO_RATE"] ?? MRP_RESULT.NO_RATE;

/** The ceiling search follows the same rule as the doctor search: nothing is sent until there are enough characters. */
export const ceilingSearchTerm = doctorSearchTerm;
