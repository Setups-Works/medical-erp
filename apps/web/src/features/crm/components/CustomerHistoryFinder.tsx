"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { Badge, Button, Callout, EmptyState, ListPage, PageHeader, Pagination, SearchInput, Segmented, Skeleton } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { CUSTOMER_PAGE_SIZE, useCustomers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { customerHistoryHref } from "../utils";

type Status = "ACTIVE" | "ALL";
const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "ALL", label: "All" },
] as const;
const DESCRIPTION = "Find a customer and open their bills, returns, prescriptions, what they owe and what they buy again.";

/**
 * Customer history (/crm/customers, CRM-01): find a retail customer and open their full history. Only retail customers have a
 * history, so retailers are not listed. Search by name, code or phone (2+ letters); Enter opens the first match, "/" focuses
 * search, Esc clears it. Needs party.customer.view and sales.invoice.view, as the history itself does; the API checks every call.
 */
export function CustomerHistoryFinder() {
  const router = useRouter();
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [page, setPage] = useState(0);
  const customers = useCustomers({ q, type: "CUSTOMER", active: status === "ALL" ? undefined : true }, page);
  const denied = !permissions.isPending && !permissions.isError && !(permissions.has("party.customer.view") && permissions.has("sales.invoice.view"));
  const list = customers.data?.items ?? [];
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        <PageHeader eyebrow="CRM" title="Customer history" description={DESCRIPTION} className="mb-0" />
        <Callout tone="warning">You don&rsquo;t have permission to see customer history. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  return (
    <ListPage
      eyebrow="CRM"
      title="Customer history"
      description={DESCRIPTION}
      toolbar={
        <form
          className="flex flex-wrap items-center gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            // Only when the rows on screen are the answer to what is typed.
            const first = q === searchTerm(search) && !customers.isPlaceholderData ? list[0] : undefined;
            if (first?.id) router.push(customerHistoryHref(first.id));
          }}
        >
          <SearchInput
            value={search}
            onChange={(v) => {
              setSearch(v);
              setPage(0);
            }}
            placeholder="Search name, code or phone"
            label="Search customers"
            data-testid="history-search"
            className="sm:w-[380px]"
          />
          <Segmented
            aria-label="Status"
            value={status}
            onValueChange={(v) => {
              setStatus(v as Status);
              setPage(0);
            }}
            options={STATUS_OPTIONS}
          />
        </form>
      }
      hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : "Press Enter to open the first match."}
      footer={<Pagination page={page} size={CUSTOMER_PAGE_SIZE} totalItems={customers.data?.totalItems ?? 0} totalPages={customers.data?.totalPages ?? 0} onPageChange={setPage} busy={customers.isFetching} noun="customers" />}
    >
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
        <EmptyState title={q ? "No customers match." : "No customers yet."} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
          {list.map((c) => (
            <li key={c.id} data-testid="history-result">
              <Link href={customerHistoryHref(c.id ?? "")} className="flex min-h-11 flex-wrap items-center gap-x-3 gap-y-1 px-4 py-2 hover:bg-hover focus-visible:bg-hover focus-visible:outline-none">
                <span className={c.active ? "text-[13.5px] font-medium text-ink" : "text-[13.5px] font-medium text-ink-3"}>{c.name}</span>
                {!c.active && <Badge tint="slate">Inactive</Badge>}
                {c.code && <span className="font-mono text-[12px] text-ink-3">{c.code}</span>}
                {c.phone && <span className="ml-auto text-[12.5px] tabular-nums text-ink-3">{c.phone}</span>}
              </Link>
            </li>
          ))}
        </ul>
      )}
    </ListPage>
  );
}
