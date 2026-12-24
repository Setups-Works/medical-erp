import type { BranchSettingsRequest, BranchSettingsView } from "@marunthagam/api-client";
import type { BranchSettingsForm } from "@marunthagam/validation";

export const emptyBranchForm: BranchSettingsForm = {
  companyId: "",
  name: "",
  code: "",
  addressLine1: "",
  addressLine2: "",
  pin: "",
  city: "",
  district: "",
  phone: "",
  email: "",
};

/** A saved branch as form values; the phone comes back as +91XXXXXXXXXX and the form shows 10 digits. */
export function branchToForm(b: BranchSettingsView): BranchSettingsForm {
  return {
    companyId: b.companyId ?? "",
    name: b.name ?? "",
    code: b.code ?? "",
    addressLine1: b.addressLine1 ?? "",
    addressLine2: b.addressLine2 ?? "",
    pin: b.pin ?? "",
    city: b.city ?? "",
    district: b.district ?? "",
    phone: b.phone?.replace(/^\+91/, "") ?? "",
    email: b.email ?? "",
  };
}

/** Empty optional text is left out. */
export function formToBranchRequest(v: BranchSettingsForm): BranchSettingsRequest {
  const opt = (s: string | undefined) => (s && s.trim() ? s.trim() : undefined);
  return {
    name: v.name.trim(),
    code: v.code.trim().toUpperCase(),
    addressLine1: v.addressLine1.trim(),
    addressLine2: opt(v.addressLine2),
    pin: v.pin.trim(),
    city: v.city.trim(),
    district: opt(v.district),
    phone: opt(v.phone?.replace(/[\s-]/g, "").replace(/^(\+91|0)/, "")),
    email: opt(v.email)?.toLowerCase(),
  };
}
