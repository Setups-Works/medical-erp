"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import type { EwayBillDetail, EwayRow } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Dialog, DialogContent, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { EWAY_REASON_DEFAULT_MAX, ewayCancelFor, ewayGeneratedFor, ewayPartBFor } from "@marunthagam/validation";
import { useCancelEway, useEwayOptions, useEwayReadiness, usePrepareEway, useRecordEway, useUpdateEwayPartB, type PartBBody } from "../queries";
import { EWAY_FIELD, ewayError, isStale } from "../utils";

export type EwayAction =
  | { kind: "prepare"; row: EwayRow }
  | { kind: "edit"; bill: EwayBillDetail }
  | { kind: "generated"; bill: EwayBillDetail }
  | { kind: "cancel"; bill: EwayBillDetail };

type Values = {
  transportMode: string; vehicleType: string; vehicleNo: string; transporterGstin: string; transporterName: string; transDocNo: string; transDocDate: string; distanceKm: string;
  ewbNo: string; generatedOn: string; validUntil: string; reason: string;
};

/** Prepare, change Part B, record the portal's number or cancel: one dialog, one small form per kind. Sends the version the person saw. */
export function EwayDialog({ action, today, onClose }: { action: EwayAction | null; today: string; onClose: () => void }) {
  return (
    <Dialog open={action !== null} onOpenChange={(o) => !o && onClose()}>
      {action && <Body key={action.kind} action={action} today={today} onClose={onClose} />}
    </Dialog>
  );
}

const part = (b: EwayBillDetail): Partial<Values> => ({ transportMode: b.transportMode, vehicleType: b.vehicleType ?? "", vehicleNo: b.vehicleNo ?? "", transporterGstin: b.transporterGstin ?? "", transporterName: b.transporterName ?? "", transDocNo: b.transDocNo ?? "", transDocDate: b.transDocDate ?? "", distanceKm: String(b.distanceKm ?? "") });

