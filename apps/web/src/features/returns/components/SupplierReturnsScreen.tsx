"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { isApiError } from "@meno/api-client";
import { Button, Callout, DatePicker, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, Select } from "@meno/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useSupplier } from "@/features/party/queries";
import { supplierHref } from "@/features/party/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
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
 * returns are drafts (/purchase/returns/new). Not built yet: posting a return and its debit note.
 */
export function SupplierReturnsScreen() {
  const router = useRouter();
  const permissions = usePermissions();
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
    eyebrow: "Purchase",
    title: "Supplier returns",
    description: "Goods you are sending back to your suppliers, and where each return stands.",
    actions: permissions.has("returns.purchase.manage") ? (
      <Button onClick={() => router.push(NEW_RETURN_HREF)} data-testid="ret-new">
        New purchase return
      </Button>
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
        toolbar={
          <>
            <SearchInput value={search} onChange={setSearch} placeholder="Search return number or supplier" label="Search supplier returns" data-testid="ret-search" />
            <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions} />
          </>
        }
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={<Pagination page={page} size={RETURN_PAGE_SIZE} totalItems={returns.data?.totalItems ?? 0} totalPages={returns.data?.totalPages ?? 0} onPageChange={setPage} busy={returns.isFetching} noun="returns" />}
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
        <p className="text-[12.5px] text-ink-3" data-testid="ret-not-built">
          A draft is a record only. Not built yet: posting a return (taking the stock out) and its debit note.
        </p>
      </ListPage>

      <ReturnDrawer id={openId} onClose={() => setOpenId(null)} />
    </>
  );
}
