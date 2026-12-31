"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Button, Callout, Card, Field, Input, Select, Skeleton, formatMoney } from "@marunthagam/ui";
import { partyInterestForm, type PartyInterestFormValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { useAdjustments, useIssueInterestNote } from "../adjustmentQueries";
import { PartyAdjustmentList } from "./PartyAdjustmentList";
import { useInterest, useInterestReport, useSetInterest } from "../linkQueries";

const NONE = "none";

/**
 * Interest on overdue (PTY-29) on a customer or supplier page: the rate and basis, and for a customer the interest worked
 * out on each overdue invoice. Hidden while the tenant setting is off. The report is before GST and posts nothing.
 */
export function PartyInterestCard({ id, customer }: { id: string; customer: boolean }) {
  const permissions = usePermissions();
  const interest = useInterest(id);
  const d = interest.data;
  const set = useSetInterest(id);
  const report = useInterestReport(id, customer && Boolean(d?.enabled) && Boolean(d?.ratePct));
  const notes = useAdjustments("INTEREST_NOTE", id, customer && Boolean(d?.enabled) && Boolean(d?.ratePct));
  const issue = useIssueInterestNote(id);
  const noteKey = useIdempotencyKey();
  const [noteError, setNoteError] = useState<string | null>(null);
  const [editing, setEditing] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<PartyInterestFormValues>({ resolver: zodResolver(partyInterestForm), values: { ratePct: d?.ratePct ?? "", basis: d?.basis ?? "" } });
  const { errors } = form.formState;
  if (interest.isPending) return <Skeleton className="h-20" />;
  if (interest.isError || !d?.enabled) return null;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await set.mutateAsync({ ratePct: v.ratePct, basis: v.basis === NONE ? "" : v.basis, version: d.version ?? 0 });
      setEditing(false);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { PARTY_INTEREST_RATE_INVALID: "ratePct", PARTY_INTEREST_BASIS_INVALID: "basis", PARTY_INTEREST_INCOMPLETE: "basis" }));
    }
  });
  const r = report.data;
  const issueNote = async () => {
    setNoteError(null);
    try {
      await issue.mutateAsync({ idempotencyKey: noteKey.get() });
    } catch (e) {
      setNoteError(problemMessage(e, "Couldn't issue the interest note."));
    } finally {
      noteKey.reset();
    }
  };

  return (
    <Card className="flex flex-col gap-3" data-testid="party-interest">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[13.5px] font-medium text-ink">Interest on overdue</h2>
        {permissions.has("party.interest.manage") && !editing && <Button variant="outline" size="sm" onClick={() => setEditing(true)} data-testid="interest-edit">{d.ratePct ? "Change" : "Set"}</Button>}
      </div>
      {editing ? (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="interest-form">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Rate (% a year)" error={errors.ratePct?.message} optional><Input inputMode="decimal" data-testid="interest-rate" {...form.register("ratePct")} /></Field>
            <Field label="Basis" error={errors.basis?.message} optional>
              <Controller control={form.control} name="basis" render={({ field }) => <Select ref={field.ref} value={field.value || NONE} onValueChange={field.onChange} options={[{ value: NONE, label: "No interest" }, ...(d.bases ?? []).map((b) => ({ value: b.code ?? "", label: b.label ?? "" }))]} />} />
            </Field>
          </div>
          <div className="flex gap-2">
            <Button type="submit" size="sm" loading={set.isPending} data-testid="interest-save">Save</Button>
            <Button type="button" variant="ghost" size="sm" onClick={() => setEditing(false)}>Cancel</Button>
          </div>
        </form>
      ) : d.ratePct ? (
        <p className="text-[13.5px] text-ink" data-testid="interest-terms">{`${d.ratePct}% a year · ${d.basisLabel}`}</p>
      ) : (
        <p className="text-[13px] text-ink-3">No interest is charged on this {customer ? "customer" : "supplier"}.</p>
      )}
      {customer && d.ratePct && (report.isPending ? <Skeleton className="h-10" /> : report.isError ? <Callout tone="warning">{problemMessage(report.error, "Couldn't work out the interest.")}</Callout> : r && (
        <div className="flex flex-col gap-1" data-testid="interest-report">
          {(r.lines ?? []).length === 0 ? <p className="text-[13px] text-ink-3">Nothing is overdue, so no interest has built up.</p> : (
            <ul className="flex flex-col divide-y divide-line text-[13px]">
              {(r.lines ?? []).map((l) => (
                <li key={l.docId} className="flex justify-between gap-3 py-1.5"><span>{`${l.docNo} · ${formatMoney(l.openAmount)} · ${l.daysOverdue} days late`}</span><span className="font-mono tabular-nums">{formatMoney(l.interest)}</span></li>
              ))}
            </ul>
          )}
          <p className="text-[13.5px] font-medium text-ink" data-testid="interest-total">{`Interest so far: ${formatMoney(r.totalInterest)}`}</p>
          {(r.notes ?? []).map((n) => <p key={n} className="text-[12px] text-ink-3">{n}</p>)}
          {notes.data?.enabled && (
            <div className="flex flex-col gap-2 border-t border-line pt-3" data-testid="interest-notes">
              {noteError && <Callout tone="critical"><span data-testid="interest-note-error">{noteError}</span></Callout>}
              {permissions.has("accounting.adjustment.manage") && (
                <Button variant="outline" size="sm" className="self-start" loading={issue.isPending} onClick={() => void issueNote()} data-testid="interest-note-issue">Issue interest debit note</Button>
              )}
              <p className="text-[12px] text-ink-3">The note charges only interest that earlier notes have not billed. GST on interest is not included.</p>
              <PartyAdjustmentList items={notes.data.items ?? []} customerId={id} partyId={id} testId="interest-note-list" />
            </div>
          )}
        </div>
      ))}
    </Card>
  );
}
