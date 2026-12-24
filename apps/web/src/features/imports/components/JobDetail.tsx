"use client";

import { useState } from "react";
import type { ImportJobView, ImportTypeView } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, Icon, PageHeader, Skeleton } from "@marunthagam/ui";
import { fetchErrorFile, useApproveImport, useDiscardImport, useImportJob, useRerunImport } from "../queries";
import { canApprove, canDiscard, canRerun, errorFileName, formatDateTime, importMessage, isStale, isWorking, statusMeta } from "../utils";
import { DownloadButton } from "./DownloadButton";
import { JobRows } from "./JobRows";
import { StatusBadge } from "./StatusBadge";

type Failure = { message: string; stale: boolean };
type Ask = "approve" | "discard" | null;

function Count({ label, value, testId }: { label: string; value: number; testId: string }) {
  return (
    <div className="flex flex-col gap-0.5 rounded-tile bg-raised px-3 py-2.5 shadow-[inset_0_0_0_1px_var(--line)]">
      <dt className="text-[12.5px] text-ink-3">{label}</dt>
      <dd className="font-mono text-[20px] font-medium text-ink tabular-nums" data-testid={testId}>
        {value}
      </dd>
    </div>
  );
}

/**
 * One import: its state (followed live while it is checked or imported), the counts, any warnings, the rows, and the
 * buttons its state allows. Approve and Discard send the job's version, so a job someone else moved is a 409 and not
 * a blind overwrite; the screen then offers Reload. Buttons only show for people who may manage this type.
 */
