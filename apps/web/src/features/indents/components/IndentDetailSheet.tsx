"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { IndentDetail, IndentLine } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, Field, Skeleton, Textarea, formatDate, StatusText } from "@marunthagam/ui";
import { indentReasonForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCancelIndent, useIndent, useReceiveTransfer, useSubmitIndent } from "../queries";
import { lineOutcome, statusMeta } from "../utils";
import { IndentFormSheet } from "./IndentFormSheet";
import type { IndentOptions } from "@marunthagam/api-client";

/**
 * One indent with what happened to every line (PUR-20): the outlet changes a draft, submits it, withdraws it before head office
 * starts, and receives a transfer sent for it. Each line says whether it is waiting, on a purchase order, sent by transfer
 * (in transit, received) or declined with the reason.
 */
export function IndentDetailSheet({ id, options }: { id: string; options: IndentOptions | undefined }) {
  const permissions = usePermissions();
  const q = useIndent(id);
  const [editing, setEditing] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | undefined>();
  const submit = useSubmitIndent(id);
  const cancel = useCancelIndent(id);
  const receive = useReceiveTransfer();
  const d: IndentDetail | undefined = q.data;
  const mine = (options?.branches ?? []).some((b) => b.id === d?.branchId);
  const canManage = permissions.has("purchase.indent.manage") && mine;
  const canReceive = permissions.has("inventory.transfer.manage") && mine;

  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn’t load the indent.")}</Callout>;
  if (!d) return <Skeleton className="h-48" />;
  if (editing && d.status === "DRAFT") return <IndentFormSheet options={options} indent={d} onDone={() => setEditing(false)} />;
  const meta = statusMeta(d.status);
  const handled = (d.lines ?? []).some((l) => l.fulfilment);

  const doSubmit = () => submit.mutate(d.version ?? 0, { onSuccess: () => toast.success("Indent sent to head office."), onError: (e) => toast.error(problemMessage(e, "Couldn’t submit the indent.")) });
  const doReceive = (l: IndentLine) =>
    l.stockTransfer?.id && receive.mutate(l.stockTransfer.id, { onSuccess: () => toast.success(`Transfer ${l.stockTransfer?.docNo} received.`), onError: (e) => toast.error(problemMessage(e, "Couldn’t receive the transfer.")) });
  const doCancel = () => {
    const check = indentReasonForm.safeParse({ reason });
    if (!check.success) {
      setReasonError(check.error.issues[0]?.message);
      return;
    }
    cancel.mutate({ reason: check.data.reason, version: d.version ?? 0 }, {
      onSuccess: () => {
        toast.success("Indent cancelled.");
        setCancelling(false);
      },
      onError: (e) => setReasonError(problemMessage(e, "Couldn’t cancel the indent.")),
    });
  };

  return (
    <div className="flex flex-col gap-4" data-testid="indent-detail">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-mono text-[13px] text-ink">{d.docNo}</span>
        <StatusText tint={meta.tint}>{meta.label}</StatusText>
        <span className="text-[13px] text-ink-3">{d.branchName}</span>
      </div>
      <dl className="grid grid-cols-2 gap-x-4 gap-y-1 text-[13px]">
        <dt className="text-ink-3">Raised</dt>
        <dd className="text-ink">{formatDate(d.docDate ?? "")}</dd>
        <dt className="text-ink-3">Needed by</dt>
        <dd className="text-ink">{d.neededBy ? formatDate(d.neededBy) : "No date"}</dd>
        <dt className="text-ink-3">How</dt>
        <dd className="text-ink">{d.source === "MIN_MAX" ? "From min / max levels" : "By hand"}</dd>
        {d.notes && (
          <>
            <dt className="text-ink-3">Notes</dt>
            <dd className="text-ink">{d.notes}</dd>
          </>
        )}
        {d.cancelReason && (
          <>
            <dt className="text-ink-3">Cancelled because</dt>
            <dd className="text-ink">{d.cancelReason}</dd>
          </>
        )}
      </dl>
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="indent-detail-lines">
        {(d.lines ?? []).map((l) => (
          <li key={l.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 px-3 py-2 text-[13px]" data-testid="indent-detail-line">
            <span className="min-w-0 flex-1 basis-40 text-ink">{l.itemName}</span>
            <span className="tabular-nums text-ink">{l.qty}</span>
            <span className="basis-full text-ink-3 sm:basis-auto" data-testid="indent-line-outcome">{lineOutcome(l)}</span>
            {l.stockTransfer?.status === "IN_TRANSIT" && canReceive && (
              <Button size="sm" variant="outline" onClick={() => doReceive(l)} disabled={receive.isPending} data-testid="indent-receive">
                Receive
              </Button>
            )}
          </li>
        ))}
      </ul>
      {canManage && (d.status === "DRAFT" || (d.status === "SUBMITTED" && !handled)) && (
        <div className="flex flex-wrap justify-end gap-2">
          {d.status === "DRAFT" && (
            <>
              <Button variant="outline" onClick={() => setEditing(true)} data-testid="indent-edit">Change</Button>
              <Button onClick={doSubmit} loading={submit.isPending} data-testid="indent-submit">Send to head office</Button>
            </>
          )}
          <Button variant="outline" onClick={() => { setReason(""); setReasonError(undefined); setCancelling(true); }} data-testid="indent-cancel">
            Cancel indent
          </Button>
        </div>
      )}
      <ConfirmDialog
        open={cancelling}
        onOpenChange={setCancelling}
        title={`Cancel ${d.docNo}?`}
        description={
          <span className="flex flex-col gap-2">
            <span>The outlet withdraws this indent. Head office will not see it any more.</span>
            <Field label="Reason" error={reasonError}>
              <Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} data-testid="indent-cancel-reason" />
            </Field>
          </span>
        }
        confirmLabel="Cancel indent"
        pending={cancel.isPending}
        onConfirm={doCancel}
      />
    </div>
  );
}
