"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useRef, useState, type ReactNode } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type Offer, type OfferOptions } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, DatePicker, Dialog, DialogContent, Field, Input, Segmented, Select } from "@marunthagam/ui";
import { OFFER_NAME_MAX, offerForm, type OfferValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useSaveOffer } from "../queries";
import { ALL, KIND_OPTIONS, WEEKDAYS, emptyOffer, toForm, toRequest } from "../utils";
import { TargetPicker } from "./TargetPicker";

const FIELD_FOR_CODE: Partial<Record<string, keyof OfferValues>> = {
  PRICING_OFFER_CODE_TAKEN: "couponCode",
  PRICING_OFFER_CODE_INVALID: "couponCode",
  PRICING_OFFER_VALUE_INVALID: "value",
  PRICING_OFFER_NAME_INVALID: "name",
  PRICING_DATES_INVALID: "validTo",
  PRICING_OFFER_HOURS_INVALID: "toTime",
  PRICING_OFFER_WEEKDAYS_INVALID: "weekdays",
  PRICING_OFFER_SPEND_INVALID: "spendMin",
  PRICING_OFFER_TARGETS_INVALID: "targets",
  PRICING_OFFER_TARGET_NOT_FOUND: "targets",
  PRICING_OFFER_SEGMENT_NOT_FOUND: "segmentId",
  PRICING_OFFER_BRANCH_DENIED: "branchId",
};
const CONFLICT = "Someone else changed this offer just now. Close this and open it again.";
const KIND_HELP: Record<OfferValues["kind"], string> = {
  ITEM: "A percentage or an amount off chosen medicines, or off medicines close to expiry.",
  BILL: "A percentage or an amount off the bill.",
  BUY_GET: "Buy some packs and get more free or cheaper. The cheapest packs are the ones given.",
  COMBO: "A discount when these medicines are bought together.",
};

type Props = { offer: Offer | null; options: OfferOptions; today: string; onClose: () => void };

