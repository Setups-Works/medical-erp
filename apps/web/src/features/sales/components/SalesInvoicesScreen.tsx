"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import Link from "next/link";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, Segmented, formatCount, formatMoney, isoDateInZone } from "@marunthagam/ui";
import { salesInvoiceFilter } from "@marunthagam/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { NewButton } from "@/components/NewButton";
import { usePermissions } from "@/hooks/usePermissions";
import { useCompanyEdition } from "@/features/edition/queries";
import { SALES_INVOICE_PAGE_SIZE, useSalesInvoices, useWholesaleDashboard, type SalesInvoiceFilter } from "../queries";
import { SALES_INVOICE_PERMISSION, isDateRangeError, salesInvoiceErrorMessage } from "../utils";
import { SalesInvoiceList } from "./SalesInvoiceList";

type View = "ALL" | "RETAIL" | "WHOLESALE" | "DRAFT" | "CREDIT" | "CANCELLED";
const VIEWS: Record<View, { label: string; filter: SalesInvoiceFilter }> = {
  ALL: { label: "All", filter: {} },
  RETAIL: { label: "Retail (POS)", filter: { saleType: "RETAIL" } },
  WHOLESALE: { label: "Wholesale", filter: { saleType: "WHOLESALE" } },
  DRAFT: { label: "Drafts", filter: { status: "DRAFT" } },
  CREDIT: { label: "On credit", filter: { status: "POSTED", onCredit: "true" } },
  CANCELLED: { label: "Cancelled", filter: { status: "CANCELLED" } },
};
const ZONE = "Asia/Kolkata";

/**
 * Sales invoices (/sales/invoices, POS-20 list): counter bills and wholesale invoices of every branch in one list, newest first,
 * narrowed by the pills (All / Retail / Wholesale / Drafts / On credit / Cancelled), text (number, customer or GSTIN, 2+ letters)
 * and invoice date, with server paging. On top: today's sales, today's bills, this month's wholesale invoices and what retailers
 * owe. Drafts have no number and open in the form they were typed in. Zod `salesInvoiceFilter` checks from <= to; the longest
 * period is a server setting, so the API's own message is shown. Needs sales.invoice.view. "/" focuses search. No branch filter:
 * the branch list needs a permission a counter user does not have.
 * `wholesale` (/wholesale/invoices, WHS-03) shows wholesale invoices only and opens the wholesale page of each.
 */
export function SalesInvoicesScreen({ wholesale = false }: { wholesale?: boolean }) {
  const router = useRouter();
  const permissions = usePermissions();
  const area = useDocEyebrow(wholesale ? "Wholesale" : "Sales");
  const canView = permissions.has(SALES_INVOICE_PERMISSION);
  const [view, setView] = useState<View>("ALL");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);

  const check = salesInvoiceFilter.safeParse({ q: search, status: "ALL", from, to });
  const issue = (field: string) => (check.success ? undefined : check.error.issues.find((i) => i.path[0] === field)?.message);
  const datesOk = !issue("from") && !issue("to");
  const saleType = wholesale ? ("WHOLESALE" as const) : undefined;
  const filter: SalesInvoiceFilter = { saleType, ...VIEWS[view].filter, q, from: from || undefined, to: to || undefined };
  const invoices = useSalesInvoices(filter, page, (canView || permissions.isPending) && datesOk);
  const today = isoDateInZone(ZONE);
  const ofToday = useSalesInvoices({ saleType, from: today, to: today }, 0, canView);
  const billsToday = useSalesInvoices({ saleType: "RETAIL", from: today, to: today }, 0, canView && !wholesale);
  const ofMonth = useSalesInvoices({ saleType: "WHOLESALE", from: `${today.slice(0, 7)}-01`, to: today }, 0, canView);
  const seesDues = permissions.has("sales.wholesale.view");
  const dues = useWholesaleDashboard(seesDues).data?.receivables;
  const edition = useCompanyEdition();
  const sellsWholesale = wholesale || edition !== "RETAIL";
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (invoices.isError && isApiError(invoices.error) && invoices.error.status === 403);

  useEffect(() => setPage(0), [q, view, from, to]);

  const header = { eyebrow: area, title: wholesale ? "Wholesale invoices" : "Sales invoices" };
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
  const filtered = Boolean(q || view !== "ALL" || from || to);
  const searchError = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const bills = (n: number | undefined, word: string) => `${formatCount(n ?? 0)} ${word}${n === 1 ? "" : "s"}`;
  const figures = [
    { label: "Today's sales", value: formatMoney(ofToday.data?.summary?.netTotal ?? "0"), hint: bills(ofToday.data?.summary?.invoiceCount, "invoice") },
    ...(wholesale ? [] : [{ label: "Retail bills today", value: formatCount(billsToday.data?.summary?.invoiceCount ?? 0), hint: formatMoney(billsToday.data?.summary?.netTotal ?? "0") }]),
    ...(sellsWholesale ? [{ label: "Wholesale this month", value: formatMoney(ofMonth.data?.summary?.netTotal ?? "0"), hint: bills(ofMonth.data?.summary?.invoiceCount, "invoice") }] : []),
    ...(sellsWholesale && dues ? [{ label: "Customers owe you", value: formatMoney(dues.total), hint: `${formatMoney(dues.overdue)} overdue` }] : []),
  ];
  const views = (Object.keys(VIEWS) as View[]).filter((v) => (v !== "RETAIL" && v !== "WHOLESALE") || (!wholesale && sellsWholesale));

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <SearchInput value={search} onChange={setSearch} placeholder="Search invoice number, customer or GSTIN" label="Search sales invoices" data-testid="si-search" />
        <Segmented aria-label="Show" value={view} onValueChange={(v) => setView(v as View)} options={views.map((v) => ({ value: v, label: VIEWS[v].label }))} />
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

  // An older server ignores the sale type and would list counter bills here too; its rows don't say their type.
  const serverTooOld = wholesale && rows.some((r) => !r.saleType);
  const body = serverTooOld ? (
    <Callout tone="warning">This list needs the latest version of the Marunthagam server. Until then, find wholesale invoices under Sales invoices.</Callout>
  ) : !datesOk ? (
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
    <SalesInvoiceList rows={rows} loading={invoices.isPending} filtered={filtered} showBranch={showBranch} wholesale={wholesale} canCreate={permissions.has("sales.invoice.create")} />
  );

  return (
    <ReportPage
      {...header}
      actions={
        <>
          {!wholesale && <Link href="/sales/pos/" className="inline-flex h-[34px] items-center rounded-ctl bg-raised px-[13px] text-[13px] font-medium text-ink-2 shadow-[inset_0_0_0_1px_var(--line-2)] hover:bg-hover hover:text-ink pointer-coarse:h-10">
            New retail bill
          </Link>}
          <NewButton onClick={() => router.push(sellsWholesale ? "/wholesale/billing/" : "/sales/invoices/new/")} data-testid="si-new">
            {sellsWholesale ? "New wholesale invoice" : "New invoice"}
          </NewButton>
        </>
      }
      filters={filters}
      figures={figures}
      footer={<Pagination page={page} size={SALES_INVOICE_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={invoices.isFetching} noun="invoices" />}
    >
      {body}
      <p className="text-center text-[12px] text-ink-4" data-testid="si-note">
        {wholesale ? "Open an invoice by its number to fill in dispatch details, print it or make its e-invoice." : "Open an invoice by its number to print it, send it or raise a return."}
      </p>
    </ReportPage>
  );
}
