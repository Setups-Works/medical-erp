"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Badge, Button, Callout, Card, ConfirmDialog, Skeleton, formatMoney } from "@marunthagam/ui";
import { formatDateTime } from "@/features/reports/utils";
import { useOnline } from "@/hooks/useOnline";
import { useSessionUser } from "@/lib/session";
import type { WaitingVisit } from "../device";
import { useChangeWaiting, useSendWaiting, useWaitingVisits } from "../queries";
import { acceptChanges, describeChange } from "../utils";

/** Visits only this phone has. They go by themselves when there is a connection; one the API refused needs a person. */
export function WaitingTab() {
  const waiting = useWaitingVisits();
  const send = useSendWaiting();
  const change = useChangeWaiting();
  const connected = useOnline();
  const signedIn = useSessionUser() !== null;
  const online = connected && signedIn;
  const [removing, setRemoving] = useState<WaitingVisit | null>(null);
  const rows = waiting.data ?? [];

  const go = () =>
    send.mutate(undefined, {
      onSuccess: (r) => {
        if (r.sent) toast.success(r.sent === 1 ? "1 visit sent." : `${r.sent} visits sent.`);
        else if (!r.refused) toast.info("Couldn't reach the office. They stay here and are tried again.");
      },
    });
  const again = (v: WaitingVisit, next: WaitingVisit) => change.mutate({ id: v.request.id, visit: next }, { onSuccess: go });

  if (waiting.isPending) return <Skeleton className="h-32" />;
  if (waiting.isError) return <Callout tone="critical">This browser can&rsquo;t keep visits on the phone. Use it online, or allow site data for Marunthagam.</Callout>;
  if (!rows.length) return <p className="py-8 text-center text-[13.5px] text-ink-3">Nothing is waiting. Every visit has been sent.</p>;
  return (
    <div className="flex flex-col gap-3" data-testid="field-waiting">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-[13px] text-ink-3">These are only on this phone until they are sent. Don&rsquo;t clear the browser&rsquo;s data.</p>
        <Button size="sm" onClick={go} loading={send.isPending} disabled={!online} data-testid="field-send-waiting">
          Send now
        </Button>
      </div>
      {rows.map((v) => (
        <Card key={v.request.id} className="flex flex-col gap-2 p-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="font-medium text-ink">{v.customerName}</p>
            <Badge tint={v.problem ? "red" : "amber"}>{v.problem ? "Needs you" : "Waiting"}</Badge>
          </div>
          <p className="text-[13px] text-ink-3">
            {formatDateTime(v.request.visitedAt)}
            {v.lines.length > 0 && ` · ${v.lines.map((l) => `${l.item.name} × ${l.qty}`).join(", ")}`}
            {v.estimate && ` · about ${formatMoney(v.estimate)}`}
          </p>
          {v.problem && (
            <Callout tone="critical">
              {v.problem.message}
              {v.problem.changes?.map((c) => (
                <span key={c.itemId} className="mt-1 block">{`${c.name}: ${describeChange(c)}.`}</span>
              ))}
            </Callout>
          )}
          <div className="flex flex-wrap gap-2">
            {v.problem?.changes ? (
              <Button size="sm" variant="outline" disabled={!online || change.isPending} onClick={() => again(v, acceptChanges(v, v.problem?.changes ?? []))} data-testid="field-accept-prices">
                Send at the new prices
              </Button>
            ) : (
              v.problem && (
                <Button size="sm" variant="outline" disabled={!online || change.isPending} onClick={() => again(v, { ...v, problem: undefined })}>
                  Try again
                </Button>
              )
            )}
            <Button size="sm" variant="ghost" onClick={() => setRemoving(v)} aria-label={`Remove the visit to ${v.customerName}`}>
              Remove
            </Button>
          </div>
        </Card>
      ))}
      <ConfirmDialog
        open={removing !== null}
        onOpenChange={(o) => !o && setRemoving(null)}
        title={`Remove the visit to ${removing?.customerName ?? ""}?`}
        description="It was never sent, so the office won't know about it or its order."
        confirmLabel="Remove"
        cancelLabel="Keep it"
        tone="destructive"
        pending={change.isPending}
        onConfirm={() => removing && change.mutate({ id: removing.request.id }, { onSettled: () => setRemoving(null) })}
      />
    </div>
  );
}
