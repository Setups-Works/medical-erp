"use client";

import { useEffect, useState } from "react";
import { Badge, Button, Callout, Card, DataTable, EmptyState, FilterBar, Pagination, ReportPage, SearchInput, Segmented, Select, Skeleton, formatDate, type TableColumn, StatusText } from "@marunthagam/ui";
import type { IndentSummary } from "@marunthagam/api-client";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { INDENT_PAGE_SIZE, useIndentOptions, useIndents, useOutletStatus } from "../queries";
import { ALL, STATUS, branchOptions, statusMeta } from "../utils";
import { ConsolidationPanel } from "./ConsolidationPanel";
import { IndentDetailSheet } from "./IndentDetailSheet";
import { IndentFormSheet } from "./IndentFormSheet";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";

const STATUS_OPTIONS = [{ value: ALL, label: "Any status" }, ...Object.entries(STATUS).map(([value, s]) => ({ value, label: s.label }))];

/**
 * Indents (/purchase/indents, PUR-20): outlets raise indents (by hand or from their min / max levels) and send them to head
 * office; head office consolidates the open lines into supplier purchase orders or sends them from a warehouse by stock
 * transfer, and every outlet's indents show their status. Needs purchase.indent.view; raising needs .manage and head office's
 * Head office tab needs .consolidate. The API checks every call.
 */
export function IndentsScreen() {
  const permissions = usePermissions();
  const eyebrow = useDocEyebrow("Purchase");
  const options = useIndentOptions();
  const canView = permissions.has("purchase.indent.view");
  const canManage = options.data?.canManage ?? false;
  const canConsolidate = options.data?.canConsolidate ?? false;
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const [tab, setTab] = useState<"indents" | "head-office">("indents");
  const [status, setStatus] = useState(ALL);
  const [branchId, setBranchId] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = useDebouncedValue(search).trim();
  const [page, setPage] = useState(0);
  const [opened, setOpened] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  useEffect(() => setPage(0), [status, branchId, q]);
  const list = useIndents(status === ALL ? "" : status, branchId === ALL ? "" : branchId, q, page, canView);
  const outlets = useOutletStatus(canView);

  if (denied) {
    return (
      <ReportPage eyebrow={eyebrow} title="Indents">
        <Callout tone="warning">You don&rsquo;t have permission to see indents. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const columns: TableColumn<IndentSummary>[] = [
    { key: "no", header: "Indent", cell: (r) => <Button variant="link" size="sm" className="h-auto p-0 font-mono text-[13px]" onClick={() => setOpened(r.id ?? null)} data-testid="indent-open">{r.docNo}</Button> },
    { key: "outlet", header: "Outlet", cell: (r) => r.branchName },
    { key: "date", header: "Raised", cell: (r) => formatDate(r.docDate ?? "") },
    { key: "need", header: "Needed by", cell: (r) => (r.neededBy ? formatDate(r.neededBy) : "") },
    { key: "lines", header: "Lines", cell: (r) => `${r.handledLines ?? 0} of ${r.lines ?? 0} handled` },
    { key: "status", header: "Status", cell: (r) => <StatusText tint={statusMeta(r.status).tint}>{statusMeta(r.status).label}</StatusText> },
  ];
  const branches = options.data?.branches ?? [];
  const showOutlets = (outlets.data ?? []).length > 0;

  return (
    <ReportPage
      eyebrow={eyebrow}
      title="Indents"
      actions={canManage ? <Button onClick={() => setCreating(true)} data-testid="new-indent">New indent</Button> : undefined}
      filters={
        tab === "indents" ? (
          <FilterBar onClear={() => { setStatus(ALL); setBranchId(ALL); setSearch(""); }} canClear={status !== ALL || branchId !== ALL || Boolean(search)} data-testid="indent-filters">
            <SearchInput value={search} onChange={setSearch} placeholder="Search by indent number" label="Search indents" data-testid="indent-search" />
            <Select value={status} onValueChange={setStatus} options={STATUS_OPTIONS} aria-label="Status" />
            {(canConsolidate || branches.length > 1) && <Select value={branchId} onValueChange={setBranchId} options={branchOptions((outlets.data ?? []).map((o) => ({ id: o.branchId, name: o.branchName })))} aria-label="Outlet" />}
          </FilterBar>
        ) : undefined
      }
    >
      {canConsolidate && <Segmented aria-label="View" value={tab} onValueChange={(v) => setTab(v as "indents" | "head-office")} options={[{ value: "indents", label: "Indents" }, { value: "head-office", label: "Head office" }]} data-testid="indent-tabs" />}
      {tab === "head-office" && canConsolidate ? (
        <ConsolidationPanel options={options.data} />
      ) : (
        <>
          {showOutlets && (
            <ul className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4" aria-label="Status per outlet" data-testid="outlet-status">
              {(outlets.data ?? []).map((o) => (
                <li key={o.branchId}>
                  <Card className="flex h-full flex-col gap-2 p-4" data-testid="outlet-card">
                    <p className="text-[14px] font-medium text-ink">{o.branchName}</p>
                    <p className="flex flex-wrap gap-1.5">
                      {Object.entries(o.byStatus ?? {}).map(([s, n]) => (
                        <Badge key={s} tint={statusMeta(s).tint}>{`${statusMeta(s).label} ${n}`}</Badge>
                      ))}
                    </p>
                  </Card>
                </li>
              ))}
            </ul>
          )}
          {list.isError ? (
            <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the indents.")}</Callout>
          ) : list.isPending ? (
            <Skeleton className="h-40" />
          ) : (list.data?.items ?? []).length === 0 ? (
            <EmptyState title={q || status !== ALL || branchId !== ALL ? "No indent matches." : "No indents yet."} />
          ) : (
            <DataTable label="Indents" emptyTitle="No indents." rows={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} data-testid="indent-list" />
          )}
          <Pagination page={page} size={INDENT_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="indents" />
        </>
      )}
      <FormSheet open={creating} title="New indent" onClose={() => setCreating(false)}>
        <IndentFormSheet options={options.data} onDone={(saved) => { setCreating(false); setOpened(saved.id ?? null); }} />
      </FormSheet>
      <FormSheet open={opened !== null} title="Indent" onClose={() => setOpened(null)}>
        {opened && <IndentDetailSheet id={opened} options={options.data} />}
      </FormSheet>
    </ReportPage>
  );
}
