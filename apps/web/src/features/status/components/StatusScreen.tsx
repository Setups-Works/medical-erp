"use client";

import type { StatusPublicNotice } from "@marunthagam/api-client";
import { Badge, Callout, Skeleton, formatInstantInZone } from "@marunthagam/ui";
import { AuthHeading, AuthShell } from "@/features/auth/components/AuthShell";
import { problemMessage } from "@/lib/problem";
import { IMPACT, KIND, OVERALL, PHASE } from "../labels";
import { useServiceStatus } from "../queries";

const ZONE = "Asia/Kolkata";

/**
 * The public status page (ADM-16, /status): is Marunthagam working right now, what is broken, what is planned, and what
 * happened lately. Everything comes from the API; the same data feeds the in-app banner. No sign-in.
 */
export function StatusScreen() {
  const status = useServiceStatus();
  const s = status.data;
  const overall = OVERALL[s?.overall ?? "OPERATIONAL"];
  return (
    <AuthShell wide>
      <AuthHeading title="Marunthagam status" description="Whether Marunthagam is working, what we are fixing, and what we have planned." />
      {status.isPending ? (
        <Skeleton className="h-48" aria-busy="true" />
      ) : status.isError || !s ? (
        <Callout tone="critical" data-testid="status-error">{problemMessage(status.error, "Couldn't load the status. Try again in a moment.")}</Callout>
      ) : (
        <div className="flex flex-col gap-6" data-testid="status">
          <p className="flex items-center gap-2 text-[15px] font-semibold text-ink" role="status" data-testid="status-overall">
            <Badge tint={overall?.tone ?? "slate"}>{s.overall}</Badge>
            {overall?.label}
          </p>
          <Section id="status-active" title="Happening now" empty="Nothing is wrong right now." notices={s.active ?? []} />
          <Section id="status-upcoming" title={`Planned maintenance (announced at least ${s.maintenanceLeadHours} hours ahead)`} empty="No maintenance is planned." notices={s.upcoming ?? []} />
          <Section id="status-history" title="Recent history" empty="Nothing to show for this period." notices={s.history ?? []} />
        </div>
      )}
    </AuthShell>
  );
}

function Section({ id, title, empty, notices }: { id: string; title: string; empty: string; notices: StatusPublicNotice[] }) {
  return (
    <section aria-labelledby={id} className="flex flex-col gap-3">
      <h2 id={id} className="text-[15px] font-semibold text-ink">{title}</h2>
      {notices.length === 0 ? (
        <p className="text-[14px] text-ink-2" data-testid={`${id}-empty`}>{empty}</p>
      ) : (
        <ul className="flex flex-col gap-3" data-testid={`${id}-list`}>
          {notices.map((n) => <NoticeCard key={n.id} n={n} />)}
        </ul>
      )}
    </section>
  );
}

function NoticeCard({ n }: { n: StatusPublicNotice }) {
  const when = n.kind === "MAINTENANCE" ? `${formatInstantInZone(n.startsAt, ZONE)} to ${formatInstantInZone(n.endsAt, ZONE)}` : `Started ${formatInstantInZone(n.startsAt, ZONE)}${n.endsAt ? `, resolved ${formatInstantInZone(n.endsAt, ZONE)}` : ""}`;
  return (
    <li className="rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="status-notice">
      <p className="flex flex-wrap items-center gap-2 text-[14px] text-ink">
        <span className="font-medium">{n.title}</span>
        <Badge tint="slate">{PHASE[n.phase ?? ""] ?? n.phase}</Badge>
        <span className="text-[12.5px] text-ink-3">{KIND[n.kind ?? ""]} · {IMPACT[n.impact ?? ""]}</span>
      </p>
      <p className="mt-0.5 text-[12.5px] text-ink-3">{when}</p>
      <ol className="mt-2 flex flex-col gap-1.5 border-l border-line pl-3">
        {[...(n.updates ?? [])].reverse().map((u) => (
          <li key={`${u.at}-${u.state}`} className="text-[13.5px] text-ink-2">
            <span className="text-ink-3">{formatInstantInZone(u.at, ZONE)} · {PHASE[u.state ?? ""] ?? u.state}: </span>
            {u.message}
          </li>
        ))}
      </ol>
    </li>
  );
}
