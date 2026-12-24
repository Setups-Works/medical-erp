"use client";

import { useEffect, useState } from "react";
import { isApiError } from "@marunthagam/api-client";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Button, Callout, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, Segmented, Select, formatCount, formatMoney } from "@marunthagam/ui";
import { salesReturnFilter } from "@marunthagam/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useShortcut } from "@/hooks/useGoToShortcuts";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { usePermissions } from "@/hooks/usePermissions";
import { SALES_RETURN_PAGE_SIZE, useSalesReturnOptions, useSalesReturns } from "../salesReturnQueries";
import { NEW_SALES_RETURN_HREF, NOT_BUILT_YET, SALES_RETURN_PERMISSION, actionLabel, isDateRangeError, salesReturnErrorMessage } from "../salesReturnUtils";
import { returnStatus } from "../utils";
import { SalesReturnDrawer } from "./SalesReturnDrawer";
import { SalesReturnsList } from "./SalesReturnsList";

const ALL = "ALL";
const FALLBACK_STATUSES = ["DRAFT", "POSTED", "CANCELLED"];

/**
 * Sales returns (/sales/returns, RET-01 "Return management"): the history of goods customers brought back, newest first,
 * filtered by status and reason (both lists come from the API), text (return number, customer name or invoice number, 2+
 * letters) and return date, with server paging and the Returns / Net refunded / Drafts figures of the whole filtered set.
 * Zod `salesReturnFilter` checks from <= to. A row opens a read-only drawer with its lines. Needs returns.sales.view; the
 * API checks every call. "/" focuses search. "New sales return" is a link to /sales/returns/new when the API says it is
 * available (returns.sales.manage); it saves a draft, posted from its details
 * GST) and exchange. Exchange is disabled with the API's reason.
 */
