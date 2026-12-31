"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { ChequeBook } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Input, Select, Skeleton } from "@marunthagam/ui";
import { chequeBookForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { useBankAccounts } from "@/features/settings/bankQueries";
import { problemMessage } from "@/lib/problem";
import { useAddChequeBook, useChequeBooks, useChequeFormats, useChequeOptions } from "../queries";
import { ChequeBookSheet } from "./ChequeBookSheet";

/** The cheque books of each bank account (ACC-16) with the leaves left; add a book (a run of cheque numbers), open one to write, print or void its leaves. */
export function ChequeBooksTab({ canManage }: { canManage: boolean }) {
  const books = useChequeBooks("");
  const [adding, setAdding] = useState(false);
  const [openId, setOpenId] = useState<string | null>(null);
  return (
    <div className="flex flex-col gap-3" data-testid="cheque-books">
      {canManage && <div><Button onClick={() => setAdding(true)} data-testid="book-add">Add a cheque book</Button></div>}
      {books.isError ? <Callout tone="critical">{problemMessage(books.error, "Couldn’t load the cheque books.")}</Callout> : books.isPending ? <Skeleton className="h-24" /> : (books.data ?? []).length === 0 ? (
        <p className="text-[13px] text-ink-3" data-testid="books-empty">No cheque book yet. Add the book the bank gave you, with its first and last cheque numbers.</p>
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
          {(books.data ?? []).map((b: ChequeBook) => (
            <li key={b.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-2.5" data-testid="book-row">
              <span className="min-w-0 flex-1 basis-56"><span className="block text-[13.5px] text-ink">{b.bankName} ···· {b.accountLast4}</span><span className="block font-mono text-[12.5px] text-ink-3">{b.fromNo} to {b.toNo}</span></span>
              <span className="text-[12.5px] tabular-nums text-ink-2">{b.unused} unused · {b.issued} issued · {b.cleared} cleared · {b.cancelled} cancelled · {b.voided} void</span>
              {b.status === "CLOSED" ? <Badge tint="slate">Closed</Badge> : b.nextLeaf ? <Badge tint="green">Next {b.nextLeaf}</Badge> : <Badge tint="amber">Used up</Badge>}
              <Button size="sm" variant="outline" onClick={() => setOpenId(b.id ?? null)} data-testid="book-open">Open</Button>
            </li>
          ))}
        </ul>
      )}
      <FormSheet open={adding} title="Add a cheque book" onClose={() => setAdding(false)}>{adding && <BookForm onDone={() => setAdding(false)} />}</FormSheet>
      <ChequeBookSheet id={openId} canManage={canManage} onClose={() => setOpenId(null)} />
    </div>
  );
}

function BookForm({ onDone }: { onDone: () => void }) {
  const banks = useBankAccounts(true);
  const formats = useChequeFormats();
  const options = useChequeOptions();
  const add = useAddChequeBook();
  const [bankAccountId, setBank] = useState("");
  const [formatId, setFormat] = useState("");
  const [fromNo, setFrom] = useState("");
  const [toNo, setTo] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = chequeBookForm.safeParse({ bankAccountId, formatId, fromNo, toNo });
    if (!check.success) return setErrors(Object.fromEntries(check.error.issues.map((i) => [String(i.path[0]), i.message])));
    const max = options.data?.maxLeaves ?? 0;
    if (max > 0 && Number(toNo) - Number(fromNo) + 1 > max) return setErrors({ toNo: `A book has up to ${max} leaves.` });
    setErrors({});
    setError(null);
    add.mutate({ bankAccountId, formatId, fromNo: Number(fromNo), toNo: Number(toNo) }, { onSuccess: () => { toast.success("Cheque book added."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t add the cheque book.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="book-form">
      {error && <Callout tone="critical" data-testid="book-error">{error}</Callout>}
      <Field label="Bank account" error={errors.bankAccountId} required>
        <Select value={bankAccountId} onValueChange={setBank} options={(banks.data?.items ?? []).filter((b) => b.active).map((b) => ({ value: b.id ?? "", label: `${b.bankName} ···· ${b.accountLast4}` }))} placeholder="Choose the account" data-testid="book-bank" />
      </Field>
      <Field label="Leaf format" error={errors.formatId} required>
        <Select value={formatId} onValueChange={setFormat} options={(formats.data ?? []).filter((f) => f.active).map((f) => ({ value: f.id ?? "", label: f.name ?? "" }))} placeholder="Choose the format" data-testid="book-format" />
      </Field>
      <div className="grid grid-cols-2 gap-3">
        <Field label="First cheque number" error={errors.fromNo} required><Input inputMode="numeric" value={fromNo} onChange={(e) => setFrom(e.target.value)} data-testid="book-from" /></Field>
        <Field label="Last cheque number" error={errors.toNo} required><Input inputMode="numeric" value={toNo} onChange={(e) => setTo(e.target.value)} data-testid="book-to" /></Field>
      </div>
      <div className="flex justify-end"><Button onClick={submit} loading={add.isPending} data-testid="book-save">Save book</Button></div>
    </div>
  );
}
