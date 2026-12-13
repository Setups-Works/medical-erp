"use client";

import { useEffect, useState } from "react";
import { isApiError, type SalesReportItemRow } from "@meno/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, Icon, Input, Pagination, ReportPage, formatMoney, type TableColumn } from "@meno/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { isHistoryFilterProblem } from "../purchaseHistoryUtils";
import { SALES_ITEMS_PAGE_SIZE, useSalesItems } from "../queries";
import { ExportButton } from "./ExportButton";

const PERMISSION = "reporting.sales.view";
const EXPORT_PERMISSION = "reporting.sales.export";

const COLUMNS: TableColumn<SalesReportItemRow>[] = [
  { key: "item", header: "Medicine", cell: (r) => <span>{r.itemName}{r.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{r.itemCode}</span>}</span> },
  { key: "qty", header: "Qty sold", numeric: true, cell: (r) => r.qty },
  { key: "free", header: "Free", numeric: true, cell: (r) => r.freeQty },
  { key: "invoices", header: "Bills", numeric: true, cell: (r) => r.invoiceCount },
  { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxable) },
  { key: "total", header: "Total with GST", numeric: true, cell: (r) => formatMoney(r.total) },
];

/**
 * Item-wise sales (/reports/sales/items, RPT-02): how each medicine sold across posted invoices in a date range,
 * biggest taxable value first. Cancelled and draft invoices never count. Search matches the medicine name or code
 * (2+ letters). Read-only; needs reporting.sales.view and the API checks every call. Nothing writes sales invoices
 * yet, so for now it is empty.
 */
export function SalesItemsScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const rangeBad = Boolean(from && to && from > to);
  const query = useSalesItems(rangeBad ? {} : { q, from: from || undefined, to: to || undefined }, page, !rangeBad);
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (query.isError && isApiError(query.error) && query.error.status === 403);

  useEffect(() => setPage(0), [q, from, to]);

  const header = { eyebrow: "Reports", title: "Item-wise sales" } as const;
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see sales reports. Ask the business owner if you need them.</Callout>
      </ReportPage>
    );
  }

  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const filtered = Boolean(q || from || to);
  const failed = query.isError && !rangeBad;
  const filters = (
    <div className="flex flex-col gap-3">
      <div className="flex flex-col gap-1.5">
        <div className="relative flex items-center sm:w-[380px]">
          <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
          <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search medicine name or code" aria-label="Search medicines" className="pr-3 pl-9" data-testid="sales-items-search" />
        </div>
        {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      </div>
      <FilterBar
        onClear={() => {
          setSearch("");
          setFrom("");
          setTo("");
        }}
        canClear={filtered || Boolean(search)}
        data-testid="sales-items-filters"
      >
        <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}>
          <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
        </Field>
        <Field label="To">
          <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
        </Field>
      </FilterBar>
    </div>
  );

  const body = failed ? (
    <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()} data-testid="sales-items-retry">Try again</Button>}>
      {isApiError(query.error) && isHistoryFilterProblem(query.error.code) ? problemMessage(query.error) : problemMessage(query.error, "Couldn't load the sales report.")}
    </Callout>
  ) : (
    <DataTable
      label="Sales by medicine"
      rows={rangeBad ? [] : (query.data?.items ?? [])}
      getKey={(r) => r.itemId ?? r.itemName ?? ""}
      columns={COLUMNS}
      loading={!rangeBad && query.isPending}
      emptyTitle={filtered ? "No sales match." : "Nothing has been sold yet. Billing is not built yet."}
      data-testid="sales-items"
    />
  );

  return (
    <ReportPage
      {...header}
      description="How each medicine sold: quantity, bills and value. Cancelled bills are not counted."
      actions={<ExportButton permission={EXPORT_PERMISSION} disabled={rangeBad} request={{ path: "/api/v1/reports/sales/export/items", query: { q, from: from || undefined, to: to || undefined }, fallbackName: "sales-items.csv" }} data-testid="sales-items-export" />}
      filters={filters}
      footer={<Pagination page={page} size={SALES_ITEMS_PAGE_SIZE} totalItems={rangeBad ? 0 : (query.data?.totalItems ?? 0)} totalPages={rangeBad ? 0 : (query.data?.totalPages ?? 0)} onPageChange={setPage} busy={query.isFetching} noun="medicines" />}
    >
      {body}
    </ReportPage>
  );
}
