"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import type { ExportJob } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataList, Pagination, Segmented, formatCount, formatDate, formatFileSize, type DataColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { EXPORT_PAGE_SIZE, useCancelExport, useDownloadExport, useExportJobs, useRunExport } from "../queries";
import { CLASS_TINT, STATUS_LABEL, STATUS_TINT, filterText } from "../utils";

const ALL = "ALL";

/** Every export as a job: its state, class, size and expiry, with Download, Run (after approval) and Cancel. A scheduled run shows here too. */
export function JobsPanel() {
  const [status, setStatus] = useState(ALL);
  const [page, setPage] = useState(0);
  const [cancelling, setCancelling] = useState<ExportJob | null>(null);
  const list = useExportJobs({ status: status === ALL ? undefined : status }, page);
  const download = useDownloadExport();
  const run = useRunExport();
  const cancel = useCancelExport();
  useEffect(() => setPage(0), [status]);
  const d = list.data;
  // The same buttons on a wide row and on a phone, where the columns are not shown.
  const actions = (r: ExportJob) => (
      <span className="flex flex-wrap justify-end gap-2">
        {r.canDownload && <Button size="sm" variant="outline" loading={download.isPending && download.variables === r.id} onClick={(e) => { e.stopPropagation(); download.mutate(r.id ?? "", { onSuccess: (n) => toast.success(`Downloaded ${n}.`), onError: (err) => toast.error(problemMessage(err, "Couldn’t download the file.")) }); }} data-testid="export-download">Download</Button>}
        {r.canRun && <Button size="sm" loading={run.isPending && run.variables === r.id} onClick={(e) => { e.stopPropagation(); run.mutate(r.id ?? "", { onSuccess: (j) => (j.status === "READY" ? toast.success("Your file is ready.") : toast.error(j.message ?? "The export could not be made.")), onError: (err) => toast.error(problemMessage(err, "Couldn’t run the export.")) }); }} data-testid="export-run">Run now</Button>}
        {r.status === "PENDING_APPROVAL" && <Link href="/admin/approvals/" className="text-[13px] text-ink-2 underline-offset-2 hover:underline">Approval inbox</Link>}
        {r.canCancel && <Button size="sm" variant="ghost" onClick={(e) => { e.stopPropagation(); setCancelling(r); }} data-testid="export-cancel">Cancel</Button>}
      </span>);
  const columns: DataColumn<ExportJob>[] = [
    { id: "what", header: "Export", track: "minmax(0,1.6fr)", cell: (r) => (
      <>
        <span className="block truncate font-medium text-ink">{r.sourceLabel} <span className="font-normal text-ink-3">· {r.format}</span></span>
        <span className="block truncate text-[12.5px] text-ink-3">{[filterText(r), `by ${r.createdBy ?? "someone"}`, formatDate((r.createdAt ?? "").slice(0, 10))].filter(Boolean).join(" · ")}</span>
      </>) },
    { id: "class", header: "Class", track: "150px", cell: (r) => <Badge tint={CLASS_TINT[r.dataClass ?? "INTERNAL"]}>{r.dataClassLabel}</Badge> },
    { id: "size", header: "Rows", track: "110px", className: "text-ink-2", cell: (r) => (r.rowCount !== undefined ? <>{formatCount(r.rowCount)}<span className="block text-[12px] text-ink-3">{formatFileSize(r.sizeBytes ?? 0)}</span></> : "") },
    { id: "status", header: "Status", track: "minmax(0,1.2fr)", cell: (r) => (
      <>
        <Badge tint={STATUS_TINT[r.status ?? "READY"]}>{STATUS_LABEL[r.status ?? "READY"]}</Badge>{r.bulk && <Badge tint="amber" className="ml-1">Bulk</Badge>}
        {r.message && <span className="mt-0.5 block text-[12px] text-ink-3">{r.message}</span>}
        {r.status === "READY" && r.expiresAt && <span className="mt-0.5 block text-[12px] text-ink-3">Kept until {formatDate(r.expiresAt.slice(0, 10))}</span>}
      </>) },
    { id: "act", header: "", track: "230px", className: "text-right", cell: (r) => actions(r) },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="export-jobs">
      <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={[{ value: ALL, label: "All" }, { value: "READY", label: "Ready" }, { value: "PENDING_APPROVAL", label: "Waiting" }, { value: "APPROVED", label: "Approved" }, { value: "FAILED", label: "Failed" }]} />
      {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the exports.")}</Callout> : (
        <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns}
          stacked={(r) => (<><span className="flex items-center gap-2"><span className="font-medium">{r.sourceLabel}</span><Badge tint={STATUS_TINT[r.status ?? "READY"]}>{STATUS_LABEL[r.status ?? "READY"]}</Badge></span><span className="text-[12.5px] text-ink-3">{r.format} · {r.dataClassLabel}</span>{actions(r)}</>)}
          loading={list.isPending} emptyTitle="No exports yet." data-testid="export-list" />
      )}
      <Pagination page={page} size={EXPORT_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="exports" />
      <ConfirmDialog open={cancelling !== null} onOpenChange={(o) => !o && setCancelling(null)} title="Cancel this export?" description="Nothing is made. You can ask again later." confirmLabel="Cancel export" pending={cancel.isPending}
        onConfirm={() => cancelling && cancel.mutate(cancelling.id ?? "", { onSuccess: () => { toast.success("Export cancelled."); setCancelling(null); }, onError: (e) => toast.error(problemMessage(e, "Couldn’t cancel.")) })} />
    </div>
  );
}
