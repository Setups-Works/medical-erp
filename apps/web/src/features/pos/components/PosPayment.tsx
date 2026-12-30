"use client";

import { forwardRef, useImperativeHandle, useRef } from "react";
import type { PosOptions } from "@marunthagam/api-client";
import { Button, Input, cn, formatMoney } from "@marunthagam/ui";
import { InvoiceQr } from "@/features/sales/components/InvoiceQr";
import { CARD, VOUCHER, onlyMachine, tenderPayments, upiLink, type CardMachine, type Tender } from "../payment";
import { CardMachineSelect } from "./CardMachineSelect";
import { PosPanel } from "./PosPanel";
import { RazorpayQr, type RazorpayQrHandle } from "./RazorpayQr";
import { VoucherCodeField } from "./VoucherCodeField";

export type PosPaymentHandle = { /** F9: into the panel; pressed again inside it, the next mode. */ next: () => void; /** Save on a UPI bill: true when the Razorpay QR took over. */ askOnline: () => boolean };

const cell = "h-[30px] truncate rounded-tab px-1 text-[12.5px]";

/** The payment beside the bill: one mode for the whole amount, or Split for several (POS-07). Modes come from the API. */
export const PosPayment = forwardRef<PosPaymentHandle, {
  tenders: NonNullable<PosOptions["tenders"]>;
  /** The branch's card machines in use. */
  machines: CardMachine[];
  upiId: string | undefined;
  upiName: string | undefined;
  tender: Tender;
  onChange: (tender: Tender) => void;
  /** undefined until the server has priced the bill. */
  total: string | undefined;
  hasCustomer: boolean;
  branchId: string | undefined;
  onSplit: () => void;
  splitDisabled: boolean;
  onSave: () => void;
  /** Changes with each new bill, so a QR never carries over. */
  billNo: number;
  /** False when cut off or practising: no online payment then. */
  online: boolean;
  /** Razorpay confirmed the money: the tender to keep on the bill, which is saved next. */
  onPaidOnline: (tender: Tender) => void;
  onSkipOnline: () => void;
}>(function PosPayment({ tenders, machines, upiId, upiName, tender, onChange, total, hasCustomer, branchId, onSplit, splitDisabled, onSave, billNo, online, onPaidOnline, onSkipOnline }, ref) {
  const razorpay = useRef<RazorpayQrHandle>(null);
  const panel = useRef<HTMLDivElement>(null);
  const radios = useRef<Record<string, HTMLButtonElement | null>>({});
  const choose = (code: string) => {
    // Money has already arrived for this bill: another mode would lose track of it.
    if (tender.paid) return;
    onChange({ code, received: "", reference: "", terminalId: code === CARD ? onlyMachine(machines) : undefined });
    radios.current[code]?.focus();
  };
  const move = (by: number) => {
    const at = tenders.findIndex((t) => t.code === tender.code);
    const next = tenders[(at + by + tenders.length) % tenders.length];
    if (next?.code) choose(next.code);
  };
  useImperativeHandle(ref, () => ({
    next: () => (panel.current?.contains(document.activeElement) ? move(1) : radios.current[tender.code]?.focus()),
    askOnline: () => tender.code === "UPI" && (razorpay.current?.ask() ?? false),
  }));

  const result = tenderPayments(tender, total ?? "0", hasCustomer);
  const problem = "problem" in result && (total !== undefined || tender.code === "CREDIT") ? result.problem : null;
  const link = tender.code === "UPI" ? upiLink(upiId, upiName, total) : null;
  const onPaid = (paid: string, reference: string) => onPaidOnline({ code: "UPI", received: "", reference, paid });
  const plainQr = upiId ? (
    <div className="flex items-center gap-3">
      {link && <span data-testid="pos-upi-qr"><InvoiceQr value={link} size={132} label={`UPI QR code for ${formatMoney(total)}`} /></span>}
      <p className="min-w-0 text-[12px] break-words text-ink-3">Customer scans and pays {total !== undefined && <b className="font-medium text-ink">{formatMoney(total)}</b>} to <span className="font-mono text-ink-2">{upiId}</span>. Check the payment arrived before saving.</p>
    </div>
  ) : null;
  const enterSaves = (e: React.KeyboardEvent) => {
    if (e.key !== "Enter") return;
    e.preventDefault();
    onSave();
  };

  return (
    <PosPanel title="Payment" hotkey="F9" data-testid="pos-payment">
      <div ref={panel} className="flex flex-col gap-2">
        <div className="grid grid-cols-3 gap-0.5 rounded-ctl bg-sunken p-[3px]">
          <div role="radiogroup" aria-label="Payment mode" className="contents" onKeyDown={(e) => {
            if (!["ArrowLeft", "ArrowRight", "ArrowUp", "ArrowDown"].includes(e.key)) return;
            e.preventDefault();
            move(e.key === "ArrowRight" || e.key === "ArrowDown" ? 1 : -1);
          }}>
            {tenders.map((t) => {
              const on = t.code === tender.code;
              return (
                <button
                  key={t.code}
                  ref={(el) => { radios.current[t.code!] = el; }}
                  type="button"
                  role="radio"
                  aria-checked={on}
                  disabled={Boolean(tender.paid) && !on}
                  aria-label={t.label}
                  title={t.label}
                  tabIndex={on ? 0 : -1}
                  onClick={() => choose(t.code!)}
                  className={cn(cell, on ? "bg-raised font-medium text-ink shadow-[0_0_0_1px_var(--line)]" : "text-ink-3 hover:text-ink")}
                  data-testid={`pos-mode-${t.code}`}
                >
                  {(t.label ?? "").split(" (")[0]}
                </button>
              );
            })}
          </div>
          <Button variant="ghost" onClick={onSplit} disabled={splitDisabled} className={cn(cell, "text-ink-3 font-normal hover:text-ink pointer-coarse:h-[30px]")} data-testid="pos-split">Split…</Button>
        </div>

        {tender.code === "CASH" ? (
          <div className="flex items-center gap-2 text-[13px] text-ink-3">
            <label htmlFor="pos-received">Received</label>
            <Input id="pos-received" inputMode="decimal" placeholder="Exact" className="h-8 w-24 px-2 text-right tabular-nums" value={tender.received} onChange={(e) => onChange({ ...tender, received: e.target.value.trim() })} onKeyDown={enterSaves} data-testid="pos-received" />
            <span className="ml-auto">Change</span>
            <b className="min-w-16 text-right font-medium tabular-nums text-ink" role="status" data-testid="pos-quick-change">{"change" in result && tender.received !== "" && total !== undefined ? formatMoney(result.change) : "—"}</b>
          </div>
        ) : tender.code === VOUCHER ? (
          <VoucherCodeField value={tender.reference} onChange={(reference) => onChange({ ...tender, reference })} branchId={branchId} amount={total} onEnter={onSave} />
        ) : tender.code !== "CREDIT" && (
          <>
            {tender.code === "UPI" && (online
              ? <RazorpayQr key={billNo} ref={razorpay} branchId={branchId} total={total} paid={tender.paid} reference={tender.reference} onPaid={onPaid} onSkip={onSkipOnline} fallback={plainQr} />
              : plainQr)}
            {tender.code === CARD && <CardMachineSelect machines={machines} value={tender.terminalId} onChange={(terminalId) => onChange({ ...tender, terminalId })} />}
            <Input aria-label="Payment reference" placeholder="Reference number (optional)" maxLength={40} readOnly={Boolean(tender.paid)} className="h-8 px-2.5 text-[13px]" value={tender.reference} onChange={(e) => onChange({ ...tender, reference: e.target.value })} onKeyDown={enterSaves} data-testid="pos-reference" />
          </>
        )}
        {problem && (tender.code !== VOUCHER || tender.reference !== "") && <p className="text-[12px] text-critical" role="alert" data-testid="pos-payment-problem">{problem}</p>}
      </div>
    </PosPanel>
  );
});
