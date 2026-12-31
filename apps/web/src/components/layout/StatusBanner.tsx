"use client";

import Link from "next/link";
import { Icon, formatInstantInZone } from "@marunthagam/ui";
import { useServiceStatus } from "@/features/status/queries";

const ZONE = "Asia/Kolkata";

/**
 * The in-app banner (ADM-16): an open incident, maintenance running now, or maintenance starting within the banner
 * window (72 hours by default, from the API). Says nothing when all is well, and never gets in the way if the status
 * can't be read.
 */
export function StatusBanner() {
  const { data } = useServiceStatus();
  if (!data) return null;
  const now = Date.parse(data.generatedAt ?? "");
  const soon = (data.upcoming ?? []).filter((n) => Date.parse(n.startsAt ?? "") - now <= (data.bannerHours ?? 0) * 3_600_000);
  const lines = [
    ...(data.active ?? []).map((n) => n.kind === "INCIDENT" ? `${n.title}: ${n.updates?.at(-1)?.message ?? ""}` : `Maintenance in progress: ${n.title}, until ${formatInstantInZone(n.endsAt, ZONE)}.`),
    ...soon.map((n) => `Planned maintenance: ${n.title}, ${formatInstantInZone(n.startsAt, ZONE)} to ${formatInstantInZone(n.endsAt, ZONE)}.`),
  ];
  if (lines.length === 0) return null;
  return (
    <div role="status" className="flex flex-wrap items-center gap-2 border-b border-line bg-hover px-4 py-2 text-[13px] text-ink-2" data-testid="status-banner">
      <Icon name="shield" className="text-ink-3" />
      <span className="min-w-0 flex-1">{lines.join(" ")}</span>
      <Link href="/status/" className="font-medium text-ink underline">Status</Link>
    </div>
  );
}
