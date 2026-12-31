"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import type { SalesTarget } from "@marunthagam/api-client";
import { Button, Callout, Combobox, ConfirmDialog, DatePicker, Dialog, DialogContent, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { salesTargetForm, TARGET_NOTES_MAX, type SalesTargetValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCreateTarget, useDeleteTarget, useTargetOptions, useUpdateTarget } from "../queries";
import { createBody, emptyTarget, INCENTIVE_OPTIONS, MEASURE_OPTIONS, NONE, SCOPE_OPTIONS, scopeLabel, targetValues, updateBody } from "../utils";
import { SlabFields } from "./SlabFields";
import { SubjectPicker } from "./SubjectPicker";

const FIELD_FOR_CODE = {
  SALES_TARGET_SALESMAN_INVALID: "salesmanId",
  SALES_TARGET_AREA_INVALID: "area",
  SALES_TARGET_COMPANY_INVALID: "manufacturerId",
  SALES_TARGET_ITEM_INVALID: "itemId",
  SALES_TARGET_BRANCH_INVALID: "branchId",
  SALES_TARGET_MEASURE_INVALID: "measure",
  SALES_TARGET_AMOUNT_INVALID: "target",
  SALES_TARGET_DATES_INVALID: "to",
  SALES_TARGET_INCENTIVE_INVALID: "incentiveType",
  SALES_TARGET_SLAB_INVALID: "slabs",
} as const;

type Props = { target: SalesTarget | null; from: string; to: string; onClose: () => void };

/** Set a target, or change one: what it is about stays fixed; its number, dates, incentive and notes can change. */
export function TargetDialog({ target, from, to, onClose }: Props) {
  const create = useCreateTarget();
  const update = useUpdateTarget();
  const remove = useDeleteTarget();
  const options = useTargetOptions(true);
  const [error, setError] = useState<string | null>(null);
  const [removing, setRemoving] = useState(false);
  const form = useForm<SalesTargetValues>({ resolver: zodResolver(salesTargetForm), defaultValues: target ? targetValues(target) : emptyTarget(from, to) });
  const errors = form.formState.errors;
  const [scope, measure, salesmanId, incentiveType] = form.watch(["scope", "measure", "salesmanId", "incentiveType"]);
  const busy = create.isPending || update.isPending || remove.isPending;

  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      if (target?.id) await update.mutateAsync({ id: target.id, version: target.version ?? 0, body: updateBody(v) });
      else await create.mutateAsync(createBody(v));
      toast.success("Target saved.");
      onClose();
    } catch (e) {
      setError(applyApiError(e, form.setError, FIELD_FOR_CODE));
    }
  });

  const confirmRemove = async () => {
    try {
      await remove.mutateAsync({ id: target?.id ?? "", version: target?.version ?? 0 });
      toast.success("Target removed.");
      onClose();
    } catch (e) {
      setRemoving(false);
      setError(problemMessage(e, "Couldn't remove the target."));
    }
  };

  const salesmen = (options.data?.salesmen ?? []).map((s) => ({ value: s.id ?? "", label: s.name ?? "" }));
  const branches = (options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }));
  const areas = (options.data?.areas ?? []).map((a) => ({ value: a, label: a }));
  const canEarn = Boolean(salesmanId);

  return (
    <>
      <Dialog open={!removing} onOpenChange={(o) => !o && !busy && !removing && onClose()}>
        <DialogContent
          title={target ? "Change target" : "Set a target"}
          description="Sales are posted wholesale bills less returns, before GST."
          footer={
            <>
              {target && (
                <Button type="button" variant="ghost" className="mr-auto" onClick={() => setRemoving(true)} disabled={busy} data-testid="target-remove">
                  Remove
                </Button>
              )}
              <Button type="button" variant="outline" onClick={onClose} disabled={busy}>
                Cancel
              </Button>
              <Button type="submit" form="target-form" loading={create.isPending || update.isPending} data-testid="target-save">
                Save target
              </Button>
            </>
          }
        >
          <form id="target-form" noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3">
            {error && <Callout tone="critical">{error}</Callout>}
            {options.isError && <Callout tone="critical">{problemMessage(options.error, "Couldn't load the choices.")}</Callout>}
            {target ? (
              <p className="text-[13.5px] text-ink-2" data-testid="target-fixed">
                {scopeLabel(target.scope)}: <span className="font-medium text-ink">{target.name}</span>
                {target.scope !== "SALESMAN" && target.salesmanName && `, sold by ${target.salesmanName}`}
                {target.branchName && `, ${target.branchName}`}
              </p>
            ) : (
              <>
                <Field label="Target for" error={errors.scope?.message} required>
                  <Controller
                    control={form.control}
                    name="scope"
                    render={({ field }) => (
                      <Select
                        value={field.value}
                        onValueChange={(v) => {
                          field.onChange(v);
                          if (v !== "PRODUCT") form.setValue("measure", "VALUE");
                        }}
                        options={SCOPE_OPTIONS}
                      />
                    )}
                  />
                </Field>
                {scope === "AREA" && (
                  <Field label="Area" error={errors.area?.message} hint="The city on the customer's address." required>
                    <Controller control={form.control} name="area" render={({ field }) => <Combobox value={field.value} onValueChange={field.onChange} options={areas} emptyText="No customer is in this area." />} />
                  </Field>
                )}
                {(scope === "COMPANY" || scope === "PRODUCT") && (
                  <SubjectPicker
                    key={scope}
                    kind={scope}
                    error={scope === "COMPANY" ? errors.manufacturerId?.message : errors.itemId?.message}
                    onChange={(id) => form.setValue(scope === "COMPANY" ? "manufacturerId" : "itemId", id, { shouldValidate: Boolean(id) })}
                  />
                )}
                <Field label="Salesman" error={errors.salesmanId?.message} hint={scope === "SALESMAN" ? undefined : "Choose one to count only their customers and to pay an incentive."} required={scope === "SALESMAN"}>
                  <Controller
                    control={form.control}
                    name="salesmanId"
                    render={({ field }) => (
                      <Select
                        value={field.value || (scope === "SALESMAN" ? undefined : NONE)}
                        onValueChange={(v) => field.onChange(v === NONE ? "" : v)}
                        options={scope === "SALESMAN" ? salesmen : [{ value: NONE, label: "Everyone" }, ...salesmen]}
                        placeholder="Choose a salesman"
                      />
                    )}
                  />
                </Field>
                {branches.length > 1 && (
                  <Field label="Branch" error={errors.branchId?.message}>
                    <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value || NONE} onValueChange={(v) => field.onChange(v === NONE ? "" : v)} options={[{ value: NONE, label: "All branches" }, ...branches]} />} />
                  </Field>
                )}
                {scope === "PRODUCT" && (
                  <Field label="Counted in" error={errors.measure?.message} required>
                    <Controller control={form.control} name="measure" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={MEASURE_OPTIONS} />} />
                  </Field>
                )}
              </>
            )}
            <Field label={measure === "QTY" ? "Target (packs)" : "Target (₹)"} error={errors.target?.message} required>
              <Input inputMode="decimal" autoComplete="off" maxLength={13} className="font-mono" {...form.register("target")} data-testid="target-amount" />
            </Field>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="First day" error={errors.from?.message} required>
                <Controller control={form.control} name="from" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} placeholder="Pick a date" />} />
              </Field>
              <Field label="Last day" error={errors.to?.message} required>
                <Controller control={form.control} name="to" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={form.getValues("from") || undefined} placeholder="Pick a date" />} />
              </Field>
            </div>
            <Field label="Incentive" error={errors.incentiveType?.message} hint={canEarn ? undefined : "Choose a salesman first."}>
              <Controller
                control={form.control}
                name="incentiveType"
                render={({ field }) => (
                  <Select
                    value={field.value || NONE}
                    onValueChange={(v) => {
                      field.onChange(v === NONE ? "" : v);
                      if (v !== NONE && form.getValues("slabs").length === 0) form.setValue("slabs", [{ fromPercent: "100", reward: "" }]);
                    }}
                    options={INCENTIVE_OPTIONS.map((o) => ({ ...o, disabled: o.value !== NONE && (!canEarn || (o.value === "PERCENT_BAND" && measure === "QTY")) }))}
                  />
                )}
              />
            </Field>
            {incentiveType && <SlabFields form={form} />}
            <Field label="Notes" error={errors.notes?.message} optional>
              <Textarea rows={2} maxLength={TARGET_NOTES_MAX} {...form.register("notes")} />
            </Field>
          </form>
        </DialogContent>
      </Dialog>
      <ConfirmDialog
        open={removing}
        onOpenChange={setRemoving}
        title="Remove this target?"
        description="Its achievement and incentive leave the list and the leaderboard. The bills are not touched. This can't be undone."
        confirmLabel="Remove"
        tone="destructive"
        pending={remove.isPending}
        onConfirm={() => void confirmRemove()}
      />
    </>
  );
}
