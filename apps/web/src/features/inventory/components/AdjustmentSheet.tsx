"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { toast } from "sonner";
import { isApiError, type AdjustmentLine, type AdjustmentView } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, Dialog, DialogClose, DialogContent, Field, Sheet, Skeleton, Textarea, formatDate, formatMoney } from "@marunthagam/ui";
import { ADJUSTMENT_NOTE_MAX, approveForm, rejectForm, type ApproveForm } from "@marunthagam/validation";
import { formatDateTime } from "@/features/reports/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useSessionUser } from "@/lib/session";
import { useAdjustment, useApproveAdjustment, useCancelAdjustment, useRejectAdjustment } from "../queries";
import { ADJUSTMENT_APPROVE, ADJUSTMENT_CREATE, RULE_SOMEONE_ELSE, adjustmentProblem, formatQty, signedQty } from "../utils";
import { AdjustmentStatusBadge } from "./AdjustmentStatusBadge";

/** The drawer of one adjustment: its lines (before and after once approved), who wrote and decided it, and the next step. */
export function AdjustmentSheet({ id, onClose }: { id: string | null; onClose: () => void }) {
  return (
    <Sheet open={id !== null} onOpenChange={(open) => !open && onClose()} title="Stock adjustment" description="Lines, who wrote it and who decided it.">
      {id && <Body id={id} onClose={onClose} />}
    </Sheet>
  );
}

/** One sentence for a failed decision: the friendly word for the code, else the API's own sentence. */
function decisionError(e: unknown): string {
  if (isApiError(e)) {
    if (e.code === "COMMON_VERSION_CONFLICT") return "Someone else changed this adjustment just now. Reload to see where it stands.";
    return adjustmentProblem(e.code, e.detail) ?? problemMessage(e, "Couldn't save the decision.");
  }
  return problemMessage(e, "Couldn't save the decision.");
}

function Body({ id, onClose }: { id: string; onClose: () => void }) {
  const detail = useAdjustment(id);
  const permissions = usePermissions();
  const me = useSessionUser();
  const cancel = useCancelAdjustment();
  const [deciding, setDeciding] = useState<"approve" | "reject" | null>(null);
  const [cancelling, setCancelling] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (detail.isError) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void detail.refetch()}>Try again</Button>}>
        {problemMessage(detail.error, "Couldn't load this adjustment.")}
      </Callout>
    );
  }
  if (detail.isPending) return <Skeleton className="h-48" aria-busy="true" />;

  const a = detail.data;
  const pending = a.status === "PENDING_APPROVAL";
  const mine = Boolean(me?.id) && a.createdBy === me?.id;
  const canDecide = pending && permissions.has(ADJUSTMENT_APPROVE) && !mine;
  const canCancel = pending && mine && permissions.has(ADJUSTMENT_CREATE);
  const version = a.version ?? 0;

  const reload = () => {
    setError(null);
    void detail.refetch();
  };
  const runCancel = async () => {
    setError(null);
    try {
      await cancel.mutateAsync({ id, version });
      setCancelling(false);
      toast.success("Adjustment cancelled. Stock did not change.");
    } catch (e) {
      setCancelling(false);
      setError(decisionError(e));
    }
  };

  return (
    <div className="flex flex-col gap-4" data-testid="adjustment-drawer">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-mono text-[15px] font-medium text-ink" data-testid="adjustment-docno">{a.docNo}</span>
        <AdjustmentStatusBadge status={a.status} />
      </div>
      {error && (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={reload}>Reload</Button>}>
          {error}
        </Callout>
      )}
      <Facts a={a} />
      <Lines lines={a.lines ?? []} decided={a.status === "APPROVED"} />
      {pending && (
        <Callout tone="info" title="Waiting for approval">
          {RULE_SOMEONE_ELSE} {mine && "You wrote this one, so another person has to decide it."}
        </Callout>
      )}
      {(canDecide || canCancel) && (
        <div className="flex flex-wrap justify-end gap-2" data-testid="adjustment-actions">
          {canCancel && <Button variant="outline" onClick={() => setCancelling(true)} data-testid="adjustment-cancel">Cancel adjustment</Button>}
          {canDecide && <Button variant="outline" onClick={() => setDeciding("reject")} data-testid="adjustment-reject">Reject</Button>}
          {canDecide && <Button onClick={() => setDeciding("approve")} data-testid="adjustment-approve">Approve</Button>}
        </div>
      )}
      <ConfirmDialog
        open={cancelling}
        onOpenChange={setCancelling}
        title="Cancel this adjustment?"
        description="It will not go for approval and stock stays as it is. This cannot be undone."
        confirmLabel="Cancel adjustment"
        tone="destructive"
        pending={cancel.isPending}
        onConfirm={() => void runCancel()}
      />
      {deciding && <DecisionDialog mode={deciding} id={id} version={version} docNo={a.docNo ?? ""} onClose={() => setDeciding(null)} onFailed={(m) => { setDeciding(null); setError(m); }} onDone={onClose} />}
    </div>
  );
}

