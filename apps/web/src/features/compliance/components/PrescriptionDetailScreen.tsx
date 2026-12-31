"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { Badge, Button, Callout, Field, Input, ReportPage, Select, formatDateLong, formatFileSize } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { downloadPrescriptionAttachment, usePrescription, usePrescriptionOptions, useUploadPrescriptionAttachment } from "../queries";
import { prescriptionBranchName } from "../utils";

const READ = "compliance.prescription.read";
const MANAGE_ATTACHMENTS = "compliance.prescription.attach";
const PURPOSE_LABELS: Record<string, string> = { DISPENSING: "Dispensing", CUSTOMER_REQUEST: "Customer request", LEGAL_INSPECTION: "Legal inspection", PHARMACY_AUDIT: "Pharmacy audit", OTHER: "Other" };
const dateText = (value?: string | null) => value ? formatDateLong(value) : "Not recorded";

export function PrescriptionDetailScreen({ attachmentsOnly = false }: { attachmentsOnly?: boolean }) {
  const router = useRouter();
  const search = useSearchParams();
  const id = search.get("id") ?? "";
  const permissions = usePermissions();
  const options = usePrescriptionOptions();
  const [purpose, setPurpose] = useState(search.get("purpose") ?? "");
  const [file, setFile] = useState<File | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const detail = usePrescription(id, purpose);
  const upload = useUploadPrescriptionAttachment();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(READ);
  const header = attachmentsOnly
    ? { eyebrow: "Compliance / Prescriptions", title: "Prescription attachments", description: "Manage encrypted prescription files. Choose and record a purpose before opening this record." }
    : { eyebrow: "Compliance / Prescriptions", title: "Prescription details", description: "Restricted patient data. Choose and record a purpose before opening this record." };
  if (denied) return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to read prescription details.</Callout></ReportPage>;
  if (!id) return <ReportPage {...header}><Callout tone="warning">Choose a prescription record from the list to view its details.</Callout><Link className="mt-3 inline-flex text-[13px] font-medium text-data underline" href="/compliance/prescriptions/">Return to prescription records</Link></ReportPage>;

  const choosePurpose = (value: string) => {
    setPurpose(value);
    const params = new URLSearchParams({ id });
    if (value) params.set("purpose", value);
    router.replace(`/compliance/prescriptions/${attachmentsOnly ? "files" : "detail"}/?${params.toString()}`);
  };
  const uploadFile = async () => {
    if (!file) return;
    setActionError(null);
    try { await upload.mutateAsync({ id, file }); setFile(null); const input = document.getElementById("rx-attachment") as HTMLInputElement | null; if (input) input.value = ""; }
    catch (e) { setActionError(problemMessage(e, "Couldn't upload this attachment.")); }
  };
  const download = async (attachmentId: string) => {
    setActionError(null);
    try { const file = await downloadPrescriptionAttachment(id, attachmentId, purpose); const url = URL.createObjectURL(file.blob); const a = document.createElement("a"); a.href = url; a.download = file.filename; a.click(); window.setTimeout(() => URL.revokeObjectURL(url), 1000); }
    catch (e) { setActionError(problemMessage(e, "Couldn't download this attachment.")); }
  };

  return <ReportPage {...header}>
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-3 rounded-panel border border-line bg-raised p-4 sm:flex-row sm:items-end sm:justify-between">
        <Field label="Recorded access purpose" required hint="The API records each detail read and attachment download.">
          <Select value={purpose || "CHOOSE_PURPOSE"} onValueChange={(v) => choosePurpose(v === "CHOOSE_PURPOSE" ? "" : v)} options={[{ value: "CHOOSE_PURPOSE", label: "Choose a purpose" }, ...(options.data?.accessPurposes ?? []).map((v) => ({ value: v, label: PURPOSE_LABELS[v] ?? v }))]} />
        </Field>
        <div className="flex flex-wrap gap-4">
          {attachmentsOnly && <Link className="text-[13px] font-medium text-data underline" href={`/compliance/prescriptions/detail/?id=${encodeURIComponent(id)}${purpose ? `&purpose=${encodeURIComponent(purpose)}` : ""}`}>Prescription details</Link>}
          {!attachmentsOnly && detail.data && <Link className="text-[13px] font-medium text-data underline" href={`/compliance/prescriptions/files/?id=${encodeURIComponent(id)}${purpose ? `&purpose=${encodeURIComponent(purpose)}` : ""}`}>Manage attachments</Link>}
          <Link className="text-[13px] font-medium text-data underline" href="/compliance/prescriptions/">Back to list</Link>
        </div>
      </div>
      {options.isError && <Callout tone="critical" action={<Button size="sm" variant="outline" onClick={() => void options.refetch()}>Try again</Button>}>{problemMessage(options.error, "Couldn't load prescription access options.")}</Callout>}
      {detail.isError && <Callout tone="critical" action={<Button size="sm" variant="outline" onClick={() => void detail.refetch()}>Try again</Button>}>{problemMessage(detail.error, "Couldn't load this prescription.")}</Callout>}
      {detail.isPending && purpose && <p className="p-4 text-[13px] text-ink-3">Loading restricted record…</p>}
      {detail.data && <>
        {!attachmentsOnly && <section className="grid gap-3 rounded-panel border border-line bg-raised p-4 sm:grid-cols-2 lg:grid-cols-3">
          <Fact label="Patient name" value={detail.data.patientName ?? "Unavailable"} restricted />
          <Fact label="Patient address" value={detail.data.patientAddress || "Not recorded"} restricted />
          <Fact label="Prescription number" value={detail.data.rxNumber || "Not recorded"} />
          <Fact label="Drug schedule" value={detail.data.schedule ?? "Not recorded"} />
          <Fact label="Prescription date" value={dateText(detail.data.rxDate)} />
          <Fact label="Prescriber" value={detail.data.doctorName || "Not recorded"} />
          <Fact label="Branch" value={prescriptionBranchName(detail.data.branchId, options.data?.branches)} />
          <Fact label="Invoice reference" value={detail.data.invoiceNumber || "Not linked"} />
          <Fact label="Retention setting" value={detail.data.retentionYears == null ? "Not configured" : `${detail.data.retentionYears} years`} />
          <Fact label="Retention source" value={detail.data.retentionSource || "Tenant schedule configuration"} />
          <Fact label="Retention start date" value={detail.data.retentionStartDate ? dateText(detail.data.retentionStartDate) : "Undetermined — rule pending"} />
          {detail.data.retentionYears == null && <p className="sm:col-span-2 lg:col-span-3"><Badge tint="amber">Retention rule needs configuration</Badge></p>}
        </section>}
        {!attachmentsOnly && <section aria-label="Drugs supplied" className="flex flex-col gap-2 rounded-panel border border-line bg-raised p-4">
          <h2 className="text-[14px] font-medium text-ink">Drugs supplied</h2>
          {(detail.data.lines ?? []).length === 0 ? <p className="text-[13px] text-ink-3">No drugs recorded on this prescription.</p> : <div className="overflow-x-auto"><table className="w-full text-left text-[13px]"><thead className="text-[12px] text-ink-3"><tr><th className="py-1 pr-3 font-medium">#</th><th className="py-1 pr-3 font-medium">Drug</th><th className="py-1 pr-3 font-medium">Quantity</th><th className="py-1 pr-3 font-medium">Manufacturer</th><th className="py-1 pr-3 font-medium">Batch</th><th className="py-1 font-medium">Expiry</th></tr></thead><tbody>{(detail.data.lines ?? []).map((l) => <tr key={l.lineNo} data-testid="rx-detail-line" className="border-t border-line"><td className="py-1 pr-3 tabular-nums">{l.lineNo}</td><td className="py-1 pr-3">{l.drugName}</td><td className="py-1 pr-3 tabular-nums">{l.quantity}</td><td className="py-1 pr-3">{l.manufacturer}</td><td className="py-1 pr-3">{l.batchNo}</td><td className="py-1">{dateText(l.expiryDate)}</td></tr>)}</tbody></table></div>}
        </section>}
        {attachmentsOnly && <section aria-label="Prescription retention" className="grid gap-3 rounded-panel border border-line bg-raised p-4 sm:grid-cols-3">
          <Fact label="Retention setting" value={detail.data.retentionYears == null ? "Not configured" : `${detail.data.retentionYears} years`} />
          <Fact label="Retention source" value={detail.data.retentionSource || "Tenant schedule configuration"} />
          <Fact label="Retention start date" value={detail.data.retentionStartDate ? dateText(detail.data.retentionStartDate) : "Undetermined — rule pending"} />
          {detail.data.retentionYears == null && <p className="sm:col-span-3"><Badge tint="amber">Retention rule needs configuration</Badge></p>}
        </section>}
        <section className="flex flex-col gap-3 rounded-panel border border-line bg-raised p-4">
          <div><h2 className="text-[15px] font-semibold text-ink">Prescription attachments</h2><p className="text-[12.5px] text-ink-3">Encrypted at rest. Upload PDF, JPEG or PNG within the server configured size limit.</p></div>
          {actionError && <Callout tone="critical">{actionError}</Callout>}
          {permissions.has(MANAGE_ATTACHMENTS) && <div className="flex flex-col gap-2 sm:flex-row sm:items-end"><Field label="Add file" hint={file ? `${file.name} · ${formatFileSize(file.size)}` : "Select a PDF, JPEG or PNG."}><Input id="rx-attachment" type="file" accept="application/pdf,image/jpeg,image/png" onChange={(e) => setFile(e.target.files?.[0] ?? null)} /></Field><Button disabled={!file} loading={upload.isPending} onClick={() => void uploadFile()}>Upload encrypted file</Button></div>}
          {(detail.data.attachments ?? []).length === 0 ? <p className="rounded-panel border border-dashed border-line-2 p-5 text-center text-[13px] text-ink-3">No attachments on this record.</p> : <ul className="divide-y divide-line rounded-panel border border-line">{(detail.data.attachments ?? []).map((attachment, index) => <li key={attachment.id ?? index} className="flex flex-col gap-2 px-3 py-3 sm:flex-row sm:items-center sm:justify-between"><div className="min-w-0"><p className="truncate text-[13.5px] font-medium text-ink">{attachment.originalName ?? "Prescription attachment"}</p><p className="text-[12px] text-ink-3">{attachment.contentType} · {formatFileSize(attachment.sizeBytes)} · added {dateText(attachment.createdAt)}</p></div><Button variant="outline" size="sm" disabled={!purpose || !attachment.id} onClick={() => attachment.id && void download(attachment.id)}>Download with logged purpose</Button></li>)}</ul>}
        </section>
      </>}
    </div>
  </ReportPage>;
}

function Fact({ label, value, restricted = false }: { label: string; value: string; restricted?: boolean }) {
  return <div className="min-w-0"><p className="text-[11.5px] uppercase tracking-wide text-ink-3">{label}{restricted && <span className="ml-1">· access logged</span>}</p><p className="break-words text-[13.5px] text-ink">{value}</p></div>;
}
