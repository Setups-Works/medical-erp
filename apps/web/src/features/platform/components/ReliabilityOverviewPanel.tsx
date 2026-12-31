"use client";

import type { Reliability } from "@marunthagam/api-client";
import { Badge, Card, formatCount, type Tint } from "@marunthagam/ui";

export const CHECK_STATUS: Record<string, { label: string; tint: Tint }> = {
  OK: { label: "Good", tint: "green" },
  WARN: { label: "Needs attention", tint: "amber" },
  FAIL: { label: "Failing", tint: "red" },
  UNKNOWN: { label: "Not known yet", tint: "slate" },
};

/** The checks, each with what is true or not yet true, and the tiers with their recovery targets. Colour is never the only signal: the word is always written. */
export function ReliabilityOverviewPanel({ data }: { data: Reliability }) {
  return (
    <div className="flex flex-col gap-4">
      <p className="text-[13px] text-ink-2" data-testid="rel-tier">Run at the <strong className="text-ink">{data.tier?.label}</strong> tier: recover to within {formatCount(data.tier?.rpoMinutes ?? 0)} minutes of data (RPO) and be back within {formatCount(data.tier?.rtoMinutes ?? 0)} minutes (RTO), {data.tier?.availabilityPct}% available.</p>
      <ul className="flex flex-col divide-y divide-hair rounded-card border border-hair" data-testid="rel-checks">
        {(data.checks ?? []).map((c) => (
          <li key={c.code} className="flex flex-wrap items-start gap-x-4 gap-y-1 px-4 py-3" data-testid={`rel-check-${c.code}`}>
            <span className="w-56 text-[13.5px] font-medium text-ink">{c.label}</span>
            <Badge tint={CHECK_STATUS[c.status ?? "UNKNOWN"]?.tint ?? "slate"}>{CHECK_STATUS[c.status ?? "UNKNOWN"]?.label ?? c.status}</Badge>
            <span className="min-w-0 flex-1 basis-64 text-[13px] text-ink-3">{c.detail}</span>
          </li>
        ))}
      </ul>
      <Card className="flex flex-col gap-2 p-4">
        <h2 className="text-[13px] font-medium text-ink">Tiers and their targets</h2>
        <ul className="grid gap-2 text-[13px] text-ink-2 sm:grid-cols-3" data-testid="rel-tiers">
          {(data.tiers ?? []).map((t) => (
            <li key={t.code} className="rounded-card border border-hair p-3"><span className="font-medium text-ink">{t.label}</span>{t.active && <Badge tint="blue" className="ml-2">This service</Badge>}<br />{t.availabilityPct}% available · RPO {t.rpoMinutes} min · RTO {t.rtoMinutes} min</li>
          ))}
        </ul>
      </Card>
    </div>
  );
}
