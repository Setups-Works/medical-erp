import type { Tint } from "@marunthagam/ui";

/** 1 Monday to 7 Sunday, as the API counts. */
export const DAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].map((label, i) => ({ value: i + 1, label }));

/** "Every day", "Mon to Fri" or "Mon, Wed". */
export function daysText(days: number[]): string {
  const sorted = [...days].sort((a, b) => a - b);
  if (sorted.length === 7) return "Every day";
  const name = (d?: number) => DAYS.find((x) => x.value === d)?.label ?? "";
  const first = sorted[0] ?? 0;
  const inRow = sorted.length > 2 && sorted.every((d, i) => d === first + i);
  return inRow ? `${name(first)} to ${name(sorted[sorted.length - 1])}` : sorted.map(name).join(", ");
}

const SOON_DAYS = 30;
/** How a paper stands on a day: null when it is fine or not recorded. */
export function paperState(until: string | undefined, today: string): { label: string; tint: Tint } | null {
  if (!until) return null;
  if (until < today) return { label: "ended", tint: "red" };
  const days = (Date.parse(until) - Date.parse(today)) / 86_400_000;
  return days <= SOON_DAYS ? { label: "ends soon", tint: "amber" } : null;
}

/** Share of trips that ended in a delivery, or null without trips. */
export const successText = (delivered: number, failed: number) => (delivered + failed ? `${Math.round((delivered * 100) / (delivered + failed))}%` : null);
