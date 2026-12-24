"use client";

import { useEffect, useState } from "react";
import { isApiError, type Salt } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Pagination, SearchInput, Skeleton } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { SALT_PAGE_SIZE, useSalts, useUpdateSalt } from "../queries";
import { searchTerm, statusToActive, type StatusFilter } from "../utils";

/**
 * The salt master (CAT-15): active ingredients by name, searched and paged on the server. Renaming (in the drawer) and
 * making inactive need catalog.item.manage (`canManage`); everyone who can open the page can read. Never deleted. The API
 * refuses a name that already exists in any case or spacing, and a salt that an active composition uses can't go inactive.
 */
export function SaltList({ canManage, status, onRename }: { canManage: boolean; status: StatusFilter; onRename: (salt: Salt) => void }) {
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const update = useUpdateSalt();
  const salts = useSalts({ q, active: statusToActive(status) }, page);
  const total = salts.data?.totalItems ?? 0;

  useEffect(() => setPage(0), [q, status]);

  const toggle = async (s: Salt) => {
    setError(null);
    try {
      await update.mutateAsync({ id: s.id ?? "", body: { name: s.name ?? "", active: !s.active }, version: s.version ?? 0 });
    } catch (e) {
      setError(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? "Someone else changed this salt. The list has been refreshed; try again." : problemMessage(e, "Couldn't save the change."));
    }
  };

  return (
    <section className="flex min-w-0 flex-col gap-3" data-testid="salts" aria-labelledby="salts-heading">
      <h2 id="salts-heading" className="text-[13.5px] font-medium text-ink">
        Salts
      </h2>
      <SearchInput value={search} onChange={setSearch} placeholder="Search salts" label="Search salts" slashToFocus={false} data-testid="salt-search" />
      {error && <Callout tone="critical">{error}</Callout>}
      {salts.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void salts.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(salts.error, "Couldn't load the salts.")}
        </Callout>
      ) : salts.isPending ? (
        <Skeleton className="h-32 rounded-card" />
      ) : (salts.data?.items ?? []).length === 0 ? (
        <EmptyState title={q ? "No salts match." : "No salts yet."} className="rounded-card shadow-[inset_0_0_0_1px_var(--line)]" />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="salt-list">
          {(salts.data?.items ?? []).map((s) => (
            <li key={s.id} className="flex min-h-12 flex-wrap items-center gap-x-3 gap-y-1 px-4 py-2">
              <span className={s.active ? "text-[13.5px] text-ink" : "text-[13.5px] text-ink-3"}>{s.name}</span>
              {!s.active && <Badge tint="slate">Inactive</Badge>}
              {canManage && (
                <span className="ml-auto flex items-center gap-1">
                  <Button variant="ghost" size="sm" onClick={() => onRename(s)} aria-label={`Rename ${s.name}`}>
                    Rename
                  </Button>
                  <Button variant="ghost" size="sm" onClick={() => void toggle(s)}>
                    {s.active ? "Make inactive" : "Make active"}
                  </Button>
                </span>
              )}
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={SALT_PAGE_SIZE} totalItems={total} totalPages={salts.data?.totalPages ?? 0} onPageChange={setPage} busy={salts.isFetching} noun="salts" />
    </section>
  );
}
