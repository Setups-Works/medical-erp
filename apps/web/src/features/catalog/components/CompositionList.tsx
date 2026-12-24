"use client";

import { useEffect, useState } from "react";
import { isApiError, type Composition } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Pagination, SearchInput, Skeleton } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { SALT_PAGE_SIZE, useCompositions, useSetCompositionActive } from "../queries";
import { MIN_SEARCH, searchTerm, statusToActive, type StatusFilter } from "../utils";

/**
 * Compositions (CAT-15): sets of salts, each with a strength and a unit, such as "Paracetamol 650 mg". The same salts,
 * strengths and units are stored once, whatever the order: the API answers "already in the list". A composition can't
 * be edited (its lines are what it is): add a new one and make the old one inactive. Changing needs catalog.item.manage.
 */
export function CompositionList({ canManage, status }: { canManage: boolean; status: StatusFilter }) {
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const setActive = useSetCompositionActive();
  const compositions = useCompositions({ q, active: statusToActive(status) }, page);

  useEffect(() => setPage(0), [q, status]);

  const toggle = async (c: Composition) => {
    setError(null);
    try {
      await setActive.mutateAsync({ id: c.id ?? "", active: !c.active, version: c.version ?? 0 });
    } catch (e) {
      setError(isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? "Someone else changed this composition. The list has been refreshed; try again." : problemMessage(e, "Couldn't save the change."));
    }
  };

  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;

  return (
    <section className="flex min-w-0 flex-col gap-3" data-testid="compositions" aria-labelledby="compositions-heading">
      <h2 id="compositions-heading" className="text-[13.5px] font-medium text-ink">
        Compositions
      </h2>
      <SearchInput value={search} onChange={setSearch} placeholder="Search by salt" label="Search compositions by salt" slashToFocus={false} data-testid="composition-search" />
      {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      {error && <Callout tone="critical">{error}</Callout>}
      {compositions.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void compositions.refetch()}>
              Try again
            </Button>
          }
        >
          {problemMessage(compositions.error, "Couldn't load the compositions.")}
        </Callout>
      ) : compositions.isPending ? (
        <Skeleton className="h-32 rounded-card" />
      ) : (compositions.data?.items ?? []).length === 0 ? (
        <EmptyState title={q ? "No compositions match." : "No compositions yet."} className="rounded-card shadow-[inset_0_0_0_1px_var(--line)]" />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="composition-list">
          {(compositions.data?.items ?? []).map((c) => (
            <li key={c.id} className="flex min-h-12 flex-wrap items-center gap-x-3 gap-y-1 px-4 py-2">
              <span className={c.active ? "text-[13.5px] text-ink" : "text-[13.5px] text-ink-3"}>{c.name}</span>
              {!c.active && <Badge tint="slate">Inactive</Badge>}
              {canManage && (
                <Button variant="ghost" size="sm" className="ml-auto" onClick={() => void toggle(c)}>
                  {c.active ? "Make inactive" : "Make active"}
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} size={SALT_PAGE_SIZE} totalItems={compositions.data?.totalItems ?? 0} totalPages={compositions.data?.totalPages ?? 0} onPageChange={setPage} busy={compositions.isFetching} noun="compositions" />
    </section>
  );
}
