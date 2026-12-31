"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Input, Textarea } from "@marunthagam/ui";
import { settleSupplierClaimFormFor, supplierClaimReasonFormFor, type SettleSupplierClaimForm } from "@marunthagam/validation";
import { useClaimAction } from "../claimQueries";
import { claimErrorMessage, isClaimStale } from "../claimUtils";

export type ClaimRef = { id: string; docNo: string; version: number; docDate: string };
export type ClaimDialogMode = "settle" | "reject" | "cancel";
export type ClaimDialogState = { mode: ClaimDialogMode; claim: ClaimRef } | null;

type Limits = { reasonMax: number; creditNoteNoMax: number };

const todayIso = () => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
};

/**
 * The three answers that need details: the supplier's credit note (settle), the supplier's refusal (reason) and
 * cancelling a claim that was not sent (reason). Sends the version the person saw; if someone else changed the claim
 * first, the API says so and the dialog offers to close and reload.
 */
export function ClaimActionDialog({ state, limits, onClose, onDone }: { state: ClaimDialogState; limits: Limits; onClose: () => void; onDone: (message: string) => void }) {
  return (
    <Dialog open={state !== null} onOpenChange={(o) => !o && onClose()}>
      {state && (state.mode === "settle" ? <SettleForm key={state.claim.id} claim={state.claim} limits={limits} onClose={onClose} onDone={onDone} /> : <ReasonForm key={`${state.mode}-${state.claim.id}`} mode={state.mode} claim={state.claim} limits={limits} onClose={onClose} onDone={onDone} />)}
    </Dialog>
  );
}

function SettleForm({ claim, limits, onClose, onDone }: { claim: ClaimRef; limits: Limits; onClose: () => void; onDone: (message: string) => void }) {
  const act = useClaimAction();
  const schema = useMemo(() => settleSupplierClaimFormFor({ claimDate: claim.docDate, noMax: limits.creditNoteNoMax }), [claim.docDate, limits.creditNoteNoMax]);
  const form = useForm<SettleSupplierClaimForm, unknown, SettleSupplierClaimForm>({ resolver: zodResolver(schema), defaultValues: { creditNoteNo: "", creditNoteDate: "", creditAmount: "" } });
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await act.mutateAsync({ id: claim.id, version: claim.version, action: { kind: "settle", creditNoteNo: v.creditNoteNo.trim(), creditNoteDate: v.creditNoteDate, creditAmount: v.creditAmount } });
      onDone(`Credit note recorded for claim ${claim.docNo}.`);
    } catch (e) {
      setStale(isClaimStale(e));
      setFormError(claimErrorMessage(e, "Couldn't record the credit note. Try again."));
    }
  });

  return (
    <DialogContent
      title={`Credit note for ${claim.docNo}`}
      description="Record the credit note the supplier sent. The credit can be less than what you claimed."
      footer={
        stale ? (
          <Button type="button" onClick={onClose} data-testid="clm-dialog-reload">
            Close and reload the list
          </Button>
        ) : (
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>
              Not now
            </Button>
            <Button type="submit" form="clm-settle-form" loading={isSubmitting} data-testid="clm-settle-confirm">
              Record credit note
            </Button>
          </>
        )
      }
    >
      <form id="clm-settle-form" onSubmit={(e) => void onSubmit(e)} noValidate className="flex flex-col gap-3" data-testid="clm-settle-form">
        {formError && (
          <Callout tone="critical">
            <span data-testid="clm-dialog-error">{formError}</span>
          </Callout>
        )}
        <Field label="Credit note no." error={errors.creditNoteNo?.message} required>
          <Input autoFocus autoComplete="off" maxLength={limits.creditNoteNoMax + 10} {...form.register("creditNoteNo")} data-testid="clm-credit-no" />
        </Field>
        <Field label="Credit note date" error={errors.creditNoteDate?.message} hint="Not after today, not before the claim date." required>
          <Controller control={form.control} name="creditNoteDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={claim.docDate} max={todayIso()} placeholder="Pick a date" />} />
        </Field>
        <Field label="Amount credited (₹)" error={errors.creditAmount?.message} required>
          <Input inputMode="decimal" autoComplete="off" maxLength={15} className="text-right font-mono tabular-nums" {...form.register("creditAmount")} data-testid="clm-credit-amount" />
        </Field>
      </form>
    </DialogContent>
  );
}

function ReasonForm({ mode, claim, limits, onClose, onDone }: { mode: "reject" | "cancel"; claim: ClaimRef; limits: Limits; onClose: () => void; onDone: (message: string) => void }) {
  const act = useClaimAction();
  const refusing = mode === "reject";
  const schema = useMemo(() => supplierClaimReasonFormFor(limits.reasonMax, refusing ? "marking this claim as refused" : "cancelling this claim"), [limits.reasonMax, refusing]);
  const form = useForm<{ reason: string }, unknown, { reason: string }>({ resolver: zodResolver(schema), defaultValues: { reason: "" } });
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const { errors, isSubmitting } = form.formState;
  const reason = form.watch("reason");

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await act.mutateAsync({ id: claim.id, version: claim.version, action: { kind: mode, reason: v.reason } });
      onDone(refusing ? `Claim ${claim.docNo} marked as refused.` : `Claim ${claim.docNo} cancelled.`);
    } catch (e) {
      setStale(isClaimStale(e));
      setFormError(claimErrorMessage(e, refusing ? "Couldn't mark the claim as refused. Try again." : "Couldn't cancel the claim. Try again."));
    }
  });

  return (
    <DialogContent
      title={refusing ? `Supplier refused ${claim.docNo}?` : `Cancel ${claim.docNo}?`}
      description={refusing ? "The claim stays on record as Refused and can't be changed again." : "The claim stays on record as Cancelled and can't be changed again. This is kept in the audit trail."}
      footer={
        stale ? (
          <Button type="button" onClick={onClose} data-testid="clm-dialog-reload">
            Close and reload the list
          </Button>
        ) : (
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>
              Keep the claim
            </Button>
            <Button type="submit" form="clm-reason-form" variant="destructive" loading={isSubmitting} data-testid="clm-reason-confirm">
              {refusing ? "Mark as refused" : "Cancel claim"}
            </Button>
          </>
        )
      }
    >
      <form id="clm-reason-form" onSubmit={(e) => void onSubmit(e)} noValidate className="flex flex-col gap-3" data-testid="clm-reason-form">
        {formError && (
          <Callout tone="critical">
            <span data-testid="clm-dialog-error">{formError}</span>
          </Callout>
        )}
        <Field label={refusing ? "Why did the supplier refuse?" : "Reason"} error={errors.reason?.message} hint={`${reason.length} / ${limits.reasonMax}`} required>
          <Textarea rows={3} autoFocus maxLength={limits.reasonMax + 50} {...form.register("reason")} data-testid="clm-reason" />
        </Field>
      </form>
    </DialogContent>
  );
}
