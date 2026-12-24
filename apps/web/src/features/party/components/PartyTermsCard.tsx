"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { PartyTerms } from "@marunthagam/api-client";
import { Button, Callout, Card, Field, Input, Select, Skeleton, formatMoney } from "@marunthagam/ui";
import { openingBalanceForm, partyDiscountsForm, type OpeningBalanceFormValues, type PartyDiscountsFormValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCustomerGroups, usePartyTerms, useSetOpeningBalance, useSetPartyDiscounts, useSetPartyGroup } from "../groupQueries";

const NONE = "none";
const OPENING_API_FIELDS = {
  PARTY_OPENING_AMOUNT_INVALID: "amount",
  PARTY_OPENING_SIDE_REQUIRED: "side",
} as const;
const DISCOUNTS_API_FIELDS = {
  PARTY_DISCOUNT_MAX_INVALID: "maxDiscountPct",
} as const;
const DISCOUNTS = [
  ["discountPct", "Discount %"],
  ["cashDiscountPct", "Cash discount %"],
  ["specialDiscountPct", "Special discount %"],
] as const;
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
      setFormError(applyApiError(e, form.setError, OPENING_API_FIELDS));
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

/** Default discounts (PTY-27) and an optional maximum discount cap (PRC-06). */
function DiscountsForm({ id, terms, customer }: { id: string; terms: PartyTerms; customer: boolean }) {
  const save = useSetPartyDiscounts(id);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<PartyDiscountsFormValues>({
    resolver: zodResolver(partyDiscountsForm),
    defaultValues: {
      discountPct: terms.discountPct ?? "",
      cashDiscountPct: terms.cashDiscountPct ?? "",
      specialDiscountPct: terms.specialDiscountPct ?? "",
      maxDiscountPct: terms.maxDiscountPct ?? "",
    },
  });
  const { errors, isSubmitting, isDirty } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await save.mutateAsync({
        body: {
          discountPct: v.discountPct,
          cashDiscountPct: v.cashDiscountPct,
          specialDiscountPct: v.specialDiscountPct,
          maxDiscountPct: v.maxDiscountPct,
        },
        version: terms.version ?? 0,
      });
    } catch (e) {
      setFormError(applyApiError(e, form.setError, DISCOUNTS_API_FIELDS));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="party-discounts">
      <p className="text-[13px] text-ink-3">
        New bills copy the default discounts. The maximum is a separate cap; blank inherits the customer group&rsquo;s cap when set. Cap enforcement is off until enabled in Pricing settings.
      </p>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid gap-3 sm:grid-cols-3">
        {DISCOUNTS.map(([name, label]) => (
          <Field key={name} label={label} error={errors[name]?.message}>
            <Input inputMode="decimal" className="font-mono" data-testid={`discount-${name}`} {...form.register(name)} />
          </Field>
        ))}
      </div>
      <Field label="Maximum discount (%)" error={errors.maxDiscountPct?.message} hint={customer && terms.groupMaxDiscountPct ? `Optional. Customer group cap: ${terms.groupMaxDiscountPct}%.` : "Optional cap for this party."}>
        <Input inputMode="decimal" className="font-mono" data-testid="discount-maxDiscountPct" {...form.register("maxDiscountPct")} />
      </Field>
      <Button type="submit" size="sm" className="self-start" loading={isSubmitting} disabled={!isDirty} data-testid="discounts-save">
        Save discounts
      </Button>
    </form>
  );
}

/** One supplier's or customer's default discounts, opening balance, and a customer's group, on its details page. */
export function PartyTermsCard({ id, customer }: { id: string; customer: boolean }) {
  const permissions = usePermissions();
  const terms = usePartyTerms(id);
  const canOpening = permissions.has("party.opening.manage");
  const canGroup = customer && permissions.has("party.group.manage");
  const canDiscounts = permissions.has("party.discount.manage");

  return (
    <Card className="flex flex-col gap-4" data-testid="party-terms">
      <h2 className="text-[14px] font-medium text-ink">{customer ? "Group, discounts and opening balance" : "Discounts and opening balance"}</h2>
      {terms.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void terms.refetch()}>Try again</Button>}>
          {problemMessage(terms.error, "Couldn't load these details.")}
        </Callout>
      ) : terms.isPending ? (
        <Skeleton className="h-24" />
      ) : (
        <>
          {customer && (canGroup ? <GroupPicker id={id} terms={terms.data} /> : <p className="text-[13.5px] text-ink">Group: {terms.data.groupName ?? "none"}</p>)}
          {canDiscounts ? (
            <DiscountsForm key={`d-${terms.data.version}`} id={id} terms={terms.data} customer={customer} />
          ) : (
            <p className="text-[13.5px] text-ink">
              Discounts and cap: <span className="font-mono tabular-nums">{[terms.data.discountPct, terms.data.cashDiscountPct, terms.data.specialDiscountPct, terms.data.maxDiscountPct, terms.data.groupMaxDiscountPct].some(Boolean) ? [
                ...DISCOUNTS.map(([name, label]) => (terms.data[name] ? `${label} ${terms.data[name]}` : null)),
                terms.data.maxDiscountPct && `Maximum discount ${terms.data.maxDiscountPct}`,
                !terms.data.maxDiscountPct && terms.data.groupMaxDiscountPct && `Group maximum ${terms.data.groupMaxDiscountPct}`,
              ].filter(Boolean).join(" · ") : "none"}</span>
            </p>
          )}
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
