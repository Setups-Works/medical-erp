"use client";

import { useEffect, useRef, useState } from "react";
import type { Manufacturer } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Icon, Input, Kbd, PageHeader, Pagination, Segmented, Skeleton } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { MANUFACTURER_PAGE_SIZE, useManufacturers } from "../queries";
import { MIN_SEARCH, companyRoleText, companyUsageText, searchTerm } from "../utils";
import { ManufacturerForm } from "./ManufacturerForm";
import { FormSheet } from "@/components/FormSheet";

type Role = "ALL" | "MANUFACTURER" | "MARKETER";
type Status = "ACTIVE" | "INACTIVE" | "ALL";
const ROLE_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "MANUFACTURER", label: "Manufacturers" },
  { value: "MARKETER", label: "Marketers" },
] as const;
const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;

/**
 * Manufacturer master (/masters/manufacturers, CAT-16): the companies that make or sell medicines, with GSTIN and contact
 * details. Search by name, GSTIN or contact person; filter makers or marketers and status; server paging. Add and edit
 * inline; companies are made inactive, never deleted, and not while an active brand uses them. "/" focuses search. Needs
 * catalog.item.manage (OW BM IM); the API checks every call.
 */
export function ManufacturersScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [role, setRole] = useState<Role>("ALL");
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const searchRef = useRef<HTMLInputElement>(null);
  const companies = useManufacturers({ q, role: role === "ALL" ? undefined : role, active: status === "ALL" ? undefined : status === "ACTIVE" }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("catalog.item.manage");

  useEffect(() => setPage(0), [q, role, status]);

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

  const header = <PageHeader eyebrow="Masters" title="Manufacturers" description="The companies that make or sell medicines, with their GSTIN and contact details." className="mb-0" actions={!denied && <Button onClick={() => setAdding(true)} data-testid="add-manufacturer">Add company</Button>} />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to change manufacturers. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const list = companies.data?.items ?? [];

  return (
    <div className="flex flex-col gap-4">
      {header}
      <div className="flex flex-col gap-3">
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
          <div className="relative flex items-center sm:w-[380px]">
            <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
            <Input ref={searchRef} type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search name, GSTIN or contact" aria-label="Search companies (press /)" className="pr-9 pl-9" data-testid="manufacturer-search" />
            <Kbd className="pointer-events-none absolute right-2 hidden sm:inline-flex">/</Kbd>
          </div>
          <Segmented aria-label="Role" value={role} onValueChange={(v) => setRole(v as Role)} options={ROLE_OPTIONS} />
          <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as Status)} options={STATUS_OPTIONS} />
        </div>
        {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      </div>

      <FormSheet open={adding} title="Add company" onClose={() => setAdding(false)}>
        <ManufacturerForm onDone={() => setAdding(false)} />
      </FormSheet>
      <FormSheet open={editingId !== null} title="Edit company" onClose={() => setEditingId(null)}>
        {list.find((c) => c.id === editingId) && <ManufacturerForm company={list.find((c) => c.id === editingId)} onDone={() => setEditingId(null)} />}
      </FormSheet>

      {companies.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void companies.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(companies.error, "Couldn't load the companies.")}
        </Callout>
      ) : companies.isPending ? (
        <Skeleton className="h-48" />
      ) : list.length === 0 ? (
        <EmptyState title={q || role !== "ALL" || status !== "ACTIVE" ? "No companies match." : "No companies yet."} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="manufacturer-list">
          {list.map((c) => (
            <li key={c.id} className="px-4 py-3">
              <CompanyRow company={c} onEdit={() => setEditingId(c.id ?? null)} />
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={MANUFACTURER_PAGE_SIZE} totalItems={companies.data?.totalItems ?? 0} totalPages={companies.data?.totalPages ?? 0} onPageChange={setPage} busy={companies.isFetching} noun="companies" />
    </div>
  );
}

function CompanyRow({ company, onEdit }: { company: Manufacturer; onEdit: () => void }) {
  const contact = [company.contactPerson, company.phone, company.email].filter(Boolean).join(" · ");
  return (
    <div className="flex min-h-9 flex-wrap items-center gap-x-4 gap-y-1">
      <span className="min-w-0">
        <span className="flex flex-wrap items-center gap-2">
          <span className={company.active ? "text-[13.5px] font-medium text-ink" : "text-[13.5px] font-medium text-ink-3"}>{company.name}</span>
          <Badge tint="blue">{companyRoleText(company)}</Badge>
          {!company.active && <Badge tint="slate">Inactive</Badge>}
          {company.gstin && <span className="font-mono text-[12px] text-ink-3">{company.gstin}</span>}
        </span>
        {contact && <span className="block truncate text-[12.5px] text-ink-3">{contact}</span>}
      </span>
      <span className="ml-auto flex items-center gap-3">
        <span className="text-[12.5px] tabular-nums text-ink-3">{companyUsageText(company)}</span>
        <Button variant="ghost" size="sm" onClick={onEdit} aria-label={`Edit ${company.name}`}>
          Edit
        </Button>
      </span>
    </div>
  );
}
