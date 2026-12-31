"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import type { IncomeTaxOverview } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Input, Select } from "@marunthagam/ui";
import { taxEstimateForm, type TaxEstimateValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useSaveTaxEstimate } from "../queries";
import { taxYearLabel } from "../utils";

const FORM = "tax-estimate-form";
type Props = { open: boolean; onClose: () => void; t: IncomeTaxOverview };

export function EstimateDialog({ open, onClose, t }: Props) {
  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      {open && <Content onClose={onClose} t={t} />}
    </Dialog>
  );
}

function Content({ onClose, t }: Omit<Props, "open">) {
  const save = useSaveTaxEstimate();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<TaxEstimateValues>({
    resolver: zodResolver(taxEstimateForm),
    defaultValues: { scheme: t.estimate?.scheme === "PRESUMPTIVE" ? "PRESUMPTIVE" : "REGULAR", estimatedTax: t.estimate?.estimatedTax ?? "", taxDeducted: t.estimate?.taxDeducted ?? "" },
  });
  const { errors } = form.formState;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync({ pan: t.pan ?? "", taxYear: t.taxYear ?? 0, scheme: v.scheme, estimatedTax: v.estimatedTax, taxDeducted: v.taxDeducted || undefined, version: t.estimate?.version });
      toast.success("Estimate saved.");
      onClose();
    } catch (e) {
      setError(applyApiError(e, form.setError, {}));
    }
  });
  return (
    <DialogContent
      title={`Tax estimate for ${taxYearLabel(t.taxYear ?? 0)}`}
      description="Ask your accountant for these figures. Marunthagam works out what is due by each date."
      footer={
        <>
          <Button variant="outline" onClick={onClose} disabled={save.isPending}>
            Cancel
          </Button>
          <Button type="submit" form={FORM} loading={save.isPending} data-testid="tax-estimate-save">
            Save
          </Button>
        </>
      }
    >
      <form id={FORM} noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3">
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="How the business pays tax" error={errors.scheme?.message} required>
          <Controller
            control={form.control}
            name="scheme"
            render={({ field }) => (
              <Select
                value={field.value}
                onValueChange={field.onChange}
                options={[
                  { value: "REGULAR", label: "On actual profit" },
                  { value: "PRESUMPTIVE", label: "Presumptive scheme" },
                ]}
              />
            )}
          />
        </Field>
        <Field label="Income tax for the whole year" hint="Include cess and surcharge." error={errors.estimatedTax?.message} required>
          <Input inputMode="decimal" {...form.register("estimatedTax")} data-testid="tax-estimate-amount" />
        </Field>
        <Field label="Tax others deduct or collect" hint="TDS and TCS you expect in the year." error={errors.taxDeducted?.message} optional>
          <Input inputMode="decimal" {...form.register("taxDeducted")} data-testid="tax-estimate-deducted" />
        </Field>
      </form>
    </DialogContent>
  );
}
