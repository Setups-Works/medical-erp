"use client";

import { useState } from "react";
import { Badge, Button, Callout, Card, EmptyState, Field, Input, Pagination, Select, Skeleton, formatDate } from "@marunthagam/ui";
import { admissionForm, formErrors } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useAdmissions, useAdmit, useBillingBranches, usePayers } from "../queries";
import { AdmissionPanel } from "./AdmissionPanel";

const BLANK = { branchId: "", ipNo: "", name: "", age: "", mobile: "", ward: "", bed: "", doctorName: "", payerId: "", payerRef: "" };
const STATUSES = [{ value: "ADMITTED", label: "Admitted" }, { value: "DISCHARGED", label: "Discharged" }, { value: "CANCELLED", label: "Cancelled" }];

export function AdmissionsTab() {
  const [status, setStatus] = useState("ADMITTED");
  const [q, setQ] = useState("");
  const [page, setPage] = useState(0);
  const [chosen, setChosen] = useState("");
  const [adding, setAdding] = useState(false);
  const list = useAdmissions(status, q.trim(), page, true);
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-end gap-2">
        <Field label="IP number"><Input value={q} maxLength={40} onChange={(e) => { setQ(e.target.value); setPage(0); }} data-testid="admission-search" /></Field>
        <Field label="Show"><Select value={status} onValueChange={(v) => { setStatus(v); setPage(0); }} options={STATUSES} aria-label="Status" /></Field>
        {list.data?.canManage && <Button onClick={() => setAdding(!adding)} data-testid="admit-open">{adding ? "Hide form" : "Admit patient"}</Button>}
      </div>
      {adding && <AdmitForm onDone={(id) => { setAdding(false); setChosen(id); }} />}
      {chosen && <AdmissionPanel key={chosen} id={chosen} onClose={() => setChosen("")} />}
      {list.isError && <Callout tone="critical">{problemMessage(list.error, "Couldn’t load admissions.")}</Callout>}
      {list.isPending && <Skeleton className="h-32" />}
      {list.data && (list.data.items ?? []).length === 0 && <EmptyState title="No admissions here. Patients admitted here or sent by the hospital system appear in this list." />}
      <ul className="flex flex-col gap-2">
        {(list.data?.items ?? []).map((a) => (
          <li key={a.id}>
            <Card className="flex flex-wrap items-center justify-between gap-2 p-3 text-[13px] text-ink-2" data-testid={`admission-${a.ipNo}`}>
              <span><span className="font-medium text-ink">{a.ipNo}</span> · {a.patientName} · ward {a.ward} · {formatDate(a.admittedOn ?? "")}</span>
              <span className="flex items-center gap-2">{a.source === "HMIS" && <Badge>From hospital system</Badge>}<Badge>{a.status}</Badge><Button size="sm" variant="ghost" onClick={() => setChosen(a.id ?? "")} aria-label={`Open ${a.ipNo}`}>Open</Button></span>
            </Card>
          </li>
        ))}
      </ul>
      {(list.data?.totalPages ?? 0) > 1 && <Pagination page={page} size={list.data?.size ?? 25} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 1} onPageChange={setPage} />}
    </div>
  );
}

function AdmitForm({ onDone }: { onDone: (id: string) => void }) {
  const admit = useAdmit();
  const branches = useBillingBranches();
  const payers = usePayers(true);
  const [v, setV] = useState(BLANK);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const set = (key: keyof typeof BLANK) => (value: string) => setV((old) => ({ ...old, [key]: value }));
  const text = (key: keyof typeof BLANK, label: string, max: number) => (
    <Field label={label} error={errors[key]}><Input value={v[key]} maxLength={max} onChange={(e) => set(key)(e.target.value)} data-testid={`admit-${key}`} /></Field>
  );
  const branchOptions = (branches.data?.branches ?? []).map((b) => ({ value: b.code ?? "", label: b.label ?? "" }));
  const branchId = v.branchId || (branchOptions.length === 1 ? (branchOptions[0]?.value ?? "") : "");
  const submit = () => {
    const found = formErrors(admissionForm.safeParse({ ...v, branchId }));
    setErrors(found);
    setError(null);
    if (Object.keys(found).length > 0) return;
    admit.mutate({ branchId, ipNo: v.ipNo.trim(), patient: { name: v.name.trim(), age: v.age ? Number(v.age) : undefined, mobile: v.mobile.trim() || undefined }, ward: v.ward.trim(), bed: v.bed.trim() || undefined,
      doctorName: v.doctorName.trim() || undefined, payerId: v.payerId || undefined, payerRef: v.payerRef.trim() || undefined },
      { onSuccess: (a) => onDone(a.id ?? ""), onError: (e) => setError(problemMessage(e, "Couldn’t admit. Try again.")) });
  };
  return (
    <Card className="grid gap-3 p-4 sm:grid-cols-2" data-testid="admit-form">
      {error && <div className="sm:col-span-2"><Callout tone="critical">{error}</Callout></div>}
      <Field label="Branch" error={errors.branchId}><Select value={branchId || undefined} onValueChange={set("branchId")} options={branchOptions} placeholder="Choose" aria-label="Branch" /></Field>
      {text("ipNo", "IP number", 40)}
      {text("name", "Patient name", 120)}
      {text("age", "Age", 3)}
      {text("mobile", "Mobile", 18)}
      {text("ward", "Ward", 60)}
      {text("bed", "Bed", 20)}
      {text("doctorName", "Doctor", 120)}
      <Field label="Payer (insurer, TPA or company)"><Select value={v.payerId || undefined} onValueChange={set("payerId")} options={(payers.data?.items ?? []).filter((p) => p.active).map((p) => ({ value: p.id ?? "", label: `${p.name} (patient pays ${p.copayPct}%)` }))} placeholder="Patient pays" aria-label="Payer" /></Field>
      {text("payerRef", "Policy or member number", 60)}
      <div className="sm:col-span-2"><Button loading={admit.isPending} onClick={submit} data-testid="admit-save">Admit</Button></div>
    </Card>
  );
}
