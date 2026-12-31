"use client";

import { useEffect } from "react";
import { Input, formatDate, formatMoney } from "@marunthagam/ui";
import { voucherCode } from "@marunthagam/validation";
import { useCheckVoucher } from "@/features/giftVouchers/queries";
import { problemMessage } from "@/lib/problem";
import { AMOUNT, paise } from "../payment";

/** The code of a gift voucher and what is left on it (CRM-09). It only informs; saving the bill checks again. */
export function VoucherCodeField({ value, onChange, branchId, amount, onEnter }: {
  value: string;
  onChange: (code: string) => void;
  branchId: string | undefined;
  /** What it has to pay, to say so early when the voucher has less. */
  amount: string | undefined;
  onEnter?: () => void;
}) {
  const { mutate, data, error, isPending, reset } = useCheckVoucher();
  const code = voucherCode(value);
  useEffect(() => {
    reset();
    if (code) mutate({ code, branchId });
  }, [code, branchId, mutate, reset]);
  const short = data?.balance && amount && AMOUNT.test(amount) && paise(data.balance) < paise(amount);
  const problem = error ? problemMessage(error, "Couldn't check the voucher.") : data?.problem ?? (short ? `Only ${formatMoney(data.balance)} is left. Use Split to pay the rest another way.` : null);
  return (
    <div className="flex flex-col gap-1">
      <Input
        aria-label="Gift voucher code"
        placeholder="Code on the voucher"
        maxLength={20}
        autoComplete="off"
        className="h-8 px-2.5 font-mono text-[13px] uppercase placeholder:font-sans placeholder:normal-case"
        value={value}
        onChange={(e) => onChange(e.target.value)}
        onKeyDown={(e) => {
          if (e.key !== "Enter" || !onEnter) return;
          e.preventDefault();
          onEnter();
        }}
        data-testid="pos-voucher-code"
      />
      {code && (problem ? (
        <p role="alert" className="text-[12px] text-critical" data-testid="pos-voucher-problem">{problem}</p>
      ) : (
        <p role="status" className="text-[12px] text-ink-3" data-testid="pos-voucher-left">{isPending || !data ? "Checking…" : `${formatMoney(data.balance)} left, until ${formatDate(data.expiresOn ?? "")}`}</p>
      ))}
    </div>
  );
}
