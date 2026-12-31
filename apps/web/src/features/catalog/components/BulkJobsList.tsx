"use client";

import { useState } from "react";
import { Badge, Button, Callout, ConfirmDialog, EmptyState, Field, Pagination, Select, Skeleton } from "@marunthagam/ui";
import { useSessionUser } from "@/lib/session";
import { ANY } from "../utils";
import {
  BULK_PAGE_SIZE,
  BULK_STATUSES,
  bulkMessage,
  bulkStatusMeta,
  changeText,
  changedFieldsText,
  decidedText,
  formatWhen,
  medicineCount,
  rowAction,
  shouldReload,
  type BulkJob,
} from "../bulk";
import { useApproveBulk, useBulkJobs, useRejectBulk } from "../bulkQueries";
import { BulkRejectDialog } from "./BulkRejectDialog";

const STATUS_CHOICES = [{ value: ANY, label: "All" }, ...BULK_STATUSES.map((s) => ({ value: s.value, label: s.label }))];

/**
 * Recent updates, newest first, with a status filter and paging. A waiting update shows Approve and Reject to an owner
 * who did not start it (catalog.bulk.approve), and "Waiting for another owner" to whoever did. Both send the update's
 * version (If-Match): if someone decided it first the list reloads with a friendly message.
 */
export function BulkJobsList({ canApprove }: { canApprove: boolean }) {
  const me = useSessionUser();
  const [status, setStatus] = useState(ANY);
  const [page, setPage] = useState(0);
  const jobs = useBulkJobs(status === ANY ? undefined : status, page);
  const approve = useApproveBulk();
  const reject = useRejectBulk();
  const [asking, setAsking] = useState<BulkJob | null>(null);
  const [rejecting, setRejecting] = useState<BulkJob | null>(null);
  const [message, setMessage] = useState<{ tone: "success" | "critical" | "warning"; text: string } | null>(null);
  const [rejectError, setRejectError] = useState<string | null>(null);
  const list = jobs.data?.items ?? [];

  const doApprove = async (job: BulkJob) => {
    if (!job.id || job.version === undefined) return;
    setMessage(null);
    try {
      const done = await approve.mutateAsync({ id: job.id, version: job.version });
      setMessage({ tone: "success", text: `${done.number} applied: ${medicineCount(done.affectedCount ?? 0)} changed.` });
    } catch (e) {
      setMessage({ tone: shouldReload(e) ? "warning" : "critical", text: bulkMessage(e, "Couldn't approve the update.") });
    }
    setAsking(null);
  };

  const doReject = async (job: BulkJob, reason: string) => {
    if (!job.id || job.version === undefined) return;
    setRejectError(null);
    try {
      const done = await reject.mutateAsync({ id: job.id, version: job.version, reason });
      setMessage({ tone: "success", text: `${done.number} rejected. Nothing changed.` });
      setRejecting(null);
    } catch (e) {
      if (shouldReload(e)) {
        setMessage({ tone: "warning", text: bulkMessage(e, "Couldn't reject the update.") });
        setRejecting(null);
      } else setRejectError(bulkMessage(e, "Couldn't reject the update."));
    }
  };

  return (
    <section className="flex flex-col gap-3" aria-label="Recent updates" data-testid="bulk-jobs">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <h2 className="text-[16px] font-medium text-ink">Recent updates</h2>
        <div className="w-full sm:w-[220px]">
          <Field label="Status">
            <Select
              value={status}
              onValueChange={(v) => {
                setStatus(v);
                setPage(0);
              }}
              options={STATUS_CHOICES}
            />
          </Field>
        </div>
      </div>
      {message && (
        <Callout tone={message.tone} action={<Button variant="ghost" size="sm" onClick={() => setMessage(null)}>Dismiss</Button>}>
          <span data-testid="bulk-job-message">{message.text}</span>
        </Callout>
      )}
      {jobs.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void jobs.refetch()}>
              Try again
            </Button>
          }
        >
          Couldn&rsquo;t load the updates.
        </Callout>
      ) : jobs.isPending ? (
        <div className="flex flex-col gap-2" aria-busy="true" aria-label="Loading">
          {[0, 1, 2].map((i) => (
            <Skeleton key={i} className="h-16" />
          ))}
        </div>
      ) : list.length === 0 ? (
        <EmptyState className="rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" title={status === ANY ? "No bulk updates yet." : "No updates with this status."} />
      ) : (
        <ul className="divide-y divide-line overflow-hidden rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="bulk-job-list">
          {list.map((job) => {
            const meta = bulkStatusMeta(job.status);
            const action = rowAction(job, me, canApprove);
            const decided = decidedText(job);
            return (
              <li key={job.id} className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-center sm:justify-between sm:gap-4" data-testid="bulk-job" data-status={job.status}>
                <div className="flex min-w-0 flex-col gap-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-mono text-[13px] font-medium text-ink">{job.number}</span>
                    <Badge tint={meta.tint}>
                      <span data-testid="bulk-job-status">{meta.label}</span>
                    </Badge>
                    <span className="text-[13px] text-ink-2">{medicineCount(job.affectedCount ?? 0)}</span>
                  </div>
                  <p className="text-[13px] text-ink-2">
                    {Object.entries(job.changes ?? {}).map(([k, v]) => changeText(k, v)).join(" · ")}
                  </p>
                  <p className="text-[12.5px] text-ink-3">
                    Started by {job.createdByName ?? "someone"} · {formatWhen(job.createdAt)}
                    {decided && ` · ${decided}`}
                  </p>
                  {job.status === "REJECTED" && job.rejectReason && <p className="text-[12.5px] text-ink-3">Reason: {job.rejectReason}</p>}
                </div>
                {action === "decide" && (
                  <div className="flex shrink-0 gap-2">
                    <Button size="sm" onClick={() => setAsking(job)} data-testid="bulk-approve">
                      Approve
                    </Button>
                    <Button size="sm" variant="outline" onClick={() => { setRejectError(null); setRejecting(job); }} data-testid="bulk-reject">
                      Reject
                    </Button>
                  </div>
                )}
                {action === "wait-for-other" && (
                  <span className="shrink-0 text-[12.5px] text-ink-3" data-testid="bulk-waiting-other">
                    Waiting for another owner
                  </span>
                )}
              </li>
            );
          })}
        </ul>
      )}
      <Pagination page={page} size={BULK_PAGE_SIZE} totalItems={jobs.data?.totalItems ?? 0} totalPages={jobs.data?.totalPages ?? 0} onPageChange={setPage} busy={jobs.isFetching} noun="updates" />

      <ConfirmDialog
        open={asking !== null}
        onOpenChange={(o) => !o && setAsking(null)}
        title={`Approve ${asking?.number ?? "this update"}?`}
        description={`${medicineCount(asking?.affectedCount ?? 0)} will change now (${changedFieldsText(asking?.changes)}). Every change is recorded in each medicine's history.`}
        confirmLabel="Approve and apply"
        pending={approve.isPending}
        onConfirm={() => asking && void doApprove(asking)}
      />
      <BulkRejectDialog
        key={rejecting?.id ?? "none"}
        job={rejecting}
        pending={reject.isPending}
        error={rejectError}
        onClose={() => setRejecting(null)}
        onReject={(reason) => rejecting && void doReject(rejecting, reason)}
      />
    </section>
  );
}
