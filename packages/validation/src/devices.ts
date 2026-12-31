/**
 * Device registration (AUT-11, onboarding Devices step). Mirrors DeviceRequest / DeviceUpdateRequest in marunthagam-api
 * DeviceController and the `device` table: a branch from GET /sync/devices/options and a name of 1-60 characters,
 * no spaces at the ends, no control characters. A duplicate name is the API's call (409 SYNC_DEVICE_NAME_TAKEN).
 */
import { z } from "zod";
import { optionValue } from "./fields";

export const DEVICE_NAME_MAX = 60;

export const deviceName = z
  .string()
  .trim()
  .min(1, "Enter a name for this device, for example Counter 1.")
  .max(DEVICE_NAME_MAX, `Use ${DEVICE_NAME_MAX} characters or fewer.`)
  // eslint-disable-next-line no-control-regex -- rejecting control characters is the point
  .refine((v) => !/[\u0000-\u001F\u007F-\u009F]/.test(v), "Remove special characters.");

export const deviceRegistration = z.object({
  branchId: optionValue("Choose a branch."),
  name: deviceName,
});
export type DeviceRegistration = z.infer<typeof deviceRegistration>;
export type DeviceRegistrationForm = z.input<typeof deviceRegistration>;

/**
 * Printer profiles and counters (DSK-03). Mirror PrinterProfileRequest / CounterRequest in marunthagam-api and the
 * `printer_profile` / `counter` tables: same name rules as a device, paper size from GET /sync/devices/options,
 * copies from 1 to that response's `maxCopies` (configuration, never a number in the screen), a counter's printer
 * profile optional. Uniqueness and "profile of this branch" are the API's call (409 / 400).
 */
export const printerProfileForm = (maxCopies: number) =>
  z.object({
    branchId: optionValue("Choose a branch."),
    name: z
      .string()
      .trim()
      .min(1, "Enter a name for this printer profile, for example Receipt printer.")
      .max(DEVICE_NAME_MAX, `Use ${DEVICE_NAME_MAX} characters or fewer.`)
      // eslint-disable-next-line no-control-regex -- rejecting control characters is the point
      .refine((v) => !/[\u0000-\u001F\u007F-\u009F]/.test(v), "Remove special characters."),
    paperSize: optionValue("Choose a paper size."),
    // The field is typed text; whole numbers only.
    copies: z
      .string()
      .trim()
      .refine((v) => /^\d{1,3}$/.test(v) && Number(v) >= 1 && Number(v) <= maxCopies, `Copies must be between 1 and ${maxCopies}.`)
      .transform(Number),
    autoCut: z.boolean(),
    active: z.boolean(),
  });
export type PrinterProfileFormValues = z.output<ReturnType<typeof printerProfileForm>>;
export type PrinterProfileFormInput = z.input<ReturnType<typeof printerProfileForm>>;

/** "No printer profile" in the counter form's select (a select can't hold an empty value). */
export const NO_PRINTER_PROFILE = "none";

export const POS_LINE_COLUMNS = [
  "MANUFACTURER",
  "HSN",
  "SCHEDULE",
  "MRP",
  "DISCOUNT",
  "TAXABLE",
  "GST",
] as const;
export type PosLineColumn = (typeof POS_LINE_COLUMNS)[number];
const posLineColumns = z
  .array(z.enum(POS_LINE_COLUMNS))
  .max(POS_LINE_COLUMNS.length)
  .refine((columns) => new Set(columns).size === columns.length, "Choose each optional POS column at most once.");

export const counterForm = z.object({
  branchId: optionValue("Choose a branch."),
  name: z
    .string()
    .trim()
    .min(1, "Enter a name for this counter, for example Counter 1.")
    .max(DEVICE_NAME_MAX, `Use ${DEVICE_NAME_MAX} characters or fewer.`)
    // eslint-disable-next-line no-control-regex -- rejecting control characters is the point
    .refine((v) => !/[\u0000-\u001F\u007F-\u009F]/.test(v), "Remove special characters."),
  /** A profile id, or NO_PRINTER_PROFILE. */
  printerProfileId: z.string(),
  hasCashDrawer: z.boolean(),
  visibleLineColumns: posLineColumns,
  active: z.boolean(),
});
export type CounterFormValues = z.infer<typeof counterForm>;
