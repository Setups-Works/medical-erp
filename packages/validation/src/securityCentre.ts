import { z } from "zod";

// Security centre (SEC-12) and passkeys (SEC-13). The same rules as the API's checks and the database constraints.
export const PASSKEY_LABEL_MAX = 60;

export const passkeyForm = z.object({
  label: z.string().trim().min(1, "Name the passkey, for example Office laptop.").max(PASSKEY_LABEL_MAX, `Use at most ${PASSKEY_LABEL_MAX} characters.`),
});
