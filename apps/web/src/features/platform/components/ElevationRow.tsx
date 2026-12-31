"use client";

import { useState } from "react";
import type { PrivilegedElevation } from "@marunthagam/api-client";
import { Badge, Button, Callout } from "@marunthagam/ui";
import { formatDateTime } from "@/features/reports/utils";
import { problemMessage } from "@/lib/problem";
import { useDecideElevation, useElevationAction } from "../privilegedQueries";
import { REQUEST_STATUS } from "../privilegedLabels";
import { DecisionForm } from "./DecisionForm";

/** One elevation request. The person who asked can withdraw it; someone else approves or refuses; a running one can be ended. */
export function ElevationRow({ item: e, me, canApprove, canRequest }: { item: PrivilegedElevation; me: string; canApprove: boolean; canRequest: boolean }) {
  const decide = useDecideElevation();
  const cancel = useElevationAction("cancel");
  const revoke = useElevationAction("revoke");
  const [deciding, setDeciding] = useState(false);
  const id = e.id ?? "";
  const version = e.version ?? 0;
  const running = e.status === "APPROVED" && !!e.expiresAt && new Date(e.expiresAt).getTime() > Date.now();
  const status = e.status === "APPROVED" && !running ? { label: "Ended", tint: "slate" as const } : (REQUEST_STATUS[e.status ?? "PENDING"] ?? REQUEST_STATUS.PENDING!);
  const mine = e.requestedBy === me;
  const err = cancel.error ?? revoke.error;
  return (
    <div className="flex flex-col gap-2 px-4 py-3">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span className="font-medium">{e.actionLabel}</span>
            <Badge tint={status.tint}>{status.label}</Badge>
            <span className="text-ink-3">{e.minutes} min asked</span>
          </p>
          <p className="mt-0.5 text-[12.5px] text-ink-3">{e.reason}</p>
          <p className="mt-0.5 text-[12px] text-ink-3">
            {e.requestedByName} · <span className="font-mono">{formatDateTime(e.requestedAt)}</span>
            {e.decidedByName ? ` · decided by ${e.decidedByName}` : ""}
            {e.expiresAt && e.status === "APPROVED" ? ` · ${running ? "until" : "ended"} ${formatDateTime(e.expiresAt)}` : ""}
            {e.decisionNote ? ` · "${e.decisionNote}"` : ""}
          </p>
        </div>
        <div className="flex gap-1">
          {e.status === "PENDING" && canApprove && !mine && !deciding && (
            <Button variant="outline" size="sm" onClick={() => setDeciding(true)} data-testid={`elevation-decide-${id}`}>
              Decide
            </Button>
          )}
          {e.status === "PENDING" && mine && canRequest && (
            <Button variant="ghost" size="sm" disabled={cancel.isPending} onClick={() => cancel.mutate({ id, version })} data-testid={`elevation-cancel-${id}`}>
              Withdraw
            </Button>
          )}
          {running && canApprove && (
            <Button variant="ghost" size="sm" disabled={revoke.isPending} onClick={() => revoke.mutate({ id, version })} data-testid={`elevation-revoke-${id}`}>
              End now
            </Button>
          )}
        </div>
      </div>
      {deciding && (
        <DecisionForm
          testId="elevation-decision"
          withMinutes
          defaultMinutes={e.minutes}
          onCancel={() => setDeciding(false)}
          onDecide={async (v) => {
            await decide.mutateAsync({ id, version, approve: v.approve, minutes: v.minutes, note: v.note });
            setDeciding(false);
          }}
        />
      )}
      {err && <Callout tone="critical">{problemMessage(err, "Couldn't change the request.")}</Callout>}
    </div>
  );
}
