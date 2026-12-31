"use client";

import { ExportButton } from "@/features/reports/components/ExportButton";
import Link from "next/link";
import { useEffect, useState } from "react";
import type { PartyBalanceRow } from "@marunthagam/api-client";
import { Callout, Card, Checkbox, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { customerOutstandingFilter } from "@marunthagam/validation";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { BALANCES_PAGE_SIZE, usePartyBalances } from "../queries";
import { customerLedgerHref, customerOutstandingHref, supplierLedgerHref, supplierOutstandingHref } from "../utils";

const COPY = {
  customers: { title: "Customer ledger", eyebrow: "Finance / Receivables", description: "Customers who owe you money, largest first, with how old it is.", noun: "customers", empty: "No customer owes you anything.", balance: "They owe", outstanding: customerOutstandingHref, ledger: customerLedgerHref, search: "Search customers" },
  suppliers: { title: "Supplier ledger", eyebrow: "Finance / Payables", description: "Suppliers you owe money to, largest first, with how old it is.", noun: "suppliers", empty: "You don’t owe any supplier anything.", balance: "You owe", outstanding: supplierOutstandingHref, ledger: supplierLedgerHref, search: "Search suppliers" },
} as const;

/**
 * Receivables and payables across every party (PTY-06, /finance/ledgers/customers and /suppliers): the finance view of
 * who owes the business and whom it owes, with the ageing buckets, one row per party. Every figure equals that party's own
 * Outstanding page, which the name opens; the party's ledger is one click further. Read-only. Needs party.outstanding.view
 * (ledger links also party.ledger.view); the API checks every call.
 */
export function PartyBalancesScreen({ kind }: { kind: "customers" | "suppliers" }) {
  const copy = COPY[kind];
  const permissions = usePermissions();
  const canLedger = permissions.has("party.ledger.view");
  const allowed = permissions.has("party.outstanding.view");
  const [search, setSearch] = useState("");
  const q = useDebouncedValue(search).trim();
  const [asOf, setAsOf] = useState("");
  const [overdueOnly, setOverdueOnly] = useState(false);
  const [page, setPage] = useState(0);
  useEffect(() => setPage(0), [q, asOf, overdueOnly, kind]);
  const check = customerOutstandingFilter.safeParse({ asOf, branchId: "" });
  const dateError = check.success ? undefined : check.error.issues[0]?.message;
  const list = usePartyBalances(kind, { q, asOf: dateError ? "" : asOf, overdueOnly }, page, allowed);
  const data = list.data;

  if (!permissions.isPending && !allowed) {
    return (
      <ReportPage eyebrow={copy.eyebrow} title={copy.title}>
        <Callout tone="warning">You don&rsquo;t have permission to see what is owed. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const labels = (data?.ageing ?? []).map((b) => b.label ?? "");
  const columns: TableColumn<PartyBalanceRow>[] = [
    {
      key: "name",
      header: kind === "customers" ? "Customer" : "Supplier",
      cell: (r) => (
        <span className="flex flex-col">
          <Link href={copy.outstanding(r.id ?? "")} className="font-medium text-ink underline-offset-2 hover:underline" data-testid="balance-name">
            {r.name}
          </Link>
          {r.code && <span className="font-mono text-[12px] text-ink-3">{r.code}</span>}
        </span>
      ),
    },
    { key: "balance", header: copy.balance, numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.balance)}</span> },
    { key: "overdue", header: "Overdue", numeric: true, cell: (r) => (Number(r.overdue) > 0 ? formatMoney(r.overdue) : "") },
    ...labels.map((label, i) => ({ key: `b${i}`, header: label, numeric: true, cell: (r: PartyBalanceRow) => (Number(r.buckets?.[i]) > 0 ? formatMoney(r.buckets?.[i]) : "") }) satisfies TableColumn<PartyBalanceRow>),
    ...(canLedger ? [{ key: "ledger", header: "", cell: (r: PartyBalanceRow) => <Link href={copy.ledger(r.id ?? "")} className="text-[13px] underline underline-offset-2">Ledger</Link> } satisfies TableColumn<PartyBalanceRow>] : []),
  ];

  const filters = (
    <FilterBar onClear={() => { setSearch(""); setAsOf(""); setOverdueOnly(false); }} canClear={Boolean(search || asOf || overdueOnly)} data-testid="balances-filters">
      <Field label="Search">
        <SearchInput value={search} onChange={setSearch} placeholder={copy.search} label={copy.search} data-testid="balances-search" />
      </Field>
      <Field label="As of" error={dateError}>
        <DatePicker value={asOf} onChange={setAsOf} placeholder="Today" />
      </Field>
      <Field label="Only overdue">
        <Checkbox checked={overdueOnly} onChange={(e) => setOverdueOnly(e.target.checked)} aria-label="Only parties with something overdue" data-testid="balances-overdue" />
      </Field>
    </FilterBar>
  );

  return (
    <ReportPage
      eyebrow={copy.eyebrow}
      title={copy.title}
      description={copy.description}
      filters={filters}
      actions={<ExportButton permission="reporting.outstanding.export" request={{ path: `/api/v1/finance/ledgers/${kind}/export`, query: { q: q || undefined, asOf: dateError || !asOf ? undefined : asOf, overdueOnly: overdueOnly ? "true" : undefined }, fallbackName: kind === "customers" ? "receivables-ageing.csv" : "payables-ageing.csv" }} disabled={Boolean(dateError)} data-testid="balances-export" />}
      footer={<Pagination page={page} size={BALANCES_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun={copy.noun} />}
    >
      {list.isError && <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the list.")}</Callout>}
      {data && (
        <div className="flex flex-col gap-3" data-testid="balances-summary">
          <dl className="grid grid-cols-2 gap-3 md:grid-cols-3">
            <Card className="flex flex-col gap-1 p-4">
              <dt className="text-[12px] text-ink-3">{kind === "customers" ? "Total receivable" : "Total payable"}</dt>
              <dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink" data-testid="balances-total">{formatMoney(data.total)}</dd>
            </Card>
            <Card className="flex flex-col gap-1 p-4">
              <dt className="text-[12px] text-ink-3">Overdue</dt>
              <dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink">{formatMoney(data.overdue)}</dd>
            </Card>
            <Card className="flex flex-col gap-1 p-4">
              <dt className="text-[12px] text-ink-3">{kind === "customers" ? "Customers owing" : "Suppliers owed"}</dt>
              <dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink">{data.totalItems}</dd>
            </Card>
          </dl>
          {(data.ageing ?? []).length > 0 && (
            <Card className="flex flex-col gap-3 p-4" data-testid="balances-ageing">
              <div className="flex flex-wrap items-baseline justify-between gap-2">
                <h2 className="text-[14px] font-semibold text-ink">By age</h2>
                <span className="text-[12px] text-ink-3">As of {formatDate(data.asOf)}</span>
              </div>
              <dl className="grid grid-cols-2 gap-3 md:grid-cols-5">
                {(data.ageing ?? []).map((b) => (
                  <div key={b.label} className="flex flex-col gap-1">
                    <dt className="text-[12px] text-ink-3">{b.label}</dt>
                    <dd className="text-[15px] font-medium tabular-nums text-ink">{formatMoney(b.amount)}</dd>
                  </div>
                ))}
              </dl>
            </Card>
          )}
        </div>
      )}
      <DataTable label={copy.title} rows={data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} loading={list.isPending && allowed} emptyTitle={copy.empty} data-testid="balances-table" />
      <ul className="list-disc pl-5 text-[12px] text-ink-3" data-testid="balances-notes">
        {(data?.notes ?? []).map((n) => (
          <li key={n}>{n}</li>
        ))}
      </ul>
    </ReportPage>
  );
}
