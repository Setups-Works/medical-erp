import type { FirmRequest, FirmView } from "@marunthagam/api-client";

/** The form's values (all text, like the inputs); the dates are yyyy-MM-dd. */
export type FirmFormValues = {
  registrationType: string;
  gstin: string;
  legalName: string;
  tradeName: string;
  pan: string;
  addressLine1: string;
  addressLine2: string;
  pin: string;
  city: string;
  district: string;
  stateCode: string;
  phone: string;
  email: string;
  edition: string;
  financialYearStart: string;
  booksStartDate: string;
};

export const emptyFirmForm: FirmFormValues = {
  registrationType: "",
  gstin: "",
  legalName: "",
  tradeName: "",
  pan: "",
  addressLine1: "",
  addressLine2: "",
  pin: "",
  city: "",
  district: "",
  stateCode: "",
  phone: "",
  email: "",
  edition: "",
  financialYearStart: "",
  booksStartDate: "",
};

/** A saved firm as form values; the phone comes back as +91XXXXXXXXXX and the form shows 10 digits. */
export function firmToForm(f: FirmView): FirmFormValues {
  return {
    registrationType: f.registrationType ?? "",
    gstin: f.gstin ?? "",
    legalName: f.legalName ?? "",
    tradeName: f.tradeName ?? "",
    pan: f.pan ?? "",
    addressLine1: f.addressLine1 ?? "",
    addressLine2: f.addressLine2 ?? "",
    pin: f.pin ?? "",
    city: f.city ?? "",
    district: f.district ?? "",
    stateCode: f.stateCode ?? "",
    phone: f.phone?.replace(/^\+91/, "") ?? "",
    email: f.email ?? "",
    edition: f.edition ?? "",
    financialYearStart: "",
    booksStartDate: "",
  };
}

/** Empty optional text is left out; a registration that needs no GSTIN sends none. */
export function formToFirmRequest(v: FirmFormValues): FirmRequest {
  const opt = (s: string) => (s.trim() ? s.trim() : undefined);
  return {
    registrationType: v.registrationType,
    gstin: opt(v.gstin),
    legalName: v.legalName.trim(),
    tradeName: opt(v.tradeName),
    pan: v.pan.trim().toUpperCase(),
    addressLine1: v.addressLine1.trim(),
    addressLine2: opt(v.addressLine2),
    pin: v.pin.trim(),
    city: v.city.trim(),
    district: opt(v.district),
    stateCode: v.stateCode,
    phone: opt(v.phone.replace(/[\s-]/g, "").replace(/^(\+91|0)/, "")),
    email: opt(v.email)?.toLowerCase(),
    edition: v.edition,
  };
}
