"use client";

import { useState } from "react";
import type { GiftVoucher, GiftVoucherOptions } from "@marunthagam/api-client";
import { Badge, Button, Callout, Dialog, DialogContent, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useVoucher } from "../queries";
import { entryLabel, voucherActions, voucherBadge } from "../utils";
import { VoucherChangeForm, type VoucherChange } from "./VoucherChangeForm";
import { VoucherPrint } from "./VoucherPrint";

type Props = { id: string; canManage: boolean; tenders: NonNullable<GiftVoucherOptions["tenders"]>; onClose: () => void };

/** One voucher: its code (only for those who sell them), what happened on it, and what can still be done. */
export function VoucherDialog({ id, canManage, tenders, onClose }: Props) {
  const voucher = useVoucher(id);
  const [change, setChange] = useState<VoucherChange | null>(null);
  const [printing, setPrinting] = useState(false);
  const v = voucher.data;
  const can = v && canManage ? voucherActions(v) : { refund: false, extend: false, close: false };
  return (
    <Dialog open onOpenChange={(o) => !o && onClose()}>
      <DialogContent
        title="Gift voucher"
        description="The code is as good as cash: give it only to the customer."
        footer={
          <>
            {v?.code && v.state === "ACTIVE" && <Button variant="outline" onClick={() => setPrinting(true)} disabled={printing} data-testid="voucher-print">Print</Button>}
            <Button onClick={onClose}>Done</Button>
          </>
        }
      >
        {voucher.isError ? (
          <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void voucher.refetch()}>Try again</Button>}>
            {problemMessage(voucher.error, "Couldn't load this voucher.")}
          </Callout>
        ) : !v ? (
          <Skeleton className="h-48" />
        ) : (
          <div className="flex flex-col gap-5" data-testid="voucher-detail">
            <Summary voucher={v} />
            {change ? (
              <VoucherChangeForm voucher={v} change={change} tenders={tenders} onDone={() => setChange(null)} />
            ) : (
              (can.refund || can.extend || can.close) && (
                <div className="flex flex-wrap gap-2">
                  {can.extend && <Button variant="outline" size="sm" onClick={() => setChange("extend")} data-testid="voucher-extend">Change last day</Button>}
                  {can.refund && <Button variant="outline" size="sm" onClick={() => setChange("refund")} data-testid="voucher-refund">Give money back</Button>}
                  {can.close && <Button variant="outline" size="sm" onClick={() => setChange("close")} data-testid="voucher-close">Close it</Button>}
                </div>
              )
            )}
            <History voucher={v} />
          </div>
        )}
        {printing && v?.code && <VoucherPrint voucher={v} onDone={() => setPrinting(false)} />}
      </DialogContent>
    </Dialog>
  );
}

function Summary({ voucher: v }: { voucher: GiftVoucher }) {
  const badge = voucherBadge(v.state);
  return (
    <div className="flex flex-col gap-3">
      <div className="flex flex-wrap items-center gap-3">
        <span className="font-mono text-[18px] text-ink select-all" data-testid="voucher-code">{v.code ?? `…${v.last4}`}</span>
        <Badge tint={badge.tint}>{badge.label}</Badge>
      </div>
      <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1 text-[13px]">
        <dt className="text-ink-3">Left</dt>
        <dd className="tabular-nums text-ink" data-testid="voucher-balance">{formatMoney(v.balance)} of {formatMoney(v.value)}</dd>
        <dt className="text-ink-3">Last day</dt>
        <dd className="tabular-nums text-ink">{formatDate(v.expiresOn ?? "")}</dd>
        {(v.recipient || v.partyName) && (
          <>
            <dt className="text-ink-3">For</dt>
            <dd className="text-ink">{[v.recipient, v.partyName].filter(Boolean).join(" · ")}</dd>
          </>
        )}
        <dt className="text-ink-3">{v.fromReturn ? "Goods returned at" : "Sold at"}</dt>
        <dd className="text-ink">{v.branchName}</dd>
      </dl>
    </div>
  );
}

function History({ voucher }: { voucher: GiftVoucher }) {
  return (
    <section className="flex flex-col gap-2 border-t border-line pt-4">
      <h3 className="text-[13.5px] font-semibold text-ink">What happened</h3>
      <ul className="flex flex-col divide-y divide-line text-[13px]" data-testid="voucher-history">
        {(voucher.entries ?? []).map((e) => (
          <li key={e.id} className="flex items-baseline gap-3 py-2">
            <span className="min-w-0 flex-1">
              <span className="block text-ink">{entryLabel(e.kind)}{e.docNo ? ` ${e.docNo}` : ""}</span>
              <span className="block text-[12px] text-ink-3">{[formatDate(e.on ?? ""), e.reference, e.note].filter(Boolean).join(" · ")}</span>
            </span>
            <span className="tabular-nums text-ink">{e.kind === "SALE" || e.kind === "RETURN" ? "" : "−"}{formatMoney(e.amount)}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}
