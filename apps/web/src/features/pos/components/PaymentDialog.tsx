"use client";

import { useRef, useState } from "react";
import type { PosOptions } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Input, formatMoney } from "@marunthagam/ui";
import { voucherCode } from "@marunthagam/validation";
import { AMOUNT, CARD, VOUCHER, VOUCHER_CODE_NEEDED, onlyMachine, paise, rupees, wholeBill, type CardMachine, type Payment } from "../payment";
import { CardMachineSelect } from "./CardMachineSelect";
import { RazorpayQr, type RazorpayQrHandle } from "./RazorpayQr";
import { VoucherCodeField } from "./VoucherCodeField";

const UPI = "UPI";

/** POS-07: several modes on one bill; cash may be more than the bill and the change is shown. */
export function PaymentDialog({ open, onOpenChange, onClosed, total, tenders, machines, hasCustomer, branchId, pending, error, start, online = false, paidOnline, onPaidOnline, onSave }: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Where focus goes afterwards: the search box, ready for the next scan. */
  onClosed: () => void;
  total: string;
  tenders: NonNullable<PosOptions["tenders"]>;
  /** The branch's card machines in use. */
  machines: CardMachine[];
  hasCustomer: boolean;
  branchId: string | undefined;
  pending: boolean;
  error: string | null;
  /** The credit of an exchange, already filled in (POS-12). */
  start?: { voucher: string; amount: string };
  /** The UPI part may be asked for through Razorpay (POS-08); not offline and not while practising. */
  online?: boolean;
  /** UPI money Razorpay already confirmed for this bill: it stays on the bill whatever else changes. */
  paidOnline?: { amount: string; reference: string };
  onPaidOnline?: (paid: { amount: string; reference: string }) => void;
  onSave: (payments: Payment[]) => void;
}) {
  const due = paise(total || "0");
  // More than the bill can't go on it; what is left over is sent back from Online payments.
  const onBill = (paid: string) => rupees(paise(paid) > due ? due : paise(paid));
  const [amounts, setAmounts] = useState<Record<string, string>>({ ...(start ? { [VOUCHER]: start.amount } : {}), ...(paidOnline ? { [UPI]: onBill(paidOnline.amount) } : {}) });
  const razorpay = useRef<RazorpayQrHandle>(null);
  const [reference, setReference] = useState("");
  const [voucher, setVoucher] = useState(start?.voucher ?? "");
  const [terminalId, setTerminalId] = useState(onlyMachine(machines));
  const entered = tenders.filter((t) => (amounts[t.code!] ?? "") !== "");
  const invalid = entered.some((t) => !AMOUNT.test(amounts[t.code!]!));
  const paid = invalid ? 0n : entered.reduce((sum, t) => sum + paise(amounts[t.code!]!), 0n);
  const usesVoucher = entered.some((t) => t.code === VOUCHER);
  const noCode = usesVoucher && voucherCode(voucher) === null;
  // Nothing typed means the whole bill in cash.
  const short = entered.length > 0 && paid < due;
  const change = entered.length > 0 && paid > due ? paid - due : 0n;

  const upi = amounts[UPI] ?? "";
  const asksOnline = online && AMOUNT.test(upi) && paise(upi) > 0n;
  const post = (upiReference: string) =>
    onSave(entered.length === 0
      ? wholeBill("CASH", total)
      : entered.filter((t) => paise(amounts[t.code!]!) > 0n).map((t) => ({ tender: t.code!, amount: amounts[t.code!]!, reference: t.code === "CASH" ? undefined : t.code === VOUCHER ? voucher : (t.code === UPI ? upiReference : reference.trim()) || undefined, ...(t.code === CARD && terminalId ? { terminalId } : {}) })));
  const save = () => {
    if (invalid || short || noCode || pending) return;
    // A UPI part nobody has confirmed yet is asked for first; a typed reference means it came another way.
    if (asksOnline && razorpay.current?.ask()) return;
    post(paidOnline?.reference ?? reference.trim());
  };
  const arrived = (amount: string, id: string) => {
    onPaidOnline?.({ amount, reference: id });
    if (!invalid && !short && !noCode && !pending) post(id);
  };

  return (
    <Dialog open={open} onOpenChange={(o) => !pending && onOpenChange(o)}>
      <DialogContent
        onCloseAutoFocus={(e) => {
          e.preventDefault();
          onClosed();
        }}
        title={`Payment · ${formatMoney(total)}`}
        description="Leave everything empty to take the whole bill in cash."
        footer={
          <>
            <Button variant="outline" onClick={() => onOpenChange(false)} disabled={pending}>Cancel</Button>
            <Button onClick={save} loading={pending} disabled={invalid || short || noCode} data-testid="pos-save-bill">Save bill (F10)</Button>
          </>
        }
      >
        <form
          className="flex flex-col gap-3"
          onSubmit={(e) => e.preventDefault()}
          onKeyDown={(e) => {
            if (e.key === "F10" || (e.key === "Enter" && e.target instanceof HTMLInputElement)) {
              e.preventDefault();
              save();
            }
          }}
        >
          {tenders.map((t, i) => (
            <Field key={t.code} label={t.label ?? ""} hint={t.code === "CREDIT" && !hasCustomer ? "Choose a customer first." : undefined}>
              <Input
                autoFocus={i === 0}
                inputMode="decimal"
                className="text-right font-mono"
                disabled={t.code === "CREDIT" && !hasCustomer}
                readOnly={t.code === UPI && Boolean(paidOnline)}
                value={amounts[t.code!] ?? ""}
                onChange={(e) => setAmounts({ ...amounts, [t.code!]: e.target.value.trim() })}
                data-testid={`pos-pay-${t.code}`}
              />
            </Field>
          ))}
          {(asksOnline || paidOnline) && (
            <RazorpayQr ref={razorpay} part branchId={branchId} total={asksOnline ? upi : undefined} paid={paidOnline?.amount} reference={paidOnline?.reference ?? reference} onPaid={arrived}
              onSkip={() => { if (!invalid && !short && !noCode && !pending) post(reference.trim()); }} fallback={null} />
          )}
          {paidOnline && paise(paidOnline.amount) > due && <Callout tone="warning">{formatMoney(rupees(paise(paidOnline.amount) - due))} more than this bill was paid online. Save the bill, then send it back from Finance, Online payments.</Callout>}
          {usesVoucher && (
            <>
              <VoucherCodeField value={voucher} onChange={setVoucher} branchId={branchId} amount={amounts[VOUCHER]} />
              {noCode && voucher !== "" && <p role="alert" className="text-[12px] text-critical">{VOUCHER_CODE_NEEDED}</p>}
            </>
          )}
          {machines.length > 0 && entered.some((t) => t.code === CARD) && (
            <Field label="Card machine">
              <CardMachineSelect machines={machines} value={terminalId} onChange={setTerminalId} />
            </Field>
          )}
          <Field label={paidOnline ? "Reference (card)" : "Reference (UPI / card)"}>
            <Input value={reference} maxLength={40} onChange={(e) => setReference(e.target.value)} />
          </Field>
          <p className="flex justify-between text-[14px] text-ink" role="status">
            <span>{short ? "Still to pay" : "Change to give"}</span>
            <span className="font-mono tabular-nums" data-testid="pos-change">{formatMoney(rupees(short ? due - paid : change))}</span>
          </p>
          {invalid && <Callout tone="critical">Enter amounts with up to 2 decimals.</Callout>}
          {error && <Callout tone="critical">{error}</Callout>}
        </form>
      </DialogContent>
    </Dialog>
  );
}
