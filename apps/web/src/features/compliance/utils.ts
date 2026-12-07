import type { Doctor, DoctorRequest } from "@meno/api-client";
import type { DoctorForm, DoctorValues } from "@meno/validation";

export const MIN_SEARCH = 2;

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
