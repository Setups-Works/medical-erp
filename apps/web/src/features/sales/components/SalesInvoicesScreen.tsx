"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import Link from "next/link";
import { isApiError } from "@meno/api-client";
import { Button, Callout, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, Segmented, formatCount, formatMoney } from "@meno/ui";
import { salesInvoiceFilter } from "@meno/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { NewButton } from "@/components/NewButton";
import { usePermissions } from "@/hooks/usePermissions";
import { SALES_INVOICE_PAGE_SIZE, useSalesInvoices } from "../queries";
import { NOT_BUILT_YET, SALES_INVOICE_PERMISSION, actionLabel, isDateRangeError, salesInvoiceErrorMessage } from "../utils";
import { SalesInvoiceList } from "./SalesInvoiceList";

type StatusChoice = "ALL" | "POSTED" | "CANCELLED";
const STATUS_OPTIONS: { value: StatusChoice; label: string }[] = [
  { value: "ALL", label: "All" },
  { value: "POSTED", label: "Posted" },
  { value: "CANCELLED", label: "Cancelled" },
];

/**
 * Sales invoices (/sales/invoices, POS-20 list): invoices of every branch newest first, filtered by status (All / Posted /
 * Cancelled, drafts are never listed), text (invoice number, customer name or GSTIN, 2+ letters) and invoice date, with
 * server paging and the Invoices / Net sales / Cancelled figures of the whole filtered set. Zod `salesInvoiceFilter` checks
 * from <= to; the longest period is a server setting, so the API's own message is shown. Read only: needs
 * sales.invoice.view, the API checks every call. "/" focuses search. Not built yet: counter billing (so the list is empty
 * until then), Reprint, Share and Cancel (shown disabled with the API's reason). No branch filter: the
 * branch list needs a permission a counter user does not have.
 */
export function SalesInvoicesScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const area = useDocEyebrow("Sales");
  const canView = permissions.has(SALES_INVOICE_PERMISSION);
  const [status, setStatus] = useState<StatusChoice>("ALL");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);

  const check = salesInvoiceFilter.safeParse({ q: search, status, from, to });
  const issue = (field: string) => (check.success ? undefined : check.error.issues.find((i) => i.path[0] === field)?.message);
  const datesOk = !issue("from") && !issue("to");
  const filter = { q, status: status === "ALL" ? undefined : status, from: from || undefined, to: to || undefined };
  const invoices = useSalesInvoices(filter, page, (canView || permissions.isPending) && datesOk);
  const nAll = useSalesInvoices({}, 0, canView);
  const nPosted = useSalesInvoices({ status: "POSTED" }, 0, canView);
  const nCancelled = useSalesInvoices({ status: "CANCELLED" }, 0, canView);
  const counts: Record<string, number | undefined> = { ALL: nAll.data?.totalItems, POSTED: nPosted.data?.totalItems, CANCELLED: nCancelled.data?.totalItems };
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (invoices.isError && isApiError(invoices.error) && invoices.error.status === 403);

  useEffect(() => setPage(0), [q, status, from, to]);

  const header = { eyebrow: area, title: "Sales invoices" };
  if (denied) {
    return (
      <ReportPage {...header}>
        <div data-testid="si-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see sales invoices. Ask the business owner if you need it.</Callout>
        </div>
      </ReportPage>
    );
  }

  const data = invoices.data;
  const rows = data?.items ?? [];
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q || status !== "ALL" || from || to);
  const searchError = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const figures = data?.summary
    ? [
        { label: "Invoices", value: formatCount(data.summary.invoiceCount ?? 0) },
        { label: "Net sales", value: formatMoney(data.summary.netTotal ?? "0"), hint: "Cancelled invoices left out" },
        { label: "Cancelled", value: formatCount(data.summary.cancelledCount ?? 0) },
      ]
    : undefined;

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <SearchInput value={search} onChange={setSearch} placeholder="Search invoice number, customer or GSTIN" label="Search sales invoices" data-testid="si-search" />
        <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as StatusChoice)} options={STATUS_OPTIONS.map((o) => ({ ...o, count: counts[o.value] }))} />
      </div>
      {searchError && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      <FilterBar canClear={Boolean(from || to)} onClear={() => { setFrom(""); setTo(""); }} data-testid="si-dates">
        <Field label="Invoice date from" optional error={issue("from")}>
          <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
        </Field>
        <Field label="Invoice date to" optional error={issue("to")}>
          <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
        </Field>
      </FilterBar>
    </div>
  );

  const body = !datesOk ? (
    <Callout tone="warning">{issue("from") ?? issue("to")}</Callout>
  ) : invoices.isError ? (
    isDateRangeError(invoices.error) ? (
      <div data-testid="si-range-error">
        <Callout tone="warning">{salesInvoiceErrorMessage(invoices.error, "Pick a shorter period.")}</Callout>
      </div>
    ) : (
      <Callout
        tone="critical"
        action={
          <Button variant="outline" size="sm" onClick={() => void invoices.refetch()}>
            Try again
          </Button>
        }
      >
        {salesInvoiceErrorMessage(invoices.error, "Couldn't load the sales invoices.")}
      </Callout>
    )
  ) : (
    <SalesInvoiceList rows={rows} loading={invoices.isPending} filtered={filtered} showBranch={showBranch} />
  );

  return (
    <ReportPage
      {...header}
      actions={
        <>
          <Link href="/sales/pos/" className="inline-flex h-[34px] items-center rounded-ctl bg-raised px-[13px] text-[13px] font-medium text-ink-2 shadow-[inset_0_0_0_1px_var(--line-2)] hover:bg-hover hover:text-ink pointer-coarse:h-10">
            New retail bill
          </Link>
          <NewButton onClick={() => router.push("/sales/invoices/new/")} data-testid="si-new">
            New invoice
          </NewButton>
        </>
      }
      filters={filters}
      figures={figures}
      footer={<Pagination page={page} size={SALES_INVOICE_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={invoices.isFetching} noun="invoices" />}
    >
      {body}
      <section className="flex flex-col gap-2" aria-label="Invoice actions" data-testid="si-actions">
        <h2 className="text-[13px] font-medium text-ink">Invoice actions</h2>
        <ul className="flex flex-col gap-2">
          {(data?.actions ?? []).map((a) => (
            <li key={a.key} className="flex flex-wrap items-center gap-x-3 gap-y-1" data-testid={`si-action-${(a.key ?? "").toLowerCase()}`}>
              <Button variant="outline" size="sm" disabled={!a.available}>
                {actionLabel(a.key)}
              </Button>
              {!a.available && <span className="text-[12.5px] text-ink-3">{NOT_BUILT_YET}{a.reason ? `: ${a.reason}` : ""}</span>}
            </li>
          ))}
        </ul>
        <p className="mt-3 text-center text-[12px] text-ink-4" data-testid="si-not-built">
          Not built yet: counter billing and the actions above. Open an invoice by its number to see its lines. This list is read only.
        </p>
      </section>
    </ReportPage>
  );
}