export function JobDetail({ id, types, canManage, onBack, onOpenJob }: { id: string; types: ImportTypeView[]; canManage: boolean; onBack: () => void; onOpenJob: (id: string) => void }) {
  const job = useImportJob(id);
  const approve = useApproveImport();
  const rerun = useRerunImport();
  const discard = useDiscardImport();
  const [ask, setAsk] = useState<Ask>(null);
  const [failure, setFailure] = useState<Failure | null>(null);

  const back = (
    <Button variant="ghost" size="sm" className="self-start" onClick={onBack} data-testid="back-to-imports">
      <Icon name="arrow-left" />
      All imports
    </Button>
  );

  if (job.isPending) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <Skeleton className="h-40" />
      </div>
    );
  }
  if (job.isError || !job.data) {
    return (
      <div className="flex flex-col gap-4">
        {back}
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void job.refetch()}>
              Try again
            </Button>
          }
        >
          {importMessage(job.error, "Couldn't load this import.")}
        </Callout>
      </div>
    );
  }

  const j: ImportJobView = job.data;
  const type = types.find((candidate) => candidate.type === j.type);
  const meta = statusMeta(j.status);
  const fail = (e: unknown, fallback: string) => setFailure({ message: importMessage(e, fallback), stale: isStale(e) });

  const doApprove = async () => {
    try {
      await approve.mutateAsync({ id: j.id, version: j.version });
      setFailure(null);
    } catch (e) {
      fail(e, "Couldn't start the import.");
    }
    setAsk(null);
  };
  const doDiscard = async () => {
    try {
      await discard.mutateAsync({ id: j.id, version: j.version });
      setFailure(null);
    } catch (e) {
      fail(e, "Couldn't discard this import.");
    }
    setAsk(null);
  };
  const doRerun = async () => {
    try {
      const next = await rerun.mutateAsync(j.id);
      setFailure(null);
      if (next?.id) onOpenJob(next.id);
    } catch (e) {
      fail(e, "Couldn't run the file again.");
    }
  };

  const rowWord = (n: number) => `${n} ${n === 1 ? "row" : "rows"}`;
  const manage = canManage && (type?.allowed ?? false);

  return (
    <div className="flex flex-col gap-4" data-testid="job-detail">
      {back}
      <PageHeader eyebrow={j.typeLabel} title={<span className="break-all">{j.originalName}</span>} description={`Uploaded ${formatDateTime(j.createdAt)}`} actions={<StatusBadge status={j.status} />} className="mb-0" />

      {isWorking(j.status) && (
        <Callout tone="info" title={meta.label}>
          <span className="inline-flex items-center gap-2" data-testid="job-working">
            <Icon name="loader" className="animate-spin" />
            {meta.hint} This page updates by itself.
          </span>
        </Callout>
      )}
      {j.status === "VALIDATED" && (
        <Callout tone={j.validRows > 0 ? "info" : "warning"} title={meta.label}>
          {j.validRows > 0 ? `${rowWord(j.validRows)} can be added. ${j.errorRows > 0 ? `${rowWord(j.errorRows)} with errors will be skipped.` : "Nothing needs fixing."}` : "No row can be added. Download the error rows, fix them and upload the file again."}
        </Callout>
      )}
      {j.status === "COMPLETED" && (
        <Callout tone="success" title={meta.label}>
          {rowWord(j.createdRows)} added.{j.errorRows > 0 && ` ${rowWord(j.errorRows)} with errors were skipped: download them, fix them and upload again.`}
        </Callout>
      )}
      {j.status === "FAILED" && (
        <Callout tone="critical" title="This import failed">
          {j.message || "Nothing from this attempt was imported."} You can run the file again or discard it.
        </Callout>
      )}
      {j.status === "DISCARDED" && (
        <Callout tone="info" title={meta.label}>
          {meta.hint}
        </Callout>
      )}
      {(j.newMasters ?? []).length > 0 && (
        <Callout tone="info" title={j.status === "COMPLETED" ? "Created with this import" : "Will be created when you approve"}>
          <ul className="list-disc pl-4" data-testid="new-masters">
            {(j.newMasters ?? []).map((m) => (
              <li key={`${m.kind}-${m.name}`}>
                {m.kind === "MANUFACTURER" ? "Manufacturer" : m.kind}: <span className="font-medium">{m.name}</span> ({rowWord(m.rows)})
              </li>
            ))}
          </ul>
        </Callout>
      )}
      {j.warnings.length > 0 && (
        <Callout tone="warning" title="Things to know">
          <ul className="list-disc pl-4" data-testid="job-warnings">
            {j.warnings.map((w) => (
              <li key={w}>{w}</li>
            ))}
          </ul>
        </Callout>
      )}
      {failure && (
        <Callout
          tone="critical"
          action={
            failure.stale ? (
              <Button
                variant="outline"
                size="sm"
                onClick={() => {
                  setFailure(null);
                  void job.refetch();
                }}
              >
                Reload
              </Button>
            ) : undefined
          }
        >
          <span data-testid="job-failure">{failure.message}</span>
        </Callout>
      )}
      {job.isRefetchError && <p className="text-[12.5px] text-ink-3">Couldn't refresh. Showing the last result.</p>}

      <dl className="grid grid-cols-2 gap-3 sm:grid-cols-4" aria-label="Counts">
        <Count label="Rows in file" value={j.totalRows} testId="count-total" />
        <Count label="Ready" value={j.validRows} testId="count-valid" />
        <Count label="With errors" value={j.errorRows} testId="count-errors" />
        <Count label="Added" value={j.createdRows} testId="count-created" />
      </dl>

      <div className="flex flex-wrap items-start gap-2">
        {manage && canApprove(j) && (
          <Button onClick={() => setAsk("approve")} data-testid="approve-import">
            Import {rowWord(j.validRows)}
          </Button>
        )}
        {j.errorRows > 0 && <DownloadButton label="Download error rows" fileName={errorFileName(j.originalName)} fetcher={() => fetchErrorFile(j.id)} testId="download-errors" />}
        {manage && canRerun(j) && (
          <Button variant="outline" loading={rerun.isPending} onClick={() => void doRerun()} data-testid="rerun-import">
            <Icon name="refresh" />
            Run again
          </Button>
        )}
        {manage && canDiscard(j) && (
          <Button variant="outline" onClick={() => setAsk("discard")} data-testid="discard-import">
            Discard
          </Button>
        )}
      </div>

      <JobRows job={j} type={type} />

      <ConfirmDialog
        open={ask === "approve"}
        onOpenChange={(o) => !o && setAsk(null)}
        title={`Import ${rowWord(j.validRows)}?`}
        description={`${rowWord(j.validRows)} will be added to your records.${j.errorRows > 0 ? ` The ${rowWord(j.errorRows)} with errors are skipped; download them, fix them and upload again.` : ""} This can't be undone from here.`}
        confirmLabel={`Import ${rowWord(j.validRows)}`}
        pending={approve.isPending}
        onConfirm={() => void doApprove()}
      />
      <ConfirmDialog
        open={ask === "discard"}
        onOpenChange={(o) => !o && setAsk(null)}
        title="Discard this import?"
        description="Nothing from this file will be added. You can still upload it again later."
        confirmLabel="Discard"
        tone="destructive"
        pending={discard.isPending}
        onConfirm={() => void doDiscard()}
      />
    </div>
  );
}
