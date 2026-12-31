"use client";

import { useEffect, useState } from "react";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, EmptyState, Pagination, ReportPage, SearchInput, Segmented, Skeleton, formatCount } from "@marunthagam/ui";
import { returnInspectionFilter } from "@marunthagam/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { RETURN_INSPECTION_PAGE_SIZE, useReturnInspectionOptions, useReturnInspections } from "../returnInspectionQueries";
import {
  INSPECTION_EMPTY,
  INSPECTION_EMPTY_ALL,
  INSPECTION_EMPTY_FILTERED,
  INSPECTION_EMPTY_INSPECTED,
  INSPECTION_MANAGE_PERMISSION,
  INSPECTION_NOT_BUILT,
  INSPECTION_TABS,
  INSPECTION_VIEW_PERMISSION,
  inspectionErrorMessage,
  isInspectionSearchError,
} from "../returnInspectionUtils";
import { ReturnInspectionLineCard } from "./ReturnInspectionLineCard";

const FALLBACK_NOTE_MAX = 200;

/**
 * Return inspection (/returns/inspection, RET-08): the worklist where a pharmacist decides, for each line of a returned
 * sale, whether it is saleable, damaged or expired, before stock goes back. Tabs Pending / Inspected / All with counts of
 * the whole filtered set, a search (return number, customer, invoice, medicine or batch, 2+ letters), server paging.
 * Needs returns.inspection.view to see and returns.inspection.manage to save; the API checks every call. It records the
 * decision only: no stock moves, and putting stock back and the damaged-stock bucket are not built (the page says so).
 * "/" focuses search. The returns themselves are drafted from Create sales return, so the list is empty until then.
 */
export function ReturnInspectionScreen() {
  const permissions = usePermissions();
  const canView = permissions.has(INSPECTION_VIEW_PERMISSION);
  const canManage = permissions.has(INSPECTION_MANAGE_PERMISSION);
  const [status, setStatus] = useState("PENDING");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const [message, setMessage] = useState<string | null>(null);

  const check = returnInspectionFilter.safeParse({ q: search });
  const searchIssue = check.success ? undefined : check.error.issues[0]?.message;
  const list = useReturnInspections({ status, q }, page, canView || permissions.isPending);
  const options = useReturnInspectionOptions(canView);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (list.isError && isApiError(list.error) && list.error.status === 403);

  useEffect(() => setPage(0), [q, status]);

  const header = {
    eyebrow: "Returns",
    title: "Return inspection",
    description: "Decide whether each returned item is saleable, damaged or expired before stock goes back.",
  };
  if (denied) {
    return (
      <ReportPage {...header}>
        <div data-testid="ri-denied">
          <Callout tone="warning">You don&rsquo;t have permission to inspect returned items. Ask the business owner if you need it.</Callout>
        </div>
      </ReportPage>
    );
  }

  const data = list.data;
  const rows = data?.items ?? [];
  const results = options.data?.results ?? [];
  const noteMax = options.data?.noteMaxLength ?? FALLBACK_NOTE_MAX;
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q);
  const counts = data?.summary;
  const tabs = INSPECTION_TABS.map((t) => ({
    value: t.value,
    label: counts ? `${t.label} (${formatCount(t.value === "PENDING" ? (counts.pending ?? 0) : t.value === "INSPECTED" ? (counts.inspected ?? 0) : (counts.pending ?? 0) + (counts.inspected ?? 0))})` : t.label,
  }));
  const empty = filtered ? INSPECTION_EMPTY_FILTERED : status === "INSPECTED" ? INSPECTION_EMPTY_INSPECTED : status === "ALL" ? INSPECTION_EMPTY_ALL : INSPECTION_EMPTY;

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <SearchInput value={search} onChange={setSearch} placeholder="Search return number, customer, invoice, medicine or batch" label="Search returned items" data-testid="ri-search" />
        <Segmented aria-label="Show" value={status} onValueChange={setStatus} options={tabs} />
      </div>
      {searchIssue && search.trim().length > 0 && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
    </div>
  );

  const body = list.isError ? (
    isInspectionSearchError(list.error) ? (
      <Callout tone="warning">{inspectionErrorMessage(list.error, "Type at least 2 letters to search.")}</Callout>
    ) : (
      <Callout
        tone="critical"
        action={
          <Button variant="outline" size="sm" onClick={() => void list.refetch()}>
            Try again
          </Button>
        }
      >
        {inspectionErrorMessage(list.error, "Couldn't load the returned items.")}
      </Callout>
    )
  ) : list.isPending || options.isPending ? (
    <Skeleton className="h-48" />
  ) : rows.length === 0 ? (
    <EmptyState title={empty} />
  ) : (
    <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="ri-list">
      {rows.map((line) => (
        <ReturnInspectionLineCard
          key={`${line.lineId}-${line.version}`}
          line={line}
          results={results}
          noteMax={noteMax}
          canManage={canManage}
          showBranch={showBranch}
          onSaved={setMessage}
          onReload={() => {
            setMessage(null);
            void list.refetch();
          }}
        />
      ))}
    </ul>
  );

  return (
    <ReportPage
      {...header}
      filters={filters}
      footer={<Pagination page={page} size={RETURN_INSPECTION_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="items" />}
    >
      <div data-testid="ri-not-built">
        <Callout tone="info">{INSPECTION_NOT_BUILT}</Callout>
      </div>
      {!canManage && !permissions.isPending && (
        <div data-testid="ri-view-only">
          <Callout tone="warning">You can see returned items but not record a result. Ask the business owner if you need to.</Callout>
        </div>
      )}
      <p className="min-h-5 text-[13px] text-ink-2" role="status" aria-live="polite" data-testid="ri-message">
        {message}
      </p>
      {body}
    </ReportPage>
  );
}
