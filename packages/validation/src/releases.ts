/**
 * Feature flags and desktop releases (PLT-39, /platform/releases). Mirrors ReleaseAdminController's request records,
 * ReleaseAdminService and the `feature_flag` / `desktop_release` constraints in marunthagam-api: same patterns, same words.
 */
import { z } from "zod";

export const FLAG_CODE_PATTERN = /^[a-z][a-z0-9_.-]{2,59}$/;
export const APP_VERSION_PATTERN = /^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$/;

const flagName = z.string().trim().min(1, "Enter a name.").max(120, "Keep the name under 120 characters.");
const flagDescription = z.string().trim().max(300, "Keep the description under 300 characters.");

/** Change a flag (the code never changes). */
export const flagEdit = z.object({
  name: flagName,
  description: flagDescription,
  enabled: z.boolean(),
  earlyAccessEnabled: z.boolean(),
});
export type FlagEditForm = z.input<typeof flagEdit>;
export type FlagEdit = z.infer<typeof flagEdit>;

export const flagCreate = flagEdit.extend({
  code: z
    .string()
    .trim()
    .min(1, "Enter a code.")
    .regex(FLAG_CODE_PATTERN, "Use 3 to 60 lower-case letters, digits, dots, dashes or underscores, starting with a letter."),
});
export type FlagCreateForm = z.input<typeof flagCreate>;
export type FlagCreate = z.infer<typeof flagCreate>;

export const releaseCreate = z.object({
  appVersion: z
    .string()
    .trim()
    .min(1, "Enter a version.")
    .max(30, "Keep the version under 30 characters.")
    .regex(APP_VERSION_PATTERN, "Use a version like 1.4.0 or 1.4.0-beta.1."),
  channel: z.string().min(1, "Choose a channel."),
  notes: z.string().trim().max(500, "Keep the notes under 500 characters."),
});
export type ReleaseCreateForm = z.input<typeof releaseCreate>;
export type ReleaseCreate = z.infer<typeof releaseCreate>;

export const releaseHalt = z.object({
  reason: z.string().trim().min(3, "Use 3 to 200 characters.").max(200, "Use 3 to 200 characters."),
});
export type ReleaseHaltForm = z.input<typeof releaseHalt>;
export type ReleaseHalt = z.infer<typeof releaseHalt>;
