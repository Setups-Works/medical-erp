"use client";

import { useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { startingFilter } from "@/features/reportsCentre/utils";
import { isApiError, type PurchaseReportInvoiceRow, type PurchaseReportItemRow, type PurchaseReportSupplierRow } from "@meno/api-client";
import { Badge, Button, Callout, DataList, DataTable, DatePicker, Field, FilterBar, Icon, Input, Pagination, ReportPage, Segmented, formatCount, formatDate, formatMoney, type DataColumn, type TableColumn } from "@meno/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "./ExportButton";
import { isHistoryFilterProblem, showBranchColumn, type HistoryStatus, type HistoryView } from "../purchaseHistoryUtils";
import { PURCHASE_HISTORY_PAGE_SIZE, usePurchaseHistory, usePurchaseHistoryItems, usePurchaseHistorySuppliers, type PurchaseHistoryFilter, type ReportExportRequest } from "../queries";

const PERMISSION = "reporting.purchase.view";

const VIEW_OPTIONS = [
  { value: "INVOICES", label: "Invoices" },
  { value: "ITEMS", label: "By medicine" },
  { value: "SUPPLIERS", label: "By supplier" },
] as const;
const STATUS_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "POSTED", label: "Posted" },
  { value: "REVERSED", label: "Reversed" },
] as const;

const NUM = "text-right font-mono tabular-nums";

const statusBadge = (r: PurchaseReportInvoiceRow) => (r.status === "REVERSED" ? <Badge tint="amber">Reversed</Badge> : <Badge tint="green">Posted</Badge>);

function invoiceColumns(withBranch: boolean): DataColumn<PurchaseReportInvoiceRow>[] {
  const cols: DataColumn<PurchaseReportInvoiceRow>[] = [
    { id: "date", header: "Date", track: "96px", cell: (r) => formatDate(r.docDate) },
    { id: "no", header: "Our no.", track: "140px", cell: (r) => <span className="font-mono">{r.docNo}</span> },
    {
      id: "supplier",
      header: "Supplier",
      track: "minmax(0,1.6fr)",
      cell: (r) => (
        <span className="flex min-w-0 flex-col">
          <span className="truncate">{r.supplierName}</span>
          {r.supplierInvoiceNo && <span className="truncate font-mono text-[12px] text-ink-3">Bill {r.supplierInvoiceNo}</span>}
        </span>
      ),
    },
  ];
  if (withBranch) cols.push({ id: "branch", header: "Branch", track: "minmax(0,1fr)", cell: (r) => <span className="block truncate">{r.branchName}</span> });
  cols.push({ id: "status", header: "Status", track: "88px", cell: statusBadge });
  // Taxable is in the totals strip; with the Branch column the row is too tight for it.
  if (!withBranch) cols.push({ id: "taxable", header: "Taxable", track: "104px", className: NUM, cell: (r) => formatMoney(r.taxable) });
  cols.push(
    { id: "tax", header: "GST", track: "96px", className: NUM, cell: (r) => formatMoney(r.tax) },
    { id: "total", header: "Total", track: "112px", className: NUM, cell: (r) => formatMoney(r.grandTotal) },
  );
  return cols;
}

const ITEM_COLUMNS: TableColumn<PurchaseReportItemRow>[] = [
  { key: "item", header: "Medicine", cell: (r) => <span>{r.itemName}{r.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{r.itemCode}</span>}</span> },
  { key: "qty", header: "Qty", numeric: true, cell: (r) => r.qty },
  { key: "free", header: "Free", numeric: true, cell: (r) => r.freeQty },
  { key: "invoices", header: "Invoices", numeric: true, cell: (r) => r.invoiceCount },
  { key: "amount", header: "Amount", numeric: true, cell: (r) => formatMoney(r.amount) },
];

const SUPPLIER_COLUMNS: TableColumn<PurchaseReportSupplierRow>[] = [
  { key: "supplier", header: "Supplier", cell: (r) => r.supplierName },
  { key: "invoices", header: "Invoices", numeric: true, cell: (r) => r.invoiceCount },
  { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxable) },
  { key: "tax", header: "GST", numeric: true, cell: (r) => formatMoney(r.tax) },
  { key: "total", header: "Total", numeric: true, cell: (r) => formatMoney(r.grandTotal) },
  { key: "last", header: "Last purchase", cell: (r) => (r.lastPurchaseDate ? formatDate(r.lastPurchaseDate) : "") },
];

