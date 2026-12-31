"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, formatCount } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { NewButton } from "@/components/NewButton";
import { usePermissions } from "@/hooks/usePermissions";
import { INVOICE_PAGE_SIZE, useInvoices } from "../queries";
import { NEW_INVOICE_HREF, invoiceStatus, orderErrorMessage } from "../utils";
import { InvoiceFigures } from "./InvoiceFigures";
import { InvoicesList } from "./InvoicesList";

const ALL = "ALL";
/** The statuses the API sends for a purchase invoice. */
const STATUSES = ["DRAFT", "POSTED", "REVERSED"];

/**
 * Purchase invoices (/purchase/invoices, PUR-02 list): invoices of every branch newest first, filtered by status, text
 * (our number, the supplier's invoice number or supplier name, 2+ letters) and invoice date, with server paging.
 * Needs purchase.invoice.view; "New purchase invoice" shows with purchase.invoice.create; the API checks every call. "/"
 * focuses search. An invoice opens on /purchase/invoices/new/?id=, where it is posted or reversed.
 */
export function PurchaseInvoicesScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const area = useDocEyebrow("Purchase · supplier bills");
  const canView = permissions.has("purchase.invoice.view");
  const canCreate = permissions.has("purchase.invoice.create");
  const [status, setStatus] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const filter = { status: status === ALL ? undefined : status, q, from: from || undefined, to: to || undefined };
  const invoices = useInvoices(filter, page, canView || permissions.isPending);
  const nAll = useInvoices({}, 0, canView);
  const nDraft = useInvoices({ status: "DRAFT" }, 0, canView);
  const nPosted = useInvoices({ status: "POSTED" }, 0, canView);
  const nReversed = useInvoices({ status: "REVERSED" }, 0, canView);
  const counts: Record<string, number | undefined> = { ALL: nAll.data?.totalItems, DRAFT: nDraft.data?.totalItems, POSTED: nPosted.data?.totalItems, REVERSED: nReversed.data?.totalItems };
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (invoices.isError && isApiError(invoices.error) && invoices.error.status === 403);

  useEffect(() => setPage(0), [q, status, from, to]);

  const statusOptions = [{ value: ALL, label: "All" }, ...STATUSES.map((s) => ({ value: s, label: invoiceStatus(s).label }))];
  const rows = invoices.data?.items ?? [];
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q || status !== ALL || from || to);
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;

  const header = {
    eyebrow: area,
    title: "Purchase invoices",
    actions: canCreate ? (
      <NewButton onClick={() => router.push(NEW_INVOICE_HREF)} data-testid="pi-new">
        New purchase invoice
      </NewButton>
    ) : undefined,
  };

  if (denied) {
    return (
      <ListPage {...header}>
        <div data-testid="pi-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see purchase invoices. Ask the business owner if you need it.</Callout>
        </div>
      </ListPage>
    );
  }

  return (
    <ListPage
      {...header}
      figures={<InvoiceFigures enabled={canView} />}
      toolbar={
        <>
          <SearchInput value={search} onChange={setSearch} placeholder="Search number, supplier or supplier bill" label="Search purchase invoices" data-testid="pi-search" />
          <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions.map((o) => ({ ...o, count: counts[o.value] }))} />
        </>
      }
      hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
      footer={<Pagination page={page} size={INVOICE_PAGE_SIZE} totalItems={invoices.data?.totalItems ?? 0} totalPages={invoices.data?.totalPages ?? 0} onPageChange={setPage} busy={invoices.isFetching} noun="invoices" />}
    >
      <FilterBar canClear={Boolean(from || to)} onClear={() => { setFrom(""); setTo(""); }} data-testid="pi-dates">
        <Field label="Invoice date from" optional>
          <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
        </Field>
        <Field label="Invoice date to" optional>
          <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
        </Field>
      </FilterBar>
      {invoices.isError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void invoices.refetch()}>
              Try again
            </Button>
          }
        >
          {orderErrorMessage(invoices.error, "Couldn't load the purchase invoices.")}
        </Callout>
      ) : (
        <InvoicesList rows={rows} loading={invoices.isPending} filtered={filtered} showBranch={showBranch} />
      )}
    </ListPage>
  );
}
