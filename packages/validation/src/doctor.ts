/**
 * Doctor master (/masters/doctors, PTY-05, PTY-32). Mirrors DoctorController.DoctorRequest, DoctorRules and the `doctor`
 * table in marunthagam-api: only the name is required; registration number and state council come together or not at all; an
 * address, once started, needs line 1, PIN, state and city. Same words as the API.
 */
import { z } from "zod";
import { INDIAN_MOBILE_PATTERN, PIN_PATTERN } from "./fields";

export const DOCTOR_MESSAGES = {
  name: "Enter the doctor's name.",
  control: "Remove line breaks and other control characters.",
  phone: "Enter a 10-digit mobile number starting with 6, 7, 8 or 9.",
  pincode: "Enter a 6-digit PIN code.",
  councilState: "Choose the state council that issued this registration number.",
  regNo: "Enter the registration number, or clear the state council.",
  line1: "Enter the first line of the address.",
  stateCode: "Choose the state.",
  city: "Enter the city.",
} as const;

// eslint-disable-next-line no-control-regex
const noControlChars = /^[^\u0000-\u001f\u007f-\u009f]*$/;

/** Trimmed, runs of spaces collapsed (as DoctorRules.tidy). */
const text = (max: number, tooLong: string) =>
  z
    .string()
    .transform((v) => v.trim().replace(/[ ]+/g, " "))
    .pipe(z.string().max(max, tooLong).regex(noControlChars, DOCTOR_MESSAGES.control));

const optionalPattern = (pattern: RegExp, message: string) =>
  z
    .string()
    .transform((v) => v.trim())
    .refine((v) => v === "" || pattern.test(v), message);

export const doctorForm = z
  .object({
    name: text(200, "Keep the name under 200 characters.").refine((v) => v !== "", DOCTOR_MESSAGES.name),
    qualification: text(100, "Keep the qualification under 100 characters."),
    regNo: text(40, "Keep the registration number under 40 characters."),
    councilState: z.string(),
    specialisation: text(100, "Keep the specialisation under 100 characters."),
    clinic: text(200, "Keep the clinic name under 200 characters."),
    phone: optionalPattern(INDIAN_MOBILE_PATTERN, DOCTOR_MESSAGES.phone),
    line1: text(200, "Keep the address line under 200 characters."),
    line2: text(200, "Keep the address line under 200 characters."),
    pincode: optionalPattern(PIN_PATTERN, DOCTOR_MESSAGES.pincode),
    stateCode: z.string(),
    district: text(100, "Keep the district under 100 characters."),
    city: text(100, "Keep the city under 100 characters."),
    active: z.boolean(),
  })
  .superRefine((v, ctx) => {
    const need = (field: keyof typeof DOCTOR_MESSAGES & keyof typeof v) => {
      if (v[field] === "") ctx.addIssue({ code: z.ZodIssueCode.custom, path: [field], message: DOCTOR_MESSAGES[field] });
    };
    if (v.regNo !== "") need("councilState");
    if (v.councilState !== "") need("regNo");
    if ([v.line1, v.line2, v.pincode, v.stateCode, v.district, v.city].some((x) => x !== "")) {
      need("line1");
      need("pincode");
      need("stateCode");
      need("city");
    }
  });
export type DoctorForm = z.input<typeof doctorForm>;
export type DoctorValues = z.output<typeof doctorForm>;