/** Two lines per invoice on a phone: who and what state, then the numbers. */
function InvoiceCard({ r, withBranch }: { r: PurchaseReportInvoiceRow; withBranch: boolean }) {
  return (
    <>
      <span className="flex items-center justify-between gap-2">
        <span className="min-w-0 truncate font-medium text-ink">{r.supplierName}</span>
        {statusBadge(r)}
      </span>
      <span className="text-[12.5px] text-ink-3">
        <span className="font-mono">{r.docNo}</span> · {formatDate(r.docDate)}
        {r.supplierInvoiceNo && (
          <>
            {" "}
            · Bill <span className="font-mono">{r.supplierInvoiceNo}</span>
          </>
        )}
        {withBranch && r.branchName && <> · {r.branchName}</>}
      </span>
      <span className="flex justify-between gap-2 text-[12.5px] text-ink-3">
        <span>
          GST <span className="font-mono tabular-nums">{formatMoney(r.tax)}</span>
        </span>
        <span>
          Total <span className="font-mono font-medium text-ink tabular-nums">{formatMoney(r.grandTotal)}</span>
        </span>
      </span>
    </>
  );
}

/** The file for the view on screen, with the filters that view uses (the By medicine / By supplier views take only dates). */
function exportRequest(view: HistoryView, filter: PurchaseHistoryFilter): ReportExportRequest {
  if (view === "INVOICES") return { path: "/api/v1/reports/purchase/export/invoices", query: { ...filter }, fallbackName: "purchase-invoices.csv" };
  const query = { from: filter.from, to: filter.to };
  return view === "ITEMS"
    ? { path: "/api/v1/reports/purchase/export/items", query, fallbackName: "purchase-items.csv" }
    : { path: "/api/v1/reports/purchase/export/suppliers", query, fallbackName: "purchase-suppliers.csv" };
}

/**
 * Purchase history (/reports/purchase, RPT-03): every purchase invoice of every supplier, newest first, with the totals of
 * the whole filtered set (reversed ones listed, not counted), and a "By medicine" view of what was bought. Read-only.
 * Search matches our number, the supplier's invoice number or the supplier name (2+ letters). Needs
 * reporting.purchase.view; the API checks every call. Nothing writes purchase invoices yet, so for now it is empty.
 */
