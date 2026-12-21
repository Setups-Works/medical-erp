"use client";

import { useState } from "react";
import type { PosOptions } from "@meno/api-client";
import { Button, Callout, Dialog, DialogContent, Field, Input, formatMoney } from "@meno/ui";

export type Payment = { tender: string; amount: string; reference?: string };

const AMOUNT = /^\d{1,9}(\.\d{1,2})?$/;

/** Money as whole paise, so nothing is ever added up in floating point. */
const paise = (value: string) => {
  const [rupees = "0", fraction = ""] = value.split(".");
  return BigInt(rupees) * 100n + BigInt((fraction + "00").slice(0, 2));
};
const rupees = (value: bigint) => `${value / 100n}.${String(value % 100n).padStart(2, "0")}`;

/** POS-07: several modes on one bill; cash may be more than the bill and the change is shown. */
export function PaymentDialog({ open, onOpenChange, onClosed, total, tenders, hasCustomer, pending, error, onSave }: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Where focus goes afterwards: the search box, ready for the next scan. */
  onClosed: () => void;
  total: string;
  tenders: NonNullable<PosOptions["tenders"]>;
  hasCustomer: boolean;
  pending: boolean;
  error: string | null;
  onSave: (payments: Payment[]) => void;
}) {
  const [amounts, setAmounts] = useState<Record<string, string>>({});
  const [reference, setReference] = useState("");
  const entered = tenders.filter((t) => (amounts[t.code!] ?? "") !== "");
  const invalid = entered.some((t) => !AMOUNT.test(amounts[t.code!]!));
  const due = paise(total || "0");
  const paid = invalid ? 0n : entered.reduce((sum, t) => sum + paise(amounts[t.code!]!), 0n);
  // Nothing typed means the whole bill in cash.
  const short = entered.length > 0 && paid < due;
  const change = entered.length > 0 && paid > due ? paid - due : 0n;

  const save = () => {
    if (invalid || short || pending) return;
    onSave(entered.length === 0
      ? [{ tender: "CASH", amount: rupees(due) }]
      : entered.filter((t) => paise(amounts[t.code!]!) > 0n).map((t) => ({ tender: t.code!, amount: amounts[t.code!]!, reference: t.code === "CASH" ? undefined : reference.trim() || undefined })));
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
            <Button onClick={save} loading={pending} disabled={invalid || short} data-testid="pos-save-bill">Save bill (F10)</Button>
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
                value={amounts[t.code!] ?? ""}
                onChange={(e) => setAmounts({ ...amounts, [t.code!]: e.target.value.trim() })}
                data-testid={`pos-pay-${t.code}`}
              />
            </Field>
          ))}
          <Field label="Reference (UPI / card)">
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
