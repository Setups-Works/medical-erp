"use client";

import { useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { BankAccount } from "@meno/api-client";
import { Badge, Button, Callout, Checkbox, EmptyState, Field, Input, Skeleton } from "@meno/ui";
import { IFSC_PATTERN, editBankAccountForm, newBankAccountForm, type EditBankAccountFormValues, type NewBankAccountFormInput, type NewBankAccountFormValues } from "@meno/validation";
import { FormSheet } from "@/components/FormSheet";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useIfsc } from "@/features/reference/queries";
import { useBankAccounts, useCreateBankAccount, useUpdateBankAccount } from "../bankQueries";

const API_FIELDS = {
  PAYMENT_BANK_HOLDER_INVALID: "holderName",
  PAYMENT_BANK_IFSC_INVALID: "ifsc",
  PAYMENT_BANK_NUMBER_INVALID: "accountNumber",
  PAYMENT_BANK_NUMBER_MISMATCH: "confirmAccountNumber",
  PAYMENT_BANK_NAME_REQUIRED: "bankName",
  PAYMENT_BANK_BRANCH_REQUIRED: "branchName",
  PAYMENT_BANK_ACCOUNT_TAKEN: "accountNumber",
} as const;

const EMPTY: NewBankAccountFormInput = { holderName: "", ifsc: "", bankName: "", branchName: "", accountNumber: "", confirmAccountNumber: "" };

/** Add an account. The directory fills bank and branch for a known IFSC; otherwise the person types them. */
function AddForm({ onDone }: { onDone: () => void }) {
  const create = useCreateBankAccount();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<NewBankAccountFormInput, unknown, NewBankAccountFormValues>({ resolver: zodResolver(newBankAccountForm), defaultValues: EMPTY });
  const { errors, isSubmitting } = form.formState;
  const code = (useWatch({ control: form.control, name: "ifsc" }) ?? "").trim().toUpperCase();
  const complete = IFSC_PATTERN.test(code);
  const lookup = useIfsc(code, complete);
  const known = complete ? lookup.data : undefined;
  const typeIt = complete && !lookup.isPending && !known;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync({ ...v, bankName: v.bankName || undefined, branchName: v.branchName || undefined });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate autoComplete="off" className="flex flex-col gap-3" data-testid="bank-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Account holder name" error={errors.holderName?.message}>
        <Input autoFocus maxLength={200} data-testid="bank-holder" {...form.register("holderName")} />
      </Field>
      <Field label="IFSC" error={errors.ifsc?.message} hint={known ? `${known.bank}, ${known.branch}` : undefined}>
        <Input maxLength={11} className="font-mono uppercase" data-testid="bank-ifsc" {...form.register("ifsc")} />
      </Field>
      {typeIt && (
        <>
          <Callout tone="warning">This IFSC isn&rsquo;t in the directory. Check it, or type the bank and branch.</Callout>
          <Field label="Bank name" error={errors.bankName?.message}>
            <Input maxLength={200} data-testid="bank-name" {...form.register("bankName")} />
          </Field>
          <Field label="Branch" error={errors.branchName?.message}>
            <Input maxLength={200} data-testid="bank-branch" {...form.register("branchName")} />
          </Field>
        </>
      )}
      <Field label="Account number" error={errors.accountNumber?.message}>
        <Input inputMode="numeric" maxLength={18} className="font-mono" data-testid="bank-number" {...form.register("accountNumber")} />
      </Field>
      <Field label="Type the account number again" error={errors.confirmAccountNumber?.message}>
        <Input inputMode="numeric" maxLength={18} className="font-mono" onPaste={(e) => e.preventDefault()} data-testid="bank-confirm" {...form.register("confirmAccountNumber")} />
      </Field>
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="bank-save">
          Save
        </Button>
      </div>
    </form>
  );
}

/** Rename the holder or switch the account off. The number and IFSC never change. */
function EditForm({ account, onDone }: { account: BankAccount; onDone: () => void }) {
  const update = useUpdateBankAccount();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<EditBankAccountFormValues>({ resolver: zodResolver(editBankAccountForm), defaultValues: { holderName: account.holderName ?? "", active: account.active ?? true } });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await update.mutateAsync({ id: account.id ?? "", body: v, version: account.version ?? 0 });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { PAYMENT_BANK_HOLDER_INVALID: "holderName" }));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="bank-edit-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <p className="text-[13px] text-ink-3">
        <span className="font-mono">{account.ifsc}</span> · account ending <span className="font-mono">{account.accountLast4}</span>. To change the number, add the new account and switch this one off.
      </p>
      <Field label="Account holder name" error={errors.holderName?.message}>
        <Input autoFocus maxLength={200} data-testid="bank-holder" {...form.register("holderName")} />
      </Field>
      <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
        <Checkbox className="mt-0.5" {...form.register("active")} />
        <span>Active</span>
      </label>
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="bank-save">
          Save
        </Button>
      </div>
    </form>
  );
}

/** The business's bank accounts: only the last four digits of a number are ever shown. */
export function BankAccountsSection({ canManage }: { canManage: boolean }) {
  const accounts = useBankAccounts(true);
  const [adding, setAdding] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const list = accounts.data?.items ?? [];
  const editing = list.find((a) => a.id === editingId);

  return (
    <div className="flex flex-col gap-3" data-testid="bank-accounts">
      {canManage && (
        <Button className="self-start sm:self-end" onClick={() => setAdding(true)} data-testid="add-bank">
          Add bank account
        </Button>
      )}
      <FormSheet open={adding} title="Add bank account" onClose={() => setAdding(false)}>
        <AddForm onDone={() => setAdding(false)} />
      </FormSheet>
      <FormSheet open={editingId !== null} title="Edit bank account" onClose={() => setEditingId(null)}>
        {editing && <EditForm account={editing} onDone={() => setEditingId(null)} />}
      </FormSheet>

      {accounts.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void accounts.refetch()}>Try again</Button>}>
          {problemMessage(accounts.error, "Couldn't load the bank accounts.")}
        </Callout>
      ) : accounts.isPending ? (
        <Skeleton className="h-28" />
      ) : list.length === 0 ? (
        <EmptyState title="No bank accounts yet." action={<p className="max-w-sm text-[12.5px] text-ink-3">Add the accounts your business is paid into and pays from.</p>} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
          {list.map((a) => (
            <li key={a.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-3" data-testid="bank-row">
              <span className={a.active ? "min-w-0 flex-1 text-ink" : "min-w-0 flex-1 text-ink-3"}>
                <span className="block truncate font-medium">{a.holderName}</span>
                <span className="block text-[12.5px] text-ink-3">
                  {a.bankName}, {a.branchName} · <span className="font-mono">{a.ifsc}</span> · ending <span className="font-mono tabular-nums">{a.accountLast4}</span>
                </span>
              </span>
              {!a.active && <Badge tint="amber">Switched off</Badge>}
              {canManage && (
                <Button variant="outline" size="sm" onClick={() => setEditingId(a.id ?? null)} aria-label={`Edit ${a.holderName}, account ending ${a.accountLast4}`} data-testid="bank-edit">
                  Edit
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
