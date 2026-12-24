"use client";

import type { PlatformAnalytics } from "@marunthagam/api-client";
import { Badge, Callout, Card, Skeleton, formatCount, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { usePlatformAnalytics } from "../businessQueries";

type Tone = "green" | "amber" | "slate";

/** A count with its label; amber when it needs attention (more than none). */
function Figure({ label, value, watch, id }: { label: string; value: number | undefined; watch?: boolean; id: string }) {
  const n = value ?? 0;
  return (
    <div className="flex items-baseline justify-between gap-3 py-1.5" data-testid={`figure-${id}`}>
      <dt className="text-[13px] text-ink-3">{label}</dt>
      <dd className="flex items-center gap-2 font-mono text-[14px] tabular-nums text-ink">
        {formatCount(n)}
        {watch && n > 0 && <Badge tint={"amber" satisfies Tone}>Look</Badge>}
      </dd>
    </div>
  );
}

/**
 * DSH-09: the platform at a glance, beyond the business list: which plans people are on, what that is worth (an estimate
 * from plan list prices; payments are not built), how much they use Marunthagam and what needs Marunthagam's attention.
 */
export function AnalyticsPanel({ enabled }: { enabled: boolean }) {
  const q = usePlatformAnalytics(enabled);
  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn't load the analytics.")}</Callout>;
  if (q.isPending) return <Skeleton className="h-48" />;
  const a: PlatformAnalytics = q.data;
  const h = a.health;
  const u = a.usage;
  return (
    <div className="grid gap-3 lg:grid-cols-2 xl:grid-cols-4" data-testid="platform-analytics">
      <Card className="flex flex-col gap-2" data-testid="analytics-plans">
        <h2 className="text-[15px] font-medium text-ink">Plans</h2>
        <dl className="flex flex-col divide-y divide-line">
          <Figure id="paid" label="On a paid plan" value={a.paid} />
          <Figure id="trials" label="On a trial" value={a.trials} />
          <Figure id="noplan" label="No plan yet" value={a.noPlan} />
        </dl>
        {(a.plans ?? []).length > 0 && (
          <ul className="flex flex-col gap-1 border-t border-line pt-2 text-[13px]">
            {(a.plans ?? []).map((p) => (
              <li key={p.code} className="flex justify-between gap-2">
                <span className="text-ink-2">{p.name}</span>
                <span className="font-mono tabular-nums text-ink">{`${formatCount(p.businesses ?? 0)}${p.trials ? ` (${p.trials} trial)` : ""}`}</span>
              </li>
            ))}
          </ul>
        )}
      </Card>
      <Card className="flex flex-col gap-2" data-testid="analytics-revenue">
        <h2 className="text-[15px] font-medium text-ink">Revenue (estimate)</h2>
        {(a.revenue ?? []).length === 0 ? (
          <p className="text-[13px] text-ink-3">No business is on a paid plan yet.</p>
        ) : (
          (a.revenue ?? []).map((r) => (
            <dl key={r.currency} className="flex flex-col divide-y divide-line">
              <div className="flex justify-between gap-3 py-1.5">
                <dt className="text-[13px] text-ink-3">Per month</dt>
                <dd className="font-mono text-[14px] tabular-nums text-ink">{`${r.currency} ${formatMoney(r.monthly).replace("₹", "")}`}</dd>
              </div>
              <div className="flex justify-between gap-3 py-1.5">
                <dt className="text-[13px] text-ink-3">Per year</dt>
                <dd className="font-mono text-[14px] tabular-nums text-ink">{`${r.currency} ${formatMoney(r.yearly).replace("₹", "")}`}</dd>
              </div>
              <div className="flex justify-between gap-3 py-1.5">
                <dt className="text-[13px] text-ink-3">Paying businesses</dt>
                <dd className="font-mono text-[14px] tabular-nums text-ink">{formatCount(r.payingBusinesses ?? 0)}</dd>
              </div>
            </dl>
          ))
        )}
        <p className="text-[12px] text-ink-4">From plan list prices; billing and payments are not built yet, so this is not money received.</p>
      </Card>
      <Card className="flex flex-col gap-2" data-testid="analytics-usage">
        <h2 className="text-[15px] font-medium text-ink">Usage</h2>
        <dl className="flex flex-col divide-y divide-line">
          <Figure id="invoices-today" label="Bills today" value={u?.invoicesToday} />
          <Figure id="invoices-month" label="Bills this month" value={u?.invoicesMonth} />
          <Figure id="devices" label="Active devices" value={u?.devices} />
          <Figure id="near-limit" label="Near a plan limit" value={u?.nearLimit} watch />
        </dl>
        {(u?.top ?? []).length > 0 && (
          <ol className="flex flex-col gap-1 border-t border-line pt-2 text-[13px]" aria-label="Busiest businesses">
            {(u?.top ?? []).map((t) => (
              <li key={t.id} className="flex justify-between gap-2">
                <span className="min-w-0 truncate text-ink-2">{t.name}</span>
                <span className="font-mono tabular-nums text-ink">{formatCount(t.invoicesMonth ?? 0)}</span>
              </li>
            ))}
          </ol>
        )}
      </Card>
      <Card className="flex flex-col gap-2" data-testid="analytics-health">
        <h2 className="text-[15px] font-medium text-ink">Health</h2>
        <dl className="flex flex-col divide-y divide-line">
          <Figure id="suspended" label="Suspended" value={h?.suspended} watch />
          <Figure id="expired" label="Plan ended" value={h?.expired} watch />
          <Figure id="expiring" label="Plan ending soon" value={h?.expiringSoon} watch />
          <Figure id="trials-ending" label="Trial ending soon" value={h?.trialsEnding} watch />
          <Figure id="stuck" label="Stuck in set-up" value={h?.stuckInSetUp} watch />
          <Figure id="alerts" label="Open security alerts" value={h?.openSecurityAlerts} watch />
          <Figure id="incidents" label="Open incidents" value={h?.openIncidents} watch />
          <Figure id="findings" label="Overdue security findings" value={h?.overdueFindings} watch />
        </dl>
      </Card>
    </div>
  );
}
