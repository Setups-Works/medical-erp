"use client";

import { useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { SupplierBank } from "@meno/api-client";
import { Button, Callout, Card, Field, Input, Skeleton } from "@meno/ui";
import { IFSC_PATTERN, supplierBankForm, type SupplierBankFormInput, type SupplierBankFormValues } from "@meno/validation";
import { FormSheet } from "@/components/FormSheet";
import { useIfsc } from "@/features/reference/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useBankAccounts, useDecideBankChange, useSaveSupplierBank, useSupplierBank } from "../bankQueries";

const API_FIELDS = {
  PAYMENT_BANK_HOLDER_INVALID: "holderName",
  PAYMENT_BANK_IFSC_INVALID: "ifsc",
  PAYMENT_BANK_NUMBER_INVALID: "accountNumber",
  PAYMENT_BANK_NUMBER_MISMATCH: "confirmAccountNumber",
  PAYMENT_BANK_NAME_REQUIRED: "bankName",
  PAYMENT_BANK_BRANCH_REQUIRED: "branchName",
  PAYMENT_BANK_UPI_INVALID: "upiId",
} as const;

type Account = NonNullable<SupplierBank["account"]>;

/** The main account when `extra` is false (replaces `current`), another account when true. */
function BankForm({ supplierId, current, extra, onDone }: { supplierId: string; current?: Account; extra?: boolean; onDone: () => void }) {
  const save = useSaveSupplierBank(supplierId);
  const accounts = useBankAccounts(supplierId);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<SupplierBankFormInput, unknown, SupplierBankFormValues>({
    resolver: zodResolver(supplierBankForm),
    defaultValues: { holderName: current?.holderName ?? "", ifsc: current?.ifsc ?? "", bankName: "", branchName: "", accountNumber: "", confirmAccountNumber: "", upiId: current?.upiId ?? "" },
  });
  const { errors, isSubmitting } = form.formState;
  const code = (useWatch({ control: form.control, name: "ifsc" }) ?? "").trim().toUpperCase();
  const complete = IFSC_PATTERN.test(code);
  const lookup = useIfsc(code, complete);
  const known = complete ? lookup.data : undefined;
  const typeIt = complete && !lookup.isPending && !known;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      const body = { ...v, bankName: v.bankName || undefined, branchName: v.branchName || undefined, upiId: v.upiId || undefined };
      if (extra) await accounts.add.mutateAsync(body);
      else await save.mutateAsync({ body, version: current?.version });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate autoComplete="off" className="flex flex-col gap-3" data-testid="supplier-bank-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Account holder name" error={errors.holderName?.message}>
        <Input autoFocus maxLength={200} data-testid="supplier-bank-holder" {...form.register("holderName")} />
      </Field>
      <Field label="IFSC" error={errors.ifsc?.message} hint={known ? `${known.bank}, ${known.branch}` : undefined}>
        <Input maxLength={11} className="font-mono uppercase" data-testid="supplier-bank-ifsc" {...form.register("ifsc")} />
      </Field>
      {typeIt && (
        <>
          <Callout tone="warning">This IFSC isn&rsquo;t in the directory. Check it, or type the bank and branch.</Callout>
          <Field label="Bank name" error={errors.bankName?.message}>
            <Input maxLength={200} data-testid="supplier-bank-name" {...form.register("bankName")} />
          </Field>
          <Field label="Branch" error={errors.branchName?.message}>
            <Input maxLength={200} data-testid="supplier-bank-branch" {...form.register("branchName")} />
          </Field>
        </>
      )}
      <Field label="Account number" error={errors.accountNumber?.message}>
        <Input inputMode="numeric" maxLength={18} className="font-mono" data-testid="supplier-bank-number" {...form.register("accountNumber")} />
      </Field>
      <Field label="Type the account number again" error={errors.confirmAccountNumber?.message}>
        <Input inputMode="numeric" maxLength={18} className="font-mono" onPaste={(e) => e.preventDefault()} data-testid="supplier-bank-confirm" {...form.register("confirmAccountNumber")} />
      </Field>
      <Field label="UPI ID" error={errors.upiId?.message} optional hint="Like name@bank. Only the bank can say it exists.">
        <Input maxLength={100} className="font-mono lowercase" data-testid="supplier-bank-upi" {...form.register("upiId")} />
      </Field>
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="supplier-bank-save">
          Save
        </Button>
      </div>
    </form>
  );
}

