"use client";

import Link from "next/link";
import { useEffect, useMemo, useRef, useState } from "react";
import type { ItemSummary } from "@meno/api-client";
import { Badge, Button, Callout, EmptyState, Field, Icon, Input, Kbd, PageHeader, Segmented, Select, Skeleton, cn } from "@meno/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ITEM_PAGE_SIZE, useItemOptions, useItems, type ItemFilter } from "../queries";
import { ANY, MIN_SEARCH, NO_SCHEDULE, editItemHref, packText, rangeLabel, scheduleBadge, searchTerm } from "../utils";

type Status = "ACTIVE" | "INACTIVE" | "ALL";
type Picked = { manufacturerId: string; dosageForm: string; schedule: string; status: Status };

const NO_FILTERS: Picked = { manufacturerId: ANY, dosageForm: ANY, schedule: ANY, status: "ACTIVE" };
const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;
const COLUMNS = "grid-cols-[minmax(0,2.4fr)_minmax(0,1.4fr)_minmax(0,1.1fr)_150px]";

/**
 * /masters/items (CAT-01): the medicine master as a list. Search by name, brand, generic name, composition or code;
 * filters for manufacturer, dosage form, schedule ("not set" included, so unconfirmed medicines are easy to find)
 * and status; server paging. Keyboard: "/" puts the cursor in search, Esc clears it. Needs catalog.item.view (the API
 * checks every call). With catalog.item.manage a medicine's name opens Edit medicine; adding comes with Add medicine.
 */
