"use client";

import type { ReactNode } from "react";
import { Badge, Button, Callout, EmptyState, Skeleton, type Tint } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";

/** Words and colours for the statuses on /platform/security. Always written out, never colour alone. */
export const SEVERITY_TINT: Record<string, Tint> = { CRITICAL: "red", HIGH: "red", MEDIUM: "amber", LOW: "slate" };
export const FINDING_STATUS: Record<string, { label: string; tint: Tint }> = {
  OPEN: { label: "Open", tint: "amber" },
  IN_PROGRESS: { label: "In progress", tint: "blue" },
  FIXED: { label: "Fixed", tint: "green" },
  ACCEPTED_RISK: { label: "Risk accepted", tint: "slate" },
};
export const INCIDENT_STATUS: Record<string, string> = { OPEN: "Open", CONTAINED: "Contained", RESOLVED: "Resolved" };
export const CERTIN_STATE: Record<string, { label: string; tint: Tint }> = {
  NOT_REPORTABLE: { label: "Not reportable", tint: "slate" },
  DUE: { label: "Report due", tint: "amber" },
  OVERDUE: { label: "Report overdue", tint: "red" },
  REPORTED_IN_TIME: { label: "Reported in time", tint: "green" },
  REPORTED_LATE: { label: "Reported late", tint: "amber" },
};
export const CERT_STATUS: Record<string, string> = { NOT_STARTED: "Not started", IN_PROGRESS: "In progress", READY: "Ready for audit", CERTIFIED: "Certified" };
export const CONTROL_STATUS: Record<string, { label: string; tint: Tint }> = {
  IN_PLACE: { label: "In place", tint: "green" },
  PARTIAL: { label: "Partly", tint: "amber" },
  NOT_YET: { label: "Not yet", tint: "red" },
  NOT_APPLICABLE: { label: "Not applicable", tint: "slate" },
};
export const CHECK_RESULT: Record<string, string> = { PENDING: "Pending", PASS: "Pass", FAIL: "Fail", NOT_APPLICABLE: "Not applicable" };
export const ALERT_STATUS: Record<string, string> = { OPEN: "Open", ACKNOWLEDGED: "Acknowledged", RESOLVED: "Resolved" };
export const AREA: Record<string, string> = { SUPPLY_CHAIN: "Supply chain (SEC-08)", EDGE: "API and edge (SEC-10)", SDLC: "Secure development (SEC-14)" };

export const toOptions = (map: Record<string, string>) => Object.entries(map).map(([value, label]) => ({ value, label }));

export function SeverityBadge({ code }: { code: string | undefined }) {
  return <Badge tint={SEVERITY_TINT[code ?? ""] ?? "slate"}>{(code ?? "").charAt(0) + (code ?? "").slice(1).toLowerCase()}</Badge>;
}

/** Loading, error (with retry) and empty states shared by every list on the page. */
export function ListState({ query, isEmpty, emptyTitle, children }: { query: { isError: boolean; isPending: boolean; error: unknown; refetch: () => unknown }; isEmpty: boolean; emptyTitle: string; children: ReactNode }) {
  if (query.isError) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()}>Try again</Button>}>
        {problemMessage(query.error, "Couldn't load this list.")}
      </Callout>
    );
  }
  if (query.isPending) return <Skeleton className="h-32" />;
  return isEmpty ? <EmptyState title={emptyTitle} /> : <>{children}</>;
}
