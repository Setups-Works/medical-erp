"use client";

import { useState } from "react";
import type { ImportJobView, ImportTypeView } from "@marunthagam/api-client";
import { Button, Callout, DataTable, Field, Pagination, Select, Skeleton, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useImportJobs } from "../queries";
import { ANY, JOB_PAGE_SIZE, JOB_STATUSES, countsText, formatDateTime } from "../utils";
import { StatusBadge } from "./StatusBadge";

const STATUS_CHOICES = [{ value: ANY, label: "All" }, ...JOB_STATUSES.map((s) => ({ value: s.value, label: s.label }))];

/** Imports of one type or all types, newest first, with a status filter and server paging. */
export function JobsList({ type, onOpen }: { type?: ImportTypeView; onOpen: (job: ImportJobView) => void }) {
  const [status, setStatus] = useState(ANY);
  const [page, setPage] = useState(0);
  const jobs = useImportJobs({ type: type?.type, status: status === ANY ? undefined : status }, page);
  const list = jobs.data?.items ?? [];

  const columns: TableColumn<ImportJobView>[] = [
    ...(!type ? [{ key: "type", header: "Import type", cell: (j: ImportJobView) => <span className="text-ink-2">{j.typeLabel}</span> }] : []),
    {
      key: "file",
      header: "File",
      cell: (j) => (
        <span className="flex min-w-0 flex-col">
          <span className="min-w-[140px] font-medium break-words text-ink">{j.originalName}</span>
          {j.rerunOf && <span className="text-[12px] text-ink-3">Run again from an earlier import</span>}
        </span>
      ),
    },
    { key: "status", header: "Status", cell: (j) => <StatusBadge status={j.status} /> },
    { key: "rows", header: "Rows", cell: (j) => <span className="text-[13px] whitespace-nowrap text-ink-2">{countsText(j)}</span> },
    { key: "when", header: "Uploaded", cell: (j) => <span className="font-mono text-[12.5px] whitespace-nowrap text-ink-3">{formatDateTime(j.createdAt)}</span> },
  ];

  return (
    <section className="flex flex-col gap-3" aria-label="Imports" data-testid="jobs-list">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <h2 className="text-[16px] font-medium text-ink">Imports</h2>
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
      {jobs.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void jobs.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(jobs.error, "Couldn't load the imports.")}
        </Callout>
      ) : jobs.isPending ? (
        <Skeleton className="h-32" />
      ) : (
        <DataTable
          label="Imports"
          rows={list}
          getKey={(j) => j.id}
          columns={columns}
          onRowClick={onOpen}
          emptyTitle={status === ANY ? (type ? `No ${type.label.toLowerCase()} imports yet. Upload a file above to start.` : "No imports yet. Choose a type above to upload a file.") : "No imports with this status."}
          data-testid="jobs-table"
        />
      )}
      <Pagination page={page} size={JOB_PAGE_SIZE} totalItems={jobs.data?.totalItems ?? 0} totalPages={jobs.data?.totalPages ?? 0} onPageChange={setPage} busy={jobs.isFetching} noun="imports" />
    </section>
  );
}
