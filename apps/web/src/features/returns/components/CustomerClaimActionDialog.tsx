"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Input, Textarea } from "@meno/ui";
import { resolveCustomerClaimFormFor, supplierClaimReasonFormFor, type ResolveCustomerClaimForm } from "@meno/validation";
import { useCustomerClaimAction } from "../customerClaimQueries";
import { customerClaimErrorMessage, isCustomerClaimStale } from "../customerClaimUtils";

export type CustomerClaimRef = { id: string; docNo: string; version: number; docDate: string };
export type CustomerClaimDialogMode = "resolve" | "reject" | "cancel";
export type CustomerClaimDialogState = { mode: CustomerClaimDialogMode; claim: CustomerClaimRef } | null;

type Limits = { reasonMax: number; creditNoteNoMax: number };

const todayIso = () => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
};

/**
 * The three answers that need details: the credit note we gave (resolve), our refusal (reason) and cancelling a claim
 * recorded by mistake (reason). Sends the version the person saw; if someone else changed the claim first, the API says
 * so and the dialog offers to close and reload.
 */
export function CustomerClaimActionDialog({ state, limits, onClose, onDone }: { state: CustomerClaimDialogState; limits: Limits; onClose: () => void; onDone: (message: string) => void }) {
  return (
    <Dialog open={state !== null} onOpenChange={(o) => !o && onClose()}>
      {state && (state.mode === "resolve" ? <ResolveForm key={state.claim.id} claim={state.claim} limits={limits} onClose={onClose} onDone={onDone} /> : <ReasonForm key={`${state.mode}-${state.claim.id}`} mode={state.mode} claim={state.claim} limits={limits} onClose={onClose} onDone={onDone} />)}
    </Dialog>
  );
}

function ResolveForm({ claim, limits, onClose, onDone }: { claim: CustomerClaimRef; limits: Limits; onClose: () => void; onDone: (message: string) => void }) {
  const act = useCustomerClaimAction();
  const schema = useMemo(() => resolveCustomerClaimFormFor({ claimDate: claim.docDate, noMax: limits.creditNoteNoMax }), [claim.docDate, limits.creditNoteNoMax]);
  const form = useForm<ResolveCustomerClaimForm, unknown, ResolveCustomerClaimForm>({ resolver: zodResolver(schema), defaultValues: { creditNoteNo: "", creditNoteDate: "", creditAmount: "" } });
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await act.mutateAsync({ id: claim.id, version: claim.version, action: { kind: "resolve", creditNoteNo: v.creditNoteNo.trim(), creditNoteDate: v.creditNoteDate, creditAmount: v.creditAmount } });
      onDone(`Claim ${claim.docNo} resolved with its credit note.`);
    } catch (e) {
      setStale(isCustomerClaimStale(e));
      setFormError(customerClaimErrorMessage(e, "Couldn't record the credit note. Try again."));
    }
  });

  return (
    <DialogContent
      title={`Resolve ${claim.docNo}`}
      description="Record the credit note you gave the customer. The credit can be less than what they claimed."
      footer={
        stale ? (
          <Button type="button" onClick={onClose} data-testid="ccl-dialog-reload">
            Close and reload the list
          </Button>
        ) : (
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>
              Not now
            </Button>
            <Button type="submit" form="ccl-resolve-form" loading={isSubmitting} data-testid="ccl-resolve-confirm">
              Resolve claim
            </Button>
          </>
        )
      }
    >
      <form id="ccl-resolve-form" onSubmit={(e) => void onSubmit(e)} noValidate className="flex flex-col gap-3" data-testid="ccl-resolve-form">
        {formError && (
          <Callout tone="critical">
            <span data-testid="ccl-dialog-error">{formError}</span>
          </Callout>
        )}
        <Field label="Credit note no." error={errors.creditNoteNo?.message} required>
          <Input autoFocus autoComplete="off" maxLength={limits.creditNoteNoMax + 10} {...form.register("creditNoteNo")} data-testid="ccl-credit-no" />
        </Field>
        <Field label="Credit note date" error={errors.creditNoteDate?.message} hint="Not after today, not before the claim date." required>
          <Controller control={form.control} name="creditNoteDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={claim.docDate} max={todayIso()} placeholder="Pick a date" />} />
        </Field>
        <Field label="Amount credited (₹)" error={errors.creditAmount?.message} required>
          <Input inputMode="decimal" autoComplete="off" maxLength={15} className="text-right font-mono tabular-nums" {...form.register("creditAmount")} data-testid="ccl-credit-amount" />
        </Field>
      </form>
    </DialogContent>
  );
}

function ReasonForm({ mode, claim, limits, onClose, onDone }: { mode: "reject" | "cancel"; claim: CustomerClaimRef; limits: Limits; onClose: () => void; onDone: (message: string) => void }) {
  const act = useCustomerClaimAction();
  const refusing = mode === "reject";
  const schema = useMemo(() => supplierClaimReasonFormFor(limits.reasonMax, refusing ? "refusing this claim" : "cancelling this claim"), [limits.reasonMax, refusing]);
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
      setStale(isCustomerClaimStale(e));
      setFormError(customerClaimErrorMessage(e, refusing ? "Couldn't refuse the claim. Try again." : "Couldn't cancel the claim. Try again."));
    }
  });

  return (
    <DialogContent
      title={refusing ? `Refuse ${claim.docNo}?` : `Cancel ${claim.docNo}?`}
      description={refusing ? "The claim stays on record as Refused and can't be changed again." : "The claim stays on record as Cancelled and can't be changed again. This is kept in the audit trail."}
      footer={
        stale ? (
          <Button type="button" onClick={onClose} data-testid="ccl-dialog-reload">
            Close and reload the list
          </Button>
        ) : (
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>
              Keep the claim
            </Button>
            <Button type="submit" form="ccl-reason-form" variant="destructive" loading={isSubmitting} data-testid="ccl-reason-confirm">
              {refusing ? "Refuse claim" : "Cancel claim"}
            </Button>
          </>
        )
      }
    >
      <form id="ccl-reason-form" onSubmit={(e) => void onSubmit(e)} noValidate className="flex flex-col gap-3" data-testid="ccl-reason-form">
        {formError && (
          <Callout tone="critical">
            <span data-testid="ccl-dialog-error">{formError}</span>
          </Callout>
        )}
        <Field label={refusing ? "Why is the claim refused?" : "Reason"} error={errors.reason?.message} hint={`${reason.length} / ${limits.reasonMax}`} required>
          <Textarea rows={3} autoFocus maxLength={limits.reasonMax + 50} {...form.register("reason")} data-testid="ccl-reason" />
        </Field>
      </form>
    </DialogContent>
  );
}
