"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import type { Customer } from "@meno/api-client";
import { Badge, Button, Callout, EmptyState, Icon, Input, Kbd, PageHeader, Pagination, Segmented, Skeleton } from "@meno/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { CUSTOMER_PAGE_SIZE, useCustomers } from "../queries";
import { creditText, customerHref, partyTypeLabel } from "../utils";

type Status = "ACTIVE" | "INACTIVE" | "ALL";
type Kind = "ALL" | "CUSTOMER" | "RETAILER";
const KIND_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "CUSTOMER", label: "Customers" },
  { value: "RETAILER", label: "Retailers" },
] as const;
const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;

/**
 * Customer list (/masters/customers, PTY-02 / PTY-03): retail customers and wholesale retailers together, with GSTIN, state
 * code, phone and credit days. Search by name, code, GSTIN or phone (2+ letters); type and status filters; server paging. Each name opens its details. Read-only: customers are added
 * by the Add customer page, which comes later. "/" focuses search, Esc clears it. Needs party.customer.view (OW BM PH BO AC);
 * the API checks every call.
 */
export function CustomersScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [kind, setKind] = useState<Kind>("ALL");
  const [page, setPage] = useState(0);
  const searchRef = useRef<HTMLInputElement>(null);
  const customers = useCustomers({ q, type: kind === "ALL" ? undefined : kind, active: status === "ALL" ? undefined : status === "ACTIVE" }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("party.customer.view");

  useEffect(() => setPage(0), [q, kind, status]);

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

  const header = <PageHeader eyebrow="Masters" title="Customers" description="Retail customers and the retailers you sell to, with their GSTIN and credit days." className="mb-0" />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see customers. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const list = customers.data?.items ?? [];

  return (
    <div className="flex flex-col gap-4">
      {header}
      <div className="flex flex-col gap-3">
        <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
          <div className="relative flex items-center sm:w-[380px]">
            <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
            <Input ref={searchRef} type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search name, code, GSTIN or phone" aria-label="Search customers (press /)" className="pr-9 pl-9" data-testid="customer-search" />
            <Kbd className="pointer-events-none absolute right-2 hidden sm:inline-flex">/</Kbd>
          </div>
          <Segmented aria-label="Type" value={kind} onValueChange={(v) => setKind(v as Kind)} options={KIND_OPTIONS} />
          <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as Status)} options={STATUS_OPTIONS} />
        </div>
        {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      </div>

      {customers.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void customers.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(customers.error, "Couldn't load the customers.")}
        </Callout>
      ) : customers.isPending ? (
        <Skeleton className="h-48" />
      ) : list.length === 0 ? (
        q || kind !== "ALL" || status !== "ACTIVE" ? (
          <EmptyState title="No customers match." />
        ) : (
          <EmptyState title="No customers yet." action={<p className="text-[12.5px]">Customers can be added once the Add customer page is ready.</p>} />
        )
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="customer-list">
          {list.map((c) => (
            <li key={c.id} className="px-4 py-3" data-testid="customer-row">
              <CustomerRow customer={c} />
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={CUSTOMER_PAGE_SIZE} totalItems={customers.data?.totalItems ?? 0} totalPages={customers.data?.totalPages ?? 0} onPageChange={setPage} busy={customers.isFetching} noun="customers" />
    </div>
  );
}

function CustomerRow({ customer }: { customer: Customer }) {
  const credit = creditText(customer);
  return (
    <div className="flex min-h-9 flex-wrap items-center gap-x-4 gap-y-1">
      <span className="min-w-0">
        <span className="flex flex-wrap items-center gap-2">
          <Link href={customerHref(customer.id ?? "")} className={customer.active ? "rounded-ctl text-[13.5px] font-medium text-ink hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring" : "rounded-ctl text-[13.5px] font-medium text-ink-3 hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"}>
            {customer.name}
          </Link>
          {customer.type === "RETAILER" && <Badge tint="slate">{partyTypeLabel(customer.type)}</Badge>}
          {!customer.active && <Badge tint="slate">Inactive</Badge>}
          {customer.code && <span className="font-mono text-[12px] text-ink-3">{customer.code}</span>}
          {customer.gstin && <span className="font-mono text-[12px] text-ink-3">{customer.gstin}</span>}
        </span>
        {(customer.stateCode || customer.phone) && (
          <span className="block truncate text-[12.5px] text-ink-3">{[customer.stateCode && `State ${customer.stateCode}`, customer.phone].filter(Boolean).join(" · ")}</span>
        )}
      </span>
      {credit && <span className="ml-auto text-[12.5px] tabular-nums text-ink-3">{credit}</span>}
    </div>
  );
}
