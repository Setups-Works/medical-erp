import type { CompanyProfileRequest, CompanyProfileView } from "@marunthagam/api-client";
import type { CompanyProfileForm } from "@marunthagam/validation";

/** A saved profile as form values; the phone comes back as +91XXXXXXXXXX and the form shows 10 digits. */
export function profileToForm(p: CompanyProfileView): CompanyProfileForm {
  return {
    businessName: p.businessName ?? "",
    businessType: p.businessType ?? "",
    branchCount: p.branchCount ?? "",
    catalogueSize: p.catalogueSize ?? "",
    currentSoftware: p.currentSoftware ?? "",
    language: p.language ?? "",
    legalName: p.legalName ?? "",
    tradeName: p.tradeName ?? "",
    addressLine1: p.addressLine1 ?? "",
    addressLine2: p.addressLine2 ?? "",
    pin: p.pin ?? "",
    city: p.city ?? "",
    district: p.district ?? "",
    phone: p.phone?.replace(/^\+91/, "") ?? "",
    email: p.email ?? "",
  };
}

/** Empty optional text is left out of the request. */
export function formToProfileRequest(v: CompanyProfileForm): CompanyProfileRequest {
  const opt = (s: string) => (s.trim() ? s.trim() : undefined);
  return {
    businessName: v.businessName.trim(),
    businessType: v.businessType,
    branchCount: v.branchCount,
    catalogueSize: v.catalogueSize,
    currentSoftware: v.currentSoftware,
    language: v.language,
    legalName: v.legalName.trim(),
    tradeName: opt(v.tradeName),
    addressLine1: v.addressLine1.trim(),
    addressLine2: opt(v.addressLine2),
    pin: v.pin.trim(),
    city: v.city.trim(),
    district: opt(v.district),
    phone: opt(v.phone.replace(/[\s-]/g, "").replace(/^(\+91|0)/, "")),
    email: opt(v.email)?.toLowerCase(),
  };
}
