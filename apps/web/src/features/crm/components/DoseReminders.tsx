"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { DosePlan } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataList, Input, Pagination, formatDate, type DataColumn, type Tint } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { DOSE_PAGE_SIZE, useDoseMessages, useDosePlans, useWithdrawDose } from "../doseQueries";
import { DosePlanForm } from "./DosePlanForm";
import { DoseSettingsCard } from "./DoseSettingsCard";

const state = (p: DosePlan): { label: string; tint: Tint } =>
  p.withdrawnAt ? { label: "Consent withdrawn", tint: "slate" } : !p.active ? { label: "Paused", tint: "slate" } : !p.whatsappConsent ? { label: "No WhatsApp consent", tint: "amber" } : { label: "On", tint: "green" };

/**
 * Dose reminders (NTF-06): for patients who said yes, the medicine, the times of day and the last day; the messages sent; stopping at once when the patient says no. Needs crm.dose.view; changing needs crm.dose.manage.
 */
export function DoseReminders() {
  const permissions = usePermissions();
  const canView = permissions.has("crm.dose.view");
  const canManage = permissions.has("crm.dose.manage");
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(0);
  const q = useDebouncedValue(search).trim();
  const list = useDosePlans(q, page, canView);
  const withdraw = useWithdrawDose();
  const [editing, setEditing] = useState<DosePlan | "new" | null>(null);
  const [history, setHistory] = useState<DosePlan | null>(null);
  const [stopping, setStopping] = useState<DosePlan | null>(null);
  if (!permissions.isPending && !canView) return <Callout tone="warning">You don&rsquo;t have permission to see dose reminders. Ask the business owner if you need it.</Callout>;
  const who = (p: DosePlan) => <><span className="block text-ink">{p.patientName}</span><span className="block text-[12.5px] text-ink-3">{p.medicine ?? "Medicine erased"}</span></>;
  const when = (p: DosePlan) => <><span className="block">{(p.times ?? []).join(", ")}</span><span className="block text-[12.5px] text-ink-3">until {p.endDate ? formatDate(p.endDate) : ""}</span></>;
  const badge = (p: DosePlan) => <Badge tint={state(p).tint}>{state(p).label}</Badge>;
  const act = (p: DosePlan) => (
    <span className="flex flex-wrap gap-1">
      <Button size="sm" variant="ghost" onClick={() => setHistory(p)} data-testid="dose-history">Sent</Button>
      {canManage && !p.withdrawnAt && <Button size="sm" variant="ghost" onClick={() => setEditing(p)} data-testid="dose-edit">Change</Button>}
      {canManage && !p.withdrawnAt && <Button size="sm" variant="ghost" onClick={() => setStopping(p)} data-testid="dose-withdraw">Patient says stop</Button>}
    </span>
  );
  const columns: DataColumn<DosePlan>[] = [
    { id: "who", header: "Patient", track: "minmax(0,1.4fr)", cell: who },
    { id: "when", header: "Times", track: "minmax(0,1fr)", cell: when },
    { id: "state", header: "Status", track: "minmax(0,1fr)", cell: badge },
    { id: "last", header: "Last sent", track: "110px", cell: (p) => (p.lastSentAt ? formatDate(p.lastSentAt.slice(0, 10)) : "") },
    { id: "act", header: "", track: "minmax(0,1.4fr)", cell: act },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="dose">
      {list.isError && <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the reminders.")}</Callout>}
      <div className="flex flex-wrap items-center gap-2">
        <Input aria-label="Search by patient" placeholder="Search by patient" value={search} onChange={(e) => { setSearch(e.target.value); setPage(0); }} className="w-56" />
        {canManage && <Button onClick={() => setEditing("new")} data-testid="dose-new">New reminder</Button>}
      </div>
      <DataList items={list.data?.items ?? []} getKey={(p) => p.id ?? ""} columns={columns} loading={list.isPending}
        stacked={(p) => (<><span className="flex items-center gap-2">{badge(p)}</span>{who(p)}{when(p)}{act(p)}</>)}
        emptyTitle="No dose reminders yet." data-testid="dose-list" />
      <Pagination page={page} size={DOSE_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="reminders" />
      <DoseSettingsCard canManage={canManage} />
      <FormSheet open={editing !== null} title={editing === "new" ? "New dose reminder" : "Change dose reminder"} onClose={() => setEditing(null)}>
        {editing !== null && <DosePlanForm plan={editing === "new" ? null : editing} onDone={() => setEditing(null)} />}
      </FormSheet>
      <FormSheet open={history !== null} title="Messages sent" onClose={() => setHistory(null)}>{history && <Messages id={history.id ?? ""} />}</FormSheet>
      <ConfirmDialog open={stopping !== null} onOpenChange={(o) => !o && setStopping(null)} title="Stop the reminders?" description="The patient's yes is withdrawn, no more messages go, and the medicine's name is erased. This can't be undone."
        confirmLabel="Stop and erase" tone="destructive" pending={withdraw.isPending}
        onConfirm={() => stopping && withdraw.mutate(stopping.id ?? "", { onSuccess: () => { setStopping(null); toast.success("Reminders stopped."); }, onError: (e) => { setStopping(null); toast.error(problemMessage(e, "Couldn’t stop the reminders.")); } })} />
    </div>
  );
}

function Messages({ id }: { id: string }) {
  const query = useDoseMessages(id);
  if (query.isError) return <Callout tone="critical">{problemMessage(query.error, "Couldn’t load the messages.")}</Callout>;
  if (query.isPending) return <p className="text-[13px] text-ink-3">Loading…</p>;
  if ((query.data ?? []).length === 0) return <p className="text-[13px] text-ink-3">Nothing has been sent yet.</p>;
  return (
    <ul className="flex flex-col gap-1 text-[13px] text-ink-2" data-testid="dose-messages">
      {(query.data ?? []).map((m) => <li key={m.at}>{m.at ? formatDate(m.at.slice(0, 10)) : ""} · {m.status === "SENT" ? "Sent" : `Not sent: ${m.reason}`}</li>)}
    </ul>
  );
}
