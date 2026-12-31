"use client";

import Link from "next/link";
import { useState } from "react";
import type { CashShiftTransaction } from "@marunthagam/api-client";
import { Badge, Callout, DataList, Field, Pagination, ReportPage, Select, Skeleton, formatMoney, type DataColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { SHIFT_PAGE_SIZE, useCurrentShift, useShift, useShiftOptions, useShiftTransactions, useShifts } from "../queries";
import { Figures, when } from "./CounterClosingScreen";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";

const LATEST = "LATEST";

/**
 * Cash register (/sales/cash-register, POS-14): the counter's transactions. Shows a shift (the open one, or an earlier one picked from the list)
 * with its figures (bills, sales, per tender, expected cash) and every bill posted while it was open, with the cash each kept. Opening and
 * closing the shift is on Counter closing. Needs sales.shift.view; the API limits rows to the branches the person works at.
 */
export function CashRegisterScreen() {
  const permissions = usePermissions();
  const eyebrow = useDocEyebrow("Sales");
  const options = useShiftOptions();
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("sales.shift.view");
  const [branch, setBranch] = useState("");
  const [picked, setPicked] = useState(LATEST);
  const [page, setPage] = useState(0);
  const branches = options.data?.branches ?? [];
  const branchId = branch || (branches.length === 1 ? (branches[0]?.id ?? "") : "");
  const current = useCurrentShift(branchId);
  const shifts = useShifts({ branchId: branchId || undefined }, 0, !denied && Boolean(branchId));
  const openId = current.data?.id ?? "";
  const latestId = openId || (shifts.data?.items ?? []).find((s) => s.branchId === branchId)?.id || "";
  const shiftId = picked === LATEST ? latestId : picked;
  const shift = useShift(shiftId);
  const tx = useShiftTransactions(shiftId, page);
  const header = { eyebrow, title: "Cash register", };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see the cash register. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const columns: DataColumn<CashShiftTransaction>[] = [
    { id: "no", header: "Bill", track: "150px", cell: (r) => <span className="font-mono text-[13px]">{r.docNo}</span> },
    { id: "time", header: "Time", track: "150px", className: "text-ink-2", cell: (r) => when(r.postedAt) },
    { id: "customer", header: "Customer", track: "minmax(0,1.5fr)", className: "truncate text-ink-2", cell: (r) => r.customerName ?? "Walk-in" },
    { id: "mode", header: "Paid by", track: "minmax(0,1fr)", className: "truncate text-ink-2", cell: (r) => r.paymentLabel ?? "" },
    { id: "total", header: "Total", track: "110px", className: "text-right tabular-nums", cell: (r) => formatMoney(r.total) },
    { id: "cash", header: "Cash kept", track: "110px", className: "text-right tabular-nums font-medium", cell: (r) => formatMoney(r.cash) },
  ];
  const stacked = (r: CashShiftTransaction) => (
    <>
      <span className="flex items-baseline justify-between gap-2"><span className="font-mono text-[13px]">{r.docNo}</span><span className="tabular-nums text-[13px] font-medium">{formatMoney(r.total)}</span></span>
      <span className="text-[12.5px] text-ink-2">{when(r.postedAt)} · {r.customerName ?? "Walk-in"}</span>
      <span className="text-[12px] tabular-nums text-ink-3">{r.paymentLabel}, {formatMoney(r.cash)} cash kept</span>
    </>
  );
  const choices = [{ value: LATEST, label: openId ? "Open shift" : "Latest shift" }, ...(shifts.data?.items ?? []).filter((s) => s.id !== latestId || picked !== LATEST).map((s) => ({ value: s.id ?? "", label: `${when(s.openedAt)} (${s.status === "OPEN" ? "open" : "closed"})` }))];
  return (
    <ReportPage {...header} actions={permissions.has("sales.shift.manage") ? <Link href="/sales/counter-closing/" className="text-[13px] font-medium text-ink underline underline-offset-4" data-testid="reg-closing-link">Open or close the shift</Link> : undefined}>
      <div className="flex flex-col gap-4" data-testid="reg-body">
        <div className="flex flex-col gap-2 sm:flex-row sm:items-end">
          {branches.length > 1 && (
            <Field label="Counter">
              <Select value={branchId} onValueChange={(v) => { setBranch(v); setPicked(LATEST); setPage(0); }} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose the counter" className="sm:w-64" data-testid="reg-branch" />
            </Field>
          )}
          {branchId && choices.length > 1 && (
            <Field label="Shift">
              <Select value={picked} onValueChange={(v) => { setPicked(v); setPage(0); }} options={choices} className="sm:w-72" aria-label="Shift" data-testid="reg-shift" />
            </Field>
          )}
        </div>
        {!branchId ? (
          <p className="text-[13px] text-ink-3">Choose a counter.</p>
        ) : !shiftId ? (
          <p className="text-[13px] text-ink-3" data-testid="reg-none">No shift has been opened at this counter yet.</p>
        ) : shift.isError ? (
          <Callout tone="critical">{problemMessage(shift.error, "Couldn’t load the shift.")}</Callout>
        ) : !shift.data ? (
          <Skeleton className="h-32" />
        ) : (
          <>
            <div className="flex flex-wrap items-center gap-2"><Badge tint={shift.data.live ? "green" : "slate"}>{shift.data.live ? "Open" : "Closed"}</Badge><span className="text-[13px] text-ink-3">{`${shift.data.branchName}, since ${when(shift.data.openedAt)}`}</span></div>
            <Figures r={shift.data} />
            {tx.isError ? (
              <Callout tone="critical">{problemMessage(tx.error, "Couldn’t load the transactions.")}</Callout>
            ) : (
              <DataList items={tx.data?.items ?? []} getKey={(r) => r.invoiceId ?? ""} columns={columns} stacked={stacked} loading={tx.isPending} emptyTitle="No bills in this shift yet." data-testid="reg-list" />
            )}
            <Pagination page={page} size={SHIFT_PAGE_SIZE} totalItems={tx.data?.totalItems ?? 0} totalPages={tx.data?.totalPages ?? 0} onPageChange={setPage} busy={tx.isFetching} noun="bills" />
          </>
        )}
      </div>
    </ReportPage>
  );
}
