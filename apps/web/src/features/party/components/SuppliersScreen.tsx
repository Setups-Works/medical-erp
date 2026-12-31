"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import type { Supplier } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Icon, Input, Kbd, PageHeader, Pagination, Segmented, Skeleton } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { SUPPLIER_PAGE_SIZE, useSuppliers } from "../queries";
import { importHref } from "@/features/imports/utils";
import { MsmePayablesCard } from "./MsmePayablesCard";
import { ADD_SUPPLIER_HREF, creditText, supplierHref } from "../utils";

type Status = "ACTIVE" | "INACTIVE" | "ALL";
const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;

/**
 * Supplier list (/masters/suppliers, PTY-01): everyone the pharmacy buys from, with GSTIN, state code, phone and credit
 * days. Search by name, code, GSTIN or phone (2+ letters); status filter; server paging. Each name opens its details. Read-only: suppliers are added
 * by the Add supplier page, which comes later. "/" focuses search, Esc clears it. Needs party.supplier.view (OW BM IM AC);
 * the API checks every call.
 */
export function SuppliersScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [page, setPage] = useState(0);
  const searchRef = useRef<HTMLInputElement>(null);
  const suppliers = useSuppliers({ q, active: status === "ALL" ? undefined : status === "ACTIVE" }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("party.supplier.view");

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

  const addActions = permissions.has("party.supplier.create") ? (
    <>
      {permissions.has("imports.job.manage") && <Button variant="outline" onClick={() => router.push(importHref("suppliers"))} data-testid="import-suppliers">Import suppliers</Button>}
      <Button onClick={() => router.push(ADD_SUPPLIER_HREF)} data-testid="add-supplier">Add supplier</Button>
    </>
  ) : undefined;
  const header = <PageHeader eyebrow="Masters" title="Suppliers" description="Everyone you buy medicines from, with their GSTIN and credit days." className="mb-0" actions={addActions} />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see suppliers. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const list = suppliers.data?.items ?? [];

  return (
    <div className="flex flex-col gap-4">
      {header}
      <MsmePayablesCard />
      <div className="flex flex-col gap-3">
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
          <div className="relative flex items-center sm:w-[380px]">
            <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
            <Input ref={searchRef} type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search name, code, GSTIN or phone" aria-label="Search suppliers (press /)" className="pr-9 pl-9" data-testid="supplier-search" />
            <Kbd className="pointer-events-none absolute right-2 hidden sm:inline-flex">/</Kbd>
          </div>
          <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as Status)} options={STATUS_OPTIONS} />
        </div>
        {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      </div>

      {suppliers.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void suppliers.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(suppliers.error, "Couldn't load the suppliers.")}
        </Callout>
      ) : suppliers.isPending ? (
        <Skeleton className="h-48" />
      ) : list.length === 0 ? (
        q || status !== "ACTIVE" ? (
          <EmptyState title="No suppliers match." />
        ) : (
          <EmptyState title="No suppliers yet." action={<p className="text-[12.5px]">Suppliers can be added once the Add supplier page is ready.</p>} />
        )
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="supplier-list">
          {list.map((s) => (
            <li key={s.id} className="px-4 py-3" data-testid="supplier-row">
              <SupplierRow supplier={s} />
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={SUPPLIER_PAGE_SIZE} totalItems={suppliers.data?.totalItems ?? 0} totalPages={suppliers.data?.totalPages ?? 0} onPageChange={setPage} busy={suppliers.isFetching} noun="suppliers" />
    </div>
  );
}

function SupplierRow({ supplier }: { supplier: Supplier }) {
  const credit = creditText(supplier);
  return (
    <div className="flex min-h-9 flex-wrap items-center gap-x-4 gap-y-1">
      <span className="min-w-0">
        <span className="flex flex-wrap items-center gap-2">
          <Link href={supplierHref(supplier.id ?? "")} className={supplier.active ? "rounded-ctl text-[13.5px] font-medium text-ink hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring" : "rounded-ctl text-[13.5px] font-medium text-ink-3 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"}>
            {supplier.name}
          </Link>
          {!supplier.active && <Badge tint="slate">Inactive</Badge>}
          {supplier.code && <span className="font-mono text-[12px] text-ink-3">{supplier.code}</span>}
          {supplier.gstin && <span className="font-mono text-[12px] text-ink-3">{supplier.gstin}</span>}
        </span>
        {(supplier.stateCode || supplier.phone) && (
          <span className="block truncate text-[12.5px] text-ink-3">{[supplier.stateCode && `State ${supplier.stateCode}`, supplier.phone].filter(Boolean).join(" · ")}</span>
        )}
      </span>
      {credit && <span className="ml-auto text-[12.5px] tabular-nums text-ink-3">{credit}</span>}
    </div>
  );
}
