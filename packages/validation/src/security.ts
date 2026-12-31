/**
 * Security assurance (PLT-44, SEC-07, /platform/security). Mirrors SecurityAssuranceController's request records,
 * the services' rules and the `security_*` constraints in marunthagam-api: same limits, same words. Severities, sources,
 * statuses and chapters are chosen from the API's options, so only their shape is checked here.
 */
import { z } from "zod";

export const RELEASE_LABEL_PATTERN = /^[A-Za-z0-9][A-Za-z0-9._-]{0,39}$/;

/** Empty (= now) or HH:mm. */
const timeOfDay = z.string().trim().regex(/^([01][0-9]|2[0-3]):[0-5][0-9]$|^$/, "Use a time like 14:30.");

const title = z.string().trim().min(3, "Use 3 to 160 characters.").max(160, "Use 3 to 160 characters.");
const longText = (max: number, what: string) => z.string().trim().max(max, `Keep the ${what} under ${max} characters.`);

export const findingEdit = z.object({
  severity: z.string().min(1, "Choose a severity."),
  title,
  detail: longText(1000, "details"),
  reference: longText(200, "reference"),
  status: z.string().min(1, "Choose a status."),
});
export type FindingEditForm = z.input<typeof findingEdit>;
export type FindingEdit = z.infer<typeof findingEdit>;

export const findingCreate = z.object({
  source: z.string().min(1, "Choose where it came from."),
  severity: z.string().min(1, "Choose a severity."),
  title,
  detail: longText(1000, "details"),
  reference: longText(200, "reference"),
  foundOn: z.string().min(1, "Pick the date it was found."),
});
export type FindingCreateForm = z.input<typeof findingCreate>;
export type FindingCreate = z.infer<typeof findingCreate>;

/** Accepting a risk needs a reason of at least 10 characters in the details (SECURITY_RISK_REASON_REQUIRED). */
export const findingEditChecked = findingEdit.refine((v) => v.status !== "ACCEPTED_RISK" || v.detail.length >= 10, {
  path: ["detail"],
  message: "Say why the risk is accepted (at least 10 characters).",
});

export const incidentCreate = z.object({
  title,
  summary: longText(1000, "summary"),
  severity: z.string().min(1, "Choose a severity."),
  detectedOn: z.string(),
  detectedTime: timeOfDay,
  certinReportable: z.boolean(),
});
export type IncidentCreateForm = z.input<typeof incidentCreate>;
export type IncidentCreate = z.infer<typeof incidentCreate>;

export const incidentEdit = z.object({
  title,
  summary: longText(1000, "summary"),
  severity: z.string().min(1, "Choose a severity."),
  status: z.string().min(1, "Choose a status."),
  certinReportable: z.boolean(),
});
export type IncidentEditForm = z.input<typeof incidentEdit>;
export type IncidentEdit = z.infer<typeof incidentEdit>;

export const certinReport = z.object({
  reportedOn: z.string(),
  reportedTime: timeOfDay,
  reference: z.string().trim().min(1, "Enter the CERT-In reference.").max(100, "Keep the reference under 100 characters."),
});
export type CertinReportForm = z.input<typeof certinReport>;
export type CertinReport = z.infer<typeof certinReport>;

export const certificationEdit = z.object({
  status: z.string().min(1, "Choose a status."),
  targetOn: z.string(),
  lastOn: z.string(),
  note: longText(500, "note"),
});
export type CertificationEditForm = z.input<typeof certificationEdit>;
export type CertificationEdit = z.infer<typeof certificationEdit>;

export const controlEdit = z.object({
  status: z.string().min(1, "Choose a status."),
  evidence: longText(300, "evidence"),
});
export type ControlEditForm = z.input<typeof controlEdit>;
export type ControlEdit = z.infer<typeof controlEdit>;

export const settingEdit = z.object({
  value: z.coerce.number({ message: "Enter a number." }).int("Use a whole number.").min(1, "Use a number from 1 to 3650.").max(3650, "Use a number from 1 to 3650."),
});
export type SettingEditForm = z.input<typeof settingEdit>;
export type SettingEdit = z.infer<typeof settingEdit>;

export const reviewCreate = z.object({
  releaseLabel: z.string().trim().min(1, "Enter the release.").regex(RELEASE_LABEL_PATTERN, "Use letters, digits, dots, dashes or underscores, up to 40."),
});
export type ReviewCreateForm = z.input<typeof reviewCreate>;
export type ReviewCreate = z.infer<typeof reviewCreate>;

/** A failed chapter needs a note (SECURITY_CHECK_NOTE_REQUIRED). */
export const checkEdit = z
  .object({ result: z.string().min(1, "Choose a result."), note: longText(500, "note") })
  .refine((v) => v.result !== "FAIL" || v.note.length > 0, { path: ["note"], message: "Say what failed." });
export type CheckEditForm = z.input<typeof checkEdit>;
export type CheckEdit = z.infer<typeof checkEdit>;

export const ruleEdit = z.object({
  enabled: z.boolean(),
  threshold: z.coerce.number({ message: "Enter a limit." }).int("Use a whole number.").min(1, "Use 1 to 100000.").max(100000, "Use 1 to 100000."),
  windowMinutes: z.coerce.number({ message: "Enter a window." }).int("Use a whole number.").min(1, "Use 1 minute to 7 days.").max(10080, "Use 1 minute to 7 days."),
});
export type RuleEditForm = z.input<typeof ruleEdit>;
export type RuleEdit = z.infer<typeof ruleEdit>;
