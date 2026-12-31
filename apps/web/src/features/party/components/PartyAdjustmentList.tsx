"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Badge, Button, Callout, Field, Input, formatMoney } from "@marunthagam/ui";
import { reverseAdjustmentForm, type ReverseAdjustmentFormValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError } from "@/lib/problem";
import { useReverseAdjustment } from "../adjustmentQueries";

type Item = { id?: string; docNo?: string; docDate?: string; amount?: string; status?: string; narration?: string; reversalReason?: string; lines?: { docNo?: string; daysOverdue?: number; interest?: string }[] };

/** The contra vouchers or interest notes already issued for a customer, newest first, each with Reverse while it stands (PTY-25, PTY-29). */
export function PartyAdjustmentList({ items, customerId, partyId, testId }: { items: Item[]; customerId: string; partyId: string; testId: string }) {
  const permissions = usePermissions();
  const reverse = useReverseAdjustment(customerId, partyId);
  const [open, setOpen] = useState<string | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ReverseAdjustmentFormValues>({ resolver: zodResolver(reverseAdjustmentForm), defaultValues: { reason: "" } });
  if (items.length === 0) return null;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await reverse.mutateAsync({ id: open ?? "", reason: v.reason });
      setOpen(null);
      form.reset();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { ACCOUNTING_REVERSAL_REASON: "reason" }));
    }
  });

  return (
    <ul className="flex flex-col divide-y divide-line text-[13px]" data-testid={testId}>
      {items.map((a) => (
        <li key={a.id} className="flex flex-col gap-1.5 py-2" data-testid="adjustment-row">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="text-ink">{`${a.docNo} · ${a.docDate}`}</span>
            <span className="flex items-center gap-2">
              <span className="font-mono tabular-nums">{formatMoney(a.amount ?? "0")}</span>
              <Badge tint={a.status === "POSTED" ? "green" : "slate"}>{a.status === "POSTED" ? "Posted" : "Reversed"}</Badge>
              {a.status === "POSTED" && permissions.has("accounting.adjustment.manage") && open !== a.id && (
                <Button variant="ghost" size="sm" onClick={() => { setOpen(a.id ?? ""); setFormError(null); form.reset(); }} data-testid="adjustment-reverse">Reverse</Button>
              )}
            </span>
          </div>
          {a.status === "REVERSED" && a.reversalReason && <span className="text-[12px] text-ink-3">{`Reversed: ${a.reversalReason}`}</span>}
          {open === a.id && (
            <form onSubmit={onSubmit} noValidate className="flex flex-col gap-2" data-testid="adjustment-reverse-form">
              {formError && <Callout tone="critical">{formError}</Callout>}
              <Field label="Why is it reversed?" error={form.formState.errors.reason?.message}><Input maxLength={200} autoComplete="off" data-testid="adjustment-reason" {...form.register("reason")} /></Field>
              <div className="flex gap-2">
                <Button type="submit" size="sm" loading={reverse.isPending} data-testid="adjustment-reverse-confirm">Reverse it</Button>
                <Button type="button" variant="ghost" size="sm" onClick={() => setOpen(null)}>Keep it</Button>
              </div>
            </form>
          )}
        </li>
      ))}
    </ul>
  );
}
