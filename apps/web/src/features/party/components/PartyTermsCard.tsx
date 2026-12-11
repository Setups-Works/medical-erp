"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { PartyTerms } from "@meno/api-client";
import { Button, Callout, Card, Field, Input, Select, Skeleton, formatMoney } from "@meno/ui";
import { openingBalanceForm, type OpeningBalanceFormValues } from "@meno/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCustomerGroups, usePartyTerms, useSetOpeningBalance, useSetPartyGroup } from "../groupQueries";

const NONE = "none";
const API_FIELDS = { PARTY_OPENING_AMOUNT_INVALID: "amount", PARTY_OPENING_SIDE_REQUIRED: "side" } as const;
const SIDES = [
  { value: "DR", label: "Dr (they owe us)" },
  { value: "CR", label: "Cr (we owe them)" },
];

function OpeningForm({ id, terms }: { id: string; terms: PartyTerms }) {
  const save = useSetOpeningBalance(id);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<OpeningBalanceFormValues>({
    resolver: zodResolver(openingBalanceForm),
    defaultValues: { amount: terms.openingBalance ?? "", side: terms.openingSide === "DR" || terms.openingSide === "CR" ? terms.openingSide : "" },
  });
  const { errors, isSubmitting, isDirty } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await save.mutateAsync({ body: { amount: v.amount, side: v.side || undefined }, version: terms.version ?? 0 });
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 sm:max-w-[420px]">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Opening balance (₹)" error={errors.amount?.message} hint="As on your books start date. Leave blank for none.">
        <Input inputMode="decimal" className="font-mono" data-testid="opening-amount" {...form.register("amount")} />
      </Field>
      <Field label="Dr or Cr" error={errors.side?.message}>
        <Controller control={form.control} name="side" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={SIDES} />} />
      </Field>
      <Button type="submit" size="sm" className="self-start" loading={isSubmitting} disabled={!isDirty} data-testid="opening-save">
        Save opening balance
      </Button>
    </form>
  );
}

function GroupPicker({ id, terms }: { id: string; terms: PartyTerms }) {
  const groups = useCustomerGroups(true);
  const save = useSetPartyGroup(id);
  const options = [
    { value: NONE, label: "No group" },
    ...(groups.data?.groups ?? []).filter((g) => g.active || g.id === terms.groupId).map((g) => ({ value: g.id ?? "", label: g.name ?? "" })),
  ];
  return (
    <div className="flex flex-col gap-2 sm:max-w-[420px]">
      {save.isError && <Callout tone="critical">{problemMessage(save.error, "Couldn't save the group.")}</Callout>}
      <Field label="Customer group">
        <Select value={terms.groupId ?? NONE} disabled={save.isPending || groups.isPending} options={options} onValueChange={(v) => save.mutate({ groupId: v === NONE ? undefined : v, version: terms.version ?? 0 })} />
      </Field>
    </div>
  );
}

/** One supplier's or customer's opening balance, and a customer's group, on its details page. */
export function PartyTermsCard({ id, customer }: { id: string; customer: boolean }) {
  const permissions = usePermissions();
  const terms = usePartyTerms(id);
  const canOpening = permissions.has("party.opening.manage");
  const canGroup = customer && permissions.has("party.group.manage");

  return (
    <Card className="flex flex-col gap-4" data-testid="party-terms">
      <h2 className="text-[14px] font-medium text-ink">{customer ? "Group and opening balance" : "Opening balance"}</h2>
      {terms.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void terms.refetch()}>Try again</Button>}>
          {problemMessage(terms.error, "Couldn't load these details.")}
        </Callout>
      ) : terms.isPending ? (
        <Skeleton className="h-24" />
      ) : (
        <>
          {customer && (canGroup ? <GroupPicker id={id} terms={terms.data} /> : <p className="text-[13.5px] text-ink">Group: {terms.data.groupName ?? "none"}</p>)}
          {canOpening ? (
            <OpeningForm key={terms.data.version} id={id} terms={terms.data} />
          ) : (
            <p className="text-[13.5px] text-ink">
              Opening balance: <span className="font-mono tabular-nums">{terms.data.openingBalance ? `${formatMoney(terms.data.openingBalance)} ${terms.data.openingSide === "DR" ? "Dr" : "Cr"}` : "none"}</span>
            </p>
          )}
        </>
      )}
    </Card>
  );
}
