"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { SalesPerformanceRow } from "@marunthagam/api-client";
import { Badge, Callout, Card, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, Segmented, formatDate, formatMoney, type TableColumn, type Tint } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { SALES_PERFORMANCE_PAGE_SIZE, useSalesPerformance } from "../queries";

const ALL = "ALL";
const STATUS: Record<string, { label: string; tint: Tint }> = {
  NEW: { label: "New", tint: "blue" },
  GROWING: { label: "Growing", tint: "green" },
  STEADY: { label: "Steady", tint: "slate" },
  DECLINING: { label: "Declining", tint: "amber" },
  DORMANT: { label: "Dormant", tint: "red" },
};

type View = { value: string; label: string; one: string; noun: string; documents: string; amount: string; active: string; unassigned?: string; view: string; export: string; file: string; href: (id: string) => string };
const VIEWS: View[] = [
  { value: "CUSTOMER", label: "Customers", one: "Customer", noun: "customers", documents: "Bills", amount: "Sales", active: "Buying customers", unassigned: "Walk-in bills", view: "reporting.salesregister.view", export: "reporting.salesregister.export", file: "sales-performance-customer.csv", href: (id) => `/masters/customers/detail/?id=${id}` },
  { value: "SALESMAN", label: "Salesmen", one: "Salesman", noun: "salesmen", documents: "Bills", amount: "Sales", active: "Salesmen with sales", unassigned: "Bills with no salesman", view: "reporting.salesman.view", export: "reporting.salesman.export", file: "sales-performance-salesman.csv", href: () => "/reports/salesmen" },
  { value: "PRODUCT", label: "Medicines", one: "Medicine", noun: "medicines", documents: "Bills", amount: "Sales", active: "Medicines sold", view: "reporting.sales.view", export: "reporting.sales.export", file: "sales-performance-product.csv", href: (id) => `/masters/items/detail/?id=${id}` },
  { value: "VENDOR", label: "Suppliers", one: "Supplier", noun: "suppliers", documents: "Invoices", amount: "Purchases", active: "Suppliers bought from", view: "reporting.purchase.view", export: "reporting.purchase.export", file: "sales-performance-vendor.csv", href: (id) => `/masters/suppliers/detail/?id=${id}` },
];

const signed = (pct?: string | null) => (pct == null ? "" : `${Number(pct) > 0 ? "+" : ""}${pct}%`);

/**
 * Sales performance (/reports/sales-performance, ANX-03, WHS-09): the top, growing, declining and dormant customers, salesmen, medicines and suppliers of a period against the period of the same length
 * just before it. A view is offered only with the permission of the report its figures come from; the statuses, their thresholds and the order are the server's. A salesman opens the salesman report,
 * where the commission is.
 */
