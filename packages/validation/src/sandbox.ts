import { z } from "zod";

/** The practice copy's own sign-in (PLT-38). The server applies the configured password length. */
export const sandboxForm = z.object({
  email: z.string().email("Enter an email address."),
  mobile: z.string().regex(/^[6-9]\d{9}$/, "Enter a 10-digit mobile number."),
  password: z.string().min(1, "Choose a password.").max(128),
  accepted: z.boolean().refine((v) => v, "Please accept the terms and privacy notice."),
});
export type SandboxValues = z.infer<typeof sandboxForm>;
