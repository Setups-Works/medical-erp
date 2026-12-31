"use client";

import { useState } from "react";
import type { OnlinePayment } from "@marunthagam/api-client";
import { Badge, Callout, DataList, DatePicker, Field, FilterBar, Pagination, ReportPage, Segmented, formatDate, formatMoney, type DataColumn, type Tint } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ONLINE_PAGE_SIZE, useOnlinePayments, type OnlineFilter } from "../queries";
import { OnlinePaymentPanel } from "./OnlinePaymentPanel";

const STATUS: Record<string, { label: string; tint: Tint }> = {
  WAITING: { label: "Waiting", tint: "amber" },
  PAID: { label: "Paid", tint: "green" },
  CANCELLED: { label: "Cancelled", tint: "slate" },
  EXPIRED: { label: "Ran out", tint: "slate" },
};
const SHOW: { value: OnlineFilter["show"]; label: string }[] = [{ value: "ALL", label: "All" }, { value: "UNBILLED", label: "On no bill" }, { value: "PAID", label: "Paid" }, { value: "REFUNDED", label: "Sent back" }];

/** Whether the money is on a bill, sent back, or still on neither. */
const where = (p: OnlinePayment) => (p.invoiceNo ? `Bill ${p.invoiceNo}` : p.status !== "PAID" ? "" : Number(p.refundable) > 0 ? "On no bill" : "Sent back");

/** Online payments (/finance/online-payments, POS-08): every payment asked for through Razorpay, the bill it is on, and refunds. */
export function OnlinePaymentsScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("payment.online.view");
  const [show, setShow] = useState<OnlineFilter["show"]>("ALL");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [openId, setOpenId] = useState<string | null>(null);
  const list = useOnlinePayments({ show, from: from || undefined, to: to || undefined }, page, canView);
  const filter = (change: () => void) => { change(); setPage(0); };
  const header = { eyebrow: "Finance", title: "Online payments", description: "Payments customers made through Razorpay: the bill each one is on, money that is on no bill, and refunds." };
  if (!permissions.isPending && !canView) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see online payments. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  const status = (p: OnlinePayment) => <Badge tint={STATUS[p.status ?? ""]?.tint ?? "slate"}>{STATUS[p.status ?? ""]?.label ?? p.status}</Badge>;
  const columns: DataColumn<OnlinePayment>[] = [
    { id: "date", header: "Asked on", track: "110px", className: "text-ink-2", cell: (p) => formatDate(p.askedAt ?? "") },
    { id: "amount", header: "Amount", track: "120px", className: "text-right tabular-nums", cell: (p) => formatMoney(p.amount) },
    { id: "status", header: "Status", track: "110px", cell: status },
    { id: "bill", header: "Where it is", track: "minmax(0,1.2fr)", className: "truncate", cell: where },
    { id: "ref", header: "Payment", track: "minmax(0,1.2fr)", className: "truncate font-mono text-[12.5px] text-ink-2", cell: (p) => p.paymentId ?? "" },
    { id: "back", header: "Sent back", track: "110px", className: "text-right tabular-nums text-ink-2", cell: (p) => (Number(p.refunded) > 0 ? formatMoney(p.refunded) : "") },
    { id: "branch", header: "Branch", track: "minmax(0,0.8fr)", className: "truncate text-ink-2", cell: (p) => p.branchName },
  ];
  return (
    <ReportPage {...header}>
      <div className="flex flex-col gap-3" data-testid="online-payments">
        <Segmented aria-label="Show" value={show} onValueChange={(v) => filter(() => setShow(v as OnlineFilter["show"]))} options={SHOW} />
        <FilterBar canClear={Boolean(from || to)} onClear={() => filter(() => { setFrom(""); setTo(""); })}>
          <Field label="Asked from" optional><DatePicker value={from} onChange={(v) => filter(() => setFrom(v))} max={to || undefined} placeholder="Any date" /></Field>
          <Field label="to" optional><DatePicker value={to} onChange={(v) => filter(() => setTo(v))} min={from || undefined} placeholder="Any date" /></Field>
        </FilterBar>
        {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the online payments.")}</Callout> : (
          <DataList items={list.data?.items ?? []} getKey={(p) => p.id ?? ""} columns={columns} loading={list.isPending} onSelect={(p) => setOpenId(p.id ?? null)}
            stacked={(p) => (<><span className="flex items-center justify-between gap-2"><b className="font-medium tabular-nums">{formatMoney(p.amount)}</b>{status(p)}</span><span className="text-[12.5px] text-ink-3">{[formatDate(p.askedAt ?? ""), where(p)].filter(Boolean).join(" · ")}</span></>)}
            emptyTitle="No online payments here. They appear once Razorpay is switched on in Integrations and a bill is paid by UPI." data-testid="online-list" />
        )}
        <Pagination page={page} size={ONLINE_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="payments" />
      </div>
      <FormSheet open={openId !== null} title="Online payment" onClose={() => setOpenId(null)}>
        <OnlinePaymentPanel id={openId ?? ""} canRefund={permissions.has("payment.online.refund")} />
      </FormSheet>
    </ReportPage>
  );
}
