"use client";

import { Badge, Callout, Card, formatCount, formatDateLong } from "@marunthagam/ui";
import { useSecurityOverview } from "../securityQueries";
import { CertificationRow } from "./CertificationRow";
import { CONTROL_STATUS, ListState, SeverityBadge } from "./SecurityPart";
import { SettingRow } from "./SettingRow";

function Figure({ label, value, tone, testId }: { label: string; value: number | undefined; tone?: "bad"; testId: string }) {
  return (
    <Card className="p-4">
      <p className="text-[12.5px] text-ink-3">{label}</p>
      <p className={`mt-1 font-mono text-[22px] ${tone === "bad" && (value ?? 0) > 0 ? "text-critical" : "text-ink"}`} data-testid={testId}>
        {formatCount(value ?? 0)}
      </p>
    </Card>
  );
}

/** The state of security at a glance: what is open or overdue, certification status, retention, and the numbers the rules use. */
export function SecurityOverviewPanel({ canManage }: { canManage: boolean }) {
  const overview = useSecurityOverview();
  const o = overview.data;
  return (
    <div className="flex flex-col gap-6 pt-3">
      <ListState query={overview} isEmpty={false} emptyTitle="">
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <Figure label="Open findings" value={o?.openFindings} testId="figure-findings" />
          <Figure label="Past their fix-by date" value={o?.overdueFindings} tone="bad" testId="figure-overdue" />
          <Figure label="CERT-In reports due" value={o?.reportsDue} testId="figure-due" />
          <Figure label="CERT-In reports overdue" value={o?.reportsOverdue} tone="bad" testId="figure-late" />
          <Figure label="Open incidents" value={o?.openIncidents} testId="figure-incidents" />
          <Figure label="Open alerts" value={o?.openAlerts} tone="bad" testId="figure-alerts" />
        </div>
        <section className="flex flex-col gap-2" aria-label="Open findings by severity">
          <h2 className="text-[15px] font-medium text-ink">Open findings by severity</h2>
          <p className="flex flex-wrap items-center gap-3 text-[13.5px] text-ink" data-testid="by-severity">
            {Object.entries(o?.openBySeverity ?? {}).map(([code, n]) => (
              <span key={code} className="flex items-center gap-1.5">
                <SeverityBadge code={code} /> {n}
              </span>
            ))}
          </p>
        </section>
        <section className="flex flex-col gap-2" aria-label="Controls">
          <h2 className="text-[15px] font-medium text-ink">Controls</h2>
          <p className="flex flex-wrap items-center gap-3 text-[13.5px] text-ink">
            {Object.entries(o?.controlsByStatus ?? {}).map(([code, n]) => (
              <span key={code} className="flex items-center gap-1.5">
                <Badge tint={CONTROL_STATUS[code]?.tint ?? "slate"}>{CONTROL_STATUS[code]?.label ?? code}</Badge> {n}
              </span>
            ))}
          </p>
        </section>
        <section className="flex flex-col gap-2" aria-label="Certification status">
          <h2 className="text-[15px] font-medium text-ink">Certification status</h2>
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="cert-list">
            {(o?.certifications ?? []).map((c) => (
              <li key={`${c.code}-${c.version}`} data-testid={`cert-${c.code}`}>
                <CertificationRow cert={c} canManage={canManage} />
              </li>
            ))}
          </ul>
        </section>
        <section className="flex flex-col gap-2" aria-label="Logs and limits">
          <h2 className="text-[15px] font-medium text-ink">Logs and limits</h2>
          {o?.retention && (
            <Callout tone={o.retention.meetsRequirement ? "info" : "critical"} data-testid="retention">
              Security events are kept {o.retention.keepDays} days; the requirement is {o.retention.requiredDays} days in India (CERT-In directions, researched, awaiting sign-off).{" "}
              {formatCount(o.retention.events ?? 0)} kept{o.retention.oldestEvent ? `, oldest ${formatDateLong(o.retention.oldestEvent)}` : ""}. Sign-in and change history stays in the audit log.
            </Callout>
          )}
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="setting-list">
            {(o?.settings ?? []).map((s) => (
              <li key={`${s.code}-${s.version}`}>
                <SettingRow setting={s} canManage={canManage} />
              </li>
            ))}
          </ul>
        </section>
      </ListState>
    </div>
  );
}
