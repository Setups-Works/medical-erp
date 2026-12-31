"use client";

import { Controller, type UseFormReturn } from "react-hook-form";
import type { WholesaleInvoiceOptions } from "@marunthagam/api-client";
import { Button, DatePicker, Field, Input, Select, Sheet } from "@marunthagam/ui";
import type { SalesInvoiceCreateValues } from "@marunthagam/validation";
import { FieldRow } from "@/components/FieldRow";
import { useSalesPrintOptions } from "../queries";

export type ExtrasPart = "dispatch" | "charges";
const DISPATCH_TEXT = [
  ["transporterName", "Transport"],
  ["vehicleNo", "Vehicle no."],
  ["lrNo", "L.R. no."],
] as const;
const TAX_FIELDS = [
  ["tcsPct", "TCS %"],
  ["tcsAmount", "TCS amount"],
  ["tdsPct", "TDS %"],
  ["tdsAmount", "TDS amount"],
] as const;

type Props = { form: UseFormReturn<SalesInvoiceCreateValues>; part: ExtrasPart | null; options?: WholesaleInvoiceOptions; today: string; onClose: () => void };

/** What a wholesale invoice needs only sometimes, kept off the billing screen: transport for the e-way bill, or extra charges, TCS and TDS. */
export function InvoiceExtrasSheet({ form, part, options, today, onClose }: Props) {
  const { errors } = form.formState;
  const printOptions = useSalesPrintOptions();
  return (
    <Sheet open={part !== null} onOpenChange={(o) => !o && onClose()} title={part === "charges" ? "Charges, TCS and TDS" : "Dispatch and e-way bill"}>
      {part === "dispatch" && (
        <FieldRow className="sm:grid-cols-2" data-testid="wi-dispatch">
          <Field label="Order date" optional error={errors.dispatch?.orderDate?.message}>
            <Controller control={form.control} name="dispatch.orderDate" render={({ field }) => <DatePicker value={field.value ?? ""} onChange={field.onChange} max={today} placeholder="Pick a date" />} />
          </Field>
          {DISPATCH_TEXT.map(([name, label]) => (
            <Field key={name} label={label} optional error={errors.dispatch?.[name]?.message}><Input autoComplete="off" {...form.register(`dispatch.${name}`)} data-testid={`wi-${name}`} /></Field>
          ))}
          <Field label="L.R. date" optional error={errors.dispatch?.lrDate?.message}>
            <Controller control={form.control} name="dispatch.lrDate" render={({ field }) => <DatePicker value={field.value ?? ""} onChange={field.onChange} placeholder="Pick a date" />} />
          </Field>
          <Field label="Cases" optional error={errors.dispatch?.cases?.message}><Input inputMode="numeric" autoComplete="off" {...form.register("dispatch.cases")} data-testid="wi-cases" /></Field>
          <Field label="Weight (kg)" optional error={errors.dispatch?.weightKg?.message}><Input inputMode="decimal" autoComplete="off" {...form.register("dispatch.weightKg")} data-testid="wi-weight" /></Field>
          <Field label="Print layout" error={errors.printTemplate?.message}>
            <Controller control={form.control} name="printTemplate" render={({ field }) => (
              <Select ref={field.ref} value={field.value} onValueChange={(v) => v && field.onChange(v)} options={(printOptions.data ?? []).map((t) => ({ value: t.code, label: `${t.name} (${t.paperSize})` }))} />
            )} />
          </Field>
        </FieldRow>
      )}
      {part === "charges" && (
        <div className="flex flex-col gap-4" data-testid="invoice-charges">
          <p className="text-[12.5px] text-ink-3">{options?.chargesGst === "NONE" ? "No GST is charged on these." : "GST is charged on these at the highest rate on the invoice."}</p>
          <FieldRow className="sm:grid-cols-2">
            {(options?.chargeKinds ?? []).map((k) => (
              <Field key={k.code} label={k.label ?? ""} optional error={errors.charges?.[k.code ?? ""]?.message}>
                <Input inputMode="decimal" autoComplete="off" placeholder="0.00" className="text-right font-mono" {...form.register(`charges.${k.code ?? ""}`)} data-testid={`charge-${k.code}`} />
              </Field>
            ))}
          </FieldRow>
          <FieldRow className="border-t border-line pt-4 sm:grid-cols-2">
            {TAX_FIELDS.map(([name, label]) => (
              <Field key={name} label={label} optional error={errors[name]?.message}><Input inputMode="decimal" autoComplete="off" className="text-right font-mono" {...form.register(name)} data-testid={`wi-${name}`} /></Field>
            ))}
          </FieldRow>
        </div>
      )}
      <Button type="button" className="mt-5 self-start" onClick={onClose} data-testid="wi-extras-done">Done</Button>
    </Sheet>
  );
}
