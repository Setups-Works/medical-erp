"use client";

import { useEffect, useRef, useState } from "react";
import type { Brand } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Field, Icon, Input, Kbd, PageHeader, Pagination, Segmented, Select, Skeleton } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { BRAND_PAGE_SIZE, useBrandOptions, useBrands } from "../queries";
import { ANY, MIN_SEARCH, brandCompanies, searchTerm } from "../utils";
import { BrandForm } from "./BrandForm";
import { FormSheet } from "@/components/FormSheet";

type Status = "ACTIVE" | "INACTIVE" | "ALL";
const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;

/**
 * Brand master (/masters/brands, CAT-16): brand names with the company that makes them and the company that sells them,
 * both picked from the manufacturer master. Search by name, filter by company and status, server paging. Add and edit
 * inline; brands are made inactive, never deleted. "/" focuses search. Needs catalog.item.manage (OW BM IM); the API
 * checks every call. Medicines keep their brand as text for now: the count on each row is the medicines whose brand
 * text matches the name.
 */
export function BrandsScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [company, setCompany] = useState(ANY);
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const searchRef = useRef<HTMLInputElement>(null);
  const options = useBrandOptions();
  const brands = useBrands({ q, companyId: company === ANY ? undefined : company, active: status === "ALL" ? undefined : status === "ACTIVE" }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("catalog.item.manage");

  useEffect(() => setPage(0), [q, company, status]);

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

  const header = <PageHeader eyebrow="Masters" title="Brands" description="Brand names, the company that makes each one and the company that sells it." className="mb-0" actions={!denied && <Button onClick={() => setAdding(true)} data-testid="add-brand">Add brand</Button>} />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to change brands. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const companies = [{ value: ANY, label: "All" }, ...(options.data?.manufacturers ?? []).map((m) => ({ value: m.id ?? "", label: m.name ?? "" }))];
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const list = brands.data?.items ?? [];

  return (
    <div className="flex flex-col gap-4">
      {header}
      <div className="flex flex-col gap-3">
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
          <div className="relative flex items-center sm:w-[380px]">
            <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
            <Input ref={searchRef} type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search brands" aria-label="Search brands (press /)" className="pr-9 pl-9" data-testid="brand-search" />
            <Kbd className="pointer-events-none absolute right-2 hidden sm:inline-flex">/</Kbd>
          </div>
          <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as Status)} options={STATUS_OPTIONS} />
        </div>
        {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
        <div className="max-w-[260px]">
          <Field label="Company">
            <Select value={company} onValueChange={setCompany} options={companies} />
          </Field>
        </div>
      </div>

      <FormSheet open={adding && !!options.data} title="Add brand" onClose={() => setAdding(false)}>
        {options.data && <BrandForm options={options.data} onDone={() => setAdding(false)} />}
      </FormSheet>
      <FormSheet open={editingId !== null && !!options.data} title="Edit brand" onClose={() => setEditingId(null)}>
        {options.data && list.find((b) => b.id === editingId) && <BrandForm brand={list.find((b) => b.id === editingId)} options={options.data} onDone={() => setEditingId(null)} />}
      </FormSheet>

      {brands.isError || options.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void Promise.all([brands.refetch(), options.refetch()])}>
              Try again
            </Button>
          }
        >
          {problemMessage(brands.error ?? options.error, "Couldn't load the brands.")}
        </Callout>
      ) : brands.isPending || options.isPending ? (
        <Skeleton className="h-48" />
      ) : list.length === 0 ? (
        <EmptyState title={q || company !== ANY || status !== "ACTIVE" ? "No brands match." : "No brands yet."} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="brand-list">
          {list.map((b) => (
            <li key={b.id} className="px-4 py-3">
              <BrandRow brand={b} onEdit={() => setEditingId(b.id ?? null)} />
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={BRAND_PAGE_SIZE} totalItems={brands.data?.totalItems ?? 0} totalPages={brands.data?.totalPages ?? 0} onPageChange={setPage} busy={brands.isFetching} noun="brands" />
    </div>
  );
}

function BrandRow({ brand, onEdit }: { brand: Brand; onEdit: () => void }) {
  const companies = brandCompanies(brand);
  return (
    <div className="flex min-h-9 flex-wrap items-center gap-x-4 gap-y-1">
      <span className="min-w-0">
        <span className="flex items-center gap-2">
          <span className={brand.active ? "text-[13.5px] font-medium text-ink" : "text-[13.5px] font-medium text-ink-3"}>{brand.name}</span>
          {!brand.active && <Badge tint="slate">Inactive</Badge>}
        </span>
        {companies && <span className="block truncate text-[12.5px] text-ink-3">{companies}</span>}
      </span>
      <span className="ml-auto flex items-center gap-3">
        <span className="text-[12.5px] tabular-nums text-ink-3">{brand.itemCount === 1 ? "1 medicine" : `${brand.itemCount ?? 0} medicines`}</span>
        <Button variant="ghost" size="sm" onClick={onEdit} aria-label={`Edit ${brand.name}`}>
          Edit
        </Button>
      </span>
    </div>
  );
}
