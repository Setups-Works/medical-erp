"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { AgentCommissionRow } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DataTable, DatePicker, Field, FilterBar, Pagination, SearchInput, Segmented, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { COMMISSION_PAGE_SIZE, useCommissionReport, type CommissionFilter } from "../queries";

const TYPES = [
  { value: "AGENT", label: "Agents" },
  { value: "SALESMAN", label: "Salesmen" },
] as const;

/** What each agent or salesman earns in a period, with the customers behind it. Posting it is done under Commission & TDS. */
export function CommissionReport() {
  const permissions = usePermissions();
  const [type, setType] = useState<CommissionFilter["type"]>("AGENT");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [openId, setOpenId] = useState<string | null>(null);
  useEffect(() => {
    setPage(0);
    setOpenId(null);
  }, [type, q, from, to]);
  const rangeBad = Boolean(from && to && from > to);
  const filter: CommissionFilter = { type, q, from: from || undefined, to: to || undefined };
  const query = useCommissionReport(filter, page, !rangeBad);
  const d = query.data;
  const open = d?.items?.find((r) => r.payeeId === openId);

  const columns: TableColumn<AgentCommissionRow>[] = [
    { key: "name", header: type === "AGENT" ? "Agent" : "Salesman", cell: (r) => <span className="flex items-center gap-2">{r.name}{!r.active && <Badge tint="slate">Inactive</Badge>}</span> },
    { key: "pct", header: "Commission %", numeric: true, cell: (r) => r.percent ?? <span className="text-ink-3">not set</span> },
    { key: "bills", header: "Bills", numeric: true, cell: (r) => r.bills },
    { key: "net", header: "Net sales", numeric: true, cell: (r) => formatMoney(r.netSales ?? "0") },
    { key: "com", header: "Commission", numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.commission ?? "0")}</span> },
    {
      key: "open",
      header: "Customers",
      numeric: true,
      cell: (r) => (
        <Button size="sm" variant="ghost" aria-expanded={openId === r.payeeId} aria-label={`Customers of ${r.name}`} onClick={() => setOpenId(openId === r.payeeId ? null : (r.payeeId ?? null))}>
          {r.customers?.length ?? 0}
        </Button>
      ),
    },
  ];

  return (
    <div className="flex flex-col gap-3" data-testid="commission-report">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
        <Segmented aria-label="Commission for" value={type} onValueChange={(v) => setType(v as CommissionFilter["type"])} options={TYPES} />
        <SearchInput value={search} onChange={setSearch} placeholder="Search by name or code" label="Search the report" data-testid="cr-search" />
        <span className="sm:ml-auto">
          <ExportButton permission="reporting.commission.export" disabled={rangeBad} request={{ path: "/api/v1/reports/agent-commission/export", query: { ...filter }, fallbackName: "agent-commission.csv" }} data-testid="cr-export" />
        </span>
      </div>
      {search.trim().length > 0 && search.trim().length < MIN_SEARCH && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      <FilterBar onClear={() => { setSearch(""); setFrom(""); setTo(""); }} canClear={Boolean(search || from || to)}>
        <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}><DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Last 30 days" /></Field>
        <Field label="To"><DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Today" /></Field>
      </FilterBar>
      {query.isError && !rangeBad ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()}>Try again</Button>}>
          {problemMessage(query.error, "Couldn’t load the commission report.")}
        </Callout>
      ) : (
        <>
          {d && (
            <p className="text-[12.5px] text-ink-3" data-testid="cr-summary">
              {formatDate(d.from ?? "")} to {formatDate(d.to ?? "")}. Commission {formatMoney(d.totals?.commission ?? "0")} on net sales of {formatMoney(d.totals?.netSales ?? "0")} {d.commissionOn === "TOTAL" ? "with GST" : "before GST"}.
              {permissions.has("accounting.commission.post") && (
                <>
                  {" "}
                  <Link href="/reports/commissions/" className="underline underline-offset-2">Post it to the books</Link>
                </>
              )}
            </p>
          )}
          <DataTable label="Commission" rows={rangeBad ? [] : (d?.items ?? [])} getKey={(r) => r.payeeId ?? ""} columns={columns} loading={!rangeBad && query.isPending} emptyTitle={q ? "Nothing matches." : type === "AGENT" ? "No agents yet." : "No salesmen yet."} data-testid="cr-table" />
          {open && (
            <Card className="flex flex-col gap-2 p-4" data-testid="cr-customers">
              <h2 className="text-[13.5px] font-medium text-ink">Customers of {open.name}</h2>
              {open.customers?.length ? (
                <ul className="flex flex-col divide-y divide-line">
                  {open.customers.map((c) => (
                    <li key={c.customerId} className="flex flex-wrap items-center gap-x-4 py-2 text-[12.5px]">
                      <Link href={`/masters/customers/detail/?id=${c.customerId}`} className="min-w-0 flex-1 basis-40 text-ink underline-offset-2 hover:underline">{c.name}</Link>
                      <span className="text-ink-3">{c.bills} bills</span>
                      <span className="text-ink-3">{formatMoney(c.netSales ?? "0")} at {c.percent ?? "no"}%</span>
                      <span className="font-medium text-ink tabular-nums">{formatMoney(c.commission ?? "0")}</span>
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="text-[12.5px] text-ink-3">No customer is set to them yet. Set it on the customer&rsquo;s page.</p>
              )}
            </Card>
          )}
          <Pagination page={page} size={COMMISSION_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={query.isFetching} noun={type === "AGENT" ? "agents" : "salesmen"} />
        </>
      )}
    </div>
  );
}
