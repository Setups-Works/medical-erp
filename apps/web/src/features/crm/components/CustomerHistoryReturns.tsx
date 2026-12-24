"use client";

import { useEffect, useState } from "react";
import type { CustomerHistoryReturn } from "@marunthagam/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, Pagination, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { customerHistoryFilter } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { HISTORY_PAGE_SIZE, useCustomerHistoryReturns } from "../queries";
import { settleModeText } from "../utils";

/** Returns tab: posted credit notes given to the customer (a return becomes a credit note), newest first, with a date range. */
export function CustomerHistoryReturns({ customerId }: { customerId: string }) {
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const check = customerHistoryFilter.safeParse({ from, to });
  const filterError = check.success ? undefined : check.error.issues[0]?.message;
  const returns = useCustomerHistoryReturns(customerId, filterError ? {} : { from: from || undefined, to: to || undefined }, page, !filterError);

  useEffect(() => setPage(0), [from, to]);

  const data = returns.data;
  const showBranch = new Set((data?.items ?? []).map((r) => r.branchId)).size > 1;
  const columns: TableColumn<CustomerHistoryReturn>[] = [
    { key: "docNo", header: "Credit note no.", cell: (r) => <span className="font-mono">{r.docNo}</span> },
    { key: "docDate", header: "Date", numeric: true, cell: (r) => formatDate(r.docDate) },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: CustomerHistoryReturn) => r.branchName } satisfies TableColumn<CustomerHistoryReturn>] : []),
    { key: "settle", header: "Settled by", cell: (r) => settleModeText(r.settleMode) },
    { key: "total", header: "Amount", numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.total)}</span> },
  ];
  const canClear = Boolean(from || to);
  return (
    <div className="flex flex-col gap-3" data-testid="history-returns">
      <FilterBar
        onClear={() => {
          setFrom("");
          setTo("");
        }}
        canClear={canClear}
      >
        <Field label="From" error={filterError}>
          <DatePicker value={from} onChange={setFrom} placeholder="Any date" />
        </Field>
        <Field label="To">
          <DatePicker value={to} onChange={setTo} placeholder="Any date" />
        </Field>
      </FilterBar>
      {returns.isError && !filterError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void returns.refetch()} data-testid="history-returns-retry">
              Try again
            </Button>
          }
        >
          {problemMessage(returns.error, "Couldn't load the returns.")}
        </Callout>
      ) : (
        <>
          {data && !filterError && (data.totalItems ?? 0) > 0 && (
            <p className="text-[13px] text-ink-2" data-testid="history-returns-total">
              {data.totalItems} {data.totalItems === 1 ? "credit note" : "credit notes"} {canClear ? "in this period" : "in all"}, <span className="tabular-nums font-medium text-ink">{formatMoney(data.filteredTotal)}</span> in total.
            </p>
          )}
          <DataTable label="Returns" rows={filterError ? [] : (data?.items ?? [])} getKey={(r) => r.id ?? r.docNo ?? ""} columns={columns} loading={!filterError && returns.isPending} emptyTitle={canClear ? "No returns in this period." : "No returns for this customer."} data-testid="history-returns-table" />
          <Pagination page={page} size={HISTORY_PAGE_SIZE} totalItems={filterError ? 0 : (data?.totalItems ?? 0)} totalPages={filterError ? 0 : (data?.totalPages ?? 0)} onPageChange={setPage} busy={returns.isFetching} noun="credit notes" />
        </>
      )}
    </div>
  );
}