export function PurchaseHistoryScreen() {
  const permissions = usePermissions();
  const [view, setView] = useState<HistoryView>("INVOICES");
  // A saved filter from the Reports centre opens this report with ?from=&to=&q=.
  const start = startingFilter(useSearchParams());
  const [search, setSearch] = useState(start.q);
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<HistoryStatus>("ALL");
  const [from, setFrom] = useState(start.from);
  const [to, setTo] = useState(start.to);
  const [page, setPage] = useState(0);
  const range = { from: from || undefined, to: to || undefined };
  const filter: PurchaseHistoryFilter = { ...range, q, status: status === "ALL" ? undefined : status };
  const rangeBad = Boolean(from && to && from > to);
  const invoices = usePurchaseHistory(rangeBad ? {} : filter, page, view === "INVOICES" && !rangeBad);
  const items = usePurchaseHistoryItems(rangeBad ? {} : range, page, view === "ITEMS" && !rangeBad);
  const suppliers = usePurchaseHistorySuppliers(rangeBad ? {} : range, page, view === "SUPPLIERS" && !rangeBad);
  const active = view === "INVOICES" ? invoices : view === "ITEMS" ? items : suppliers;
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (active.isError && isApiError(active.error) && active.error.status === 403);

  useEffect(() => setPage(0), [view, q, status, from, to]);

  const header = { eyebrow: "Reports", title: "Purchase history" } as const;
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see purchase history. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const filtered = Boolean(q || status !== "ALL" || from || to);
  const clear = () => {
    setSearch("");
    setStatus("ALL");
    setFrom("");
    setTo("");
  };

  const filters = (
    <div className="flex flex-col gap-3">
      <Segmented aria-label="View" value={view} onValueChange={(v) => setView(v as HistoryView)} options={VIEW_OPTIONS} />
      {view === "INVOICES" && (
        <div className="flex flex-col gap-1.5">
          <div className="relative flex items-center sm:w-[380px]">
            <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
            <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search invoice number or supplier" aria-label="Search purchase invoices" className="pr-3 pl-9" data-testid="purchase-search" />
          </div>
          {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
        </div>
      )}
      <FilterBar onClear={clear} canClear={view === "INVOICES" ? filtered || Boolean(search) : Boolean(from || to)} data-testid="purchase-filters">
        <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}>
          <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
        </Field>
        <Field label="To">
          <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
        </Field>
        {view === "INVOICES" && (
          <Field label="Status">
            <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as HistoryStatus)} options={STATUS_OPTIONS} />
          </Field>
        )}
      </FilterBar>
    </div>
  );

  const totals = invoices.data?.totals;
  const figures =
    view === "INVOICES" && totals
      ? [
          { label: "Posted invoices", value: formatCount(totals.invoiceCount ?? 0) },
          { label: "Taxable value", value: formatMoney(totals.taxable) },
          { label: "GST", value: formatMoney(totals.tax) },
          { label: "Total purchased", value: formatMoney(totals.grandTotal), hint: "Reversed invoices not counted" },
        ]
      : undefined;

  const rows = invoices.data?.items ?? [];
  const withBranch = showBranchColumn(rows);
  const failed = active.isError && !rangeBad;
  const emptyInvoices = filtered ? "No purchase invoices match." : "No purchase invoices have been entered yet. Entering invoices is not built yet.";
  const body = failed ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void active.refetch()} data-testid="purchase-retry">
          Try again
        </Button>
      }
    >
      {isApiError(active.error) && isHistoryFilterProblem(active.error.code) ? problemMessage(active.error) : problemMessage(active.error, "Couldn't load the purchase history.")}
    </Callout>
  ) : view === "INVOICES" ? (
    <DataList
      items={rangeBad ? [] : rows}
      getKey={(r) => r.id ?? r.docNo ?? ""}
      columns={invoiceColumns(withBranch)}
      stacked={(r) => <InvoiceCard r={r} withBranch={withBranch} />}
      loading={!rangeBad && invoices.isPending}
      emptyTitle={emptyInvoices}
      data-testid="purchase-invoices"
    />
  ) : view === "SUPPLIERS" ? (
    <DataTable
      label="Purchases by supplier"
      rows={rangeBad ? [] : (suppliers.data?.items ?? [])}
      getKey={(r) => r.supplierId ?? r.supplierName ?? ""}
      columns={SUPPLIER_COLUMNS}
      loading={!rangeBad && suppliers.isPending}
      emptyTitle={from || to ? "No purchases match." : "Nothing has been bought yet. Purchase invoices are not built yet."}
      data-testid="purchase-suppliers"
    />
  ) : (
    <DataTable
      label="Purchases by medicine"
      rows={rangeBad ? [] : (items.data?.items ?? [])}
      getKey={(r) => r.itemId ?? r.itemName ?? ""}
      columns={ITEM_COLUMNS}
      loading={!rangeBad && items.isPending}
      emptyTitle={from || to ? "No purchases match." : "Nothing has been bought yet. Purchase invoices are not built yet."}
      data-testid="purchase-items"
    />
  );

  return (
    <ReportPage
      {...header}
      description="Everything you bought from your suppliers: by invoice, medicine by medicine, or supplier by supplier."
      actions={<ExportButton permission="reporting.purchase.export" disabled={rangeBad} request={exportRequest(view, filter)} data-testid="purchase-export" />}
      filters={filters}
      figures={figures}
      footer={<Pagination page={page} size={PURCHASE_HISTORY_PAGE_SIZE} totalItems={rangeBad ? 0 : (active.data?.totalItems ?? 0)} totalPages={rangeBad ? 0 : (active.data?.totalPages ?? 0)} onPageChange={setPage} busy={active.isFetching} noun={view === "INVOICES" ? "invoices" : view === "ITEMS" ? "medicines" : "suppliers"} />}
    >
      {body}
    </ReportPage>
  );
}
