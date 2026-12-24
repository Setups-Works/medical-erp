"use client";

import Link from "next/link";
import { useState } from "react";
import { Badge, Button, Callout, DatePicker, Dialog, DialogContent, Field, Input, Pagination, ReportPage, Select, formatDateLong } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { PRESCRIPTION_PAGE_SIZE, usePrescriptionOptions, usePrescriptions, usePrescriptionPolicy, useSetPrescriptionLegalHold } from "../queries";

const VIEW = "compliance.prescription.view";
const MANAGE = "compliance.prescription.manage";
const HOLD = "compliance.prescription.legalhold";
const PURPOSE_LABELS: Record<string, string> = { DISPENSING: "Dispensing", CUSTOMER_REQUEST: "Customer request", LEGAL_INSPECTION: "Legal inspection", PHARMACY_AUDIT: "Pharmacy audit", OTHER: "Other" };
const dateText = (value?: string | null) => value ? formatDateLong(value) : "Not recorded";

export function PrescriptionListScreen() {
  const permissions = usePermissions();
  const options = usePrescriptionOptions();
  const [purpose, setPurpose] = useState("");
  const [q, setQ] = useState("");
  const [schedule, setSchedule] = useState("");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [showHold, setShowHold] = useState(false);
  const list = usePrescriptions({ purpose, q: q.trim() || undefined, schedule: schedule || undefined, from: from || undefined, to: to || undefined }, page);
  const shortSearch = q.trim().length === 1;
  const policy = usePrescriptionPolicy();
  const setHold = useSetPrescriptionLegalHold();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(VIEW);
  const header = { eyebrow: "Compliance", title: "Prescription records", description: "Search and manage encrypted prescription records. Patient details are hidden from the list." };
  if (denied) return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see prescription records. Ask the business owner if you need it.</Callout></ReportPage>;

  return <ReportPage {...header}>
    {list.data?.legalHold && <Callout tone="warning">Legal hold is active for this tenant. Records must be preserved.</Callout>}
    <div className="flex flex-col gap-3 rounded-panel border border-line bg-raised p-4">
      <div className="flex flex-col gap-3 lg:flex-row lg:items-end">
        <Field label="Access purpose" required hint="Each list read is recorded in the access log.">
          <Select value={purpose || "CHOOSE_PURPOSE"} onValueChange={(v) => { setPurpose(v === "CHOOSE_PURPOSE" ? "" : v); setPage(0); }} options={[{ value: "CHOOSE_PURPOSE", label: "Choose a purpose" }, ...(options.data?.accessPurposes ?? []).map((v) => ({ value: v, label: PURPOSE_LABELS[v] ?? v }))]} />
        </Field>
        <Field label="Search" hint="Search prescription number, invoice number or patient short name; at least 2 characters.">
          <Input value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} placeholder="Search records" aria-label="Search prescription records" />
        </Field>
        <Field label="Schedule">
          <Select value={schedule} onValueChange={(v) => { setSchedule(v === "ALL" ? "" : v); setPage(0); }} options={[{ value: "ALL", label: "All schedules" }, ...(options.data?.schedules ?? []).flatMap((s) => s.code && s.label ? [{ value: s.code, label: s.label }] : [])]} />
        </Field>
        {permissions.has(MANAGE) && <Link className="inline-flex h-9 shrink-0 items-center justify-center rounded-ctl bg-ink px-3 text-[13px] font-medium text-paper hover:opacity-90" href="/compliance/prescriptions/new/">Capture prescription</Link>}
      </div>
      {(q.trim().length === 1 || (from && to && from > to)) && <p className="text-[12.5px] text-ink-3">{q.trim().length === 1 ? "Type at least 2 characters to search." : "The start date must be before the end date."}</p>}
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Prescription date from"><DatePicker value={from} max={to || undefined} onChange={(v) => { setFrom(v); setPage(0); }} placeholder="Any date" /></Field>
        <Field label="Prescription date to"><DatePicker value={to} min={from || undefined} onChange={(v) => { setTo(v); setPage(0); }} placeholder="Any date" /></Field>
      </div>
    </div>
    {permissions.has(HOLD) && <section className="flex flex-col gap-2 rounded-panel border border-line p-4 sm:flex-row sm:items-center sm:justify-between">
      <div><h2 className="text-[14px] font-medium text-ink">Tenant legal hold</h2><p className="text-[12.5px] text-ink-3">When active, preserve vault records. Automatic deletion is not enabled.</p></div>
      <Button variant={policy.data?.legalHold ? "destructive" : "outline"} disabled={!policy.data || setHold.isPending} onClick={() => { setShowHold(true); }}>
        {policy.data?.legalHold ? "Legal hold active" : "Enable legal hold"}
      </Button>
      <Dialog open={showHold} onOpenChange={(open) => !setHold.isPending && setShowHold(open)}>
        <DialogContent title={policy.data?.legalHold ? "Clear legal hold?" : "Enable legal hold?"} description="This change is audited for the tenant. The confirmed retention rule is still pending." footer={<><Button variant="outline" onClick={() => setShowHold(false)} disabled={setHold.isPending}>Cancel</Button><Button loading={setHold.isPending} onClick={async () => { try { await setHold.mutateAsync(!policy.data?.legalHold); setShowHold(false); } catch { /* The dialog shows the friendly API error below. */ } }}>{policy.data?.legalHold ? "Clear hold" : "Enable hold"}</Button></>}>
          {setHold.isError && <Callout tone="critical">{problemMessage(setHold.error, "Couldn't update the legal hold.")}</Callout>}
        </DialogContent>
      </Dialog>
    </section>}
    {list.isError && <Callout tone="critical" action={<Button size="sm" variant="outline" onClick={() => void list.refetch()}>Try again</Button>}>{problemMessage(list.error, "Couldn't load prescription records.")}</Callout>}
    <div className="overflow-hidden rounded-panel border border-line">
      <div className="grid grid-cols-[minmax(0,1.5fr)_minmax(90px,.8fr)_minmax(95px,.8fr)_minmax(95px,.8fr)_80px] gap-3 border-b border-line bg-side px-4 py-3 text-[11px] font-medium uppercase tracking-wide text-ink-3 max-sm:hidden"><span>Prescription</span><span>Schedule</span><span>Rx date</span><span>Retention</span><span>Files</span></div>
      {list.isPending && purpose && !shortSearch && <p className="p-5 text-[13px] text-ink-3">Loading prescription records…</p>}
      {(!purpose || shortSearch || (!list.isPending && (list.data?.items?.length ?? 0) === 0)) && <div className="p-8 text-center"><h2 className="text-[15px] font-medium">{!purpose ? "Choose an access purpose to view records." : shortSearch ? "Type at least 2 characters to search records." : "No prescription records found."}</h2><p className="mt-1 text-[13px] text-ink-3">Patient details are never displayed in this list.</p></div>}
      {(list.data?.items ?? []).map((row, index) => <Link key={row.id ?? index} href={`/compliance/prescriptions/detail/?id=${encodeURIComponent(row.id ?? "")}`} className="grid grid-cols-1 gap-2 border-b border-line px-4 py-3 last:border-b-0 hover:bg-hover sm:grid-cols-[minmax(0,1.5fr)_minmax(90px,.8fr)_minmax(95px,.8fr)_minmax(95px,.8fr)_80px] sm:items-center">
        <span className="min-w-0"><span className="block truncate text-[13.5px] font-medium text-ink">{row.rxNumber || "Prescription number not recorded"}</span><span className="block truncate font-mono text-[11.5px] text-ink-3">{row.invoiceNumber ? `Invoice ${row.invoiceNumber}` : row.id}</span></span>
        <span className="text-[13px] text-ink-2">{row.schedule}</span><span className="text-[13px] text-ink-2">{dateText(row.rxDate)}</span>
        <span className="text-[13px] text-ink-2">{row.retentionYears == null ? <Badge tint="amber">Not configured</Badge> : `${row.retentionYears} years`}</span>
        <span className="text-[13px] text-ink-2">{row.attachments}</span>
      </Link>)}
    </div>
    <Pagination page={page} size={PRESCRIPTION_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="prescriptions" />
      {list.data?.items?.length === 0 && permissions.has(MANAGE) && <Link className="text-[13px] font-medium text-data underline" href="/compliance/prescriptions/new/">Capture a prescription</Link>}
  </ReportPage>;
}
