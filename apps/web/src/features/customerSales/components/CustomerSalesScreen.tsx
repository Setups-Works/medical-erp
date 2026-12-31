"use client";

import { useEffect, useState } from "react";
import type { CustomerSalesRow } from "@marunthagam/api-client";
import { Badge, Callout, Card, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, Segmented, formatDate, formatMoney, type TableColumn, type Tint } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { CUSTOMER_SALES_PAGE_SIZE, useCustomerSales } from "../queries";

const ALL = "ALL";
const STATUS: Record<string, { label: string; tint: Tint }> = {
  NEW: { label: "New", tint: "blue" },
  GROWING: { label: "Growing", tint: "green" },
  STEADY: { label: "Steady", tint: "slate" },
  DECLINING: { label: "Declining", tint: "amber" },
  DORMANT: { label: "Dormant", tint: "red" },
};

/**
 * Customer-wise sales (/reports/sales/customers, RPT-02, ANX-03): each customer's sales in a period against the period of the same length just before it, the change, the share of what named customers
 * bought, the average bill and a status (new, growing, steady, declining, dormant). Walk-in bills are one figure in the summary, not a row. Needs reporting.salesregister.view; download needs
 * reporting.salesregister.export. The growth and decline thresholds come from the server.
 */
export function CustomerSalesScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("reporting.salesregister.view");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [status, setStatus] = useState(ALL);
  const [page, setPage] = useState(0);
  useEffect(() => setPage(0), [q, from, to, status]);
  const rangeBad = Boolean(from && to && from > to);
  const filter = { q, from: from || undefined, to: to || undefined, status: status === ALL ? undefined : status };
  const query = useCustomerSales(rangeBad ? {} : filter, page, allowed && !rangeBad);
  const d = query.data;
  const header = { eyebrow: "Reports", title: "Customer-wise sales", description: "Who is buying more, buying less or has stopped, against the period just before." };
  if (!permissions.isPending && !allowed) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see sales reports. Ask the business owner if you need them.</Callout></ReportPage>;
  }
  const columns: TableColumn<CustomerSalesRow>[] = [
    { key: "name", header: "Customer", cell: (r) => r.name },
    { key: "bills", header: "Bills", numeric: true, cell: (r) => r.bills },
    { key: "sales", header: "Sales", numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.sales)}</span> },
    { key: "prev", header: "Before", numeric: true, cell: (r) => formatMoney(r.previousSales) },
    { key: "chg", header: "Change", numeric: true, cell: (r) => (r.changePct == null ? "" : `${Number(r.changePct) > 0 ? "+" : ""}${r.changePct}%`) },
    { key: "share", header: "Share", numeric: true, cell: (r) => `${r.sharePct}%` },
    { key: "avg", header: "Average bill", numeric: true, cell: (r) => formatMoney(r.averageBill) },
    { key: "status", header: "Status", cell: (r) => <Badge tint={STATUS[r.status ?? "STEADY"]?.tint ?? "slate"}>{STATUS[r.status ?? "STEADY"]?.label ?? r.status}</Badge> },
  ];
  const counts = d?.summary?.byStatus ?? {};
  const filters = (
    <div className="flex flex-col gap-3">
      <SearchInput value={search} onChange={setSearch} placeholder="Search customer name" label="Search customers" data-testid="cs-search" />
      {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      <FilterBar onClear={() => { setSearch(""); setFrom(""); setTo(""); setStatus(ALL); }} canClear={Boolean(search || from || to || status !== ALL)} data-testid="cs-filters">
        <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}><DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Last 90 days" /></Field>
        <Field label="To"><DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Today" /></Field>
      </FilterBar>
      <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={[{ value: ALL, label: "All" }, ...Object.entries(STATUS).map(([value, m]) => ({ value, label: counts[value] == null ? m.label : `${m.label} ${counts[value]}` }))]} />
    </div>
  );
  return (
    <ReportPage {...header} filters={filters}
      actions={<ExportButton permission="reporting.salesregister.export" disabled={rangeBad} request={{ path: "/api/v1/reports/sales/customers/export", query: { q, from: from || undefined, to: to || undefined, status: status === ALL ? undefined : status }, fallbackName: "sales-by-customer-performance.csv" }} data-testid="cs-export" />}
      footer={<Pagination page={page} size={CUSTOMER_SALES_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={query.isFetching} noun="customers" />}
    >
      {query.isError && !rangeBad ? <Callout tone="critical">{problemMessage(query.error, "Couldn’t load the report.")}</Callout> : (
        <div className="flex flex-col gap-3">
          {d && (
            <>
              <p className="text-[12.5px] text-ink-3" data-testid="cs-period">{formatDate(d.from ?? "")} to {formatDate(d.to ?? "")}, against {formatDate(d.previousFrom ?? "")} to {formatDate(d.previousTo ?? "")}</p>
              <dl className="grid grid-cols-2 gap-3 md:grid-cols-4" data-testid="cs-summary">
                <Card className="flex flex-col gap-1 p-4"><dt className="text-[12px] text-ink-3">Buying customers</dt><dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink">{d.summary?.customers}</dd></Card>
                <Card className="flex flex-col gap-1 p-4"><dt className="text-[12px] text-ink-3">Sales</dt><dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink" data-testid="cs-total">{formatMoney(d.summary?.sales)}</dd></Card>
                <Card className="flex flex-col gap-1 p-4"><dt className="text-[12px] text-ink-3">Walk-in bills</dt><dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink">{formatMoney(d.summary?.walkInSales)}</dd></Card>
                <Card className="flex flex-col gap-1 p-4"><dt className="text-[12px] text-ink-3">Top 10 customers' share</dt><dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink">{d.summary?.topShare}%</dd></Card>
              </dl>
              {d.cutShort && <Callout tone="warning">Only the first customers were worked out: narrow the dates or the search.</Callout>}
            </>
          )}
          <DataTable label="Sales by customer" rows={rangeBad ? [] : (d?.items ?? [])} getKey={(r) => r.customerId ?? ""} columns={columns} loading={!rangeBad && query.isPending} emptyTitle="No customer matches." data-testid="cs-table" />
        </div>
      )}
    </ReportPage>
  );
}
