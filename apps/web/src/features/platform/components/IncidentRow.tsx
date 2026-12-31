"use client";

import { useState } from "react";
import type { SecurityIncidentView } from "@marunthagam/api-client";
import { Badge, Button, Callout } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { formatDateTime } from "@/features/reports/utils";
import { useUpdateIncident } from "../securityQueries";
import { CertinReportForm } from "./CertinReportForm";
import { CERTIN_STATE, INCIDENT_STATUS, SeverityBadge } from "./SecurityPart";

/** "5 h 12 min left" or "1 h 3 min overdue". */
export function clock(minutes: number | undefined): string {
  if (minutes === undefined) return "";
  const m = Math.abs(minutes);
  const text = `${Math.floor(m / 60)} h ${m % 60} min`;
  return minutes < 0 ? `${text} overdue` : `${text} left`;
}

/** One incident with its CERT-In clock; staff move it on (contained, resolved) and record the CERT-In report. */
export function IncidentRow({ incident: i, canManage }: { incident: SecurityIncidentView; canManage: boolean }) {
  const update = useUpdateIncident();
  const [reporting, setReporting] = useState(false);
  const state = CERTIN_STATE[i.certinState ?? "NOT_REPORTABLE"] ?? CERTIN_STATE.NOT_REPORTABLE!;
  const move = (status: "CONTAINED" | "RESOLVED") =>
    update.mutate({ id: i.id ?? "", version: i.version ?? 0, body: { title: i.title ?? "", summary: i.summary ?? "", severity: i.severity ?? "", status, certinReportable: i.certinReportable ?? false } });

  return (
    <div className="flex flex-col gap-3 px-4 py-3">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span className="font-medium">{i.title}</span>
            <SeverityBadge code={i.severity} />
            <Badge tint="slate">{INCIDENT_STATUS[i.status ?? "OPEN"]}</Badge>
            <Badge tint={state.tint}>{state.label}</Badge>
          </p>
          {i.summary && <p className="mt-0.5 text-[12.5px] text-ink-3">{i.summary}</p>}
          <p className="mt-0.5 text-[12px] text-ink-3">
            Noticed {formatDateTime(i.detectedAt)}
            {i.certinReportable && i.certinDueAt ? ` · report due ${formatDateTime(i.certinDueAt)}` : ""}
            {i.certinReportedAt ? ` · reported ${formatDateTime(i.certinReportedAt)} (${i.certinReference})` : ""}
            {i.certinMinutesLeft !== undefined && i.certinMinutesLeft !== null ? ` · ${clock(i.certinMinutesLeft)}` : ""}
          </p>
        </div>
        {canManage && i.status !== "RESOLVED" && (
          <div className="flex flex-wrap gap-1">
            {i.certinReportable && !i.certinReportedAt && !reporting && (
              <Button variant="outline" size="sm" onClick={() => setReporting(true)} data-testid={`incident-report-${i.id}`}>
                Record CERT-In report
              </Button>
            )}
            {i.status === "OPEN" && (
              <Button variant="ghost" size="sm" disabled={update.isPending} onClick={() => move("CONTAINED")}>
                Mark contained
              </Button>
            )}
            <Button variant="ghost" size="sm" disabled={update.isPending} onClick={() => move("RESOLVED")} data-testid={`incident-resolve-${i.id}`}>
              Resolve
            </Button>
          </div>
        )}
      </div>
      {reporting && <CertinReportForm incident={i} onDone={() => setReporting(false)} />}
      {update.error && <Callout tone="critical">{problemMessage(update.error, "Couldn't change the incident.")}</Callout>}
    </div>
  );
}
