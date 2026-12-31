"use client";

import { Badge, Callout, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { usePrivilegedOverview } from "../privilegedQueries";

function Figure({ id, label, value, hint }: { id: string; label: string; value: number | string; hint?: string }) {
  return (
    <div className="flex flex-col gap-0.5 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]">
      <p className="text-[12.5px] text-ink-3">{label}</p>
      <p className="font-mono text-[22px] text-ink" data-testid={`figure-${id}`}>
        {value}
      </p>
      {hint && <p className="text-[12px] text-ink-3">{hint}</p>}
    </div>
  );
}

/** Where privileged access stands: what is waiting, what is running, who has a key, and whether each safeguard is on. */
export function PrivilegedOverviewPanel() {
  const overview = usePrivilegedOverview();
  if (overview.isError) return <Callout tone="critical">{problemMessage(overview.error, "Couldn't load the numbers.")}</Callout>;
  if (overview.isPending) return <Skeleton className="mt-3 h-32" />;
  const o = overview.data;
  const c = o.counts ?? {};
  const state = (on: boolean | undefined) => <Badge tint={on ? "green" : "amber"}>{on ? "On" : "Off"}</Badge>;
  return (
    <div className="flex flex-col gap-4 pt-3">
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <Figure id="waiting" label="Requests waiting" value={(c.pendingElevations ?? 0) + (c.pendingApprovals ?? 0)} hint={`${c.pendingElevations ?? 0} elevation, ${c.pendingApprovals ?? 0} two-person`} />
        <Figure id="running" label="Elevations running" value={c.activeElevations ?? 0} />
        <Figure id="keys" label="Staff with a key" value={`${c.staffWithKey ?? 0} of ${c.staff ?? 0}`} hint={`You have ${o.myKeys ?? 0}`} />
        <Figure id="unreviewed" label="Break-glass uses to review" value={c.unreviewedBreakGlass ?? 0} hint={`${c.breakGlassAccounts ?? 0} emergency account(s)`} />
      </div>
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="safeguards">
        <li className="flex items-center justify-between gap-3 px-4 py-3 text-[13.5px] text-ink">
          Hardware key at sign-in {state(o.mfaRequired)}
        </li>
        <li className="flex items-center justify-between gap-3 px-4 py-3 text-[13.5px] text-ink">
          Elevation for gated actions {state(o.elevationEnforced)}
        </li>
        <li className="flex items-center justify-between gap-3 px-4 py-3 text-[13.5px] text-ink">
          Second person for destructive actions {state(o.twoPersonEnforced)}
        </li>
        <li className="flex items-center justify-between gap-3 px-4 py-3 text-[13.5px] text-ink">
          Hardware keys set up on this server <Badge tint={o.webauthnConfigured ? "green" : "amber"}>{o.webauthnConfigured ? "Yes" : "Not yet"}</Badge>
        </li>
      </ul>
    </div>
  );
}
