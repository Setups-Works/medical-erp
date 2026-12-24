"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useRef, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type Offer, type OfferOptions } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, DatePicker, Dialog, DialogContent, Field, Icon, Input, Select, isoDateInZone } from "@marunthagam/ui";
import { flashSaleForm, type FlashSaleValues } from "@marunthagam/validation";
import { ItemSearch } from "@/features/offers/components/TargetPicker";
import { useSaveOffer } from "@/features/offers/queries";
import { applyApiError } from "@/lib/problem";
import { ALL, BUSINESS_ZONE, emptyFlashSale, toFlashForm, toFlashRequest } from "../utils";

const FIELD_FOR_CODE: Partial<Record<string, keyof FlashSaleValues>> = {
  PRICING_OFFER_NAME_INVALID: "name",
  PRICING_DATES_INVALID: "validTo",
  PRICING_OFFER_HOURS_INVALID: "toTime",
  PRICING_OFFER_VALUE_INVALID: "items",
  PRICING_OFFER_TARGETS_INVALID: "items",
  PRICING_OFFER_TARGET_NOT_FOUND: "items",
  PRICING_OFFER_BRANCH_DENIED: "branchId",
};

/** Add a flash sale or change one. Mounted only while open. */
export function FlashSaleDialog({ sale, options, onClose }: { sale: Offer | null; options: OfferOptions; onClose: () => void }) {
  const save = useSaveOffer();
  const id = useRef(sale?.id ?? crypto.randomUUID());
  const [formError, setFormError] = useState<string | null>(null);
  const firstBranch = options.everyBranch ? "" : (options.branches?.[0]?.id ?? "");
  const form = useForm<FlashSaleValues>({ resolver: zodResolver(flashSaleForm), defaultValues: sale ? toFlashForm(sale) : emptyFlashSale(isoDateInZone(BUSINESS_ZONE), firstBranch) });
  const { errors, isSubmitting, isSubmitted } = form.formState;
  const items = form.watch("items");
  const setItems = (next: FlashSaleValues["items"]) => form.setValue("items", next, { shouldDirty: true, shouldValidate: isSubmitted });
  const branches = [...(options.everyBranch ? [{ value: ALL, label: "All branches" }] : []), ...(options.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const itemsError = (errors.items as { message?: string } | undefined)?.message;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await save.mutateAsync({ id: id.current, version: sale?.version, body: toFlashRequest(v) });
      onClose();
    } catch (e) {
      setFormError(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? "Someone else changed this sale just now. Close this and open it again." : applyApiError(e, form.setError, FIELD_FOR_CODE));
    }
  });
  const time = (name: "fromTime" | "toTime", label: string, hint?: string) => (
    <Field label={label} error={errors[name]?.message} hint={hint} required>
      <Input inputMode="numeric" placeholder="HH:mm" maxLength={5} autoComplete="off" {...form.register(name)} data-testid={`flash-${name}`} />
    </Field>
  );
  const day = (name: "validFrom" | "validTo", label: string) => (
    <Field label={label} error={errors[name]?.message} required>
      <Controller control={form.control} name={name} render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="Pick a date" />} />
    </Field>
  );

  return (
    <Dialog open onOpenChange={(o) => !o && !isSubmitting && onClose()}>
      <DialogContent
        title={sale ? "Change flash sale" : "Add flash sale"}
        description="The counter uses these prices by itself from the start to the end, without a break."
        footer={
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>Cancel</Button>
            <Button type="submit" form="flash-form" loading={isSubmitting} data-testid="flash-save">Save flash sale</Button>
          </>
        }
      >
        <form id="flash-form" onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="flash-form">
          {formError && <Callout tone="critical">{formError}</Callout>}
          <Field label="Name" error={errors.name?.message} required>
            <Input autoComplete="off" maxLength={100} {...form.register("name")} data-testid="flash-name" />
          </Field>
          <div className="grid gap-3 sm:grid-cols-2">
            {day("validFrom", "Starts on")}
            {time("fromTime", "At", "24 hour, like 18:00.")}
            {day("validTo", "Ends on")}
            {time("toTime", "At")}
          </div>
          <fieldset className="flex flex-col gap-2" data-testid="flash-items">
            <legend className="mb-1 text-[13px] font-medium text-ink">Medicines and the price of a pack</legend>
            <p className="text-[12.5px] text-ink-3">GST included or not, the same way as your other selling rates. A price above the normal one changes nothing.</p>
            {items.length > 0 && (
              <ul className="divide-y divide-line rounded-ctl shadow-[inset_0_0_0_1px_var(--line)]">
                {items.map((i) => (
                  <li key={i.id} className="flex items-center gap-2 px-3 py-1.5 text-[13.5px]">
                    <span className="min-w-0 flex-1 truncate">{i.name}</span>
                    <span className="text-ink-3">₹</span>
                    <Input inputMode="decimal" maxLength={12} className="h-8 w-24 text-right tabular-nums" aria-label={`Price of ${i.name}`} value={i.price} onChange={(e) => setItems(items.map((x) => (x.id === i.id ? { ...x, price: e.target.value.trim() } : x)))} />
                    <Button type="button" variant="ghost" size="sm" aria-label={`Remove ${i.name}`} onClick={() => setItems(items.filter((x) => x.id !== i.id))}><Icon name="x" /></Button>
                  </li>
                ))}
              </ul>
            )}
            <ItemSearch testId="flash-items" onPick={(itemId, name) => itemId && !items.some((i) => i.id === itemId) && setItems([...items, { id: itemId, name, price: "" }])} />
            {itemsError && <p role="alert" className="text-[12.5px] text-critical">{itemsError}</p>}
          </fieldset>
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Branch" error={errors.branchId?.message}>
              <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value || ALL} onValueChange={(v) => field.onChange(v === ALL ? "" : v)} options={branches} />} />
            </Field>
            <Field label="Bills it can be used on" error={errors.maxUses?.message} optional>
              <Input inputMode="numeric" autoComplete="off" maxLength={7} {...form.register("maxUses")} />
            </Field>
            <Field label="Bills for each customer" error={errors.maxUsesPerCustomer?.message} hint="Needs the customer on the bill." optional>
              <Input inputMode="numeric" autoComplete="off" maxLength={4} {...form.register("maxUsesPerCustomer")} />
            </Field>
          </div>
          <label className="flex items-center gap-2 text-[13.5px] text-ink">
            <Checkbox {...form.register("combinable")} />
            Other offers can be taken off the flash price too
          </label>
          <label className="flex items-center gap-2 text-[13.5px] text-ink">
            <Checkbox {...form.register("active")} data-testid="flash-active" />
            Flash sale is on
          </label>
        </form>
      </DialogContent>
    </Dialog>
  );
}
