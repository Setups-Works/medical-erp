"use client";

import { useState } from "react";
import type { PrivilegedApproval } from "@marunthagam/api-client";
import { Badge, Button, Callout } from "@marunthagam/ui";
import { formatDateTime } from "@/features/reports/utils";
import { problemMessage } from "@/lib/problem";
import { useCancelApproval, useDecideApproval } from "../privilegedQueries";
import { REQUEST_STATUS } from "../privilegedLabels";
import { DecisionForm } from "./DecisionForm";

/** One two-person request. After it is approved, the person who asked does the action once, on the business's own page. */
export function ApprovalRow({ item: a, me, canApprove, canRequest }: { item: PrivilegedApproval; me: string; canApprove: boolean; canRequest: boolean }) {
  const decide = useDecideApproval();
  const cancel = useCancelApproval();
  const [deciding, setDeciding] = useState(false);
  const id = a.id ?? "";
  const version = a.version ?? 0;
  const mine = a.requestedBy === me;
  const open = a.status === "APPROVED" && !!a.validUntil && new Date(a.validUntil).getTime() > Date.now();
  const status = a.status === "APPROVED" && !open ? { label: "Lapsed", tint: "slate" as const } : (REQUEST_STATUS[a.status ?? "PENDING"] ?? REQUEST_STATUS.PENDING!);
  return (
    <div className="flex flex-col gap-2 px-4 py-3">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span className="font-medium">{a.actionLabel}</span>
            <span className="text-ink-2">{a.subjectLabel}</span>
            <Badge tint={status.tint}>{status.label}</Badge>
          </p>
          <p className="mt-0.5 text-[12.5px] text-ink-3">{a.reason}</p>
          <p className="mt-0.5 text-[12px] text-ink-3">
            {a.requestedByName} · <span className="font-mono">{formatDateTime(a.requestedAt)}</span>
            {a.decidedByName ? ` · decided by ${a.decidedByName}` : ""}
            {open ? ` · can be used until ${formatDateTime(a.validUntil)}` : ""}
            {a.decisionNote ? ` · "${a.decisionNote}"` : ""}
          </p>
        </div>
        <div className="flex gap-1">
          {a.status === "PENDING" && canApprove && !mine && !deciding && (
            <Button variant="outline" size="sm" onClick={() => setDeciding(true)} data-testid={`approval-decide-${id}`}>
              Decide
            </Button>
          )}
          {(a.status === "PENDING" || open) && mine && canRequest && (
            <Button variant="ghost" size="sm" disabled={cancel.isPending} onClick={() => cancel.mutate({ id, version })} data-testid={`approval-cancel-${id}`}>
              Withdraw
            </Button>
          )}
        </div>
      </div>
      {deciding && (
        <DecisionForm
          testId="approval-decision"
          withMinutes={false}
          onCancel={() => setDeciding(false)}
          onDecide={async (v) => {
            await decide.mutateAsync({ id, version, approve: v.approve, note: v.note });
            setDeciding(false);
          }}
        />
      )}
      {cancel.error && <Callout tone="critical">{problemMessage(cancel.error, "Couldn't withdraw the request.")}</Callout>}
    </div>
  );
}
