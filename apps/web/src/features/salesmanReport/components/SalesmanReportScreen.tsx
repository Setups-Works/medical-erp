"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { SalesmanReportRow } from "@marunthagam/api-client";
import { Badge, Callout, Card, Checkbox, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { SALESMAN_PAGE_SIZE, useSalesmanReport } from "../queries";

/**
 * Salesman report (/reports/salesmen, WHS-09): for each salesman of the master, the customers assigned, the bills, sales, returns and net sales of a period by those customers and the commission (the
 * salesman's commission percent on net sales, before GST unless the business sets otherwise). Customers with no salesman are one row. A salesman with no commission percent earns none; set it on the
 * salesman master. Needs reporting.salesman.view; the download needs reporting.salesman.export.
 */
export function SalesmanReportScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("reporting.salesman.view");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [activeOnly, setActiveOnly] = useState(false);
  const [page, setPage] = useState(0);
  useEffect(() => setPage(0), [q, from, to, activeOnly]);
  const rangeBad = Boolean(from && to && from > to);
  const filter = { q, from: from || undefined, to: to || undefined, activeOnly: activeOnly ? "true" : undefined };
  const query = useSalesmanReport(rangeBad ? {} : filter, page, allowed && !rangeBad);
  const d = query.data;
  const header = { eyebrow: "Reports", title: "Salesman report", description: "Each salesman's customers, sales, returns and commission." };
  if (!permissions.isPending && !allowed) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see this report. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  const columns: TableColumn<SalesmanReportRow>[] = [
    { key: "name", header: "Salesman", cell: (r) => (r.salesmanId ? <span className="flex items-center gap-2"><Link href="/masters/salesmen/" className="underline-offset-2 hover:underline">{r.name}</Link>{!r.active && <Badge tint="slate">Inactive</Badge>}</span> : r.name) },
    { key: "pct", header: "Commission %", numeric: true, cell: (r) => (r.salesmanId ? (r.commissionPercent ?? <span className="text-ink-3">not set</span>) : "") },
    { key: "cust", header: "Customers", numeric: true, cell: (r) => (r.salesmanId ? r.customers : "") },
    { key: "bills", header: "Bills", numeric: true, cell: (r) => r.bills },
    { key: "sales", header: "Sales", numeric: true, cell: (r) => formatMoney(r.sales) },
    { key: "ret", header: "Returned", numeric: true, cell: (r) => (Number(r.returned) > 0 ? formatMoney(r.returned) : "") },
    { key: "net", header: "Net sales", numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.netSales)}</span> },
    { key: "com", header: "Commission", numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.commission)}</span> },
  ];
  const filters = (
    <div className="flex flex-col gap-3">
      <SearchInput value={search} onChange={setSearch} placeholder="Search by name or code" label="Search salesmen" data-testid="sr-search" />
      {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      <FilterBar onClear={() => { setSearch(""); setFrom(""); setTo(""); setActiveOnly(false); }} canClear={Boolean(search || from || to || activeOnly)} data-testid="sr-filters">
        <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}><DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Last 30 days" /></Field>
        <Field label="To"><DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Today" /></Field>
        <Field label="Only active salesmen"><Checkbox checked={activeOnly} onChange={(e) => setActiveOnly(e.target.checked)} aria-label="Only active salesmen" data-testid="sr-active" /></Field>
      </FilterBar>
    </div>
  );
  const totals = d?.totals;
  return (
    <ReportPage {...header} filters={filters}
      actions={<ExportButton permission="reporting.salesman.export" disabled={rangeBad} request={{ path: "/api/v1/reports/salesmen/export", query: { q, from: from || undefined, to: to || undefined, activeOnly: activeOnly ? "true" : undefined }, fallbackName: "salesman-commission.csv" }} data-testid="sr-export" />}
      footer={<Pagination page={page} size={SALESMAN_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={query.isFetching} noun="salesmen" />}
    >
      {query.isError && !rangeBad ? <Callout tone="critical">{problemMessage(query.error, "Couldn’t load the report.")}</Callout> : (
        <div className="flex flex-col gap-3">
          {d && totals && (
            <>
              <p className="text-[12.5px] text-ink-3" data-testid="sr-period">{formatDate(d.from ?? "")} to {formatDate(d.to ?? "")}. Commission is on net sales {d.commissionOn === "TOTAL" ? "with GST" : "before GST"}; a salesman is the one set on the customer.</p>
              <dl className="grid grid-cols-2 gap-3 md:grid-cols-4" data-testid="sr-summary">
                {[["Bills", String(totals.bills)], ["Net sales", formatMoney(totals.netSales)], ["Returned", formatMoney(totals.returned)], ["Commission", formatMoney(totals.commission)]].map(([label, value]) => (
                  <Card key={label} className="flex flex-col gap-1 p-4"><dt className="text-[12px] text-ink-3">{label}</dt><dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink" data-testid={`sr-total-${label?.toLowerCase().replace(" ", "-")}`}>{value}</dd></Card>
                ))}
              </dl>
            </>
          )}
          <DataTable label="By salesman" rows={rangeBad ? [] : (d?.items ?? [])} getKey={(r) => r.salesmanId ?? "none"} columns={columns} loading={!rangeBad && query.isPending} emptyTitle="No salesman matches." data-testid="sr-table" />
        </div>
      )}
    </ReportPage>
  );
}