function Body({ action, today, onClose }: { action: EwayAction; today: string; onClose: () => void }) {
  const options = useEwayOptions();
  const readiness = useEwayReadiness(action.kind === "prepare" ? (action.row.invoiceId ?? null) : null);
  const prepare = usePrepareEway();
  const update = useUpdateEwayPartB();
  const record = useRecordEway();
  const cancel = useCancelEway();
  const [error, setError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const bill = action.kind === "prepare" ? undefined : action.bill;
  const invoiceDate = action.kind === "prepare" ? (action.row.docDate ?? today) : (action.bill.docDate ?? today);
  const docNo = action.kind === "prepare" ? action.row.docNo : action.bill.docNo;
  const modes = options.data?.modes ?? [];
  const vehicleTypes = options.data?.vehicleTypes ?? [];
  const reasonMax = options.data?.reasonMaxLength ?? EWAY_REASON_DEFAULT_MAX;
  const schema = useMemo(
    () => (action.kind === "cancel" ? ewayCancelFor(reasonMax) : action.kind === "generated" ? ewayGeneratedFor({ today, invoiceDate }) : ewayPartBFor({ today, invoiceDate })),
    [action.kind, reasonMax, today, invoiceDate],
  );
  const form = useForm<Values>({
    resolver: zodResolver(schema as never) as never,
    defaultValues: { transportMode: "ROAD", vehicleType: "REGULAR", vehicleNo: "", transporterGstin: "", transporterName: "", transDocNo: "", transDocDate: "", distanceKm: "", ewbNo: "", generatedOn: today, validUntil: "", reason: "", ...(bill ? part(bill) : {}) },
  });
  const { errors, isSubmitting } = form.formState;
  const mode = form.watch("transportMode");
  const road = mode === "ROAD";

  // The invoice's own dispatch details (vehicle, transporter, LR) save typing; the person can change every one.
  const r = readiness.data;
  const [prefilled, setPrefilled] = useState(false);
  if (action.kind === "prepare" && r && !prefilled) {
    setPrefilled(true);
    if (r.vehicleHint) form.setValue("vehicleNo", r.vehicleHint);
    if (r.transporterHint) form.setValue("transporterName", r.transporterHint);
  }

  const body = (v: Values): PartBBody => ({
    transportMode: v.transportMode,
    vehicleType: v.vehicleType || undefined,
    vehicleNo: v.vehicleNo.trim() || undefined,
    transporterGstin: v.transporterGstin.trim() || undefined,
    transporterName: v.transporterName.trim() || undefined,
    transDocNo: v.transDocNo.trim() || undefined,
    transDocDate: v.transDocDate || undefined,
    distanceKm: Number(v.distanceKm),
  });

  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      if (action.kind === "prepare") {
        await prepare.mutateAsync({ invoiceId: action.row.invoiceId ?? "", partB: body(v) });
        toast.success(`E-way bill data prepared for ${docNo}.`);
      } else if (action.kind === "edit") {
        await update.mutateAsync({ id: action.bill.id ?? "", version: action.bill.version ?? 0, partB: body(v) });
        toast.success("Transport details saved.");
      } else if (action.kind === "generated") {
        await record.mutateAsync({ id: action.bill.id ?? "", version: action.bill.version ?? 0, body: { ewbNo: v.ewbNo, generatedOn: v.generatedOn, validUntil: v.validUntil } });
        toast.success(`E-way bill number recorded for ${docNo}.`);
      } else {
        await cancel.mutateAsync({ id: action.bill.id ?? "", version: action.bill.version ?? 0, reason: v.reason.trim() });
        toast.success(`E-way bill of ${docNo} cancelled.`);
      }
      onClose();
    } catch (e) {
      const field = EWAY_FIELD[(e as { code?: string }).code ?? ""];
      if (field) return form.setError(field as keyof Values, { type: "server", message: ewayError(e, "Check this field.") });
      setStale(isStale(e));
      setError(ewayError(e, "Couldn’t save the change. Try again."));
    }
  });

  const copy = {
    prepare: { title: `Prepare e-way bill · ${docNo}`, description: "Who carries the goods and how far. The invoice's own dispatch details are filled in; change what is different.", submit: "Prepare" },
    edit: { title: `Transport details · ${docNo}`, description: "Part B of the bill. Only a prepared bill can be changed here.", submit: "Save" },
    generated: { title: `Record the e-way bill number · ${docNo}`, description: "After you generated it on the e-way bill portal, note its number and validity here.", submit: "Record number" },
    cancel: { title: `Cancel the e-way bill of ${docNo}?`, description: "Note that it was cancelled (on the portal, within 24 hours and only if the goods did not move) or is no longer needed. The invoice can then get a new bill.", submit: "Cancel bill" },
  }[action.kind];
  const partB = action.kind === "prepare" || action.kind === "edit";

  return (
    <DialogContent
      title={copy.title}
      description={copy.description}
      footer={
        stale ? (
          <Button type="button" onClick={onClose} data-testid="ew-reload">Close and reload</Button>
        ) : (
          <>
            <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>{action.kind === "cancel" ? "Keep the bill" : "Not now"}</Button>
            <Button type="submit" form="ew-form" variant={action.kind === "cancel" ? "destructive" : "default"} loading={isSubmitting} data-testid="ew-submit">{copy.submit}</Button>
          </>
        )
      }
    >
      <form id="ew-form" onSubmit={(e) => void submit(e)} noValidate className="flex flex-col gap-3" data-testid={`ew-${action.kind}-form`}>
        {error && <Callout tone="critical">{error}</Callout>}
        {action.kind === "prepare" && r && r.missing && r.missing.length > 0 && (
          <Callout tone="warning" data-testid="ew-missing">This invoice still needs {r.missing.join(", ")}. Add it, then prepare the bill.</Callout>
        )}
        {partB && (
          <>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="Mode of transport" error={errors.transportMode?.message} required>
                <Controller control={form.control} name="transportMode" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={modes.map((m) => ({ value: m.code ?? "", label: m.label ?? "" }))} data-testid="ew-mode" />} />
              </Field>
              <Field label="Distance (km)" error={errors.distanceKm?.message} hint={`${options.data?.distanceMin ?? 1} to ${options.data?.distanceMax ?? 4000}`} required>
                <Input inputMode="numeric" autoComplete="off" {...form.register("distanceKm")} data-testid="ew-distance" />
              </Field>
            </div>
            {road && (
              <div className="grid gap-3 sm:grid-cols-2">
                <Field label="Vehicle number" error={errors.vehicleNo?.message} hint="e.g. TN 09 AB 1234">
                  <Input autoComplete="off" {...form.register("vehicleNo")} data-testid="ew-vehicle" />
                </Field>
                <Field label="Vehicle type" error={errors.vehicleType?.message}>
                  <Controller control={form.control} name="vehicleType" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={vehicleTypes.map((m) => ({ value: m.code ?? "", label: m.label ?? "" }))} />} />
                </Field>
              </div>
            )}
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="Transporter" error={errors.transporterName?.message} optional>
                <Input autoComplete="off" {...form.register("transporterName")} data-testid="ew-transporter" />
              </Field>
              <Field label="Transporter GSTIN" error={errors.transporterGstin?.message} hint={road ? "Needed if there is no vehicle number" : undefined} optional>
                <Input autoComplete="off" {...form.register("transporterGstin")} data-testid="ew-tgstin" />
              </Field>
            </div>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label={road ? "Transport document (LR) number" : "Transport document number"} error={errors.transDocNo?.message} optional={road} required={!road}>
                <Input autoComplete="off" {...form.register("transDocNo")} data-testid="ew-docno" />
              </Field>
              <Field label="Document date" error={errors.transDocDate?.message} optional={road} required={!road}>
                <Controller control={form.control} name="transDocDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={invoiceDate} max={today} placeholder="Pick a date" />} />
              </Field>
            </div>
          </>
        )}
        {action.kind === "generated" && (
          <>
            <Field label="E-way bill number" error={errors.ewbNo?.message} hint="12 or 14 digits, from the portal" required>
              <Input inputMode="numeric" autoComplete="off" autoFocus {...form.register("ewbNo")} data-testid="ew-number" />
            </Field>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="Generated on" error={errors.generatedOn?.message} required>
                <Controller control={form.control} name="generatedOn" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={invoiceDate} max={today} placeholder="Pick a date" />} />
              </Field>
              <Field label="Valid until" error={errors.validUntil?.message} required>
                <Controller control={form.control} name="validUntil" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={form.watch("generatedOn") || undefined} placeholder="Pick a date" />} />
              </Field>
            </div>
          </>
        )}
        {action.kind === "cancel" && (
          <Field label="Reason" error={errors.reason?.message} hint={`${form.watch("reason").length} / ${reasonMax}`} required>
            <Textarea rows={3} autoFocus maxLength={reasonMax + 50} {...form.register("reason")} data-testid="ew-reason" />
          </Field>
        )}
      </form>
    </DialogContent>
  );
}
