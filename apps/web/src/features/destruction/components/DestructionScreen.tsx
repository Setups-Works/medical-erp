"use client";

import { useEffect, useState } from "react";
import type { DestructionSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, Segmented, formatDate, type DataColumn } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { DESTRUCTION_PAGE_SIZE, useDestructionList, useDestructionOptions } from "../queries";
import { DestructionSheet } from "./DestructionSheet";
import { NewDestructionSheet } from "./NewDestructionSheet";

const ALL = "ALL";

/**
 * Stock destruction register (/compliance/destruction, CMP-14): the record of expired or damaged stock that was destroyed: which batches and how many, when, by what method and
 * where, who witnessed it, linked to the approved write-off (stock adjustment) that took the stock out of the books. List with search, status and date filters; record a destruction
 * against a write-off; open one to read it and cancel a mistaken one with a reason. Recording moves no stock. Needs compliance.destruction.view; recording and cancelling need .manage.
 */
export function DestructionScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("compliance.destruction.view");
  const canManage = permissions.has("compliance.destruction.manage");
  const [status, setStatus] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [recording, setRecording] = useState(false);
  const [openId, setOpenId] = useState<string | null>(null);
  const options = useDestructionOptions(canView);
  const list = useDestructionList({ status: status === ALL ? undefined : status, q, from: from || undefined, to: to || undefined }, page, canView);
  useEffect(() => setPage(0), [status, q, from, to]);
  const header = { eyebrow: "GST & Compliance", title: "Stock destruction register", description: "Expired and damaged stock that was destroyed: batches, method and witnesses." };
  if (!permissions.isPending && !canView) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the destruction register. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = list.data;
  const methodLabel = (code?: string) => options.data?.methods?.find((m) => m.code === code)?.label ?? code;
  const columns: DataColumn<DestructionSummary>[] = [
    { id: "no", header: "Number", track: "minmax(0,1fr)", className: "font-mono text-[13px] font-medium text-ink", cell: (r) => r.docNo },
    { id: "date", header: "Destroyed on", track: "120px", className: "text-ink-2", cell: (r) => formatDate(r.destroyedOn ?? "") },
    { id: "adj", header: "Write-off", track: "minmax(0,1fr)", className: "truncate font-mono text-[13px] text-ink-2", cell: (r) => r.adjustmentNo },
    { id: "method", header: "Method", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (r) => methodLabel(r.methodCode) },
    { id: "qty", header: "Quantity", track: "110px", className: "text-right tabular-nums", cell: (r) => `${r.totalQty} · ${r.lineCount} ${r.lineCount === 1 ? "batch" : "batches"}` },
    { id: "status", header: "Status", track: "100px", cell: (r) => <Badge tint={r.status === "POSTED" ? "green" : "slate"}>{r.status === "POSTED" ? "Recorded" : "Cancelled"}</Badge> },
  ];
  return (
    <ReportPage {...header}>
      <div className="flex flex-col gap-3" data-testid="destruction">
        {canManage && <div className="flex"><Button onClick={() => setRecording(true)} data-testid="destruction-new">Record a destruction</Button></div>}
        <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
          <SearchInput value={search} onChange={setSearch} placeholder="Search number, write-off, medicine or batch" label="Search destruction records" data-testid="destruction-search" />
          <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={[{ value: ALL, label: "Any" }, { value: "POSTED", label: "Recorded" }, { value: "CANCELLED", label: "Cancelled" }]} />
        </div>
        {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
        <FilterBar canClear={Boolean(from || to)} onClear={() => { setFrom(""); setTo(""); }}>
          <Field label="From" optional><DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" /></Field>
          <Field label="To" optional><DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" /></Field>
        </FilterBar>
        {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the destruction records.")}</Callout> : (
          <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns}
            stacked={(r) => (<><span className="flex items-center gap-2"><span className="font-mono text-[13px] font-medium">{r.docNo}</span><Badge tint={r.status === "POSTED" ? "green" : "slate"}>{r.status === "POSTED" ? "Recorded" : "Cancelled"}</Badge></span><span className="text-[12.5px] text-ink-3">{formatDate(r.destroyedOn ?? "")} · {r.totalQty} · {methodLabel(r.methodCode)}</span></>)}
            onSelect={(r) => setOpenId(r.id ?? null)} loading={list.isPending} emptyTitle="No destruction recorded yet." data-testid="destruction-list" />
        )}
        <Pagination page={page} size={DESTRUCTION_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="records" />
      </div>
      <NewDestructionSheet open={recording} onClose={() => setRecording(false)} />
      <DestructionSheet id={openId} canManage={canManage} onClose={() => setOpenId(null)} />
    </ReportPage>
  );
}
