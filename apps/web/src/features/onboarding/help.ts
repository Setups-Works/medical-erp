import type { HelpSupportGrantView } from "@marunthagam/api-client";
import { formatInstantInZone as formatInstant } from "@marunthagam/ui";

/**
 * Set-up help words (AUT-14). The API sends codes, times and limits; the sentences are the UI's job.
 * Plain truth first: Marunthagam support can only look, even with Assist, and a partner can't use the access yet.
 */
export const READ_ONLY_TODAY = "For now Marunthagam support can only look at your account, even with Assist. Your partner can't use this access yet.";

export const NOT_BUILT_ITEMS = [
  "Changes made for you by support: with Assist they can only look, like View only",
  "A way for your partner to use the access you give them",
  "Confirmation of a set-up call by WhatsApp (it comes by email)",
  "A list of partners: only the partner code you gave at sign-up is held",
];

export const SCOPE_CHOICES = [
  { value: "VIEW", label: "View only", description: "They can look at your screens and records to help. They cannot change anything." },
  { value: "ASSIST", label: "Assist", description: "They can look, and later also make changes for you. Changing things is not built yet. Every action is listed below." },
] as const;

export const scopeLabel = (scope: string | undefined) => (scope === "ASSIST" ? "Assist" : "View only");

export function recipientLabel(kind: string | undefined, partnerCode?: string | null): string {
  return kind === "PARTNER" ? `Your partner${partnerCode ? ` (code ${partnerCode})` : ""}` : "Marunthagam support";
}

/** yyyy-MM-dd plus whole days (calendar arithmetic only, no time zones involved). */
export function addDaysIso(iso: string, days: number): string {
  const d = new Date(`${iso}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

const zoneName = (zone: string) => (zone === "Asia/Kolkata" ? "India time" : zone);

/** "18 Dec 2026, 6:42 pm India time": an instant said in the business's zone, in words. */
export function formatInstantInZone(iso: string | null | undefined, zone: string): string {
  return iso ? `${formatInstant(iso, zone)} ${zoneName(zone)}` : "";
}

const plural = (n: number, word: string) => `${n} ${word}${n === 1 ? "" : "s"}`;

/** 24 → "1 day (24 hours)"; 5 → "5 hours"; 36 → "1 day 12 hours (36 hours)". */
export function durationWords(hours: number): string {
  if (!Number.isInteger(hours) || hours < 1) return "";
  const days = Math.floor(hours / 24);
  const rest = hours % 24;
  if (days === 0) return plural(hours, "hour");
  return `${plural(days, "day")}${rest ? ` ${plural(rest, "hour")}` : ""} (${plural(hours, "hour")})`;
}

/** Seconds left said as "1 day 3 hours left", "23 hours 41 minutes left", "Less than a minute left". */
export function timeLeftWords(seconds: number): string {
  if (seconds <= 0) return "No time left";
  const days = Math.floor(seconds / 86400);
  const hours = Math.floor((seconds % 86400) / 3600);
  const minutes = Math.floor((seconds % 3600) / 60);
  if (days > 0) return `${plural(days, "day")}${hours ? ` ${plural(hours, "hour")}` : ""} left`;
  if (hours > 0) return `${plural(hours, "hour")}${minutes ? ` ${plural(minutes, "minute")}` : ""} left`;
  if (minutes > 0) return `${plural(minutes, "minute")} left`;
  return "Less than a minute left";
}

/** Seconds from `nowMs` to `expiresAt`, never below 0. `nowMs` is the server's clock as last seen (see useServerClock). */
export const secondsUntil = (expiresAt: string | undefined, nowMs: number) => (expiresAt ? Math.max(0, Math.floor((Date.parse(expiresAt) - nowMs) / 1000)) : 0);

/** Earlier grants (everything that is not in force now), newest first as the API sends them. */
export const earlierGrants = (grants: readonly HelpSupportGrantView[] | undefined, activeId: string | undefined) => (grants ?? []).filter((g) => g.id !== activeId);

/** How an ended grant reads: stopped by the owner, or ran out. */
export function endedText(g: HelpSupportGrantView, zone: string): string {
  if (g.status === "REVOKED") return `Stopped${g.revokedByName ? ` by ${g.revokedByName}` : ""} on ${formatInstantInZone(g.revokedAt, zone)}`;
  return `Ran out on ${formatInstantInZone(g.expiresAt, zone)}`;
}

export const formatPhone = (phone: string | undefined) => (phone && /^\+91\d{10}$/.test(phone) ? `+91 ${phone.slice(3, 8)} ${phone.slice(8)}` : (phone ?? ""));
