"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { Button, Callout, Card, DataTable, DatePicker, Field, PageHeader, Segmented, Select, formatDate, formatMoney, isoDateInZone, type TableColumn } from "@marunthagam/ui";
import type { LedgerBook } from "@marunthagam/api-client";
import { problemMessage } from "@/lib/problem";
import { useLedgerBook, useLedgers } from "../booksQueries";
import { DayBookView } from "./DayBookView";
import { MoneyBookView } from "./MoneyBookView";
import { VoucherSheet } from "./VoucherSheet";
import { BooksGate, showBalance } from "./BooksGate";

type Entry = NonNullable<LedgerBook["entries"]>[number];
const firstOfMonth = () => `${isoDateInZone("Asia/Kolkata").slice(0, 8)}01`;

/**
 * /finance/ledger (ACC-06, ACX-13): the ledger statement (one ledger's entries between two dates, the opening, a running balance, the closing, printable), the cash
 * book, the bank book and the day book; every entry opens its voucher and the document that made it. ?book=cash|bank|day opens a book.
 */
export function GeneralLedgerScreen() {
  const router = useRouter();
  const params = useSearchParams();
  const code = params.get("code") ?? "";
  const [view, setView] = useState(["cash", "bank", "day"].includes(params.get("book") ?? "") ? (params.get("book") as string) : "ledger");
  const [voucherId, setVoucherId] = useState<string | null>(null);
  const [from, setFrom] = useState(firstOfMonth);
  const [to, setTo] = useState(() => isoDateInZone("Asia/Kolkata"));
  const ledgers = useLedgers("", "", "");
  // A dashboard tile names the ledger by its system code (CASH, BANK_DEFAULT); the id comes from the chart.
  const id = params.get("id") ?? (code ? ((ledgers.data?.items ?? []).find((l) => l.systemCode === code)?.id ?? "") : "");
  const book = useLedgerBook(id, from, to);
  const d = book.data;
  const columns: TableColumn<Entry>[] = [
    { key: "date", header: "Date", cell: (r) => formatDate(r.date ?? "") },
    { key: "what", header: "Entry", cell: (r) => <Button variant="ghost" size="sm" className="h-auto px-0 text-left font-normal underline underline-offset-4" onClick={() => setVoucherId(r.voucherId ?? null)} data-testid="entry-open">{r.narration ?? r.voucherType}</Button> },
    { key: "dr", header: "Debit", numeric: true, cell: (r) => (r.debit ? formatMoney(r.debit) : "") },
    { key: "cr", header: "Credit", numeric: true, cell: (r) => (r.credit ? formatMoney(r.credit) : "") },
    { key: "bal", header: "Balance", numeric: true, cell: (r) => showBalance(r.running) },
  ];
  return (
    <div className="flex flex-col gap-4" data-testid="general-ledger">
      <PageHeader eyebrow="Finance" title="General ledger" description="One ledger at a time: what was posted to it, and what it stood at after each entry." className="mb-0" />
      <BooksGate>
        <Segmented aria-label="Book" value={view} onValueChange={setView} options={[{ value: "ledger", label: "Ledger statement" }, { value: "cash", label: "Cash book" }, { value: "bank", label: "Bank book" }, { value: "day", label: "Day book" }]} />
        {view === "cash" && <MoneyBookView kind="CASH" />}
        {view === "bank" && <MoneyBookView kind="BANK" />}
        {view === "day" && <DayBookView />}
        {view === "ledger" && (<>
        <Card className="flex flex-wrap items-end gap-4">
          <Field label="Ledger" className="min-w-56">
            <Select value={id} onValueChange={(v) => router.replace(`/finance/ledger/?id=${v}`)} options={(ledgers.data?.items ?? []).map((l) => ({ value: l.id ?? "", label: l.name ?? "" }))} placeholder="Choose a ledger" />
          </Field>
          <Field label="From"><DatePicker value={from} onChange={setFrom} /></Field>
          <Field label="To"><DatePicker value={to} onChange={setTo} /></Field>
          {id !== "" && <Button variant="outline" onClick={() => window.print()} data-testid="ledger-print">Print statement</Button>}
        </Card>
        {id === "" ? (
          <p className="text-[13px] text-ink-3">Choose a ledger, or open one from the <Link href="/finance/accounts/" className="underline">chart of accounts</Link>.</p>
        ) : book.isError ? (
          <Callout tone="critical">{problemMessage(book.error, "Couldn't load this ledger.")}</Callout>
        ) : (
          <>
            {d && <p className="text-[13.5px] text-ink-2" data-testid="ledger-opening">{`${d.name} · opening ${showBalance(d.opening)} · closing ${showBalance(d.closing)}`}</p>}
            {d?.truncated && <Callout tone="warning">Only the first 2,000 entries are shown. Choose a shorter period.</Callout>}
            <DataTable label="Ledger entries" rows={d?.entries ?? []} getKey={(r) => `${r.voucherId}-${r.debit ?? ""}-${r.credit ?? ""}`} columns={columns} loading={book.isPending} emptyTitle="Nothing was posted to this ledger in this period." data-testid="entries-table" />
          </>
        )}
        </>)}
      </BooksGate>
      <VoucherSheet id={voucherId} onClose={() => setVoucherId(null)} />
    </div>
  );
}
