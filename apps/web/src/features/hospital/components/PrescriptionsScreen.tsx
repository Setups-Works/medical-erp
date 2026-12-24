"use client";

import Link from "next/link";
import { useState } from "react";
import { toast } from "sonner";
import type { Eprescription } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, EmptyState, Field, Input, PageHeader, Pagination, Select, Skeleton, formatDate } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useBillingBranches, useDispense, usePrescriptions, useRejectPrescription } from "../queries";

const STATUSES = [{ value: "NEW", label: "Waiting" }, { value: "DISPENSED", label: "Dispensed" }, { value: "REJECTED", label: "Turned down" }];

/** /admin/integrations/prescriptions (INT-07, INT-08): prescriptions sent by clinic software and ABDM integrators, billed at the counter as usual. */
export function PrescriptionsScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("hospital.rx.view");
  const [status, setStatus] = useState("NEW");
  const [page, setPage] = useState(0);
  const list = usePrescriptions(status, page, canView);
  const header = <PageHeader eyebrow="Integrations" title="Received prescriptions" description="Sent by clinic software, a hospital system or your ABDM integrator." />;
  if (!permissions.isPending && !canView) return <div className="flex flex-col gap-4">{header}<Callout tone="warning">You don’t have access to received prescriptions.</Callout></div>;
  return (
    <div className="flex max-w-3xl flex-col gap-3">
      {header}
      <Callout tone="info">Check every prescription as you would a paper one before you bill it. To connect a program, give it an API key on <Link className="underline" href="/admin/api-keys/">API keys</Link>.</Callout>
      <div className="max-w-52"><Field label="Show"><Select value={status} onValueChange={(v) => { setStatus(v); setPage(0); }} options={STATUSES} aria-label="Status" /></Field></div>
      {list.isError && <Callout tone="critical">{problemMessage(list.error, "Couldn’t load prescriptions.")}</Callout>}
      {canView && list.isPending && <Skeleton className="h-32" />}
      {list.data && (list.data.items ?? []).length === 0 && <EmptyState title="Nothing here. Prescriptions appear as soon as a connected program sends them." />}
      {(list.data?.items ?? []).map((p) => <Prescription key={p.id} p={p} canManage={list.data?.canManage ?? false} />)}
      {(list.data?.totalPages ?? 0) > 1 && <Pagination page={page} size={list.data?.size ?? 25} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 1} onPageChange={setPage} />}
    </div>
  );
}

function Prescription({ p, canManage }: { p: Eprescription; canManage: boolean }) {
  const branches = useBillingBranches();
  const dispense = useDispense();
  const reject = useRejectPrescription();
  const [branch, setBranch] = useState("");
  const [billNo, setBillNo] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const options = (branches.data?.branches ?? []).map((b) => ({ value: b.code ?? "", label: b.label ?? "" }));
  const branchId = branch || (options.length === 1 ? (options[0]?.value ?? "") : "");
  const fail = (e: unknown) => setError(problemMessage(e, "Couldn’t do that. Try again."));
  return (
    <Card className="flex flex-col gap-2 p-4" data-testid={`rx-${p.externalRef}`}>
      <div className="flex flex-wrap items-center justify-between gap-2 text-[13px] text-ink-2">
        <span><span className="font-medium text-ink">{p.patientName}</span>{p.doctorName ? ` · ${p.doctorName}` : ""}{p.doctorRegistration ? ` (${p.doctorRegistration})` : ""} · received {formatDate((p.receivedAt ?? "").slice(0, 10))}</span>
        <span className="flex gap-2"><Badge>{p.source}</Badge>{p.invoiceNo && <Badge tint="green">{p.invoiceNo}</Badge>}</span>
      </div>
      {p.abhaNumber && <p className="text-[12.5px] text-ink-3">ABHA {p.abhaNumber}. To link it, record it in the customer’s patient profile.</p>}
      <ul className="list-disc pl-5 text-[13px] text-ink-2">{(p.medicines ?? []).map((m, n) => <li key={n}>{m.name}{m.quantity != null ? ` × ${m.quantity}` : ""}{m.instructions ? `: ${m.instructions}` : ""}</li>)}</ul>
      {p.rejectReason && <p className="text-[12.5px] text-ink-3">{p.rejectReason}</p>}
      {error && <Callout tone="critical">{error}</Callout>}
      {p.status === "NEW" && canManage && (
        <div className="flex flex-col gap-2 border-t border-hair pt-2">
          <div className="grid gap-2 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
            <Field label="Branch"><Select value={branchId || undefined} onValueChange={setBranch} options={options} placeholder="Choose" aria-label="Branch" /></Field>
            <Field label="Bill number"><Input value={billNo} maxLength={40} onChange={(e) => setBillNo(e.target.value)} data-testid="rx-bill" /></Field>
            <Button variant="outline" disabled={!billNo.trim() || !branchId} loading={dispense.isPending} data-testid="rx-dispense" onClick={() => { setError(null); dispense.mutate({ id: p.id ?? "", branchId, billNo: billNo.trim() }, { onSuccess: () => toast.success("Marked dispensed."), onError: fail }); }}>Mark dispensed</Button>
          </div>
          <div className="grid gap-2 sm:grid-cols-[1fr_auto] sm:items-end">
            <Field label="Reason for turning it down"><Input value={reason} maxLength={200} onChange={(e) => setReason(e.target.value)} data-testid="rx-reason" /></Field>
            <Button variant="ghost" disabled={!reason.trim()} loading={reject.isPending} onClick={() => { setError(null); reject.mutate({ id: p.id ?? "", reason: reason.trim() }, { onSuccess: () => toast.success("Turned down."), onError: fail }); }}>Turn down</Button>
          </div>
        </div>
      )}
    </Card>
  );
}
