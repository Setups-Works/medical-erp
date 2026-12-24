"use client";

import { useState } from "react";
import type { MoneyBookEntry } from "@marunthagam/api-client";
import { Button, Callout, Card, DataTable, DatePicker, Field, formatDate, formatMoney, isoDateInZone, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useMoneyBook } from "../booksQueries";
import { showBalance } from "./BooksGate";
import { VoucherSheet } from "./VoucherSheet";

const firstOfMonth = () => `${isoDateInZone("Asia/Kolkata").slice(0, 8)}01`;

/**
 * The cash book and the bank book (ACC-06): every receipt (Dr) and payment (Cr) on the cash or bank ledgers between two days, oldest first, with the opening, a
 * running balance and the closing; an entry opens its voucher. "Print" is the browser's print of this page. Needs accounting.books.view.
 */
export function MoneyBookView({ kind }: { kind: "CASH" | "BANK" }) {
  const [from, setFrom] = useState(firstOfMonth);
  const [to, setTo] = useState(() => isoDateInZone("Asia/Kolkata"));
  const [voucherId, setVoucherId] = useState<string | null>(null);
  const range = from !== "" && to !== "" && from > to ? "The From date must be on or before the To date." : undefined;
  const q = useMoneyBook(kind, range ? "" : from, range ? "" : to, !range);
  const d = q.data;
  const columns: TableColumn<MoneyBookEntry>[] = [
    { key: "date", header: "Date", cell: (r) => formatDate(r.date ?? "") },
    { key: "what", header: "Particulars", cell: (r) => <Button variant="ghost" size="sm" className="h-auto px-0 text-left font-normal underline underline-offset-4" onClick={() => setVoucherId(r.voucherId ?? null)} data-testid="book-open">{r.counterName ?? (r.counterCount ? "Various ledgers" : r.narration ?? r.voucherType)}</Button> },
    { key: "ledger", header: kind === "CASH" ? "Cash ledger" : "Bank ledger", cell: (r) => r.ledgerName },
    { key: "in", header: "Receipts", numeric: true, cell: (r) => (r.receipt ? formatMoney(r.receipt) : "") },
    { key: "out", header: "Payments", numeric: true, cell: (r) => (r.payment ? formatMoney(r.payment) : "") },
    { key: "bal", header: "Balance", numeric: true, cell: (r) => showBalance(r.running) },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid={kind === "CASH" ? "cash-book" : "bank-book"}>
      <Card className="flex flex-wrap items-end gap-4 print:hidden">
        <Field label="From"><DatePicker value={from} onChange={setFrom} max={to || undefined} /></Field>
        <Field label="To" error={range}><DatePicker value={to} onChange={setTo} min={from || undefined} /></Field>
        <Button variant="outline" onClick={() => window.print()} data-testid="book-print">Print</Button>
      </Card>
      {q.isError ? (
        <Callout tone="critical">{problemMessage(q.error, "Couldn't load the book.")}</Callout>
      ) : (
        <>
          {d && <p className="text-[13.5px] text-ink-2" data-testid="book-summary">{`${(d.ledgers ?? []).join(", ") || "No ledger"} · opening ${showBalance(d.opening)} · receipts ${formatMoney(d.totalReceipts)} · payments ${formatMoney(d.totalPayments)} · closing ${showBalance(d.closing)}`}</p>}
          {d?.truncated && <Callout tone="warning">Only the first 2,000 entries are shown. Choose a shorter period.</Callout>}
          <DataTable label={kind === "CASH" ? "Cash book" : "Bank book"} rows={d?.entries ?? []} getKey={(r) => `${r.voucherId}-${r.ledgerName}-${r.receipt ?? ""}-${r.payment ?? ""}`} columns={columns} loading={q.isPending && !range} emptyTitle="Nothing was received or paid in this period." data-testid="book-entries" />
        </>
      )}
      <VoucherSheet id={voucherId} onClose={() => setVoucherId(null)} />
    </div>
  );
}
