import { z } from "zod";

// Reliability (PLT-41, PLT-43, SEC-15). The same limits as the API's checks and the database.
const region = z.string().trim().regex(/^[a-z0-9-]{2,40}$/, "Use 2 to 40 lower-case letters, digits or dashes, as the provider names the region.");

export const backupCopyForm = z.object({
  backupRunId: z.string().min(1, "Choose a backup."),
  region,
  encrypted: z.boolean(),
  keyRef: z.string().trim().max(80, "Keep the key name to 80 characters."),
  lockedUntil: z.string(),
  deletionProtected: z.boolean(),
  separateCredentials: z.boolean(),
}).superRefine((v, ctx) => {
  if (v.encrypted && !v.keyRef) ctx.addIssue({ code: "custom", path: ["keyRef"], message: "Name the key the copy is encrypted with (the name, never the key)." });
});

export const restoreDrillForm = z.object({
  startedAt: z.string().min(1, "Enter when the drill started."),
  finishedAt: z.string().min(1, "Enter when the drill finished."),
  note: z.string().trim().max(300, "Keep the note to 300 characters."),
}).refine((v) => !v.startedAt || !v.finishedAt || v.finishedAt >= v.startedAt, { path: ["finishedAt"], message: "The drill can't finish before it started." });

export const recoveryWindowForm = z.object({
  earliestRestorePoint: z.string().min(1, "Enter the earliest moment the database can be restored to."),
  archiveLagMinutes: z.string().regex(/^\d{1,6}$/, "Enter how many minutes the log archive is behind (0 or more)."),
});

export const reliabilitySettingForm = z.object({ value: z.string().trim().max(60, "Keep it to 60 characters.") });
