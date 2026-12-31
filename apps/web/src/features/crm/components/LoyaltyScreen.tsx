"use client";

import Link from "next/link";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { LoyaltyProgram } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, Field, Input, PageHeader, Skeleton } from "@marunthagam/ui";
import { loyaltyProgramForm, type LoyaltyProgramValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

/** /crm/loyalty (PTY-08): how points are earned and what one is worth. */
export function LoyaltyScreen() {
  const program = useQuery({ queryKey: keys.loyaltyProgram, queryFn: () => api.get("/api/v1/crm/loyalty-program") });
  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        eyebrow="CRM"
        title="Loyalty programme"
        description="Customers earn points on their bills. Points are redeemed on the transactions page."
        actions={
          <Link href="/crm/loyalty/transactions/" className="text-[13px] font-medium text-ink underline">
            Points history
          </Link>
        }
      />
      {program.isError && <Callout tone="critical">{problemMessage(program.error, "Couldn't load the loyalty rules.")}</Callout>}
      {program.isPending && <Skeleton className="h-40" />}
      {program.data && <Rules program={program.data} />}
    </div>
  );
}

function Rules({ program }: { program: LoyaltyProgram }) {
  const manage = usePermissions().has("crm.loyalty.manage");
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<LoyaltyProgramValues>({
    resolver: zodResolver(loyaltyProgramForm),
    values: { enabled: program.enabled ?? false, pointsPerHundred: program.pointsPerHundred ?? "0", pointValue: program.pointValue ?? "0", minRedeemPoints: String(program.minRedeemPoints ?? 0) },
  });
  const save = useMutation({
    mutationFn: (v: LoyaltyProgramValues) =>
      api.put("/api/v1/crm/loyalty-program", { body: { ...v, minRedeemPoints: Number(v.minRedeemPoints), version: program.version } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.loyaltyProgram }),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync(v);
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <Card className="max-w-xl p-4">
      <form noValidate onSubmit={submit} className="flex flex-col gap-3" data-testid="loyalty-form">
        {error && <Callout tone="critical">{error}</Callout>}
        {save.isSuccess && <Callout tone="info">Saved.</Callout>}
        <label className="flex items-center gap-2 text-[13.5px] text-ink">
          <Checkbox disabled={!manage} {...form.register("enabled")} />
          Loyalty programme is on
        </label>
        <Field label="Points earned for every 100 billed" error={errors.pointsPerHundred?.message}>
          <Input inputMode="decimal" disabled={!manage} {...form.register("pointsPerHundred")} />
        </Field>
        <Field label="Value of one point" error={errors.pointValue?.message}>
          <Input inputMode="decimal" disabled={!manage} {...form.register("pointValue")} />
        </Field>
        <Field label="Fewest points that can be redeemed" error={errors.minRedeemPoints?.message}>
          <Input inputMode="numeric" disabled={!manage} {...form.register("minRedeemPoints")} />
        </Field>
        {manage && (
          <div>
            <Button type="submit" size="sm" loading={save.isPending}>
              Save rules
            </Button>
          </div>
        )}
      </form>
    </Card>
  );
}
