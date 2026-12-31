"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, Select, formatCount, StatStrip } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useSupplier } from "@/features/party/queries";
import { supplierHref } from "@/features/party/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { NewButton } from "@/components/NewButton";
import { usePermissions } from "@/hooks/usePermissions";
import { RETURN_PAGE_SIZE, useReturnOptions, useReturns } from "../queries";
import { NEW_RETURN_HREF, RETURNS_HREF, returnErrorMessage, returnStatus } from "../utils";
import { ReturnDrawer } from "./ReturnDrawer";
import { ReturnsList } from "./ReturnsList";

const ALL = "ALL";
const FALLBACK_STATUSES = ["DRAFT", "POSTED", "CANCELLED"];

/**
 * Supplier returns (/purchase/returns, RET-03): the history of goods returned to suppliers, newest first, filtered by
 * status, reason, text (return number or supplier name, 2+ letters) and return date, with server paging. A row opens a
 * read-only drawer with its batch-wise lines. `?supplier=<id>` shows one supplier's returns (the link from Supplier
 * details) with a chip to clear it. Needs returns.purchase.view; the API checks every call. "/" focuses search. New
 * returns are drafts (/purchase/returns/new). A draft is posted from its drawer.
 */
export function SupplierReturnsScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const area = useDocEyebrow("Purchase");
  const canView = permissions.has("returns.purchase.view");
  const supplierId = useSearchParams().get("supplier") ?? "";
  const supplier = useSupplier(supplierId);
  const [status, setStatus] = useState(ALL);
  const [reason, setReason] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const filter = { status: status === ALL ? undefined : status, supplierId: supplierId || undefined, reason: reason === ALL ? undefined : reason, q, from: from || undefined, to: to || undefined };
  const returns = useReturns(filter, page, canView || permissions.isPending);
  const options = useReturnOptions(canView);
  const nAll = useReturns({}, 0, canView);
  const nDraft = useReturns({ status: "DRAFT" }, 0, canView);
  const nPosted = useReturns({ status: "POSTED" }, 0, canView);
  const nCancelled = useReturns({ status: "CANCELLED" }, 0, canView);
  const counts: Record<string, number | undefined> = { ALL: nAll.data?.totalItems, DRAFT: nDraft.data?.totalItems, POSTED: nPosted.data?.totalItems, CANCELLED: nCancelled.data?.totalItems };
  const [openId, setOpenId] = useState<string | null>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (returns.isError && isApiError(returns.error) && returns.error.status === 403);

  useEffect(() => setPage(0), [q, status, reason, from, to, supplierId]);

  const statuses = options.data?.statuses?.length ? options.data.statuses : FALLBACK_STATUSES;
  const statusOptions = [{ value: ALL, label: "All" }, ...statuses.map((s) => ({ value: s, label: returnStatus(s).label }))];
  const reasonOptions = [{ value: ALL, label: "Any reason" }, ...(options.data?.reasons ?? []).map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))];
  const rows = returns.data?.items ?? [];
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q || status !== ALL || reason !== ALL || from || to || supplierId);
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const clearable = Boolean(from || to || reason !== ALL);

  const header = {
    eyebrow: area,
    title: "Supplier returns",
    actions: permissions.has("returns.purchase.manage") ? (
      <NewButton onClick={() => router.push(NEW_RETURN_HREF)} data-testid="ret-new">
        New purchase return
      </NewButton>
    ) : undefined,
  };

  if (denied) {
    return (
      <ListPage {...header}>
        <div data-testid="ret-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see supplier returns. Ask the business owner if you need it.</Callout>
        </div>
      </ListPage>
    );
  }

  return (
    <>
      <ListPage
        {...header}
        figures={<StatStrip data-testid="ret-figures" stats={[
          { label: "Drafts", value: counts.DRAFT === undefined ? undefined : formatCount(counts.DRAFT), hint: "not posted yet" },
          { label: "Posted", value: counts.POSTED === undefined ? undefined : formatCount(counts.POSTED), hint: "debited to suppliers" },
          { label: "Cancelled", value: counts.CANCELLED === undefined ? undefined : formatCount(counts.CANCELLED), hint: "dropped" },
          { label: "All returns", value: counts.ALL === undefined ? undefined : formatCount(counts.ALL), hint: "every branch" },
        ]} />}
        toolbar={
          <>
            <SearchInput value={search} onChange={setSearch} placeholder="Search return number or supplier" label="Search supplier returns" data-testid="ret-search" />
            <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions.map((o) => ({ ...o, count: counts[o.value] }))} />
          </>
        }
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={<Pagination page={page} size={RETURN_PAGE_SIZE} totalItems={returns.data?.totalItems ?? 0} totalPages={returns.data?.totalPages ?? 0} onPageChange={setPage} busy={returns.isFetching} noun="returns" />}
        note={
          <span data-testid="ret-not-built">
          A draft is a record only. Open it to post it.
          </span>
        }
      >
        {supplierId && (
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink" data-testid="ret-supplier-chip">
            Showing returns to
            <strong className="font-medium">{supplier.data?.name ?? (supplier.isError ? "this supplier" : "…")}</strong>
            <Button variant="outline" size="sm" onClick={() => router.push(RETURNS_HREF)} data-testid="ret-supplier-clear">
              Show all suppliers
            </Button>
            {supplier.data?.id && (
              <Link href={supplierHref(supplier.data.id)} className="text-[13px] underline">
                Supplier details
              </Link>
            )}
          </p>
        )}
        <FilterBar canClear={clearable} onClear={() => { setFrom(""); setTo(""); setReason(ALL); }} data-testid="ret-filters">
          <Field label="Reason" optional>
            <Select value={reason} onValueChange={setReason} options={reasonOptions} />
          </Field>
          <Field label="Returned from" optional>
            <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
          </Field>
          <Field label="Returned to" optional>
            <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
          </Field>
        </FilterBar>
        {returns.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void returns.refetch()} data-testid="ret-retry">
                Try again
              </Button>
            }
          >
            {returnErrorMessage(returns.error, "Couldn't load the supplier returns.")}
          </Callout>
        ) : (
          <ReturnsList rows={rows} loading={returns.isPending} filtered={filtered} showBranch={showBranch} onOpen={(r) => setOpenId(r.id ?? null)} />
        )}
      </ListPage>

      <ReturnDrawer id={openId} onClose={() => setOpenId(null)} />
    </>
  );
}
