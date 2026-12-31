import type { Tint } from "@marunthagam/ui";

export type HealthStatus = "OK" | "WARNING" | "CRITICAL" | "NOT_APPLICABLE" | "UNKNOWN";

/** Colour is never the only signal: every status has a word, and the card shows an icon too. */
export const STATUS: Record<HealthStatus, { label: string; tint: Tint }> = {
  OK: { label: "Healthy", tint: "green" },
  WARNING: { label: "Needs attention", tint: "amber" },
  CRITICAL: { label: "Act now", tint: "red" },
  NOT_APPLICABLE: { label: "Not in use", tint: "slate" },
  UNKNOWN: { label: "Couldn’t check", tint: "slate" },
};

export function statusOf(value: string | undefined): HealthStatus {
  return value && value in STATUS ? (value as HealthStatus) : "UNKNOWN";
}

/** The headline over the cards, from the overall status. */
export function headline(overall: HealthStatus, problems: number): string {
  if (overall === "CRITICAL" || overall === "WARNING") {
    return `${problems} ${problems === 1 ? "area needs" : "areas need"} your attention.`;
  }
  if (overall === "UNKNOWN") return "Some areas could not be checked just now.";
  return "Everything is in order.";
}

/** "3 days ago", "5 hours ago", "just now": whole units; the exact time is on the title attribute beside it. */
export function ageText(iso: string | null | undefined, now: Date = new Date()): string {
  if (!iso) return "";
  const minutes = Math.max(0, Math.floor((now.getTime() - Date.parse(iso)) / 60_000));
  if (minutes < 1) return "just now";
  if (minutes < 60) return `${minutes} ${minutes === 1 ? "minute" : "minutes"} ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 48) return `${hours} ${hours === 1 ? "hour" : "hours"} ago`;
  return `${Math.floor(hours / 24)} days ago`;
}

/** A plan end date is in the future for the licence row: say "in 5 days" instead of an age. */
export function untilText(iso: string | null | undefined, now: Date = new Date()): string {
  if (!iso) return "";
  const t = Date.parse(iso);
  if (t <= now.getTime()) return ageText(iso, now);
  const days = Math.max(1, Math.ceil((t - now.getTime()) / 86_400_000));
  return `in ${days} ${days === 1 ? "day" : "days"}`;
}
