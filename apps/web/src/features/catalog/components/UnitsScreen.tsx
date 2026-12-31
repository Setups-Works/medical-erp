"use client";

import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import type { Unit } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Icon, Input, Kbd, PageHeader, Pagination, Segmented, Skeleton } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { UNIT_PAGE_SIZE, useUnits } from "../queries";
import { MIN_SEARCH, searchTerm, unitDecimalText } from "../utils";
import { UnitForm } from "./UnitForm";
import { FormSheet } from "@/components/FormSheet";

type Status = "ACTIVE" | "INACTIVE" | "ALL";
const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;

/**
 * Unit master (/masters/units, CAT-17): the units medicines are bought, stored and sold in, added by the pharmacy itself
 * (nothing is pre-loaded). Search by code or name, filter by status, server paging. Add and edit inline; units are made
 * inactive, never deleted. "/" focuses search. Needs catalog.item.manage; the API checks every call.
 */
export function UnitsScreen() {
  const permissions = usePermissions();
  const router = useRouter();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const searchRef = useRef<HTMLInputElement>(null);
  const units = useUnits({ q, active: status === "ALL" ? undefined : status === "ACTIVE" }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("catalog.item.manage");

  useEffect(() => setPage(0), [q, status]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const typing = e.target instanceof HTMLElement && e.target.closest("input, textarea, select, [contenteditable]");
      if (e.key === "/" && !typing) {
        e.preventDefault();
        searchRef.current?.focus();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const header = <PageHeader eyebrow="Masters" title="Units" description="Tablet, strip, box and bottle: the units medicines are bought, stored and sold in." className="mb-0" actions={!denied && (<><Button variant="outline" onClick={() => router.push("/masters/units/conversions/")} data-testid="open-conversions">Conversions</Button><Button onClick={() => setAdding(true)} data-testid="add-unit">Add unit</Button></>)} />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to change units. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const list = units.data?.items ?? [];
  const filtered = Boolean(q) || status !== "ACTIVE";

  return (
    <div className="flex flex-col gap-4">
      {header}
      <div className="flex flex-col gap-3">
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
          <div className="relative flex items-center sm:w-[380px]">
            <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
            <Input ref={searchRef} type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search code or name" aria-label="Search units (press /)" className="pr-9 pl-9" data-testid="unit-search" />
            <Kbd className="pointer-events-none absolute right-2 hidden sm:inline-flex">/</Kbd>
          </div>
          <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as Status)} options={STATUS_OPTIONS} />
        </div>
        {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      </div>

      <FormSheet open={adding} title="Add unit" onClose={() => setAdding(false)}>
        <UnitForm onDone={() => setAdding(false)} />
      </FormSheet>
      <FormSheet open={editingId !== null} title="Edit unit" onClose={() => setEditingId(null)}>
        {list.find((u) => u.id === editingId) && <UnitForm unit={list.find((u) => u.id === editingId)} onDone={() => setEditingId(null)} />}
      </FormSheet>

      {units.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void units.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(units.error, "Couldn't load the units.")}
        </Callout>
      ) : units.isPending ? (
        <Skeleton className="h-48" />
      ) : list.length === 0 ? (
        <EmptyState title={filtered ? "No units match." : "No units yet."} action={!filtered && <p className="max-w-sm text-[12.5px] text-ink-3">Add the units your pharmacy uses, such as tablet, strip or bottle. Nothing is pre-loaded.</p>} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="unit-list">
          {list.map((u) => (
            <li key={u.id} className="px-4 py-3">
              <UnitRow unit={u} onEdit={() => setEditingId(u.id ?? null)} />
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={UNIT_PAGE_SIZE} totalItems={units.data?.totalItems ?? 0} totalPages={units.data?.totalPages ?? 0} onPageChange={setPage} busy={units.isFetching} noun="units" />
    </div>
  );
}

function UnitRow({ unit, onEdit }: { unit: Unit; onEdit: () => void }) {
  return (
    <div className="flex min-h-9 flex-wrap items-center gap-x-4 gap-y-1">
      <span className="flex min-w-0 flex-wrap items-center gap-2">
        <span className={unit.active ? "w-20 font-mono text-[13px] font-medium text-ink" : "w-20 font-mono text-[13px] font-medium text-ink-3"}>{unit.code}</span>
        <span className={unit.active ? "text-[13.5px] text-ink" : "text-[13.5px] text-ink-3"}>{unit.name}</span>
        {!unit.active && <Badge tint="slate">Inactive</Badge>}
      </span>
      <span className="ml-auto flex items-center gap-3">
        <Badge tint="blue">{unitDecimalText(unit)}</Badge>
        <Button variant="ghost" size="sm" onClick={onEdit} aria-label={`Edit ${unit.name}`}>
          Edit
        </Button>
      </span>
    </div>
  );
}
