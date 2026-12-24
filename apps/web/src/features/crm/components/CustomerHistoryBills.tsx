"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { CustomerHistoryBill } from "@marunthagam/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, Pagination, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { customerHistoryFilter } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { HISTORY_PAGE_SIZE, useCustomerHistoryBills } from "../queries";
import { invoiceHref } from "../utils";

/** Bills tab: the customer's posted sales invoices, newest first, with an inclusive date range. Each number opens the invoice. */
export function CustomerHistoryBills({ customerId }: { customerId: string }) {
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const check = customerHistoryFilter.safeParse({ from, to });
  const filterError = check.success ? undefined : check.error.issues[0]?.message;
  const bills = useCustomerHistoryBills(customerId, filterError ? {} : { from: from || undefined, to: to || undefined }, page, !filterError);

  useEffect(() => setPage(0), [from, to]);

  const data = bills.data;
  const showBranch = new Set((data?.items ?? []).map((b) => b.branchId)).size > 1;
  const columns: TableColumn<CustomerHistoryBill>[] = [
    {
      key: "docNo",
      header: "Bill no.",
      cell: (r) =>
        r.id ? (
          <Link href={invoiceHref(r.id)} className="font-mono underline underline-offset-2" data-testid="history-bill-link">
            {r.docNo}
          </Link>
        ) : (
          <span className="font-mono">{r.docNo}</span>
        ),
    },
    { key: "docDate", header: "Date", numeric: true, cell: (r) => formatDate(r.docDate) },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: CustomerHistoryBill) => r.branchName } satisfies TableColumn<CustomerHistoryBill>] : []),
    { key: "payment", header: "Payment", cell: (r) => r.paymentMode ?? "" },
    { key: "total", header: "Total", numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.total)}</span> },
  ];
  const canClear = Boolean(from || to);
  return (
    <div className="flex flex-col gap-3" data-testid="history-bills">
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
      {bills.isError && !filterError ? (
        <Callout
          tone="critical"
          action={
            <Button variant="outline" size="sm" onClick={() => void bills.refetch()} data-testid="history-bills-retry">
              Try again
            </Button>
          }
        >
          {problemMessage(bills.error, "Couldn't load the bills.")}
        </Callout>
      ) : (
        <>
          {data && !filterError && (data.totalItems ?? 0) > 0 && (
            <p className="text-[13px] text-ink-2" data-testid="history-bills-total">
              {data.totalItems} {data.totalItems === 1 ? "bill" : "bills"} {canClear ? "in this period" : "in all"}, <span className="tabular-nums font-medium text-ink">{formatMoney(data.filteredTotal)}</span> in total.
            </p>
          )}
          <DataTable label="Bills" rows={filterError ? [] : (data?.items ?? [])} getKey={(r) => r.id ?? r.docNo ?? ""} columns={columns} loading={!filterError && bills.isPending} emptyTitle={canClear ? "No bills in this period." : "No bills for this customer yet."} data-testid="history-bills-table" />
          <Pagination page={page} size={HISTORY_PAGE_SIZE} totalItems={filterError ? 0 : (data?.totalItems ?? 0)} totalPages={filterError ? 0 : (data?.totalPages ?? 0)} onPageChange={setPage} busy={bills.isFetching} noun="bills" />
        </>
      )}
    </div>
  );
}
