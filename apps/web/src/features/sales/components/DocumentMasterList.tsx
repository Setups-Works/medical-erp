"use client";

import { useEffect, useRef, useState } from "react";
import type { DocumentMaster } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Icon, Input, Kbd, Pagination, Segmented, Skeleton } from "@marunthagam/ui";
import type { DocumentMasterKind } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { commissionText, masterInfo, mobileText } from "../masters";
import { MASTER_PAGE_SIZE, useDocumentMasters } from "../queries";
import { DocumentMasterForm } from "./DocumentMasterForm";

type Status = "ACTIVE" | "INACTIVE" | "ALL";
const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;

/** One kind of master: search, status filter, server paging, add and edit in a drawer. Made inactive, never deleted. "/" focuses search. */
export function DocumentMasterList({ kind, canManage }: { kind: DocumentMasterKind; canManage: boolean }) {
  const info = masterInfo(kind);
  const [search, setSearch] = useState("");
  const term = useDebouncedValue(search).trim().replace(/\s+/g, " ");
  const q = term || undefined;
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const searchRef = useRef<HTMLInputElement>(null);
  const masters = useDocumentMasters(kind, { q, active: status === "ALL" ? undefined : status === "ACTIVE" }, page);

  useEffect(() => setPage(0), [q, status]);
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const typing = e.target instanceof HTMLElement && e.target.closest("input, textarea, select, [contenteditable]");
      if (e.key === "/" && !typing && !e.ctrlKey && !e.metaKey) {
        e.preventDefault();
        searchRef.current?.focus();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const list = masters.data?.items ?? [];
  const filtered = Boolean(q) || status !== "ACTIVE";
  const editing = list.find((m) => m.id === editingId);

  return (
    <div className="flex flex-col gap-4" data-testid={`masters-${kind}`}>
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
        <div className="relative flex items-center sm:w-[380px]">
          <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
          <Input ref={searchRef} type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search" aria-label={`Search ${info.tab.toLowerCase()} (press /)`} className="pr-9 pl-9" data-testid="master-search" />
          <Kbd className="pointer-events-none absolute right-2 hidden sm:inline-flex">/</Kbd>
        </div>
        <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as Status)} options={STATUS_OPTIONS} />
        {canManage && (
          <Button className="sm:ml-auto" onClick={() => setAdding(true)} data-testid="add-master">
            Add {info.noun}
          </Button>
        )}
      </div>

      <FormSheet open={adding} title={`Add ${info.noun}`} onClose={() => setAdding(false)}>
        <DocumentMasterForm kind={kind} onDone={() => setAdding(false)} />
      </FormSheet>
      <FormSheet open={editingId !== null} title={`Edit ${info.noun}`} onClose={() => setEditingId(null)}>
        {editing && <DocumentMasterForm kind={kind} master={editing} onDone={() => setEditingId(null)} />}
      </FormSheet>

      {masters.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void masters.refetch()}>Try again</Button>}>
          {problemMessage(masters.error, `Couldn't load the ${info.tab.toLowerCase()}.`)}
        </Callout>
      ) : masters.isPending ? (
        <Skeleton className="h-48" />
      ) : list.length === 0 ? (
        <EmptyState title={filtered ? "Nothing matches." : `No ${info.tab.toLowerCase()} yet.`} action={!filtered && <p className="max-w-sm text-[12.5px] text-ink-3">{info.empty}</p>} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="master-list">
          {list.map((m) => (
            <li key={m.id} className="px-4 py-3" data-testid="master-row">
              <MasterRow master={m} canManage={canManage} onEdit={() => setEditingId(m.id ?? null)} />
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={MASTER_PAGE_SIZE} totalItems={masters.data?.totalItems ?? 0} totalPages={masters.data?.totalPages ?? 0} onPageChange={setPage} busy={masters.isFetching} noun={info.tab.toLowerCase()} />
    </div>
  );
}

function MasterRow({ master: m, canManage, onEdit }: { master: DocumentMaster; canManage: boolean; onEdit: () => void }) {
  const tone = m.active ? "text-ink" : "text-ink-3";
  const details = [mobileText(m.mobile), m.email, m.gstin, m.pan].filter(Boolean).join(" · ");
  return (
    <div className="flex min-h-9 flex-wrap items-center gap-x-4 gap-y-1">
      <span className="flex min-w-0 flex-1 basis-56 flex-col gap-0.5">
        <span className="flex flex-wrap items-center gap-2">
          {m.code && <span className={`w-20 font-mono text-[13px] font-medium ${tone}`}>{m.code}</span>}
          <span className={`text-[13.5px] ${tone}`}>{m.name}</span>
          {!m.active && <Badge tint="slate">Inactive</Badge>}
        </span>
        {details && <span className="text-[12.5px] text-ink-3">{details}</span>}
        {m.body && <span className="line-clamp-2 text-[12.5px] whitespace-pre-line text-ink-3">{m.body}</span>}
      </span>
      <span className="ml-auto flex items-center gap-3">
        {m.commissionPercent && <Badge tint="blue">Commission {commissionText(m.commissionPercent)}</Badge>}
        {canManage && (
          <Button variant="ghost" size="sm" onClick={onEdit} aria-label={`Edit ${m.name}`}>
            Edit
          </Button>
        )}
      </span>
    </div>
  );
}
