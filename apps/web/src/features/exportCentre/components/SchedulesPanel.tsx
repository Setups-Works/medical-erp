"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { ExportSchedule } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataList, formatDate, type DataColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useDeleteSchedule, useExportOptions, useExportSchedules, useUpdateSchedule, type ScheduleBody } from "../queries";
import { WEEKDAYS } from "../utils";
import { ScheduleSheet } from "./ScheduleSheet";

const RESULT_TINT: Record<string, "green" | "red" | "amber"> = { SENT: "green", FAILED: "red", SKIPPED: "amber" };
const RESULT_LABEL: Record<string, string> = { SENT: "Sent", FAILED: "Failed", SKIPPED: "Paused" };

function when(s: ExportSchedule): string {
  const hour = `${String(s.runHour ?? 0).padStart(2, "0")}:00`;
  if (s.frequency === "WEEKLY") return `Every ${WEEKDAYS.find(([n]) => n === String(s.runDay))?.[1] ?? "week"} at ${hour}`;
  if (s.frequency === "MONTHLY") return `Day ${s.runDay} of every month at ${hour}`;
  return `Every day at ${hour}`;
}

export const toBody = (s: ExportSchedule, active: boolean): ScheduleBody => ({
  id: s.id ?? "", name: s.name ?? "", sourceCode: s.sourceCode ?? "", format: s.format ?? "CSV", filters: s.filters ?? {}, period: s.period ?? "WEEK", frequency: s.frequency ?? "DAILY",
  runDay: s.runDay ?? undefined, runHour: s.runHour ?? 7, recipients: s.recipients ?? [], active,
});

/** Reports emailed on a schedule (RPT-11): daily, weekly or monthly, to up to ten addresses, in CSV, Excel or PDF. Paused when the person who set it up loses the permission. */
export function SchedulesPanel() {
  const options = useExportOptions();
  const list = useExportSchedules();
  const update = useUpdateSchedule();
  const remove = useDeleteSchedule();
  const [editing, setEditing] = useState<ExportSchedule | "new" | null>(null);
  const [deleting, setDeleting] = useState<ExportSchedule | null>(null);
  const canSchedule = options.data?.canSchedule ?? false;
  // The same buttons on a wide row and on a phone, where the columns are not shown.
  const actions = (s: ExportSchedule) => (
      <span className="flex justify-end gap-2">
        <Button size="sm" variant="outline" loading={update.isPending && update.variables?.id === s.id} onClick={(e) => { e.stopPropagation(); update.mutate({ id: s.id ?? "", version: s.version ?? 0, body: toBody(s, !s.active) }, { onSuccess: () => toast.success(s.active ? "Schedule paused." : "Schedule resumed."), onError: (err) => toast.error(problemMessage(err, "Couldn’t change the schedule.")) }); }} data-testid="schedule-toggle">{s.active ? "Pause" : "Resume"}</Button>
        <Button size="sm" variant="ghost" onClick={(e) => { e.stopPropagation(); setEditing(s); }} data-testid="schedule-edit">Edit</Button>
        <Button size="sm" variant="ghost" onClick={(e) => { e.stopPropagation(); setDeleting(s); }} data-testid="schedule-delete">Remove</Button>
      </span>
  );
  const columns: DataColumn<ExportSchedule>[] = [
    { id: "name", header: "Schedule", track: "minmax(0,1.4fr)", cell: (s) => <><span className="block truncate font-medium text-ink">{s.name}</span><span className="block truncate text-[12.5px] text-ink-3">{s.sourceLabel} · {s.format}</span></> },
    { id: "when", header: "When", track: "minmax(0,1.2fr)", className: "text-ink-2", cell: (s) => <>{when(s)}<span className="block text-[12px] text-ink-3">{s.active ? `Next ${formatDate((s.nextRunAt ?? "").slice(0, 10))}` : "Paused"}</span></> },
    { id: "to", header: "Sent to", track: "minmax(0,1.2fr)", className: "truncate text-ink-2", cell: (s) => (s.recipients ?? []).join(", ") },
    { id: "last", header: "Last run", track: "minmax(0,1fr)", cell: (s) => (s.lastStatus ? <><Badge tint={RESULT_TINT[s.lastStatus] ?? "slate"}>{RESULT_LABEL[s.lastStatus]}</Badge><span className="mt-0.5 block text-[12px] text-ink-3">{s.lastMessage}</span></> : <span className="text-ink-3">Not yet</span>) },
    ...(canSchedule ? [{ id: "act", header: "", track: "230px", className: "text-right", cell: actions }] : []),
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="export-schedules">
      {options.data && !options.data.emailReady && <Callout tone="warning" data-testid="schedule-email-note">Email is not set up for this system, so scheduled reports can&rsquo;t be sent yet.</Callout>}
      {canSchedule && <div><Button onClick={() => setEditing("new")} data-testid="schedule-new">New schedule</Button></div>}
      {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the schedules.")}</Callout> : (
        <DataList items={list.data ?? []} getKey={(s) => s.id ?? ""} columns={columns}
          stacked={(s) => (<><span className="font-medium">{s.name}</span><span className="text-[12.5px] text-ink-3">{when(s)} · {s.active ? "On" : "Paused"}</span>{canSchedule && actions(s)}</>)}
          loading={list.isPending} emptyTitle="No report is emailed on a schedule." data-testid="schedule-list" />
      )}
      {editing !== null && <ScheduleSheet schedule={editing === "new" ? null : editing} onClose={() => setEditing(null)} />}
      <ConfirmDialog open={deleting !== null} onOpenChange={(o) => !o && setDeleting(null)} title="Remove this schedule?" description="No more emails are sent. Files already made are kept until they expire." confirmLabel="Remove" tone="destructive" pending={remove.isPending}
        onConfirm={() => deleting && remove.mutate(deleting.id ?? "", { onSuccess: () => { toast.success("Schedule removed."); setDeleting(null); }, onError: (e) => toast.error(problemMessage(e, "Couldn’t remove the schedule.")) })} />
    </div>
  );
}
