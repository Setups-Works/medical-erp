"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { Button, Callout, Card, DataTable, DatePicker, Field, PageHeader, Select, formatDate, formatMoney, isoDateInZone, type TableColumn } from "@meno/ui";
import type { MoneyDay, MoneyEntry } from "@meno/api-client";
import { problemMessage } from "@/lib/problem";
import { useCashBook } from "../booksQueries";
import { VoucherSheet } from "./VoucherSheet";
import { BooksGate, showBalance } from "./BooksGate";

const firstOfMonth = () => `${isoDateInZone("Asia/Kolkata").slice(0, 8)}01`;
const BOOKS = [
  { value: "CASH", label: "Cash book" },
  { value: "BANK", label: "Bank book" },
];
const ALL = "all";

/** /finance/cash-book (ACC-06): every receipt and payment of the cash (or bank) ledgers, day by day, with each day's opening and closing. */
export function CashBookScreen() {
  const router = useRouter();
  const params = useSearchParams();
  const book = params.get("book") === "BANK" ? "BANK" : "CASH";
  const [ledgerId, setLedgerId] = useState(ALL);
  const [from, setFrom] = useState(firstOfMonth);
  const [to, setTo] = useState(() => isoDateInZone("Asia/Kolkata"));
  const [voucherId, setVoucherId] = useState<string | null>(null);
  const q = useCashBook(book, ledgerId === ALL ? "" : ledgerId, from, to);
  const d = q.data;
  const title = book === "BANK" ? "Bank book" : "Cash book";

  const columns: TableColumn<MoneyEntry>[] = [
    { key: "what", header: "Particulars", cell: (r) => (
      <Button variant="ghost" size="sm" className="h-auto px-0 text-left font-normal underline underline-offset-4" onClick={() => setVoucherId(r.voucherId ?? null)} data-testid="entry-open">
        {r.particulars || r.voucherType}
      </Button>
    ) },
    { key: "note", header: "Narration", cell: (r) => r.narration ?? "" },
    { key: "in", header: "Receipt", numeric: true, cell: (r) => (r.receipt ? formatMoney(r.receipt) : "") },
    { key: "out", header: "Payment", numeric: true, cell: (r) => (r.payment ? formatMoney(r.payment) : "") },
  ];

  const day = (x: MoneyDay) => (
    <Card key={x.date} className="flex flex-col gap-3" data-testid="cash-day">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-[15px] font-medium">{formatDate(x.date ?? "")}</h2>
        <p className="text-[13px] text-ink-3">{`Opening ${showBalance(x.opening)} · closing ${showBalance(x.closing)}`}</p>
      </div>
      <DataTable label={`Entries on ${x.date}`} rows={x.entries ?? []} getKey={(r) => `${r.voucherId}-${r.ledgerId}-${r.receipt ?? ""}-${r.payment ?? ""}`} columns={columns} emptyTitle="No entries." />
      <p className="text-right text-[13px] text-ink-2">{`Received ${formatMoney(x.receipts ?? "0")} · Paid ${formatMoney(x.payments ?? "0")}`}</p>
    </Card>
  );

  return (
    <div className="flex flex-col gap-4" data-testid="cash-book">
      <PageHeader eyebrow="Finance" title={title} description="Every receipt and payment, day by day, with what the book stood at each morning and night." className="mb-0" />
      <BooksGate>
        <Card className="flex flex-wrap items-end gap-4">
          <Field label="Book" className="min-w-40">
            <Select value={book} onValueChange={(v) => { setLedgerId(ALL); router.replace(`/finance/cash-book/?book=${v}`); }} options={BOOKS} />
          </Field>
          <Field label="Ledger" className="min-w-48">
            <Select value={ledgerId} onValueChange={setLedgerId} options={[{ value: ALL, label: "All" }, ...(d?.ledgers ?? []).map((l) => ({ value: l.id ?? "", label: l.name ?? "" }))]} />
          </Field>
          <Field label="From"><DatePicker value={from} onChange={setFrom} /></Field>
          <Field label="To"><DatePicker value={to} onChange={setTo} /></Field>
        </Card>
        {q.isError ? (
          <Callout tone="critical">{problemMessage(q.error, `Couldn't load the ${title.toLowerCase()}.`)}</Callout>
        ) : q.isPending ? (
          <DataTable label="Entries" rows={[]} getKey={() => ""} columns={columns} emptyTitle="No entries." loading />
        ) : (
          <>
            {d && <p className="text-[13.5px] text-ink-2" data-testid="cash-summary">{`Opening ${showBalance(d.opening)} · received ${formatMoney(d.totalReceipts ?? "0")} · paid ${formatMoney(d.totalPayments ?? "0")} · closing ${showBalance(d.closing)}`}</p>}
            {d?.truncated && <Callout tone="warning">Only the first 2,000 entries are shown, so the totals are partial. Choose a shorter period.</Callout>}
            {(d?.days ?? []).length === 0 ? <p className="text-[13px] text-ink-3" data-testid="cash-empty">{`Nothing was received or paid through the ${book === "BANK" ? "bank" : "cash"} in this period.`}</p> : (d?.days ?? []).map(day)}
          </>
        )}
      </BooksGate>
      <VoucherSheet id={voucherId} onClose={() => setVoucherId(null)} />
    </div>
  );
}
