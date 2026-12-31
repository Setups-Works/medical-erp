"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import { Button, Callout, DatePicker, Field, Input, ReportPage, Select } from "@marunthagam/ui";
import { prescriptionCapture, type PrescriptionCapture } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { useSalesInvoices } from "@/features/sales/queries";
import { problemMessage } from "@/lib/problem";
import { useCreatePrescription, useDoctors, usePrescriptionOptions, useUploadPrescriptionAttachment } from "../queries";

const MANAGE = "compliance.prescription.manage";
const DOCTOR_VIEW = "compliance.doctor.view";
const INVOICE_VIEW = "sales.invoice.view";

export function PrescriptionCaptureScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const options = usePrescriptionOptions();
  const create = useCreatePrescription();
  const upload = useUploadPrescriptionAttachment();
  const [attachment, setAttachment] = useState<File | null>(null);
  const [savedId, setSavedId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [invoiceSearch, setInvoiceSearch] = useState("");
  const form = useForm<PrescriptionCapture>({
    resolver: zodResolver(prescriptionCapture),
    defaultValues: { branchId: "", invoiceId: "", invoiceNumber: "", schedule: "", rxNumber: "", rxDate: "", patientName: "", doctorId: "", patientAddress: "", lines: [] },
  });
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const branchId = form.watch("branchId");
  const canPickDoctor = permissions.has(DOCTOR_VIEW);
  const canPickInvoice = permissions.has(INVOICE_VIEW);
  const doctors = useDoctors({ active: true }, 0, canPickDoctor);
  const search = invoiceSearch.trim();
  const invoices = useSalesInvoices({ branchId: branchId || undefined, q: search.length >= 2 ? search : undefined }, 0, canPickInvoice && Boolean(branchId));
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(MANAGE);
  const retryUpload = async () => {
    if (!savedId || !attachment) return;
    setError(null);
    try {
      await upload.mutateAsync({ id: savedId, file: attachment });
      router.replace(`/compliance/prescriptions/detail/?id=${encodeURIComponent(savedId)}`);
    } catch (e) {
      setError(problemMessage(e, "The prescription was saved, but its file couldn't be uploaded. Retry the upload."));
    }
  };
  const submit = form.handleSubmit(async (value) => {
    setError(null);
    let createdId: string | null = null;
    try {
      const row = await create.mutateAsync({
        ...value,
        invoiceId: value.invoiceId || undefined,
        invoiceNumber: undefined,
        doctorId: value.doctorId || undefined,
        rxNumber: value.rxNumber?.trim() || undefined,
        rxDate: value.rxDate || undefined,
        patientAddress: value.patientAddress?.trim() || undefined,
        lines: value.lines,
      });
      const id = row.id ?? "";
      createdId = id;
      setSavedId(id);
      if (attachment && id) await upload.mutateAsync({ id, file: attachment });
      router.replace(`/compliance/prescriptions/detail/?id=${encodeURIComponent(id)}`);
    } catch (e) {
      setError(createdId
        ? problemMessage(e, "The prescription was saved, but its file couldn't be uploaded. Retry the upload.")
        : problemMessage(e, "Couldn't save this prescription."));
    }
  });
  const { errors } = form.formState;
  const header = { eyebrow: "Compliance / Prescriptions", title: "Capture prescription", description: "Patient details are encrypted before they are stored. A purpose is required each time restricted data is read." };
  if (denied) return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to capture prescription records.</Callout></ReportPage>;

  return <ReportPage {...header}>
    <form onSubmit={submit} noValidate className="mx-auto flex w-full max-w-3xl flex-col gap-4 rounded-panel border border-line bg-raised p-4 sm:p-6">
      {error && <Callout tone="critical">{error}</Callout>}
      <Callout tone="warning">The retention period follows the configured drug-schedule policy. This form records the prescription; it does not delete records.</Callout>
      <Field label="Branch" required error={errors.branchId?.message}>
        <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value || "CHOOSE_BRANCH"} onValueChange={(v) => field.onChange(v === "CHOOSE_BRANCH" ? "" : v)} options={[{ value: "CHOOSE_BRANCH", label: "Choose a branch" }, ...(options.data?.branches ?? []).flatMap((b) => b.id && b.name ? [{ value: b.id, label: b.name }] : [])]} />} />
      </Field>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Drug schedule" required error={errors.schedule?.message}>
          <Controller control={form.control} name="schedule" render={({ field }) => <Select value={field.value || "CHOOSE_SCHEDULE"} onValueChange={(v) => field.onChange(v === "CHOOSE_SCHEDULE" ? "" : v)} options={[{ value: "CHOOSE_SCHEDULE", label: "Choose a schedule" }, ...(options.data?.schedules ?? []).flatMap((s) => s.code && s.label ? [{ value: s.code, label: s.label }] : [])]} />} />
        </Field>
        <Field label="Prescription date" error={errors.rxDate?.message}>
          <Controller control={form.control} name="rxDate" render={({ field }) => <DatePicker value={field.value || ""} onChange={field.onChange} placeholder="Not recorded" />} />
        </Field>
      </div>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Prescription number" error={errors.rxNumber?.message} optional><Input maxLength={80} autoComplete="off" {...form.register("rxNumber")} /></Field>
        <Field label="Patient name" error={errors.patientName?.message} required hint="Stored encrypted; not shown in search results."><Input maxLength={120} autoComplete="off" {...form.register("patientName")} /></Field>
      </div>
      <Field label="Patient address" optional error={errors.patientAddress?.message} hint="Part of the register entry. Stored encrypted, like the name.">
        <Input maxLength={300} autoComplete="off" data-testid="rx-patient-address" {...form.register("patientAddress")} />
      </Field>
      <section className="flex flex-col gap-3 rounded-panel border border-line p-4" aria-label="Drugs supplied">
        <div className="flex items-start justify-between gap-3">
          <div><h2 className="text-[14px] font-medium">Drugs supplied</h2><p className="text-[12.5px] text-ink-3">The register lists each drug with its quantity, manufacturer, batch and expiry date. Add a line for each drug on this prescription. Saved lines can&rsquo;t be edited.</p></div>
          <Button type="button" variant="outline" size="sm" data-testid="rx-add-line" disabled={lines.fields.length >= 50} onClick={() => lines.append({ drugName: "", quantity: "", manufacturer: "", batchNo: "", expiryDate: "" })}>Add drug</Button>
        </div>
        {lines.fields.map((field, index) => {
          const e = errors.lines?.[index];
          return <div key={field.id} data-testid="rx-line" className="grid gap-3 rounded-panel border border-line p-3 sm:grid-cols-6">
            <Field className="sm:col-span-3" label="Drug" required error={e?.drugName?.message}><Input maxLength={200} autoComplete="off" aria-label={`Drug ${index + 1}`} {...form.register(`lines.${index}.drugName`)} /></Field>
            <Field className="sm:col-span-3" label="Manufacturer" required error={e?.manufacturer?.message}><Input maxLength={200} autoComplete="off" aria-label={`Manufacturer ${index + 1}`} {...form.register(`lines.${index}.manufacturer`)} /></Field>
            <Field className="sm:col-span-2" label="Quantity" required error={e?.quantity?.message}><Input inputMode="decimal" autoComplete="off" aria-label={`Quantity ${index + 1}`} {...form.register(`lines.${index}.quantity`)} /></Field>
            <Field className="sm:col-span-2" label="Batch number" required error={e?.batchNo?.message}><Input maxLength={60} autoComplete="off" aria-label={`Batch number ${index + 1}`} {...form.register(`lines.${index}.batchNo`)} /></Field>
            <Field className="sm:col-span-2" label="Expiry date" required error={e?.expiryDate?.message}>
              <Controller control={form.control} name={`lines.${index}.expiryDate`} render={({ field: f }) => <DatePicker value={f.value || ""} onChange={f.onChange} placeholder="Choose a date" />} />
            </Field>
            <div className="sm:col-span-6"><Button type="button" variant="ghost" size="sm" onClick={() => lines.remove(index)}>Remove drug {index + 1}</Button></div>
          </div>;
        })}
      </section>
      <Field label="Prescription image or PDF" optional hint="Attach a scan or photo. PDF, JPEG, and PNG files are supported; upload limits are enforced by the server.">
        <Input type="file" accept="application/pdf,image/jpeg,image/png" onChange={(event) => setAttachment(event.currentTarget.files?.[0] ?? null)} />
      </Field>
      {canPickDoctor && <Field label="Prescriber" optional error={errors.doctorId?.message} hint={doctors.isError ? "Couldn't load your doctor list." : "From your doctor list. The name is kept on this record."}>
        <Controller control={form.control} name="doctorId" render={({ field }) => <Select value={field.value || "NO_DOCTOR"} onValueChange={(v) => field.onChange(v === "NO_DOCTOR" ? "" : v)} options={[{ value: "NO_DOCTOR", label: "Not recorded" }, ...(doctors.data?.items ?? []).flatMap((d) => d.id && d.name ? [{ value: d.id, label: d.name }] : [])]} />} />
      </Field>}
      {canPickInvoice && <section className="flex flex-col gap-3 rounded-panel border border-line p-4">
        <div><h2 className="text-[14px] font-medium">Sale invoice link</h2><p className="text-[12.5px] text-ink-3">Choose the invoice this prescription supported. Only invoices of the branch above are listed; the number is copied from the invoice.</p></div>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Find invoice" optional hint="Type 2 or more characters of the number or customer."><Input autoComplete="off" disabled={!branchId} value={invoiceSearch} onChange={(e) => setInvoiceSearch(e.target.value)} /></Field>
          <Field label="Invoice" optional error={errors.invoiceId?.message} hint={invoices.isError ? "Couldn't load invoices." : !branchId ? "Choose a branch first." : undefined}>
            <Controller control={form.control} name="invoiceId" render={({ field }) => <Select value={field.value || "NO_INVOICE"} onValueChange={(v) => field.onChange(v === "NO_INVOICE" ? "" : v)} options={[{ value: "NO_INVOICE", label: "Not linked" }, ...(invoices.data?.items ?? []).flatMap((i) => i.id && i.docNo ? [{ value: i.id, label: i.docNo }] : [])]} />} />
          </Field>
        </div>
      </section>}
      {savedId && error && attachment && <Button type="button" variant="outline" loading={upload.isPending} onClick={retryUpload}>Retry file upload</Button>}
      <div className="flex flex-col-reverse justify-end gap-2 sm:flex-row">
        <Link className="inline-flex h-9 items-center justify-center rounded-ctl px-3 text-[13px] text-ink shadow-[inset_0_0_0_1px_var(--line-2)] hover:bg-hover" href="/compliance/prescriptions/">Cancel</Link>
        {!savedId && <Button type="submit" loading={form.formState.isSubmitting}>Save encrypted record</Button>}
        {savedId && <Button type="button" variant="outline" onClick={() => router.replace(`/compliance/prescriptions/detail/?id=${encodeURIComponent(savedId)}`)}>Continue to prescription</Button>}
      </div>
    </form>
  </ReportPage>;
}
