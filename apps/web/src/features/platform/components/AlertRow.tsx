"use client";

import type { SecurityAlert } from "@marunthagam/api-client";
import { Badge, Button, Callout } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { formatDateTime } from "@/features/reports/utils";
import { useHandleAlert } from "../securityQueries";
import { ALERT_STATUS, SeverityBadge } from "./SecurityPart";

/** One alert from a detection rule; staff acknowledge it, then resolve it. */
export function AlertRow({ alert: a, canManage }: { alert: SecurityAlert; canManage: boolean }) {
  const handle = useHandleAlert();
  const id = a.id ?? "";
  return (
    <div className="flex flex-col gap-2 px-4 py-3">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span className="font-medium">{a.ruleLabel}</span>
            <SeverityBadge code={a.severity} />
            <Badge tint={a.status === "OPEN" ? "amber" : "slate"}>{ALERT_STATUS[a.status ?? "OPEN"]}</Badge>
          </p>
          <p className="mt-0.5 text-[12.5px] text-ink-3">{a.detail}</p>
          <p className="mt-0.5 text-[12px] text-ink-3">
            <span className="font-mono">{formatDateTime(a.at)}</span>
            {a.tenantName ? ` · ${a.tenantName}` : ""}
          </p>
        </div>
        {canManage && a.status !== "RESOLVED" && (
          <div className="flex gap-1">
            {a.status === "OPEN" && (
              <Button variant="outline" size="sm" disabled={handle.isPending} onClick={() => handle.mutate({ id, status: "ACKNOWLEDGED" })} data-testid={`alert-ack-${id}`}>
                Acknowledge
              </Button>
            )}
            <Button variant="ghost" size="sm" disabled={handle.isPending} onClick={() => handle.mutate({ id, status: "RESOLVED" })} data-testid={`alert-resolve-${id}`}>
              Resolve
            </Button>
          </div>
        )}
      </div>
      {handle.error && <Callout tone="critical">{problemMessage(handle.error, "Couldn't change the alert.")}</Callout>}
    </div>
  );
}
