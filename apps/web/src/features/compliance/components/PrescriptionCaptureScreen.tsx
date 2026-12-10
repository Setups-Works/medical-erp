"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { Controller, useForm } from "react-hook-form";
import { Button, Callout, DatePicker, Field, Input, ReportPage, Select } from "@meno/ui";
import { prescriptionCapture, type PrescriptionCapture } from "@meno/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCreatePrescription, usePrescriptionOptions, useUploadPrescriptionAttachment } from "../queries";

const MANAGE = "compliance.prescription.manage";

export function PrescriptionCaptureScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const options = usePrescriptionOptions();
  const create = useCreatePrescription();
  const upload = useUploadPrescriptionAttachment();
  const [attachment, setAttachment] = useState<File | null>(null);
  const [savedId, setSavedId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const form = useForm<PrescriptionCapture>({
    resolver: zodResolver(prescriptionCapture),
    defaultValues: { branchId: "", invoiceId: "", invoiceNumber: "", schedule: "", rxNumber: "", rxDate: "", patientName: "" },
  });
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
        invoiceNumber: value.invoiceNumber?.trim() || undefined,
        rxNumber: value.rxNumber?.trim() || undefined,
        rxDate: value.rxDate || undefined,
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
      <Callout tone="warning">Retention requirements are pending pharmacist and compliance sign-off. The schedule rule is read from tenant configuration; this page does not automatically delete records.</Callout>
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
      <Field label="Prescription image or PDF" optional hint="Attach a scan or photo. PDF, JPEG, and PNG files are supported; upload limits are enforced by the server.">
        <Input type="file" accept="application/pdf,image/jpeg,image/png" onChange={(event) => setAttachment(event.currentTarget.files?.[0] ?? null)} />
      </Field>
      <section className="flex flex-col gap-3 rounded-panel border border-line p-4">
        <div><h2 className="text-[14px] font-medium">Sale invoice link</h2><p className="text-[12.5px] text-ink-3">The sales API is not available yet. Enter the invoice reference if you have it; the number is kept as a snapshot.</p></div>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Invoice UUID" error={errors.invoiceId?.message} optional><Input autoComplete="off" placeholder="xxxxxxxx-xxxx-…" {...form.register("invoiceId")} /></Field>
          <Field label="Invoice number" error={errors.invoiceNumber?.message} optional><Input maxLength={40} autoComplete="off" {...form.register("invoiceNumber")} /></Field>
        </div>
      </section>
      {savedId && error && attachment && <Button type="button" variant="outline" loading={upload.isPending} onClick={retryUpload}>Retry file upload</Button>}
      <div className="flex flex-col-reverse justify-end gap-2 sm:flex-row">
        <Link className="inline-flex h-9 items-center justify-center rounded-ctl px-3 text-[13px] text-ink shadow-[inset_0_0_0_1px_var(--line-2)] hover:bg-hover" href="/compliance/prescriptions">Cancel</Link>
        {!savedId && <Button type="submit" loading={form.formState.isSubmitting}>Save encrypted record</Button>}
        {savedId && <Button type="button" variant="outline" onClick={() => router.replace(`/compliance/prescriptions/detail/?id=${encodeURIComponent(savedId)}`)}>Continue to prescription</Button>}
      </div>
    </form>
  </ReportPage>;
}
