"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { FeedbackRow } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Field, Input, PageHeader, Pagination, Select, formatCount, formatDate, type DataColumn, type Tint } from "@marunthagam/ui";
import { feedbackFollowUpForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { FEEDBACK_PAGE_SIZE, useFeedbackList, useFollowUpFeedback } from "../feedbackQueries";
import { FeedbackSettingsCard } from "./FeedbackSettingsCard";

const STATUS: Record<string, { label: string; tint: Tint }> = { NEW: { label: "New", tint: "amber" }, SEEN: { label: "Seen", tint: "blue" }, RESOLVED: { label: "Resolved", tint: "green" } };
const STATUS_OPTIONS = Object.entries(STATUS).map(([value, s]) => ({ value, label: s.label }));
const RATING_OPTIONS = [1, 2, 3].map((n) => ({ value: String(n), label: `${n} of 5 or lower` }));
const stars = (n: number) => `${"★".repeat(n)}${"☆".repeat(5 - n)}`;

/**
 * Customer feedback (/crm/feedback; ENG-02): what customers said after buying, from the link on their bill. Summary, a list with filters and follow-up, and the switch that puts the link on bills. Needs crm.feedback.view;
 * following up and the settings need crm.feedback.manage.
 */
export function FeedbackScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("crm.feedback.view");
  const canManage = permissions.has("crm.feedback.manage");
  const [status, setStatus] = useState("");
  const [maxRating, setMaxRating] = useState("");
  const [page, setPage] = useState(0);
  const [open, setOpen] = useState<FeedbackRow | null>(null);
  const list = useFeedbackList(status, maxRating, page, canView);
  const header = <PageHeader eyebrow="CRM" title="Customer feedback" description="What customers said after buying, from the link on their bill." />;
  if (!permissions.isPending && !canView) {
    return <div className="flex flex-col gap-4">{header}<Callout tone="warning">You don&rsquo;t have permission to see feedback. Ask the business owner if you need it.</Callout></div>;
  }
  const s = list.data?.summary;
  const rating = (r: FeedbackRow) => <span aria-label={`${r.rating} of 5`} className="text-ink">{stars(r.rating ?? 0)}</span>;
  const state = (r: FeedbackRow) => <Badge tint={STATUS[r.status ?? "NEW"]?.tint ?? "slate"}>{STATUS[r.status ?? "NEW"]?.label}</Badge>;
  const act = (r: FeedbackRow) => (canManage ? <Button size="sm" variant="ghost" onClick={() => setOpen(r)} data-testid="fb-follow">Follow up</Button> : null);
  const who = (r: FeedbackRow) => <><span className="block text-ink">{r.customerName}</span><span className="block text-[12.5px] text-ink-3">Bill {r.billNo} · {r.branchName} · {formatDate((r.submittedAt ?? "").slice(0, 10))}</span></>;
  const columns: DataColumn<FeedbackRow>[] = [
    { id: "who", header: "Customer", track: "minmax(0,1.4fr)", cell: who },
    { id: "rating", header: "Rating", track: "110px", cell: rating },
    { id: "comment", header: "Comment", track: "minmax(0,2fr)", cell: (r) => <>{r.comment ?? <span className="text-ink-3">No comment</span>}{r.staffNote ? <span className="block text-[12.5px] text-ink-3">Note: {r.staffNote}</span> : null}</> },
    { id: "state", header: "Status", track: "100px", cell: state },
    { id: "act", header: "", track: "110px", cell: act },
  ];
  return (
    <div className="flex flex-col gap-4">
      {header}
      {list.isError && <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the feedback.")}</Callout>}
      {s && (
        <p className="text-[13px] text-ink-2" data-testid="fb-summary">
          {s.received ? <>Average <strong className="text-ink">{s.average}</strong> of 5 from {formatCount(s.received)} answers ({formatCount(s.sent ?? 0)} links sent).</> : <>No answers yet ({formatCount(s.sent ?? 0)} links sent).</>}
          {s.received ? <span className="block text-ink-3">{(s.byRating ?? []).map((n, i) => `${i + 1}★ ${n}`).join(" · ")}</span> : null}
        </p>
      )}
      <div className="flex flex-wrap gap-2">
        <Select aria-label="Filter by status" value={status || "all"} onValueChange={(v) => { setStatus(v === "all" ? "" : v); setPage(0); }} options={[{ value: "all", label: "Every status" }, ...STATUS_OPTIONS]} className="w-48" />
        <Select aria-label="Filter by rating" value={maxRating || "all"} onValueChange={(v) => { setMaxRating(v === "all" ? "" : v); setPage(0); }} options={[{ value: "all", label: "Every rating" }, ...RATING_OPTIONS]} className="w-48" />
      </div>
      <DataList items={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} loading={list.isPending}
        stacked={(r) => (<><span className="flex items-center gap-2">{rating(r)}{state(r)}</span>{who(r)}{r.comment && <span className="text-[13px] text-ink-2">{r.comment}</span>}{r.staffNote && <span className="text-[12.5px] text-ink-3">Note: {r.staffNote}</span>}<span>{act(r)}</span></>)}
        emptyTitle="No feedback yet." data-testid="fb-list" />
      <Pagination page={page} size={FEEDBACK_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="answers" />
      <FeedbackSettingsCard canManage={canManage} />
      <FormSheet open={open !== null} title="Follow up" onClose={() => setOpen(null)}>{open && <FollowUpForm key={open.id} row={open} onDone={() => setOpen(null)} />}</FormSheet>
    </div>
  );
}

function FollowUpForm({ row, onDone }: { row: FeedbackRow; onDone: () => void }) {
  const save = useFollowUpFeedback();
  const [status, setStatus] = useState(row.status ?? "SEEN");
  const [note, setNote] = useState(row.staffNote ?? "");
  const [error, setError] = useState<string | null>(null);
  const [noteError, setNoteError] = useState<string | undefined>();
  const submit = () => {
    const check = feedbackFollowUpForm.safeParse({ staffNote: note });
    if (!check.success) { setNoteError(check.error.issues[0]?.message); return; }
    setNoteError(undefined);
    setError(null);
    save.mutate({ id: row.id ?? "", version: row.version ?? 0, status, staffNote: note.trim() || undefined }, { onSuccess: () => { toast.success("Saved."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t save. Try again.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="fb-form">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="Status"><Select value={status} onValueChange={setStatus} options={STATUS_OPTIONS} /></Field>
      <Field label="Note (only your staff see it)" error={noteError}><Input value={note} onChange={(e) => setNote(e.target.value)} data-testid="fb-note" /></Field>
      <div className="flex gap-2"><Button onClick={submit} loading={save.isPending} data-testid="fb-save">Save</Button><Button variant="ghost" onClick={onDone}>Cancel</Button></div>
    </div>
  );
}
