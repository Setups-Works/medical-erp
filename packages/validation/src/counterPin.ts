/**
 * Counter PIN forms (PLT-10), mirroring CounterPinController. The length rule is the server's configuration
 * (GET /api/v1/me/counter-pin), so it is a parameter here.
 */
import { z } from "zod";
import { PASSWORD_MAX } from "./auth";

const password = z.string().min(1, "Enter your password.").max(PASSWORD_MAX, `Keep it under ${PASSWORD_MAX} characters.`);

export function counterPin(minLength: number, maxLength: number) {
  const size = minLength === maxLength ? `${minLength}` : `${minLength} to ${maxLength}`;
  return z.string().regex(/^\d*$/, "Use digits only.").min(minLength, `Use ${size} digits.`).max(maxLength, `Use ${size} digits.`);
}

export function counterPinForm(minLength: number, maxLength: number) {
  return z
    .object({ password, pin: counterPin(minLength, maxLength), confirmPin: z.string() })
    .refine((v) => v.pin === v.confirmPin, { message: "The two PINs don’t match.", path: ["confirmPin"] });
}
export type CounterPinForm = z.infer<ReturnType<typeof counterPinForm>>;

export const removeCounterPinForm = z.object({ password });
export type RemoveCounterPinForm = z.infer<typeof removeCounterPinForm>;
