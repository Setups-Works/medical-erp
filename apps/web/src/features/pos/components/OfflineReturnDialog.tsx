"use client";

import { useRef, useState } from "react";
import { Button, Callout, Checkbox, Dialog, DialogContent, Input, Select, formatDate, formatMoney } from "@marunthagam/ui";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { keepOfflineReturn } from "../offlineQueue";
import { refundOf, returnBody, searchSold, soldBills, type Refund, type ReturnChoice, type SoldBill } from "../offline/returns";
import type { OfflineCounter } from "../offline/useOfflineCounter";

const SHOWN = 30;

/**
 * A sales return without a connection (F12, RET-01): a recent bill, what came back, and cash to the customer. It is kept on
 * this computer like a bill and sent when the connection returns.
 */
export function OfflineReturnDialog({ offline, onClose, onClosed, onKept }: {
  offline: OfflineCounter;
  onClose: () => void;
  onClosed: () => void;
  onKept: (key: string, docNo: string | null, bill: SoldBill, refund: Refund) => void;
}) {
  const { catalogue, waiting } = offline;
  const [text, setText] = useState("");
  const [bill, setBill] = useState<SoldBill | null>(null);
  const [qty, setQty] = useState<Record<number, string>>({});
  const [damaged, setDamaged] = useState<Record<number, boolean>>({});
  const reasons = catalogue.extras?.returns?.reasons ?? [];
  const [reason, setReason] = useState("");
  const [saving, setSaving] = useState(false);
  const key = useIdempotencyKey();
  const list = useRef<HTMLUListElement>(null);

  const all = soldBills(catalogue, waiting) ?? [];
  const found = searchSold(all, text).slice(0, SHOWN);
  const choices: ReturnChoice[] = bill?.lines.map((l) => ({ lineNo: l.lineNo, qty: qty[l.lineNo] ?? "", saleable: !damaged[l.lineNo] })) ?? [];
  const refund = bill ? refundOf(catalogue, bill, choices) : null;
  const typed = choices.some((c) => c.qty.trim() !== "");

  const choose = (next: SoldBill | null) => {
    setBill(next);
    setQty({});
    setDamaged({});
    key.reset();
  };
  const save = async () => {
    if (!bill || !refund || "problem" in refund || !reason || saving) return;
    setSaving(true);
    try {
      const kept = await keepOfflineReturn(returnBody(catalogue.branchId ?? "", bill, reason, refund), key.get(), refund.total);
      if (kept) onKept(key.get(), kept.docNo, bill, refund);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Dialog open onOpenChange={(open) => !open && !saving && onClose()}>
      <DialogContent
        className="sm:max-w-[560px]"
        title="Sales return"
        description={bill ? `Bill ${bill.docNo}${bill.customer ? `, ${bill.customer}` : ""}, ${formatDate(bill.date)}` : "Recent bills of this branch that were paid in full. The money goes back in cash."}
        onCloseAutoFocus={(e) => { e.preventDefault(); onClosed(); }}
        footer={bill ? (
          <>
            <Button variant="outline" onClick={() => choose(null)} disabled={saving}>Another bill</Button>
            <Button onClick={() => void save()} loading={saving} disabled={!refund || "problem" in refund || !reason} data-testid="pos-return-save">
              {refund && !("problem" in refund) ? `Give back ${formatMoney(refund.total)}` : "Give back"}
            </Button>
          </>
        ) : undefined}
      >
        {!bill ? (
          <div className="flex flex-col gap-2.5">
            <Input
              autoFocus
              aria-label="Find the bill"
              placeholder="Bill number, customer or medicine"
              value={text}
              onChange={(e) => setText(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter" && found[0]) choose(found[0]);
                if (e.key === "ArrowDown") {
                  e.preventDefault();
                  list.current?.querySelector("button")?.focus();
                }
              }}
              data-testid="pos-return-search"
            />
            {found.length === 0 ? (
              <p className="text-[13.5px] text-ink-3">{all.length === 0 ? "No recent bill on this computer can be returned." : "No recent bill matches. An older one needs the connection."}</p>
            ) : (
              <ul
                ref={list}
                aria-label="Bills"
                className="flex max-h-[45dvh] flex-col divide-y divide-line overflow-y-auto rounded-tile shadow-[inset_0_0_0_1px_var(--line)]"
                onKeyDown={(e) => {
                  if (e.key !== "ArrowDown" && e.key !== "ArrowUp") return;
                  e.preventDefault();
                  const buttons = Array.from(list.current?.querySelectorAll("button") ?? []);
                  const at = buttons.indexOf(document.activeElement as HTMLButtonElement);
                  buttons[Math.min(buttons.length - 1, Math.max(0, at + (e.key === "ArrowDown" ? 1 : -1)))]?.focus();
                }}
              >
                {found.map((b) => (
                  <li key={b.billKey ?? b.invoiceId}>
                    <Button variant="ghost" onClick={() => choose(b)} className="flex h-auto w-full items-start justify-between gap-3 rounded-none px-3.5 py-2.5 text-left font-normal whitespace-normal pointer-coarse:h-auto focus-visible:bg-accent-wash focus-visible:outline-none" data-testid="pos-return-bill">
                      <span className="min-w-0">
                        <span className="block truncate text-[13.5px] font-medium text-ink">{b.docNo}</span>
                        <span className="block truncate text-[12px] text-ink-3">{[b.customer, b.lines.map((l) => l.name).join(", ")].filter(Boolean).join(" · ")}</span>
                      </span>
                      <span className="shrink-0 text-[12.5px] text-ink-3">{formatDate(b.date)}</span>
                    </Button>
                  </li>
                ))}
              </ul>
            )}
          </div>
        ) : (
          <div className="flex flex-col gap-3">
            <ul className="flex max-h-[45dvh] flex-col divide-y divide-line overflow-y-auto">
              {bill.lines.map((l, i) => (
                <li key={l.lineNo} className="flex flex-wrap items-center gap-x-3 gap-y-1.5 py-2">
                  <span className="min-w-0 flex-1 basis-48">
                    <span className="block text-[13.5px] text-ink">{l.name}</span>
                    <span className="block text-[12px] text-ink-3">Batch {l.batchNo}, sold {l.sold}, can return {l.left}</span>
                  </span>
                  <Input
                    autoFocus={i === 0}
                    aria-label={`Quantity of ${l.name} returned`}
                    inputMode="decimal"
                    placeholder="0"
                    className="h-8 w-20 px-2 text-right tabular-nums"
                    value={qty[l.lineNo] ?? ""}
                    onChange={(e) => { setQty({ ...qty, [l.lineNo]: e.target.value }); key.reset(); }}
                    data-testid="pos-return-qty"
                  />
                  <label className="flex items-center gap-1.5 text-[12.5px] text-ink-2">
                    <Checkbox checked={Boolean(damaged[l.lineNo])} onChange={(e) => { setDamaged({ ...damaged, [l.lineNo]: e.target.checked }); key.reset(); }} />
                    Can&rsquo;t be sold again
                  </label>
                </li>
              ))}
            </ul>
            <Select aria-label="Reason" placeholder="Reason for the return" value={reason} onValueChange={(v) => { setReason(v); key.reset(); }} options={reasons.map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))} data-testid="pos-return-reason" />
            {typed && refund && "problem" in refund && <Callout tone="critical"><span data-testid="pos-return-problem">{refund.problem}</span></Callout>}
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}
