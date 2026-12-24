"use client";

import { useEffect, useState } from "react";
import { toast } from "sonner";
import type { RateNoteSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, ReportPage, SearchInput, Segmented, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { RATE_NOTE_PAGE_SIZE, useCancelRateNote, useRateNote, useRateNotes } from "../queries";
import { NewRateNoteSheet } from "./NewRateNoteSheet";
import { RateNoteSheet } from "./RateNoteSheet";

const ALL = "ALL";
const KIND: Record<string, string> = { SALE: "Credit note", PURCHASE: "Debit note" };

/**
 * Rate-difference notes (/finance/notes, ACC-15): credit notes to customers and debit notes to suppliers for a price difference on a posted invoice, with no stock moving
 * and the GST worked out at the invoice's own rates. List by side and status, search by number, party or invoice; raise a note against an invoice; open one to read its GST
 * and cancel it with a reason. Needs returns.ratenote.view; raising and cancelling need returns.ratenote.manage.
 */
export function RateNotesScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("returns.ratenote.view");
  const canManage = permissions.has("returns.ratenote.manage");
  const [side, setSide] = useState(ALL);
  const [status, setStatus] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [open, setOpen] = useState<{ side: string; id: string } | null>(null);
  const list = useRateNotes({ side: side === ALL ? undefined : side, status: status === ALL ? undefined : status, q }, page, canView);
  useEffect(() => setPage(0), [side, status, q]);
  const header = { eyebrow: "Finance", title: "Rate-difference notes", description: "Credit and debit notes for a price difference on an invoice. No stock moves; GST stays at the invoice's rate." };
  if (!permissions.isPending && !canView) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see these notes. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = list.data;
  const columns: DataColumn<RateNoteSummary>[] = [
    { id: "no", header: "Note", track: "minmax(0,1fr)", className: "font-mono text-[13px] font-medium text-ink", cell: (r) => r.docNo },
    { id: "kind", header: "Kind", track: "110px", cell: (r) => <Badge tint={r.side === "SALE" ? "blue" : "amber"}>{KIND[r.side ?? ""] ?? r.side}</Badge> },
    { id: "party", header: "Party", track: "minmax(0,1.4fr)", className: "truncate", cell: (r) => <><span className="block truncate">{r.partyName}</span><span className="block font-mono text-[12px] text-ink-3">{r.invoiceNo}</span></> },
    { id: "date", header: "Date", track: "110px", className: "text-ink-2", cell: (r) => formatDate(r.docDate ?? "") },
    { id: "tax", header: "GST", track: "100px", className: "text-right tabular-nums text-ink-2", cell: (r) => formatMoney(r.tax) },
    { id: "total", header: "Total", track: "120px", className: "text-right tabular-nums", cell: (r) => formatMoney(r.grandTotal) },
    { id: "status", header: "Status", track: "100px", cell: (r) => <Badge tint={r.status === "POSTED" ? "green" : "slate"}>{r.status === "POSTED" ? "Posted" : "Cancelled"}</Badge> },
  ];
  return (
    <ReportPage {...header} actions={canManage ? <Button onClick={() => setCreating(true)} data-testid="note-new">New note</Button> : undefined}
      filters={
        <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
          <SearchInput value={search} onChange={setSearch} placeholder="Search note, party or invoice" label="Search notes" data-testid="note-search" />
          <Segmented aria-label="Side" value={side} onValueChange={setSide} options={[{ value: ALL, label: "All" }, { value: "SALE", label: "To customers" }, { value: "PURCHASE", label: "To suppliers" }]} />
          <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={[{ value: ALL, label: "Any" }, { value: "POSTED", label: "Posted" }, { value: "CANCELLED", label: "Cancelled" }]} />
        </div>
      }
      footer={<Pagination page={page} size={RATE_NOTE_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="notes" />}>
      {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the notes.")}</Callout> : (
        <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} stacked={(r) => (<><span className="flex items-center gap-2"><span className="font-mono text-[13px] font-medium">{r.docNo}</span><Badge tint={r.status === "POSTED" ? "green" : "slate"}>{r.status === "POSTED" ? "Posted" : "Cancelled"}</Badge></span><span className="text-[12.5px] text-ink-2">{r.partyName} · {formatMoney(r.grandTotal)}</span></>)}
          onSelect={(r) => setOpen({ side: r.side ?? "SALE", id: r.id ?? "" })} loading={list.isPending} emptyTitle="No rate-difference note yet." data-testid="note-list" />
      )}
      <NewRateNoteSheet open={creating} onClose={() => setCreating(false)} />
      <RateNoteSheet target={open} canManage={canManage} onClose={() => setOpen(null)} useNote={useRateNote} useCancel={useCancelRateNote} onCancelled={() => toast.success("Note cancelled.")} />
    </ReportPage>
  );
}
