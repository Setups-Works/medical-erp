"use client";

import { useState } from "react";
import type { DayBookRow } from "@marunthagam/api-client";
import { Button, Callout, Card, DataTable, DatePicker, Field, Pagination, Select, formatDate, formatMoney, isoDateInZone, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { DAY_BOOK_PAGE_SIZE, useDayBook } from "../booksQueries";
import { sourceLabel } from "../documentLinks";
import { VoucherSheet } from "./VoucherSheet";

const ANY = "ANY";
const firstOfMonth = () => `${isoDateInZone("Asia/Kolkata").slice(0, 8)}01`;

/** The day book (ACC-06): every voucher in a period, oldest first, filtered by voucher type; a row opens the voucher with its lines and document. Needs accounting.books.view. */
export function DayBookView() {
  const [from, setFrom] = useState(firstOfMonth);
  const [to, setTo] = useState(() => isoDateInZone("Asia/Kolkata"));
  const [type, setType] = useState(ANY);
  const [page, setPage] = useState(0);
  const [voucherId, setVoucherId] = useState<string | null>(null);
  const range = from !== "" && to !== "" && from > to ? "The From date must be on or before the To date." : undefined;
  const q = useDayBook(range ? "" : from, range ? "" : to, type === ANY ? "" : type, page, !range);
  const d = q.data;
  const reset = <T,>(set: (v: T) => void) => (v: T) => { set(v); setPage(0); };
  const columns: TableColumn<DayBookRow>[] = [
    { key: "date", header: "Date", cell: (r) => formatDate(r.date ?? "") },
    { key: "type", header: "Voucher", cell: (r) => <Button variant="ghost" size="sm" className="h-auto px-0 text-left font-normal underline underline-offset-4" onClick={() => setVoucherId(r.id ?? null)} data-testid="day-open">{(r.voucherType ?? "").replaceAll("_", " ").toLowerCase()}</Button> },
    { key: "narration", header: "Narration", cell: (r) => r.narration },
    { key: "source", header: "Document", cell: (r) => sourceLabel(r.sourceType) },
    { key: "total", header: "Amount", numeric: true, cell: (r) => formatMoney(r.total) },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="day-book">
      <Card className="flex flex-wrap items-end gap-4 print:hidden">
        <Field label="From"><DatePicker value={from} onChange={reset(setFrom)} max={to || undefined} /></Field>
        <Field label="To" error={range}><DatePicker value={to} onChange={reset(setTo)} min={from || undefined} /></Field>
        <Field label="Voucher type"><Select value={type} onValueChange={reset(setType)} options={[{ value: ANY, label: "All types" }, ...(d?.types ?? []).map((t) => ({ value: t, label: t.replaceAll("_", " ").toLowerCase() }))]} /></Field>
        <Button variant="outline" onClick={() => window.print()} data-testid="book-print">Print</Button>
      </Card>
      {q.isError ? (
        <Callout tone="critical">{problemMessage(q.error, "Couldn't load the day book.")}</Callout>
      ) : (
        <>
          {d && <p className="text-[13.5px] text-ink-2" data-testid="day-summary">{`${d.totalItems ?? 0} vouchers · total ${formatMoney(d.totalAmount)}`}</p>}
          <DataTable label="Day book" rows={d?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} loading={q.isPending && !range} emptyTitle="No voucher was posted in this period." data-testid="day-entries" />
          <Pagination page={page} size={DAY_BOOK_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={setPage} busy={q.isFetching} noun="vouchers" />
        </>
      )}
      <VoucherSheet id={voucherId} onClose={() => setVoucherId(null)} />
    </div>
  );
}
