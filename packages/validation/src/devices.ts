/**
 * Device registration (AUT-11, onboarding Devices step). Mirrors DeviceRequest / DeviceUpdateRequest in meno-api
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