export function MedicinesScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [picked, setPicked] = useState<Picked>(NO_FILTERS);
  const [page, setPage] = useState(0);
  const searchRef = useRef<HTMLInputElement>(null);

  const filter = useMemo<ItemFilter>(
    () => ({
      q,
      manufacturerId: picked.manufacturerId === ANY ? undefined : picked.manufacturerId,
      dosageForm: picked.dosageForm === ANY ? undefined : picked.dosageForm,
      schedule: picked.schedule === ANY ? undefined : picked.schedule,
      status: picked.status,
    }),
    [q, picked],
  );
  const options = useItemOptions();
  const items = useItems(filter, page);
  const list = items.data?.items ?? [];
  const total = items.data?.totalItems ?? 0;
  const totalPages = items.data?.totalPages ?? 0;
  const filtered = Boolean(q) || JSON.stringify(picked) !== JSON.stringify(NO_FILTERS);

  // A new search starts on the first page.
  useEffect(() => setPage(0), [q]);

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

  const pick = (patch: Partial<Picked>) => {
    setPicked((p) => ({ ...p, ...patch }));
    setPage(0);
  };
  const clearAll = () => {
    setSearch("");
    setPicked(NO_FILTERS);
    setPage(0);
  };

  if (!permissions.isPending && !permissions.isError && !permissions.has("catalog.item.view")) {
    return (
      <div className="flex flex-col gap-4">
        <PageHeader eyebrow="Masters" title="Medicines" className="mb-0" />
        <Callout tone="warning">You don&rsquo;t have access to the medicine list. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const manufacturers = [{ value: ANY, label: "All" }, ...(options.data?.manufacturers ?? []).map((m) => ({ value: m.id ?? "", label: m.name ?? "" }))];
  const forms = [{ value: ANY, label: "All" }, ...(options.data?.dosageForms ?? []).map((f) => ({ value: f, label: f }))];
  const schedules = [
    { value: ANY, label: "All" },
    ...(options.data?.schedules ?? []).map((s) => ({ value: s.code ?? "", label: s.label ?? "" })),
    { value: NO_SCHEDULE, label: "Not set yet" },
  ];
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;

  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Masters" title="Medicines" description="Every medicine and product your pharmacy stocks, with its maker, form, pack and schedule." className="mb-0" />

      <div className="flex flex-col gap-3">
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
          <div className="relative flex items-center sm:w-[380px]">
            <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
            <Input
              ref={searchRef}
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Escape") setSearch("");
              }}
              placeholder="Search name, salt or code"
              aria-label="Search medicines (press /)"
              className="pr-9 pl-9"
              data-testid="item-search"
            />
            <Kbd className="pointer-events-none absolute right-2 hidden sm:inline-flex">/</Kbd>
          </div>
          <Segmented aria-label="Status" value={picked.status} onValueChange={(v) => pick({ status: v as Status })} options={STATUS_OPTIONS} />
        </div>
        {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
        <div className="grid grid-cols-2 gap-3 md:grid-cols-[repeat(3,minmax(0,220px))_auto] md:items-end" data-testid="item-filters">
          <Field label="Manufacturer">
            <Select value={picked.manufacturerId} onValueChange={(v) => pick({ manufacturerId: v })} options={manufacturers} />
          </Field>
          <Field label="Dosage form">
            <Select value={picked.dosageForm} onValueChange={(v) => pick({ dosageForm: v })} options={forms} />
          </Field>
          <Field label="Schedule">
            <Select value={picked.schedule} onValueChange={(v) => pick({ schedule: v })} options={schedules} />
          </Field>
          <Button variant="ghost" onClick={clearAll} disabled={!filtered} className="self-end justify-self-start">
            <Icon name="x" />
            Clear filters
          </Button>
        </div>
      </div>

      {items.isError || options.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void Promise.all([items.refetch(), options.refetch()])}>
              Try again
            </Button>
          }
        >
          {problemMessage(items.error ?? options.error, "Couldn't load the medicines.")}
        </Callout>
      ) : (
        <div className="flex flex-col gap-3">
          <ItemList items={list} loading={items.isPending} filtered={filtered} canEdit={permissions.has("catalog.item.manage")} />
          {total > 0 && (
            <div className="flex flex-wrap items-center justify-between gap-2 text-[12.5px] text-ink-3">
              <span aria-live="polite">{rangeLabel(page, ITEM_PAGE_SIZE, total)}</span>
              <div className="flex gap-2">
                <Button variant="outline" size="sm" disabled={page === 0 || items.isFetching} onClick={() => setPage((p) => p - 1)}>
                  <Icon name="arrow-left" />
                  Previous
                </Button>
                <Button variant="outline" size="sm" disabled={page + 1 >= totalPages || items.isFetching} onClick={() => setPage((p) => p + 1)}>
                  Next
                  <Icon name="arrow-right" />
                </Button>
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
}

/** Columns from 768 px; below that two lines per medicine so names are never cut to a few letters. */
function ItemList({ items, loading, filtered, canEdit }: { items: ItemSummary[]; loading: boolean; filtered: boolean; canEdit: boolean }) {
  const wide = useMediaQuery("(min-width: 768px)");
  if (loading) {
    return (
      <div className="flex flex-col gap-2" aria-busy="true" aria-label="Loading">
        {[0, 1, 2, 3].map((i) => (
          <Skeleton key={i} className="h-12" />
        ))}
      </div>
    );
  }
  if (items.length === 0) {
    return <EmptyState className="rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" title={filtered ? "No medicine matches. Try another name or filter." : "No medicines yet."} />;
  }
  return (
    <div className="overflow-hidden rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
      {wide && (
        <div className={cn("grid gap-3 border-b border-line bg-side px-4 py-2 text-[12.5px] font-medium text-ink-3", COLUMNS)} aria-hidden="true">
          <span>Medicine</span>
          <span>Manufacturer</span>
          <span>Form and pack</span>
          <span>Schedule</span>
        </div>
      )}
      <ul className="flex flex-col divide-y divide-line" data-testid="item-list">
        {items.map((item) => {
          const schedule = scheduleBadge(item);
          const pack = [item.dosageForm, packText(item)].filter(Boolean).join(" · ");
          return (
            <li key={item.id} className={cn("px-4 py-2.5", wide ? cn("grid min-h-12 items-center gap-3", COLUMNS) : "flex flex-col gap-1")}>
              <span className="min-w-0">
                <span className="flex items-center gap-2">
                  {canEdit && item.id ? (
                    <Link href={editItemHref(item.id)} className="truncate text-[13.5px] font-medium text-ink underline-offset-2 hover:underline" title="Edit medicine">
                      {item.name}
                    </Link>
                  ) : (
                    <span className="truncate text-[13.5px] font-medium text-ink">{item.name}</span>
                  )}
                  {!item.active && <Badge tint="slate">Inactive</Badge>}
                  {item.code && <span className="shrink-0 font-mono text-[12px] text-ink-4">{item.code}</span>}
                </span>
                {item.composition && <span className="block truncate text-[12.5px] text-ink-3">{item.composition}</span>}
              </span>
              {wide ? (
                <>
                  <span className="truncate text-[13px] text-ink-2">{item.manufacturerName ?? "—"}</span>
                  <span className="truncate text-[13px] text-ink-2">{pack || "—"}</span>
                  <span className="flex flex-wrap items-center gap-1.5">
                    <Badge tint={schedule.tint}>{schedule.label}</Badge>
                    {item.rxRequired && <Badge tint="blue">Rx</Badge>}
                  </span>
                </>
              ) : (
                <span className="flex flex-wrap items-center gap-1.5 text-[12px] text-ink-3">
                  <span className="truncate">{[item.manufacturerName, pack].filter(Boolean).join(" · ")}</span>
                  <Badge tint={schedule.tint}>{schedule.label}</Badge>
                  {item.rxRequired && <Badge tint="blue">Rx</Badge>}
                </span>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}
