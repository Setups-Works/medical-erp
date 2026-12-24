"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { Badge, Button, Callout, Card, DataTable, DatePicker, Field, Input, PageHeader, Select, formatDate, formatMoney, isoDateInZone, type TableColumn } from "@marunthagam/ui";
import type { CashEntry, CashEntryList } from "@marunthagam/api-client";
import { cashEntryForm, type CashEntryForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useAddCashEntry, useCashEntries, useReverseCashEntry, type CashEntryType } from "../cashEntryQueries";
import { BooksGate } from "./BooksGate";

const WORDS = {
  EXPENSE: { title: "Expenses", one: "expense", account: "Expense ledger", money: "Paid from", description: "Rent, salary, electricity and other spending, posted to the books." },
  INCOME: { title: "Income", one: "income", account: "Income ledger", money: "Received into", description: "Income other than sales bills, posted to the books." },
};
const today = () => isoDateInZone("Asia/Kolkata");

/** /finance/expenses and /finance/income (ACC-05, ACX-02): the register of a period, a new entry, and reversal. */
export function CashEntriesScreen({ type }: { type: CashEntryType }) {
  const words = WORDS[type];
  const [from, setFrom] = useState(() => `${today().slice(0, 8)}01`);
  const [to, setTo] = useState(today);
  const [open, setOpen] = useState(false);
  const [reversing, setReversing] = useState<CashEntry | null>(null);
  const list = useCashEntries(type, from, to);
  const reverse = useReverseCashEntry(type);
  const canManage = usePermissions().has("accounting.ledger.manage");
  const data = list.data;
  const columns: TableColumn<CashEntry>[] = [
    { key: "date", header: "Date", cell: (r) => formatDate(r.date ?? "") },
    { key: "account", header: words.account, cell: (r) => r.account },
    { key: "money", header: words.money, cell: (r) => r.paidThrough },
    { key: "note", header: "Note", cell: (r) => r.narration ?? "" },
    { key: "amount", header: "Amount", numeric: true, cell: (r) => formatMoney(r.amount ?? "0") },
    {
      key: "state",
      header: "",
      cell: (r) =>
        r.reversed ? (
          <Badge tint="slate">Reversed</Badge>
        ) : (
          canManage && (
            <Button type="button" variant="outline" size="sm" onClick={() => setReversing(r)} aria-label={`Reverse ${r.account} ${r.amount}`}>
              Reverse
            </Button>
          )
        ),
    },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="cash-entries">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <PageHeader eyebrow="Finance" title={words.title} description={words.description} className="mb-0" />
        {canManage && (
          <Button type="button" onClick={() => setOpen(true)} disabled={!data} data-testid="entry-add">
            Add {words.one}
          </Button>
        )}
      </div>
      <BooksGate>
        <Card className="flex flex-wrap items-end gap-4">
          <Field label="From">
            <DatePicker value={from} onChange={setFrom} />
          </Field>
          <Field label="To">
            <DatePicker value={to} onChange={setTo} />
          </Field>
          {data && (
            <p className="text-[13.5px] text-ink-2" data-testid="entry-total">
              Total {formatMoney(data.total ?? "0")}
            </p>
          )}
        </Card>
        {list.isError ? (
          <Callout tone="critical">{problemMessage(list.error, `Couldn't load the ${words.title.toLowerCase()}.`)}</Callout>
        ) : (
          <>
            {data?.truncated && <Callout tone="warning">Only the newest 500 are listed; the total covers the whole period.</Callout>}
            <DataTable label={words.title} rows={data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} loading={list.isPending} emptyTitle={`No ${words.one} recorded in this period.`} data-testid="entry-table" />
          </>
        )}
      </BooksGate>
      <FormSheet open={open} title={`Add ${words.one}`} onClose={() => setOpen(false)}>
        {open && data && <EntryForm type={type} choices={data} onDone={() => setOpen(false)} />}
      </FormSheet>
      <FormSheet open={reversing !== null} title={`Reverse this ${words.one}?`} onClose={() => setReversing(null)}>
        {reversing && (
          <div className="flex flex-col gap-4">
            <p className="text-[13.5px] text-ink-2">{`${reversing.account}, ${formatMoney(reversing.amount ?? "0")}. An opposite entry dated today is posted; the original stays in the books.`}</p>
            {reverse.error && <Callout tone="critical">{problemMessage(reverse.error, "Couldn't reverse the entry.")}</Callout>}
            <Button type="button" className="self-start" loading={reverse.isPending} onClick={() => reverse.mutate(reversing.id ?? "", { onSuccess: () => setReversing(null) })}>
              Reverse
            </Button>
          </div>
        )}
      </FormSheet>
    </div>
  );
}

function EntryForm({ type, choices, onDone }: { type: CashEntryType; choices: CashEntryList; onDone: () => void }) {
  const words = WORDS[type];
  const add = useAddCashEntry();
  // One id per form: saving again after a lost reply returns the first entry instead of posting twice.
  const [id] = useState(() => crypto.randomUUID());
  const form = useForm<CashEntryForm>({ resolver: zodResolver(cashEntryForm), defaultValues: { date: today(), accountId: "", moneyId: "", amount: "", narration: "" } });
  const errors = form.formState.errors;
  const options = (items: CashEntryList["accounts"]) => (items ?? []).map((c) => ({ value: c.id ?? "", label: c.name ?? "" }));
  const onSubmit = form.handleSubmit((v) => add.mutate({ id, type, ...v, narration: v.narration || undefined }, { onSuccess: onDone }));
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
      {add.error && <Callout tone="critical">{problemMessage(add.error, `Couldn't save the ${words.one}.`)}</Callout>}
      <Field label="Amount" error={errors.amount?.message} required>
        <Input {...form.register("amount")} inputMode="decimal" autoFocus />
      </Field>
      <Field label={words.account} error={errors.accountId?.message} required>
        <Controller control={form.control} name="accountId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={options(choices.accounts)} placeholder="Choose" />} />
      </Field>
      <Field label={words.money} error={errors.moneyId?.message} required>
        <Controller control={form.control} name="moneyId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={options(choices.moneyLedgers)} placeholder="Choose" />} />
      </Field>
      <Field label="Date" error={errors.date?.message} required>
        <Controller control={form.control} name="date" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={today()} />} />
      </Field>
      <Field label="Note" error={errors.narration?.message}>
        <Input {...form.register("narration")} maxLength={200} />
      </Field>
      <Button type="submit" className="self-start" loading={add.isPending}>
        Save
      </Button>
    </form>
  );
}
