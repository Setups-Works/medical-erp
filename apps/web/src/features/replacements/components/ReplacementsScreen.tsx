"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { ReplacementRow } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, DatePicker, Field, Pagination, ReportPage, SearchInput, Segmented, formatDate, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { REPLACEMENT_PAGE_SIZE, useReplacements } from "../queries";
import { REPLACEMENT_MANAGE, REPLACEMENT_NOTE, REPLACEMENT_VIEW, replacementStatus } from "../utils";
import { NewReplacementDialog } from "./NewReplacementDialog";
import { ReplacementDrawer } from "./ReplacementDrawer";

const STATUSES = [{ value: "OPEN", label: "Open" }, { value: "FULFILLED", label: "Fulfilled" }, { value: "CANCELLED", label: "Cancelled" }, { value: "ALL", label: "All" }];

/**
 * Replacement management (/returns/replacements, RET-07): goods a customer returned are replaced in kind instead of a credit note. Each replacement is a
 * numbered promise against the customer's returned lines; recording the invoice the replacement goods went out on ticks it off. Needs
 * returns.replacement.view; promising, recording and cancelling need returns.replacement.manage. It posts no credit note and moves no stock or money.
 */
export function ReplacementsScreen() {
  const permissions = usePermissions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(REPLACEMENT_VIEW);
  const canManage = permissions.has(REPLACEMENT_MANAGE);
  const [status, setStatus] = useState("OPEN");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [openId, setOpenId] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  const list = useReplacements({ status, q, from: from || undefined, to: to || undefined }, page, !denied);
  const reset = <T,>(set: (v: T) => void) => (v: T) => { set(v); setPage(0); };
  const header = { eyebrow: "Returns", title: "Replacements", description: "Goods replaced in kind for what customers returned, instead of a credit note." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see replacements. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const d = list.data;
  const s = d?.summary;
  const columns: DataColumn<ReplacementRow>[] = [
    { id: "no", header: "Replacement", track: "150px", cell: (r) => <Button variant="link" size="sm" className="font-mono" onClick={() => setOpenId(r.id ?? null)} data-testid="rpl-open">{r.docNo}</Button> },
    { id: "date", header: "Date", track: "110px", className: "text-ink-2", cell: (r) => formatDate(r.docDate ?? "") },
    { id: "customer", header: "Customer", track: "minmax(0,1.5fr)", className: "truncate", cell: (r) => r.customerName },
    { id: "qty", header: "Replaced / promised", track: "150px", className: "text-right tabular-nums", cell: (r) => `${r.qtyReplaced} / ${r.qtyDue}` },
    { id: "status", header: "Status", track: "minmax(0,1fr)", cell: (r) => (<><Badge tint={replacementStatus(r.status).tint}>{replacementStatus(r.status).label}</Badge>{r.status === "OPEN" && <span className="mt-0.5 block text-[11.5px] text-ink-3">{r.ageDays} days</span>}</>) },
  ];
  const stacked = (r: ReplacementRow) => (
    <>
      <span className="flex items-center gap-2"><Button variant="link" size="sm" className="font-mono" onClick={() => setOpenId(r.id ?? null)} data-testid="rpl-open">{r.docNo}</Button><Badge tint={replacementStatus(r.status).tint}>{replacementStatus(r.status).label}</Badge></span>
      <span className="text-[12.5px] text-ink-2">{r.customerName} · {formatDate(r.docDate ?? "")} · {r.qtyReplaced} / {r.qtyDue}</span>
    </>
  );
  return (
    <ReportPage
      {...header}
      actions={canManage ? <Button onClick={() => setAdding(true)} data-testid="rpl-new">New replacement</Button> : undefined}
      filters={
        <div className="flex flex-col gap-2">
          <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
            <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search number, customer or medicine" label="Search replacements" data-testid="rpl-search" />
            <Segmented aria-label="State" value={status} onValueChange={reset(setStatus)} options={STATUSES} />
          </div>
          <div className="flex flex-col gap-2 sm:flex-row">
            <Field label="From"><DatePicker value={from} onChange={reset(setFrom)} max={to || undefined} placeholder="Any date" /></Field>
            <Field label="To"><DatePicker value={to} onChange={reset(setTo)} min={from || undefined} placeholder="Any date" /></Field>
          </div>
        </div>
      }
      figures={s ? [{ label: "Open", value: String(s.open ?? 0) }, { label: "Units still owed", value: s.pendingQty ?? "0" }, { label: "Fulfilled", value: String(s.fulfilled ?? 0) }, { label: "Cancelled", value: String(s.cancelled ?? 0) }] : undefined}
      footer={<Pagination page={page} size={REPLACEMENT_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="replacements" />}
    >
      <div className="flex flex-col gap-3">
        <Callout tone="info" data-testid="rpl-note">{REPLACEMENT_NOTE}</Callout>
        {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the replacements.")}</Callout> : <DataList items={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} stacked={stacked} loading={list.isPending} emptyTitle={status === "OPEN" ? "No replacement is waiting." : "No replacement matches."} data-testid="rpl-list" />}
      </div>
      <NewReplacementDialog open={adding} onClose={() => setAdding(false)} onCreated={(id, no) => { setAdding(false); toast.success(`Replacement ${no} saved.`); setOpenId(id); }} />
      <ReplacementDrawer id={openId} onClose={() => setOpenId(null)} canManage={canManage} />
    </ReportPage>
  );
}
