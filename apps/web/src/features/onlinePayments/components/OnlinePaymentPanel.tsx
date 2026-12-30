"use client";

import Link from "next/link";
import { Badge, Button, Callout, Skeleton, formatDate, formatMoney, type Tint } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useCheckOnlinePayment, useOnlinePayment } from "../queries";
import { RefundForm } from "./RefundForm";

const REFUND: Record<string, { label: string; tint: Tint }> = {
  STARTING: { label: "Not confirmed yet", tint: "amber" },
  PENDING: { label: "On its way", tint: "amber" },
  PROCESSED: { label: "Sent back", tint: "green" },
  FAILED: { label: "Failed", tint: "red" },
};

/** One online payment: its bill, its refunds, and what may still go back. */
export function OnlinePaymentPanel({ id, canRefund }: { id: string; canRefund: boolean }) {
  const one = useOnlinePayment(id);
  const check = useCheckOnlinePayment(id);
  if (one.isError) return <Callout tone="critical">{problemMessage(one.error, "Couldn’t load this payment.")}</Callout>;
  const p = one.data;
  if (!p) return <Skeleton className="h-40" />;
  const open = (p.refunds ?? []).some((r) => r.status === "STARTING" || r.status === "PENDING");
  const loose = Number(p.refundable) > 0;
  return (
    <div className="flex flex-col gap-4 text-[13px]" data-testid="online-payment">
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1.5">
        <dt className="text-ink-3">Amount</dt><dd className="text-right font-medium tabular-nums text-ink">{formatMoney(p.amount)}</dd>
        {p.paidAt && <><dt className="text-ink-3">Paid on</dt><dd className="text-right text-ink">{formatDate(p.paidAt)}</dd></>}
        {p.paymentId && <><dt className="text-ink-3">Razorpay payment</dt><dd className="text-right font-mono text-[12.5px] break-all text-ink">{p.paymentId}</dd></>}
        <dt className="text-ink-3">Bill</dt>
        <dd className="text-right text-ink">{p.invoiceId ? <Link className="underline underline-offset-4" href={`/sales/invoices/detail/?id=${p.invoiceId}`}>{p.invoiceNo}</Link> : "On no bill"}</dd>
        {p.billed && p.billed !== p.amount && <><dt className="text-ink-3">Used on the bill</dt><dd className="text-right tabular-nums text-ink">{formatMoney(p.billed)}</dd></>}
      </dl>
      {(p.refunds ?? []).length > 0 && (
        <ul className="flex flex-col divide-y divide-line border-y border-line" data-testid="online-refunds">
          {p.refunds!.map((r) => (
            <li key={r.id} className="flex flex-col gap-0.5 py-2">
              <span className="flex items-center justify-between gap-2"><b className="font-medium tabular-nums text-ink">{formatMoney(r.amount)}</b><Badge tint={REFUND[r.status ?? ""]?.tint ?? "slate"}>{REFUND[r.status ?? ""]?.label ?? r.status}</Badge></span>
              <span className="text-[12px] text-ink-3">{[formatDate(r.createdAt ?? ""), r.creditNoteNo, r.reason].filter(Boolean).join(" · ")}</span>
              {r.failure && <span className="text-[12px] text-critical">{r.failure}</span>}
            </li>
          ))}
        </ul>
      )}
      {(p.status !== "PAID" || open) && (
        <div className="flex flex-col gap-2">
          <p className="text-[12.5px] text-ink-3">{open ? "Razorpay has not finished the refund. Banks can take 5 to 7 working days." : "Not paid when last asked."}</p>
          {check.isError && <Callout tone="critical">{problemMessage(check.error, "Couldn’t ask Razorpay.")}</Callout>}
          <div><Button size="sm" variant="outline" loading={check.isPending} onClick={() => check.mutate()} data-testid="online-check">Ask Razorpay again</Button></div>
        </div>
      )}
      {canRefund && p.status === "PAID" && (loose || (p.notes ?? []).length > 0
        // A new form each time money went back, so nothing typed before is sent twice.
        ? <RefundForm key={p.refunded} payment={p} />
        : p.invoiceId && Number(p.refunded) < Number(p.amount) && <p className="text-[12.5px] text-ink-3" data-testid="online-needs-return">This money is on a bill. To send it back, first <Link className="underline underline-offset-4" href="/sales/returns/new/">post a sales return</Link> settled by refund.</p>)}
    </div>
  );
}
