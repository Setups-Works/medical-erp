"use client";

import { useEffect, useState } from "react";
import type { ManufacturerReportRow } from "@marunthagam/api-client";
import { Callout, Card, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { MANUFACTURER_PAGE_SIZE, useManufacturerReport } from "../queries";

/**
 * Manufacturer-wise reports (/reports/manufacturers, RPT-20): per manufacturer, what sold and what was returned in a period (posted bills and returns, before GST) and the stock on hand today with the value
 * that is expired and the value near expiry, at landed cost. Medicines with no manufacturer are one row. Needs reporting.manufacturer.view; the download needs reporting.manufacturer.export.
 */
export function ManufacturerReportScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("reporting.manufacturer.view");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  useEffect(() => setPage(0), [q, from, to]);
  const rangeBad = Boolean(from && to && from > to);
  const query = useManufacturerReport(rangeBad ? {} : { q, from: from || undefined, to: to || undefined }, page, allowed && !rangeBad);
  const d = query.data;
  const header = { eyebrow: "Reports", title: "Manufacturer-wise reports", description: "Sales, returns, stock and expiry for each manufacturer." };
  if (!permissions.isPending && !allowed) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see this report. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  const columns: TableColumn<ManufacturerReportRow>[] = [
    { key: "name", header: "Manufacturer", cell: (r) => r.name },
    { key: "sold", header: "Sold", numeric: true, cell: (r) => formatMoney(r.soldAmount) },
    { key: "ret", header: "Returned", numeric: true, cell: (r) => (Number(r.returnedAmount) > 0 ? `${formatMoney(r.returnedAmount)}${r.returnRatePct ? ` (${r.returnRatePct}%)` : ""}` : "") },
    { key: "net", header: "Net sales", numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.netAmount)}</span> },
    { key: "stock", header: "Stock value", numeric: true, cell: (r) => formatMoney(r.stockValue) },
    { key: "exp", header: "Expired", numeric: true, cell: (r) => (Number(r.expiredValue) > 0 ? <span className="text-critical">{formatMoney(r.expiredValue)}</span> : "") },
    { key: "near", header: "Near expiry", numeric: true, cell: (r) => (Number(r.nearExpiryValue) > 0 ? formatMoney(r.nearExpiryValue) : "") },
  ];
  const filters = (
    <div className="flex flex-col gap-3">
      <SearchInput value={search} onChange={setSearch} placeholder="Search manufacturer" label="Search manufacturers" data-testid="mr-search" />
      {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      <FilterBar onClear={() => { setSearch(""); setFrom(""); setTo(""); }} canClear={Boolean(search || from || to)} data-testid="mr-filters">
        <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}><DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Last 90 days" /></Field>
        <Field label="To"><DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Today" /></Field>
      </FilterBar>
    </div>
  );
  const totals = d?.totals;
  return (
    <ReportPage {...header} filters={filters}
      actions={<ExportButton permission="reporting.manufacturer.export" disabled={rangeBad} request={{ path: "/api/v1/reports/manufacturers/export", query: { q, from: from || undefined, to: to || undefined }, fallbackName: "manufacturer-wise.csv" }} data-testid="mr-export" />}
      footer={<Pagination page={page} size={MANUFACTURER_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={query.isFetching} noun="manufacturers" />}
    >
      {query.isError && !rangeBad ? <Callout tone="critical">{problemMessage(query.error, "Couldn’t load the report.")}</Callout> : (
        <div className="flex flex-col gap-3">
          {d && totals && (
            <>
              <p className="text-[12.5px] text-ink-3" data-testid="mr-period">Sales {formatDate(d.from ?? "")} to {formatDate(d.to ?? "")}; stock as on {formatDate(d.stockOn ?? "")} (near expiry means within {d.nearExpiryDays} days).</p>
              <dl className="grid grid-cols-2 gap-3 md:grid-cols-5" data-testid="mr-summary">
                {[["Net sales", totals.netAmount], ["Returned", totals.returnedAmount], ["Stock value", totals.stockValue], ["Expired", totals.expiredValue], ["Near expiry", totals.nearExpiryValue]].map(([label, value]) => (
                  <Card key={label} className="flex flex-col gap-1 p-4"><dt className="text-[12px] text-ink-3">{label}</dt><dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink" data-testid={`mr-total-${label?.toLowerCase().replace(" ", "-")}`}>{formatMoney(value)}</dd></Card>
                ))}
              </dl>
            </>
          )}
          <DataTable label="By manufacturer" rows={rangeBad ? [] : (d?.items ?? [])} getKey={(r) => r.manufacturerId ?? "none"} columns={columns} loading={!rangeBad && query.isPending} emptyTitle="No manufacturer matches." data-testid="mr-table" />
        </div>
      )}
    </ReportPage>
  );
}
