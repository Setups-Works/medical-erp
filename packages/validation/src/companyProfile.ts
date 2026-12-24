/**
 * Company profile (/admin/company): mirrors CompanyProfileController.CompanyProfileRequest in marunthagam-api and the tenant /
 * company constraints (ck_tenant_name, ck_company_pin, ck_company_phone, ck_company_email). The choices for the lists
 * (business type, branch count, …) come from the API (GET /company-profile/options), never from here. The registration
 * (type, GSTIN, PAN, state) is shown but is not part of this form: it can't change here.
 */
import { z } from "zod";
import { INDIAN_MOBILE_PATTERN, PIN_PATTERN } from "./fields";

// eslint-disable-next-line no-control-regex
const noControl = (s: string) => !/[\u0000-\u001f\u007f]/.test(s);
const text = (max: number, required?: string) => {
  const base = z.string().trim().max(max, `Keep it under ${max} characters.`).refine(noControl, "Remove special characters.");
  return required ? base.refine((v) => v !== "", required) : base;
};
const choice = (message: string) => z.string().min(1, message);

export const companyProfileForm = z.object({
  businessName: text(200, "Enter the business name."),
  businessType: choice("Choose the kind of business."),
  branchCount: choice("Choose how many branches you have."),
  catalogueSize: choice("Choose roughly how many medicines you stock."),
  currentSoftware: choice("Choose the software you use now."),
  language: choice("Choose the language."),
  legalName: text(200, "Enter the legal name exactly as on the GST registration."),
  tradeName: text(200),
  addressLine1: text(200, "Enter the address."),
  addressLine2: text(200),
  pin: z.string().trim().refine((v) => PIN_PATTERN.test(v), "Enter a 6-digit PIN code that doesn't start with 0."),
  city: text(100, "Enter the city."),
  district: text(100),
  phone: z
    .string()
    .transform((v) => v.replace(/[\s-]/g, "").replace(/^(\+91|0)/, ""))
    .refine((v) => v === "" || INDIAN_MOBILE_PATTERN.test(v), "Enter a 10-digit mobile number starting with 6, 7, 8 or 9."),
  email: z
    .string()
    .trim()
    .toLowerCase()
    .max(254, "Keep it under 254 characters.")
    .refine((v) => v === "" || z.string().email().safeParse(v).success, "Enter a valid email address."),
});
export type CompanyProfileForm = z.input<typeof companyProfileForm>;
export type CompanyProfileValues = z.output<typeof companyProfileForm>;
