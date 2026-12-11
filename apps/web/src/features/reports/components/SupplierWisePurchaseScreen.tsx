"use client";

import { useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { startingFilter } from "@/features/reportsCentre/utils";
import Link from "next/link";
import { isApiError, type PurchaseReportSupplierRow } from "@meno/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, formatDate, formatMoney, type TableColumn } from "@meno/ui";
import { supplierPurchasesHref } from "@/features/party/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { isHistoryFilterProblem } from "../purchaseHistoryUtils";
import { PURCHASE_HISTORY_PAGE_SIZE, usePurchaseHistorySuppliers } from "../queries";

const PERMISSION = "reporting.purchase.view";

const COLUMNS: TableColumn<PurchaseReportSupplierRow>[] = [
  {
    key: "supplier",
    header: "Supplier",
    cell: (r) =>
      r.supplierId ? (
        <Link href={supplierPurchasesHref(r.supplierId)} className="underline-offset-2 hover:underline">
          {r.supplierName}
        </Link>
      ) : (
        r.supplierName
      ),
  },
  { key: "invoices", header: "Invoices", numeric: true, cell: (r) => r.invoiceCount },
  { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxable) },
  { key: "tax", header: "GST", numeric: true, cell: (r) => formatMoney(r.tax) },
  { key: "total", header: "Total", numeric: true, cell: (r) => formatMoney(r.grandTotal) },
  { key: "last", header: "Last purchase", cell: (r) => (r.lastPurchaseDate ? formatDate(r.lastPurchaseDate) : "") },
];

/**
 * Supplier-wise purchase (/reports/purchase/suppliers, RPT-03): what was bought from each supplier in a date range,
 * posted invoices only (reversed and drafts are not counted), biggest total first. A supplier name opens that supplier's
 * own register. Read-only; needs reporting.purchase.view and the API checks every call.
 */
export function SupplierWisePurchaseScreen() {
  const permissions = usePermissions();
  // A saved filter from the Reports centre opens this report with ?from=&to=.
  const start = startingFilter(useSearchParams());
  const [from, setFrom] = useState(start.from);
  const [to, setTo] = useState(start.to);
  const [page, setPage] = useState(0);
  const rangeBad = Boolean(from && to && from > to);
  const query = usePurchaseHistorySuppliers(rangeBad ? {} : { from: from || undefined, to: to || undefined }, page, !rangeBad);
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (query.isError && isApiError(query.error) && query.error.status === 403);

  useEffect(() => setPage(0), [from, to]);

  const header = { eyebrow: "Reports", title: "Supplier-wise purchase" } as const;
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see purchase reports. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const failed = query.isError && !rangeBad;
  const filtered = Boolean(from || to);
  const filters = (
    <FilterBar
      onClear={() => {
        setFrom("");
        setTo("");
      }}
      canClear={filtered}
      data-testid="supplier-purchase-filters"
    >
      <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}>
        <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
      </Field>
      <Field label="To">
        <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
      </Field>
    </FilterBar>
  );

  const body = failed ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void query.refetch()} data-testid="supplier-purchase-retry">
          Try again
        </Button>
      }
    >
      {isApiError(query.error) && isHistoryFilterProblem(query.error.code) ? problemMessage(query.error) : problemMessage(query.error, "Couldn't load the supplier-wise purchases.")}
    </Callout>
  ) : (
    <DataTable
      label="Purchases by supplier"
      rows={rangeBad ? [] : (query.data?.items ?? [])}
      getKey={(r) => r.supplierId ?? r.supplierName ?? ""}
      columns={COLUMNS}
      loading={!rangeBad && query.isPending}
      emptyTitle={filtered ? "No purchases match." : "Nothing has been bought yet. Purchase invoices are not built yet."}
      data-testid="supplier-purchase-table"
    />
  );

  return (
    <ReportPage
      {...header}
      description="What you bought from each supplier, biggest first. Reversed invoices are not counted."
      filters={filters}
      footer={<Pagination page={page} size={PURCHASE_HISTORY_PAGE_SIZE} totalItems={rangeBad ? 0 : (query.data?.totalItems ?? 0)} totalPages={rangeBad ? 0 : (query.data?.totalPages ?? 0)} onPageChange={setPage} busy={query.isFetching} noun="suppliers" />}
    >
      {body}
    </ReportPage>
  );
}