function Facts({ a }: { a: AdjustmentView }) {
  return (
    <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-[13px]">
      <Fact label="Branch" value={a.branchName} />
      <Fact label="Reason" value={a.reasonLabel} />
      <div className="col-span-2">
        <Fact label="Note" value={a.note} />
      </div>
      <Fact label="Written by" value={a.createdByName} hint={formatDateTime(a.createdAt)} />
      {a.decidedAt && <Fact label={a.status === "CANCELLED" ? "Cancelled by" : a.status === "REJECTED" ? "Rejected by" : "Approved by"} value={a.decidedByName} hint={formatDateTime(a.decidedAt)} />}
      {a.decisionNote && (
        <div className="col-span-2" data-testid="adjustment-decision-note">
          <Fact label="Decision note" value={a.decisionNote} />
        </div>
      )}
    </dl>
  );
}

function Fact({ label, value, hint }: { label: string; value?: string; hint?: string }) {
  return (
    <div className="min-w-0">
      <dt className="text-ink-4">{label}</dt>
      <dd className="break-words text-ink">{value || "—"}</dd>
      {hint && <dd className="text-[12px] text-ink-3">{hint}</dd>}
    </div>
  );
}

function Lines({ lines, decided }: { lines: readonly AdjustmentLine[]; decided: boolean }) {
  return (
    <div className="flex flex-col gap-2">
      <h3 className="text-[13px] font-medium text-ink">Lines</h3>
      <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="adjustment-lines">
        {lines.map((l) => (
          <li key={l.id ?? l.lineNo} className="flex flex-col gap-0.5 px-3 py-2.5" data-testid="adjustment-line">
            <span className="flex items-center justify-between gap-3">
              <span className="min-w-0 truncate text-[13.5px] text-ink">{l.itemName}</span>
              <span className="shrink-0 font-mono text-[13.5px] font-medium tabular-nums text-ink">{signedQty(l.qtyChange)}</span>
            </span>
            <span className="text-[12px] text-ink-3">
              Batch <span className="font-mono">{l.batchNo}</span>
              {l.expiryDate && ` · expires ${formatDate(l.expiryDate)}`}
              {l.mrp && ` · MRP ${formatMoney(l.mrp)}`}
            </span>
            {decided && l.qtyBefore !== undefined && l.qtyAfter !== undefined && (
              <span className="text-[12px] text-ink-2" data-testid="adjustment-before-after">
                On hand {formatQty(l.qtyBefore) || "0"} before, {formatQty(l.qtyAfter) || "0"} after
              </span>
            )}
          </li>
        ))}
      </ul>
    </div>
  );
}

/** Approve (note optional) or Reject (note required): one small dialog, Zod from @marunthagam/validation. */
function DecisionDialog({ mode, id, version, docNo, onClose, onFailed, onDone }: { mode: "approve" | "reject"; id: string; version: number; docNo: string; onClose: () => void; onFailed: (message: string) => void; onDone: () => void }) {
  const approve = useApproveAdjustment();
  const reject = useRejectAdjustment();
  const isReject = mode === "reject";
  const form = useForm<ApproveForm>({ resolver: zodResolver(isReject ? rejectForm : approveForm), defaultValues: { decisionNote: "" } });
  const { errors, isSubmitting } = form.formState;
  const length = form.watch("decisionNote").length;

  const onSubmit = form.handleSubmit(async (v) => {
    const decisionNote = v.decisionNote.trim().replace(/\s+/g, " ");
    try {
      if (isReject) await reject.mutateAsync({ id, version, decisionNote });
      else await approve.mutateAsync({ id, version, decisionNote: decisionNote || undefined });
      toast.success(isReject ? `${docNo} rejected. Stock did not change.` : `${docNo} approved. Stock has been updated.`);
      onClose();
      onDone();
    } catch (e) {
      if (isApiError(e) && e.fieldErrors.length > 0) {
        const message = applyApiError(e, form.setError);
        if (message) onFailed(message);
        return;
      }
      onFailed(decisionError(e));
    }
  });

  return (
    <Dialog open onOpenChange={(o) => !o && !isSubmitting && onClose()}>
      <DialogContent
        title={isReject ? "Reject this adjustment" : "Approve this adjustment"}
        description={isReject ? "Say why. Stock stays as it is." : "Stock changes as soon as you approve. A note is optional."}
        hideClose
        footer={
          <>
            <DialogClose asChild>
              <Button variant="outline" disabled={isSubmitting}>Cancel</Button>
            </DialogClose>
            <Button type="submit" form="decision-form" variant={isReject ? "destructive" : "default"} loading={isSubmitting} data-testid="decision-confirm">
              {isReject ? "Reject" : "Approve"}
            </Button>
          </>
        }
      >
        <form id="decision-form" onSubmit={onSubmit} noValidate>
          <Field label={isReject ? "Reason for rejecting" : "Note"} error={errors.decisionNote?.message} hint={`${length} of ${ADJUSTMENT_NOTE_MAX}`} required={isReject} optional={!isReject}>
            <Textarea rows={3} maxLength={ADJUSTMENT_NOTE_MAX} autoFocus data-testid="decision-note" {...form.register("decisionNote")} />
          </Field>
        </form>
      </DialogContent>
    </Dialog>
  );
}
