"use client";

import { useState } from "react";
import type { ImportJobView, ImportRowView, ImportTypeView } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataTable, Pagination, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useImportRows } from "../queries";
import { ROW_PAGE_SIZE, defaultRowTab, valuePairs, type RowStatus } from "../utils";

type Tab = "ALL" | RowStatus;

/** Row problems in words, each with the column it is about (labels come from the type's columns). */
function Problems({ row, labels }: { row: ImportRowView; labels: Map<string, string> }) {
  const list = row.errors.length > 0 ? row.errors : row.message ? [{ field: row.field, code: row.code ?? "", message: row.message }] : [];
  if (list.length === 0) return <span className="text-ink-4">—</span>;
  return (
    <ul className="flex flex-col gap-0.5">
      {list.map((e, i) => (
        <li key={`${e.code}-${i}`} className="text-[13px] text-ink-2">
          {e.field && <span className="font-medium text-ink">{labels.get(e.field) ?? e.field}: </span>}
          {e.message}
        </li>
      ))}
    </ul>
  );
}

const ROW_BADGE = { VALID: { tint: "green", label: "Ready" }, ERROR: { tint: "red", label: "Error" }, CREATED: { tint: "blue", label: "Added" } } as const;

/** The rows of a job in tabs (All, Errors, Ready, Added), with the values the file held; server paging. */
export function JobRows({ job, type }: { job: ImportJobView; type: ImportTypeView | undefined }) {
  const [picked, setPicked] = useState<Tab | null>(null);
  const [page, setPage] = useState(0);
  const tab = picked ?? defaultRowTab(job);
  const rows = useImportRows(job, tab === "ALL" ? undefined : tab, page);
  const labels = new Map((type?.columns ?? []).map((c) => [c.key ?? "", c.label ?? c.key ?? ""]));

  const tabs: { value: Tab; label: string; count: number }[] = [
    { value: "ALL", label: "All", count: job.totalRows },
    { value: "ERROR", label: "Errors", count: job.errorRows },
    ...(job.status === "COMPLETED" ? [] : [{ value: "VALID" as const, label: "Ready", count: job.validRows }]),
    ...(job.createdRows > 0 ? [{ value: "CREATED" as const, label: "Added", count: job.createdRows }] : []),
  ];

  const columns: TableColumn<ImportRowView>[] = [
    { key: "row", header: "Row", numeric: true, cell: (r) => r.rowNumber, className: "w-16" },
    { key: "status", header: "Status", cell: (r) => <Badge tint={ROW_BADGE[r.status].tint}>{ROW_BADGE[r.status].label}</Badge> },
    { key: "problem", header: "What to fix", cell: (r) => <Problems row={r} labels={labels} />, className: "min-w-[220px]" },
    {
      key: "values",
      header: "In the file",
      cell: (r) => (
        <span className="line-clamp-2 text-[12.5px] text-ink-3">
          {valuePairs(r.values, type?.columns)
            .map((p) => `${p.label}: ${p.value}`)
            .join(" · ")}
        </span>
      ),
      className: "min-w-[220px]",
    },
  ];

  const working = job.status === "UPLOADED" || job.status === "VALIDATING";

  return (
    <section className="flex flex-col gap-2" aria-label="Rows" data-testid="job-rows">
      <Tabs
        value={tab}
        onValueChange={(v) => {
          setPicked(v as Tab);
          setPage(0);
        }}
      >
        <TabsList aria-label="Rows">
          {tabs.map((t) => (
            <TabsTrigger key={t.value} value={t.value} data-testid={`rows-tab-${t.value.toLowerCase()}`}>
              {t.label} <span className="ml-1 font-mono text-[12px] text-ink-4">{working ? "" : t.count}</span>
            </TabsTrigger>
          ))}
        </TabsList>
        <TabsContent value={tab}>
          {working ? (
            <Callout tone="info">The rows show here once the check is done.</Callout>
          ) : rows.isError ? (
            <Callout
              tone="critical"
              action={
                <Button variant="outline" size="sm" onClick={() => void rows.refetch()}>
                  Try again
                </Button>
              }
            >
              {problemMessage(rows.error, "Couldn't load the rows.")}
            </Callout>
          ) : rows.isPending ? (
            <Skeleton className="h-32" />
          ) : (
            <DataTable
              label="Rows"
              rows={rows.data?.items ?? []}
              getKey={(r) => String(r.rowNumber)}
              columns={columns}
              emptyTitle={tab === "ERROR" ? "No rows with errors." : "No rows to show."}
              data-testid="rows-table"
            />
          )}
        </TabsContent>
      </Tabs>
      <Pagination page={page} size={ROW_PAGE_SIZE} totalItems={rows.data?.totalItems ?? 0} totalPages={rows.data?.totalPages ?? 0} onPageChange={setPage} busy={rows.isFetching} noun="rows" />
    </section>
  );
}
