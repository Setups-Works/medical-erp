"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Button, Callout, Field, Input, Skeleton, formatMoney } from "@marunthagam/ui";
import { contraForm, type ContraFormValues } from "@marunthagam/validation";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError } from "@/lib/problem";
import { useAdjustments, useContraAvailable, usePostContra } from "../adjustmentQueries";
import { PartyAdjustmentList } from "./PartyAdjustmentList";

/**
 * Set what a business owes you against what you owe them (PTY-25): a contra voucher for at most the smaller of the two
 * balances less what earlier ones already set off. Shown on a linked customer or supplier once the tenant setting is on.
 */
export function ContraPanel({ customerId, partyId }: { customerId: string; partyId: string }) {
  const permissions = usePermissions();
  const list = useAdjustments("CONTRA", customerId);
  const available = useContraAvailable(partyId, Boolean(list.data?.enabled));
  const post = usePostContra(customerId, partyId);
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ContraFormValues>({ resolver: zodResolver(contraForm), defaultValues: { amount: "", narration: "" } });
  const { errors } = form.formState;
  if (list.isPending) return <Skeleton className="h-10" />;
  if (list.isError || !list.data?.enabled) return null;
  const canManage = permissions.has("accounting.adjustment.manage");

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await post.mutateAsync({ amount: v.amount, narration: v.narration, idempotencyKey: key.get() });
      key.reset();
      form.reset();
    } catch (e) {
      key.reset();
      setFormError(applyApiError(e, form.setError, { ACCOUNTING_CONTRA_EXCEEDS: "amount", ACCOUNTING_AMOUNT_INVALID: "amount" }));
    }
  });

  return (
    <div className="flex flex-col gap-2 border-t border-line pt-3" data-testid="contra-panel">
      <h3 className="text-[13px] font-medium text-ink">Set off against each other</h3>
      {available.data && <p className="text-[13px] text-ink-2" data-testid="contra-available">{`You can set off up to ${formatMoney(available.data.available)} (already set off ${formatMoney(available.data.alreadySetOff)}).`}</p>}
      {canManage && available.data && (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-2" data-testid="contra-form">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <div className="grid gap-2 sm:grid-cols-2">
            <Field label="Amount" error={errors.amount?.message}><Input inputMode="decimal" maxLength={16} autoComplete="off" data-testid="contra-amount" {...form.register("amount")} /></Field>
            <Field label="Note" optional error={errors.narration?.message}><Input maxLength={200} autoComplete="off" data-testid="contra-note" {...form.register("narration")} /></Field>
          </div>
          <Button type="submit" size="sm" className="self-start" loading={post.isPending} data-testid="contra-post">Post contra voucher</Button>
          <p className="text-[12px] text-ink-3">Both balances fall by this amount. Do this only with their agreement.</p>
        </form>
      )}
      <PartyAdjustmentList items={list.data.items ?? []} customerId={customerId} partyId={partyId} testId="contra-list" />
    </div>
  );
}