export function SalesReturnsScreen() {
  const permissions = usePermissions();
  const router = useRouter();
  const area = useDocEyebrow("Sales");
  const canView = permissions.has(SALES_RETURN_PERMISSION);
  const [status, setStatus] = useState(ALL);
  const [reason, setReason] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [openId, setOpenId] = useState<string | null>(null);

  const check = salesReturnFilter.safeParse({ q: search, status: status === ALL ? "" : status, reason: reason === ALL ? "" : reason, from, to });
  const issue = (field: string) => (check.success ? undefined : check.error.issues.find((i) => i.path[0] === field)?.message);
  const datesOk = !issue("from") && !issue("to");
  const filter = { q, status: status === ALL ? undefined : status, reason: reason === ALL ? undefined : reason, from: from || undefined, to: to || undefined };
  const returns = useSalesReturns(filter, page, (canView || permissions.isPending) && datesOk);
  const options = useSalesReturnOptions(canView);
  const nAll = useSalesReturns({}, 0, canView);
  const nDraft = useSalesReturns({ status: "DRAFT" }, 0, canView);
  const nPosted = useSalesReturns({ status: "POSTED" }, 0, canView);
  const nCancelled = useSalesReturns({ status: "CANCELLED" }, 0, canView);
  const counts: Record<string, number | undefined> = { ALL: nAll.data?.totalItems, DRAFT: nDraft.data?.totalItems, POSTED: nPosted.data?.totalItems, CANCELLED: nCancelled.data?.totalItems };
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (returns.isError && isApiError(returns.error) && returns.error.status === 403);

  useEffect(() => setPage(0), [q, status, reason, from, to]);

  const data = returns.data;
  const canCreate = (data?.actions ?? []).some((a) => a.key === "NEW_RETURN" && a.available);
  useShortcut("list.create-new-same", () => router.push(NEW_SALES_RETURN_HREF), canCreate);
  const header = {
    eyebrow: area,
    title: "Sales returns",
    actions: (
      <div className="flex flex-wrap items-center gap-2" data-testid="sr-header-actions">
        {(data?.actions ?? []).map((a) =>
          a.key === "NEW_RETURN" && a.available ? (
            <Link key={a.key} href={NEW_SALES_RETURN_HREF} className="inline-flex h-9 items-center justify-center rounded-ctl bg-accent px-4 text-[13.5px] font-medium text-paper hover:opacity-90 pointer-coarse:h-10" data-testid="sr-action-btn-new_return">
              {actionLabel(a.key)}
              <kbd aria-hidden className="ml-2 hidden rounded-xs font-mono text-[11px] font-normal opacity-70 sm:inline">C</kbd>
            </Link>
          ) : (
          <Button key={a.key} variant={a.key === "NEW_RETURN" ? "default" : "outline"} disabled={!a.available} title={a.available ? undefined : `${NOT_BUILT_YET}${a.reason ? `: ${a.reason}` : ""}`} data-testid={`sr-action-btn-${(a.key ?? "").toLowerCase()}`}>
            {actionLabel(a.key)}
          </Button>
          ),
        )}
      </div>
    ),
  };
  if (denied) {
    return (
      <ReportPage {...header} actions={undefined}>
        <div data-testid="sr-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see sales returns. Ask the business owner if you need it.</Callout>
        </div>
      </ReportPage>
    );
  }

  const statuses = options.data?.statuses?.length ? options.data.statuses : FALLBACK_STATUSES;
  const statusOptions = [{ value: ALL, label: "All" }, ...statuses.map((s) => ({ value: s, label: returnStatus(s).label }))];
  const reasonOptions = [{ value: ALL, label: "Any reason" }, ...(options.data?.reasons ?? []).map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))];
  const rows = data?.items ?? [];
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q || status !== ALL || reason !== ALL || from || to);
  const searchError = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const figures = data?.summary
    ? [
        { label: "Returns", value: formatCount(data.summary.returnCount ?? 0) },
        { label: "Net refunded", value: formatMoney(data.summary.netTotal ?? "0"), hint: "Posted returns only" },
        { label: "Drafts", value: formatCount(data.summary.draftCount ?? 0) },
      ]
    : undefined;

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <SearchInput value={search} onChange={setSearch} placeholder="Search return number, customer or invoice" label="Search sales returns" data-testid="sr-search" />
        <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions.map((o) => ({ ...o, count: counts[o.value] }))} />
      </div>
      {searchError && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      <FilterBar canClear={Boolean(from || to || reason !== ALL)} onClear={() => { setFrom(""); setTo(""); setReason(ALL); }} data-testid="sr-filters">
        <Field label="Reason" optional>
          <Select value={reason} onValueChange={setReason} options={reasonOptions} />
        </Field>
        <Field label="Returned from" optional error={issue("from")}>
          <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
        </Field>
        <Field label="Returned to" optional error={issue("to")}>
          <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
        </Field>
      </FilterBar>
    </div>
  );

  const body = !datesOk ? (
    <Callout tone="warning">{issue("from") ?? issue("to")}</Callout>
  ) : returns.isError ? (
    isDateRangeError(returns.error) ? (
      <div data-testid="sr-range-error">
        <Callout tone="warning">{salesReturnErrorMessage(returns.error, "Pick a valid period.")}</Callout>
      </div>
    ) : (
      <Callout
        tone="critical"
        action={
          <Button variant="outline" size="sm" onClick={() => void returns.refetch()}>
            Try again
          </Button>
        }
      >
        {salesReturnErrorMessage(returns.error, "Couldn't load the sales returns.")}
      </Callout>
    )
  ) : (
    <SalesReturnsList rows={rows} loading={returns.isPending} filtered={filtered} showBranch={showBranch} onOpen={(r) => setOpenId(r.id ?? null)} />
  );

  return (
    <>
      <ReportPage
        {...header}
        filters={filters}
        figures={figures}
        footer={<Pagination page={page} size={SALES_RETURN_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={returns.isFetching} noun="returns" />}
      >
        {body}
        <section className="flex flex-col gap-2" aria-label="Not built yet" data-testid="sr-actions">
          <h2 className="text-[13px] font-medium text-ink">{NOT_BUILT_YET}</h2>
          <ul className="flex flex-col gap-1">
            {(data?.actions ?? []).filter((a) => !a.available).map((a) => (
              <li key={a.key} className="text-[12.5px] text-ink-3" data-testid={`sr-action-${(a.key ?? "").toLowerCase()}`}>
                <span className="font-medium text-ink-2">{actionLabel(a.key)}</span>
                {a.reason ? `: ${a.reason}` : ""}
              </li>
            ))}
          </ul>
          <p className="mt-3 text-center text-[12px] text-ink-4" data-testid="sr-not-built">
            A new return saves a draft. Open it to post it: saleable stock goes back and a credit note is raised. Exchange is not built yet.
          </p>
        </section>
      </ReportPage>
      <SalesReturnDrawer id={openId} onClose={() => setOpenId(null)} />
    </>
  );
}
