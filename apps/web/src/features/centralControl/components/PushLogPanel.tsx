"use client";

import { useState } from "react";
import type { CentralControl, CentralPush } from "@marunthagam/api-client";
import { Badge, Callout, DataList, Pagination, Select, formatCount, formatDate, type DataColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { PUSH_PAGE_SIZE, useCentralPushes } from "../queries";

/** Every push and, for each outlet, whether it has it yet. An outlet with computers has it once each has synced after the push. */
export function PushLogPanel({ status }: { status: CentralControl }) {
  const [entity, setEntity] = useState<string>("");
  const [branch, setBranch] = useState<string>("");
  const [page, setPage] = useState(0);
  const log = useCentralPushes(entity || undefined, branch || undefined, page);
  const outlets = (p: CentralPush) => (
    <span className="flex flex-wrap gap-1">
      {(p.outlets ?? []).map((o) => <Badge key={o.branchId} tint={o.status === "DELIVERED" ? "green" : "amber"}>{o.branchName}: {o.status === "DELIVERED" ? "has it" : "waiting"}</Badge>)}
    </span>
  );
  const what = (p: CentralPush) => <><span className="block">{p.entityLabel}</span><span className="block text-[12.5px] text-ink-3">{formatCount(p.records ?? 0)} records{p.note ? ` · ${p.note}` : ""}{p.by ? ` · ${p.by}` : ""}</span></>;
  const columns: DataColumn<CentralPush>[] = [
    { id: "when", header: "When", track: "110px", cell: (p) => formatDate((p.at ?? "").slice(0, 10)) },
    { id: "what", header: "What", track: "minmax(0,1.4fr)", cell: what },
    { id: "outlets", header: "Outlets", track: "minmax(0,2fr)", cell: outlets },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="cc-log">
      <div className="flex flex-wrap gap-2">
        <Select aria-label="Filter by what was pushed" value={entity} onValueChange={(v) => { setEntity(v === "all" ? "" : v); setPage(0); }} options={[{ value: "all", label: "Everything" }, ...(status.entities ?? []).map((e) => ({ value: e.code ?? "", label: e.label ?? "" }))]} placeholder="Everything" className="w-56" />
        <Select aria-label="Filter by outlet" value={branch} onValueChange={(v) => { setBranch(v === "all" ? "" : v); setPage(0); }} options={[{ value: "all", label: "Every outlet" }, ...(status.outlets ?? []).filter((o) => !o.headOffice).map((o) => ({ value: o.id ?? "", label: o.name ?? "" }))]} placeholder="Every outlet" className="w-56" />
      </div>
      {log.isError ? <Callout tone="critical">{problemMessage(log.error, "Couldn’t load the push log.")}</Callout> : (
        <DataList items={log.data?.items ?? []} getKey={(p) => p.id ?? ""} columns={columns} stacked={(p) => (<><span className="font-medium">{p.entityLabel} · {formatDate((p.at ?? "").slice(0, 10))}</span>{outlets(p)}</>)} loading={log.isPending} emptyTitle="Nothing has been pushed yet." data-testid="cc-pushes" />
      )}
      <Pagination page={page} size={PUSH_PAGE_SIZE} totalItems={log.data?.totalItems ?? 0} totalPages={log.data?.totalPages ?? 0} onPageChange={setPage} busy={log.isFetching} noun="pushes" />
    </div>
  );
}