/** Add an offer or change one (its kind stays). Mounted only while open. Same rules as the API (packages/validation offers.ts). */
export function OfferDialog({ offer, options, today, onClose }: Props) {
  const save = useSaveOffer();
  const id = useRef(offer?.id ?? crypto.randomUUID());
  const [formError, setFormError] = useState<string | null>(null);
  const firstBranch = options.everyBranch ? "" : (options.branches?.[0]?.id ?? "");
  const form = useForm<OfferValues>({ resolver: zodResolver(offerForm), defaultValues: offer ? toForm(offer) : { ...emptyOffer(today), branchId: firstBranch } });
  const { errors, isSubmitting } = form.formState;
  const { kind, benefit, targets, weekdays } = form.watch();

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await save.mutateAsync({ id: id.current, version: offer?.version, body: toRequest(v) });
      onClose();
    } catch (e) {
      setFormError(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? CONFLICT : applyApiError(e, form.setError, FIELD_FOR_CODE));
    }
  });

  const text = (name: "value" | "maxDiscount" | "minBill" | "minQty" | "buyQty" | "getQty" | "nearExpiryDays" | "spendDays" | "spendMin" | "maxUses" | "maxUsesPerCustomer" | "priority", label: string, more: { hint?: string; required?: boolean } = {}) => (
    <Field label={label} error={errors[name]?.message} hint={more.hint} required={more.required} optional={!more.required}>
      <Input inputMode="decimal" autoComplete="off" maxLength={13} className="tabular-nums" {...form.register(name)} data-testid={`offer-${name}`} />
    </Field>
  );
  const setTargets = (next: OfferValues["targets"]) => form.setValue("targets", next, { shouldDirty: true, shouldValidate: form.formState.isSubmitted });
  const categories = (options.categories ?? []).map((c) => ({ value: c.id ?? "", label: c.name ?? "" }));
  const branches = [...(options.everyBranch ? [{ value: ALL, label: "All branches" }] : []), ...(options.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const segments = [{ value: ALL, label: "Everyone" }, ...(options.segments ?? []).map((s) => ({ value: s.id ?? "", label: s.name ?? "" }))];
  const targetError = (errors.targets as { message?: string } | undefined)?.message;

  return (
    <Dialog open onOpenChange={(o) => !o && !isSubmitting && onClose()}>
      <DialogContent
        title={offer ? "Change offer" : "Add offer"}
        description="The counter takes it off by itself, or when its coupon code is entered."
        footer={
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>
              Cancel
            </Button>
            <Button type="submit" form="offer-form" loading={isSubmitting} data-testid="offer-save">
              Save offer
            </Button>
          </>
        }
      >
        <form id="offer-form" onSubmit={onSubmit} noValidate className="flex flex-col gap-5" data-testid="offer-form">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <div className="flex flex-col gap-3">
            <Field label="Name" error={errors.name?.message} hint="Shown at the counter and in what offers gave." required>
              <Input autoComplete="off" maxLength={OFFER_NAME_MAX} {...form.register("name")} data-testid="offer-name" />
            </Field>
            <Field label="Kind" error={errors.kind?.message} hint={KIND_HELP[kind]} required>
              <Controller
                control={form.control}
                name="kind"
                render={({ field }) => (
                  <Select
                    value={field.value}
                    onValueChange={(next) => {
                      field.onChange(next);
                      // What was chosen for one kind doesn't fit the next.
                      form.setValue("targets", []);
                    }}
                    options={KIND_OPTIONS}
                    disabled={Boolean(offer)}
                  />
                )}
              />
            </Field>
          </div>

          <Section title="What the customer gets">
            {kind === "BUY_GET" ? (
              <div className="grid gap-3 sm:grid-cols-3">
                {text("buyQty", "Buy packs", { required: true })}
                {text("getQty", "Get packs", { required: true })}
                {text("value", "% off those", { required: true, hint: "100 is free." })}
              </div>
            ) : (
              <div className="grid gap-3 sm:grid-cols-2">
                <Field label="Discount in" error={errors.benefit?.message}>
                  <Controller control={form.control} name="benefit" render={({ field }) => <Segmented value={field.value} onValueChange={field.onChange} options={[{ value: "PERCENT", label: "Percent" }, { value: "AMOUNT", label: "Rupees" }]} />} />
                </Field>
                {text("value", benefit === "PERCENT" ? "Percent off" : kind === "ITEM" ? "₹ off each pack" : kind === "COMBO" ? "₹ off each set" : "₹ off the bill", { required: true })}
              </div>
            )}
            {kind === "ITEM" && (
              <TargetPicker label="Medicines" hint="Leave empty for every medicine." reward={false} categories={categories} targets={targets} onChange={setTargets} error={targetError} testId="offer-targets" />
            )}
            {kind === "BUY_GET" && (
              <>
                <TargetPicker label="Buy any of" hint="Leave empty for every medicine." reward={false} categories={categories} targets={targets} onChange={setTargets} error={targetError} testId="offer-targets" />
                <TargetPicker label="Get any of" hint="Leave empty to give more of the same." reward categories={categories} targets={targets} onChange={setTargets} testId="offer-rewards" />
              </>
            )}
            {kind === "COMBO" && <TargetPicker label="Bought together" hint="At least two medicines, with the packs of each." reward={false} combo categories={categories} targets={targets} onChange={setTargets} error={targetError} testId="offer-targets" />}
            <div className="grid gap-3 sm:grid-cols-2">
              {kind === "ITEM" && text("minQty", "From packs", { hint: "For example 3 packs or more." })}
              {kind === "ITEM" && text("nearExpiryDays", "Expiring within days", { hint: "Only batches this close to expiry." })}
              {text("maxDiscount", "Most it gives on a bill (₹)")}
              {text("minBill", "Bill of at least (₹)")}
            </div>
          </Section>

          <Section title="When">
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="First day" error={errors.validFrom?.message} required>
                <Controller control={form.control} name="validFrom" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="Pick a date" />} />
              </Field>
              <Field label="Last day" error={errors.validTo?.message} hint="Leave empty to keep it running." optional>
                <Controller control={form.control} name="validTo" render={({ field }) => <DatePicker value={field.value || undefined} onChange={field.onChange} min={form.getValues("validFrom")} placeholder="No end" />} />
              </Field>
              <Field label="From time" error={errors.fromTime?.message} hint="24 hour, like 18:00." optional>
                <Input inputMode="numeric" placeholder="HH:mm" maxLength={5} autoComplete="off" {...form.register("fromTime")} data-testid="offer-fromTime" />
              </Field>
              <Field label="To time" error={errors.toTime?.message} optional>
                <Input inputMode="numeric" placeholder="HH:mm" maxLength={5} autoComplete="off" {...form.register("toTime")} data-testid="offer-toTime" />
              </Field>
            </div>
            <fieldset>
              <legend className="mb-2 text-[13px] font-medium text-ink">Days of the week</legend>
              <div className="flex flex-wrap gap-x-4 gap-y-2">
                {WEEKDAYS.map((label, i) => (
                  <label key={label} className="flex items-center gap-2 text-[13.5px] text-ink">
                    <Checkbox
                      checked={weekdays.includes(i + 1)}
                      onChange={(e) => form.setValue("weekdays", e.target.checked ? [...weekdays, i + 1].sort() : weekdays.filter((d) => d !== i + 1), { shouldValidate: true })}
                    />
                    {label}
                  </label>
                ))}
              </div>
              {errors.weekdays?.message && (
                <p role="alert" className="mt-1 text-[12.5px] text-critical">
                  {errors.weekdays.message}
                </p>
              )}
            </fieldset>
          </Section>

          <Section title="Who and where">
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="Branch" error={errors.branchId?.message}>
                <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value || ALL} onValueChange={(v) => field.onChange(v === ALL ? "" : v)} options={branches} />} />
              </Field>
              <Field label="Customers" error={errors.segmentId?.message} hint="A segment needs the customer on the bill.">
                <Controller control={form.control} name="segmentId" render={({ field }) => <Select value={field.value || ALL} onValueChange={(v) => field.onChange(v === ALL ? "" : v)} options={segments} />} />
              </Field>
              {text("spendMin", "Has already spent (₹)")}
              {text("spendDays", "In the last days")}
            </div>
          </Section>

          <Section title="Coupon and limits">
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="Coupon code" error={errors.couponCode?.message} hint="Leave empty to give it without a code." optional>
                <Input autoComplete="off" maxLength={20} className="font-mono uppercase placeholder:normal-case" {...form.register("couponCode")} data-testid="offer-couponCode" />
              </Field>
              {text("maxUses", "Bills it can be used on")}
              {text("maxUsesPerCustomer", "Bills for each customer", { hint: "Needs the customer on the bill." })}
              {text("priority", "Order", { required: true, hint: "1 is worked out first." })}
            </div>
            <label className="flex items-center gap-2 text-[13.5px] text-ink">
              <Checkbox {...form.register("combinable")} data-testid="offer-combinable" />
              Can be used together with other offers
            </label>
            <label className="flex items-center gap-2 text-[13.5px] text-ink">
              <Checkbox {...form.register("active")} data-testid="offer-active" />
              Offer is on
            </label>
          </Section>
        </form>
      </DialogContent>
    </Dialog>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="flex flex-col gap-3 border-t border-line pt-4">
      <h3 className="text-[13.5px] font-semibold text-ink">{title}</h3>
      {children}
    </section>
  );
}