export function SalesPerformanceScreen() {
  const permissions = usePermissions();
  const views = VIEWS.filter((v) => permissions.has(v.view));
  const [chosen, setChosen] = useState("");
  const view = views.find((v) => v.value === chosen) ?? views[0];
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [status, setStatus] = useState(ALL);
  const [page, setPage] = useState(0);
  useEffect(() => setPage(0), [view?.value, q, from, to, status]);
  const rangeBad = Boolean(from && to && from > to);
  const filter = { q, from: from || undefined, to: to || undefined, status: status === ALL ? undefined : status };
  const query = useSalesPerformance(view?.value ?? "", rangeBad ? {} : filter, page, Boolean(view) && !rangeBad);
  const d = query.data;
  const header = { eyebrow: "Reports", title: "Sales performance", description: "Who and what is growing, falling or has stopped, against the period just before." };
  if (!view) {
    return <ReportPage {...header}>{permissions.isPending ? null : <Callout tone="warning">You don&rsquo;t have permission to see this report. Ask the business owner if you need it.</Callout>}</ReportPage>;
  }
  const columns: TableColumn<SalesPerformanceRow>[] = [
    { key: "name", header: view.one, cell: (r) => <span className="flex flex-col">{r.id ? <Link href={view.href(r.id)} className="underline-offset-2 hover:underline">{r.name}</Link> : r.name}{r.code && <span className="text-[12px] text-ink-3">{r.code}</span>}</span> },
    { key: "docs", header: view.documents, numeric: true, cell: (r) => r.documents },
    { key: "amount", header: view.amount, numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.amount)}</span> },
    { key: "prev", header: "Before", numeric: true, cell: (r) => formatMoney(r.previousAmount) },
    { key: "chg", header: "Change", numeric: true, cell: (r) => formatMoney(r.changeAmount) },
    { key: "pct", header: "Change %", numeric: true, cell: (r) => signed(r.changePct) },
    { key: "share", header: "Share", numeric: true, cell: (r) => `${r.sharePct}%` },
    { key: "avg", header: view.value === "VENDOR" ? "Average invoice" : "Average bill", numeric: true, cell: (r) => formatMoney(r.averageDocument) },
    { key: "status", header: "Status", cell: (r) => <Badge tint={STATUS[r.status ?? "STEADY"]?.tint ?? "slate"}>{STATUS[r.status ?? "STEADY"]?.label ?? r.status}</Badge> },
  ];
  const summary = d?.summary;
  const counts = summary?.byStatus ?? {};
  const cards: [string, string, string][] = summary
    ? [
        ["active", view.active, String(summary.active)],
        ["amount", view.amount, formatMoney(summary.amount)],
        ["change", "Against the period before", signed(summary.changePct) || "Nothing before"],
        ["top", `Share of the top ${summary.topCount}`, `${summary.topShare}%`],
        ...(view.unassigned ? [["unassigned", view.unassigned, formatMoney(summary.unassignedAmount)] as [string, string, string]] : []),
      ]
    : [];
  const filters = (
    <div className="flex flex-col gap-3">
      <Segmented aria-label="Performance of" value={view.value} onValueChange={(v) => { setChosen(v); setSearch(""); setStatus(ALL); }} options={views.map((v) => ({ value: v.value, label: v.label }))} />
      <SearchInput value={search} onChange={setSearch} placeholder={view.value === "PRODUCT" ? "Search name or code" : `Search ${view.one.toLowerCase()} name`} label={`Search ${view.noun}`} data-testid="sp-search" />
      {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      <FilterBar onClear={() => { setSearch(""); setFrom(""); setTo(""); setStatus(ALL); }} canClear={Boolean(search || from || to || status !== ALL)} data-testid="sp-filters">
        <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}><DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Last 90 days" /></Field>
        <Field label="To"><DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Today" /></Field>
      </FilterBar>
      <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={[{ value: ALL, label: "All" }, ...Object.entries(STATUS).map(([value, m]) => ({ value, label: counts[value] == null ? m.label : `${m.label} ${counts[value]}` }))]} />
    </div>
  );
  return (
    <ReportPage {...header} filters={filters}
      actions={<ExportButton permission={view.export} disabled={rangeBad} request={{ path: "/api/v1/reports/sales-performance/export", query: { view: view.value, ...filter }, fallbackName: view.file }} data-testid="sp-export" />}
      footer={<Pagination page={page} size={SALES_PERFORMANCE_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={query.isFetching} noun={view.noun} />}
    >
      {query.isError && !rangeBad ? <Callout tone="critical">{problemMessage(query.error, "Couldn’t load the report.")}</Callout> : (
        <div className="flex flex-col gap-3">
          {d && (
            <>
              <p className="text-[12.5px] text-ink-3" data-testid="sp-period">
                {formatDate(d.from ?? "")} to {formatDate(d.to ?? "")}, against {formatDate(d.previousFrom ?? "")} to {formatDate(d.previousTo ?? "")}. Posted {view.value === "VENDOR" ? "purchase invoices" : "bills"} with GST, before returns.
                {" "}Growing is {d.growthPct}% up or more, declining {d.declinePct}% down or more, dormant had {view.amount.toLowerCase()} before and none now.
              </p>
              <dl className="grid grid-cols-2 gap-3 md:grid-cols-3 lg:grid-cols-5" data-testid="sp-summary">
                {cards.map(([key, label, value]) => (
                  <Card key={key} className="flex flex-col gap-1 p-4"><dt className="text-[12px] text-ink-3">{label}</dt><dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink" data-testid={`sp-${key}`}>{value}</dd></Card>
                ))}
              </dl>
              {d.cutShort && <Callout tone="warning">There are more {view.noun} than this report can read at once, so the smallest are left out. Choose a shorter period.</Callout>}
            </>
          )}
          <DataTable label={`Performance of ${view.noun}`} rows={rangeBad ? [] : (d?.items ?? [])} getKey={(r) => r.id ?? r.name ?? ""} columns={columns} loading={!rangeBad && query.isPending} emptyTitle={`No ${view.noun} match.`} data-testid="sp-table" />
        </div>
      )}
    </ReportPage>
  );
}