/** The account the business pays this supplier into. Changing it means typing the whole number again. */
export function SupplierBankCard({ supplierId }: { supplierId: string }) {
  const bank = useSupplierBank(supplierId);
  const permissions = usePermissions();
  const [open, setOpen] = useState(false);
  const [addOpen, setAddOpen] = useState(false);
  const accounts = useBankAccounts(supplierId);
  const canManage = permissions.has("party.bank.manage");
  const account = bank.data?.account;
  const pending = bank.data?.pending;
  const decide = useDecideBankChange(supplierId);
  const [decideError, setDecideError] = useState<string | null>(null);
  const run = async (action: () => Promise<unknown>) => {
    setDecideError(null);
    try {
      await action();
    } catch (e) {
      setDecideError(problemMessage(e, "Couldn't save that decision."));
    }
  };

  return (
    <Card className="flex flex-col gap-3" data-testid="supplier-bank">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[13.5px] font-medium text-ink">Bank account</h2>
        {canManage && bank.isSuccess && !pending && (
          <Button variant="outline" size="sm" onClick={() => setOpen(true)} data-testid="supplier-bank-edit">
            {account ? "Change account" : "Add bank account"}
          </Button>
        )}
      </div>
      <FormSheet open={open} title={account ? "Change bank account" : "Add bank account"} onClose={() => setOpen(false)}>
        <BankForm supplierId={supplierId} current={account ?? undefined} onDone={() => setOpen(false)} />
      </FormSheet>
      <FormSheet open={addOpen} title="Add another bank account" onClose={() => setAddOpen(false)}>
        <BankForm supplierId={supplierId} extra onDone={() => setAddOpen(false)} />
      </FormSheet>
      {bank.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void bank.refetch()}>Try again</Button>}>
          {problemMessage(bank.error, "Couldn't load the bank account.")}
        </Callout>
      ) : bank.isPending ? (
        <Skeleton className="h-12" />
      ) : account ? (
        <p className="text-[13.5px] text-ink">
          <span className="block font-medium">{account.holderName}</span>
          <span className="block text-[12.5px] text-ink-3">
            {account.bankName}, {account.branchName} · <span className="font-mono">{account.ifsc}</span> · ending <span className="font-mono tabular-nums">{account.accountLast4}</span>
            {account.upiId && <> · UPI <span className="font-mono" data-testid="supplier-bank-upi-shown">{account.upiId}</span></>}
          </span>
        </p>
      ) : (
        <p className="text-[13px] text-ink-3">No bank account recorded.</p>
      )}
      {(bank.data?.others ?? []).length > 0 && (
        <ul className="flex flex-col divide-y divide-line border-t border-line text-[13px]" data-testid="supplier-bank-others">
          {(bank.data?.others ?? []).map((o) => (
            <li key={o.id} className="flex flex-wrap items-center justify-between gap-2 py-2" data-testid="supplier-bank-other">
              <span>
                <span className="block text-ink">{o.holderName}</span>
                <span className="block text-[12.5px] text-ink-3">
                  {o.bankName}, {o.branchName} · ending <span className="font-mono tabular-nums">{o.accountLast4}</span>
                  {o.upiId && <> · UPI <span className="font-mono">{o.upiId}</span></>}
                </span>
              </span>
              <span className="flex gap-1">
                {permissions.has(bank.data?.approvalRequired ? "party.bank.approve" : "party.bank.manage") && (
                  <Button variant="outline" size="sm" loading={accounts.makeMain.isPending} onClick={() => void run(() => accounts.makeMain.mutateAsync(o.id ?? ""))} data-testid="supplier-bank-make-main">Make main</Button>
                )}
                {canManage && <Button variant="ghost" size="sm" loading={accounts.remove.isPending} onClick={() => void run(() => accounts.remove.mutateAsync(o.id ?? ""))} data-testid="supplier-bank-remove">Remove</Button>}
              </span>
            </li>
          ))}
        </ul>
      )}
      {canManage && account && !pending && (bank.data?.others ?? []).length + 1 < (bank.data?.maxAccounts ?? 1) && (
        <Button variant="ghost" size="sm" className="self-start" onClick={() => setAddOpen(true)} data-testid="supplier-bank-add">Add another account</Button>
      )}
      {decideError && <Callout tone="critical">{decideError}</Callout>}
      {pending && (
        <Callout tone="warning" data-testid="supplier-bank-pending">
          <span className="block font-medium">{pending.kind === "ADD" ? "Another account is waiting for approval" : "Waiting for approval"}</span>
          <span className="block text-[12.5px]">
            {pending.holderName}, {pending.bankName}, {pending.branchName} · <span className="font-mono">{pending.ifsc}</span> · ending <span className="font-mono tabular-nums">{pending.accountLast4}</span>. Nothing changes until a second person approves.
          </span>
          <span className="mt-2 flex flex-wrap gap-2">
            {pending.mine ? (
              <Button variant="outline" size="sm" loading={decide.withdraw.isPending} onClick={() => void run(() => decide.withdraw.mutateAsync(pending.id ?? ""))} data-testid="supplier-bank-withdraw">Withdraw my request</Button>
            ) : permissions.has("party.bank.approve") ? (
              <>
                <Button size="sm" loading={decide.approve.isPending} onClick={() => void run(() => decide.approve.mutateAsync(pending.id ?? ""))} data-testid="supplier-bank-approve">Approve</Button>
                <Button variant="outline" size="sm" loading={decide.reject.isPending} onClick={() => void run(() => decide.reject.mutateAsync({ changeId: pending.id ?? "" }))} data-testid="supplier-bank-reject">Reject</Button>
              </>
            ) : (
              <span className="text-[12.5px]">Someone with approval rights has to decide it.</span>
            )}
          </span>
        </Callout>
      )}
    </Card>
  );
}
