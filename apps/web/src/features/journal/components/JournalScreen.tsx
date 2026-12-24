"use client";

import { useEffect, useState } from "react";
import type { JournalSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, Segmented, Tabs, TabsContent, TabsList, TabsTrigger, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { KIND_LABEL } from "../labels";
import { JOURNAL_PAGE_SIZE, useJournalList } from "../queries";
import { JournalVoucherSheet } from "./JournalVoucherSheet";
import { NarrationTemplatesTab } from "./NarrationTemplatesTab";
import { NewJournalSheet } from "./NewJournalSheet";

const ALL = "ALL";

/**
 * Journal entries (/finance/journal, ACX-01): journal, contra (cash and bank), receipt and payment vouchers typed by an accountant, with narration templates. List by kind and
 * status, search by number, narration or reference; post a voucher (Dr = Cr, checked here and on the server); open one to read its lines and reverse it with a reason (a
 * voucher is never edited). Needs accounting.journal.view; posting and reversing need accounting.journal.manage. A locked period (PLT-23) refuses a posting into it.
 */
export function JournalScreen({ only }: { only?: string } = {}) {
  const permissions = usePermissions();
  const canView = permissions.has("accounting.journal.view");
  const canManage = permissions.has("accounting.journal.manage");
  const [kind, setKind] = useState(only ?? ALL);
  const [status, setStatus] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState<string | null>(null);
  const [openId, setOpenId] = useState<string | null>(null);
  const list = useJournalList({ kind: kind === ALL ? undefined : kind, status: status === ALL ? undefined : status, q, from: from || undefined, to: to || undefined }, page, canView);
  useEffect(() => setPage(0), [kind, status, q, from, to]);
  const header = only === "CONTRA"
    ? { eyebrow: "Finance", title: "Contra entries", description: "Money moved between cash and bank: cash deposited, cash withdrawn, bank to bank." }
    : { eyebrow: "Finance", title: "Journal entries", description: "Journal, contra, receipt and payment vouchers, with narration templates." };
  if (!permissions.isPending && !canView) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see these vouchers. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = list.data;
  const columns: DataColumn<JournalSummary>[] = [
    { id: "no", header: "Number", track: "minmax(0,1fr)", className: "font-mono text-[13px] font-medium text-ink", cell: (r) => r.docNo },
    { id: "kind", header: "Kind", track: "100px", cell: (r) => <Badge tint="slate">{KIND_LABEL[r.kind ?? ""] ?? r.kind}</Badge> },
    { id: "date", header: "Date", track: "110px", className: "text-ink-2", cell: (r) => formatDate(r.date ?? "") },
    { id: "narration", header: "Narration", track: "minmax(0,2fr)", className: "truncate", cell: (r) => <><span className="block truncate">{r.narration}</span>{r.reference && <span className="block truncate text-[12px] text-ink-3">Ref {r.reference}</span>}</> },
    { id: "amount", header: "Amount", track: "130px", className: "text-right tabular-nums", cell: (r) => formatMoney(r.amount) },
    { id: "status", header: "Status", track: "100px", cell: (r) => <Badge tint={r.status === "POSTED" ? "green" : "slate"}>{r.status === "POSTED" ? "Posted" : "Reversed"}</Badge> },
  ];
  return (
    <ReportPage {...header}>
      <Tabs defaultValue="vouchers">
        <TabsList>
          <TabsTrigger value="vouchers">Vouchers</TabsTrigger>
          <TabsTrigger value="templates">Narration templates</TabsTrigger>
        </TabsList>
        <TabsContent value="vouchers">
          <div className="flex flex-col gap-3" data-testid="journal-vouchers">
            {canManage && (
              <div className="flex flex-wrap gap-2">
                {Object.entries(KIND_LABEL).filter(([k]) => !only || k === only).map(([k, label]) => <Button key={k} variant={k === "JOURNAL" ? "default" : "outline"} onClick={() => setCreating(k)} data-testid={`journal-new-${k.toLowerCase()}`}>New {label.toLowerCase()}</Button>)}
              </div>
            )}
            <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
              <SearchInput value={search} onChange={setSearch} placeholder="Search number, narration or reference" label="Search vouchers" data-testid="journal-search" />
              {!only && <Segmented aria-label="Kind" value={kind} onValueChange={setKind} options={[{ value: ALL, label: "All" }, ...Object.entries(KIND_LABEL).map(([value, label]) => ({ value, label }))]} />}
              <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={[{ value: ALL, label: "Any" }, { value: "POSTED", label: "Posted" }, { value: "REVERSED", label: "Reversed" }]} />
            </div>
            {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
            <FilterBar canClear={Boolean(from || to)} onClear={() => { setFrom(""); setTo(""); }}>
              <Field label="From" optional><DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" /></Field>
              <Field label="To" optional><DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" /></Field>
            </FilterBar>
            {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the vouchers.")}</Callout> : (
              <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} stacked={(r) => (<><span className="flex items-center gap-2"><span className="font-mono text-[13px] font-medium">{r.docNo}</span><Badge tint="slate">{KIND_LABEL[r.kind ?? ""] ?? r.kind}</Badge></span><span className="text-[12.5px] text-ink-2">{r.narration} · {formatMoney(r.amount)}</span></>)}
                onSelect={(r) => setOpenId(r.id ?? null)} loading={list.isPending} emptyTitle={only === "CONTRA" ? "No contra entry yet." : "No voucher yet."} data-testid="journal-list" />
            )}
            <Pagination page={page} size={JOURNAL_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="vouchers" />
          </div>
        </TabsContent>
        <TabsContent value="templates"><NarrationTemplatesTab canManage={canManage} /></TabsContent>
      </Tabs>
      <NewJournalSheet kind={creating} onClose={() => setCreating(null)} />
      <JournalVoucherSheet id={openId} canManage={canManage} onClose={() => setOpenId(null)} />
    </ReportPage>
  );
}
