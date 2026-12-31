"use client";

import { useEffect, useState } from "react";
import { Controller, type UseFormReturn } from "react-hook-form";
import { Button, Field, Select } from "@marunthagam/ui";
import type { SalesInvoiceCreateValues } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { PharmacistForm } from "@/features/compliance/components/PharmacistForm";
import { usePharmacistOptions, usePharmacists } from "@/features/compliance/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";

type Props = { form: UseFormReturn<SalesInvoiceCreateValues>; branchId: string; /** The drawer opened or closed: the screen's own keys rest meanwhile. */ onAdding: (open: boolean) => void };

/** The pharmacist on duty at the branch: the signed-in one comes first, and a new one can be added here (CMP-04) without losing the bill. */
export function PharmacistField({ form, branchId, onAdding }: Props) {
  const [adding, setAdding] = useState(false);
  const canAdd = usePermissions().has("compliance.pharmacist.manage");
  const pharmacists = usePharmacists({ status: "ACTIVE", branchId: branchId || undefined }, 0, Boolean(branchId));
  const formOptions = usePharmacistOptions(canAdd);
  const { getValues, setValue } = form;
  const me = pharmacists.data?.items?.find((p) => p.mine)?.id;
  useEffect(() => {
    if (me && !getValues("pharmacistId")) setValue("pharmacistId", me);
  }, [me, branchId, getValues, setValue]);

  const options = (pharmacists.data?.items ?? []).map((p) => ({ value: p.id ?? "", label: `${p.name ?? ""} · ${p.regNo ?? ""}${p.councilStateName ? ` · ${p.councilStateName}` : ""}` }));
  const none = Boolean(branchId) && pharmacists.isSuccess && options.length === 0;
  const show = (open: boolean) => {
    setAdding(open);
    onAdding(open);
  };
  return (
    <div className="flex min-w-0 flex-col gap-1.5">
      <Field label="Pharmacist on duty" required error={form.formState.errors.pharmacistId?.message}>
        <Controller control={form.control} name="pharmacistId" render={({ field }) => (
          <Select
            ref={field.ref}
            value={field.value}
            // The select reports "" while a pharmacist just added is not in its list yet; that must not clear the choice.
            onValueChange={(v) => v && field.onChange(v)}
            options={options}
            placeholder={!branchId ? "Choose branch first" : none ? "None saved yet" : "Choose pharmacist"}
            disabled={!branchId || pharmacists.isPending || none}
          />
        )} />
      </Field>
      {pharmacists.isError && <p role="alert" className="text-[12.5px] text-critical">{problemMessage(pharmacists.error, "Couldn't load the pharmacists.")}</p>}
      {none && !canAdd && <p className="text-[12.5px] text-ink-3">No pharmacist is saved for this branch. Ask the business owner to add one in Compliance, Pharmacist details.</p>}
      {canAdd && (
        <Button type="button" variant={none ? "outline" : "ghost"} size="sm" className="self-start" disabled={!formOptions.data} onClick={() => show(true)} data-testid="sales-add-pharmacist">
          Add pharmacist
        </Button>
      )}
      {/* React passes events in the drawer up to the invoice form: a submit there would post the invoice, Esc would leave it. */}
      <div className="contents" onSubmit={(e) => e.stopPropagation()} onKeyDown={(e) => e.stopPropagation()}>
        <FormSheet open={adding} title="Add pharmacist" onClose={() => show(false)}>
          {formOptions.data && (
            <PharmacistForm
              options={formOptions.data}
              onDone={(saved) => {
                show(false);
                if (saved?.id && (!saved.branchId || saved.branchId === branchId)) setValue("pharmacistId", saved.id, { shouldDirty: true, shouldValidate: true });
              }}
            />
          )}
        </FormSheet>
      </div>
    </div>
  );
}
