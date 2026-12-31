"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { RateNoteInvoice } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Segmented, Select, formatDate, formatMoney } from "@marunthagam/ui";
import { previewTaxPaise, rateAmountProblem, rateNoteForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useCreateRateNote, useRateNoteInvoices, useRateNoteOptions } from "../queries";

const paise = (p: bigint) => `${p / 100n}.${String(p % 100n).padStart(2, "0")}`;

/** Raises a rate-difference note (ACC-15): pick the side and the posted invoice, enter the price difference at each GST rate of the invoice, say why, and (for a customer) how it is settled. The tax shown is a preview; the server works it out at the invoice's own rate. */
export function NewRateNoteSheet({ open, onClose }: { open: boolean; onClose: () => void }) {
  return (
    <FormSheet open={open} title="New rate-difference note" onClose={onClose}>
      {open && <NoteForm onDone={onClose} />}
    </FormSheet>
  );
}

function NoteForm({ onDone }: { onDone: () => void }) {
  const options = useRateNoteOptions();
  const create = useCreateRateNote();
  const [side, setSide] = useState("SALE");
  const [text, setText] = useState("");
  const q = useDebouncedValue(text.trim().length >= 2 ? text.trim() : "");
  const found = useRateNoteInvoices(side, q);
  const [invoice, setInvoice] = useState<RateNoteInvoice | null>(null);
  const [amounts, setAmounts] = useState<Record<string, string>>({});
  const [notes, setNotes] = useState("");
  const [settleMode, setSettle] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  // One key per form, so a double click or a retry never raises two notes.
  const [key] = useState(() => crypto.randomUUID());
  const buckets = invoice?.buckets ?? [];
  const rows = buckets.filter((b) => (amounts[b.gstRate ?? ""] ?? "").trim() !== "");
  const preview = rows.reduce((s, b) => { const a = amounts[b.gstRate ?? ""] ?? "0"; try { return s + BigInt(Math.round(Number(a) * 100)) + previewTaxPaise(a, b.gstRate ?? "0"); } catch { return s; } }, 0n);
  const submit = () => {
    const found: Record<string, string> = {};
    const lines = rows.map((b) => ({ gstRate: b.gstRate ?? "", taxable: (amounts[b.gstRate ?? ""] ?? "").trim() }));
    const check = rateNoteForm.safeParse({ side, invoiceId: invoice?.id ?? "", notes, settleMode, lines: lines.length ? lines : [{ gstRate: "", taxable: "" }] });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = i.message; });
    if (lines.length === 0) found.lines = "Enter the price difference at one or more GST rates.";
    for (const b of rows) { const p = rateAmountProblem((amounts[b.gstRate ?? ""] ?? "").trim(), b.room ?? "0"); if (p) found[`rate-${b.gstRate}`] = p; }
    if (side === "SALE" && !settleMode) found.settleMode = "Choose how the customer is settled.";
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    create.mutate({ idempotencyKey: key, body: { side, invoiceId: invoice?.id ?? "", notes: notes.trim(), settleMode: side === "SALE" ? settleMode : undefined, lines } }, { onSuccess: () => { toast.success("Note raised."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t raise the note.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="note-form">
      {error && <Callout tone="critical" data-testid="note-error">{error}</Callout>}
      <Field label="Note to"><Segmented aria-label="Note to" value={side} onValueChange={(v) => { setSide(v); setInvoice(null); setAmounts({}); setText(""); }} options={[{ value: "SALE", label: "A customer (credit note)" }, { value: "PURCHASE", label: "A supplier (debit note)" }]} /></Field>
      {!invoice ? (
        <Field label="Invoice" error={errors.invoiceId} hint="Search a posted invoice by its number or the party's name." required>
          <div className="flex flex-col gap-2">
            <Input value={text} onChange={(e) => setText(e.target.value)} placeholder="Invoice number or name" data-testid="note-invoice-search" />
            <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="note-invoice-results">
              {(found.data ?? []).map((i) => (
                <li key={i.id}><Button variant="ghost" className="flex h-auto w-full items-center justify-between gap-3 px-3 py-2 text-left font-normal" onClick={() => setInvoice(i)} data-testid="note-invoice-pick"><span><span className="font-mono">{i.docNo}</span> · {i.partyName}</span><span className="tabular-nums text-ink-2">{formatDate(i.docDate ?? "")} · {formatMoney(i.grandTotal)}</span></Button></li>
              ))}
            </ul>
          </div>
        </Field>
      ) : (
        <div className="flex flex-col gap-3">
          <p className="text-[13.5px] text-ink-2" data-testid="note-invoice-chosen"><span className="font-mono text-ink">{invoice.docNo}</span> · {invoice.partyName} · {invoice.split === "IGST" ? "IGST" : "CGST + SGST"} <Button variant="ghost" size="sm" onClick={() => { setInvoice(null); setAmounts({}); }}>Change</Button></p>
          {errors.lines && <p role="alert" className="text-[12.5px] text-critical">{errors.lines}</p>}
          {buckets.map((b) => (
            <Field key={b.gstRate} label={`Price difference at ${b.gstRate}% GST`} hint={`Up to ${formatMoney(b.room)} of the invoice's ${formatMoney(b.taxable)}.`} error={errors[`rate-${b.gstRate}`]}>
              <Input inputMode="decimal" value={amounts[b.gstRate ?? ""] ?? ""} onChange={(e) => setAmounts({ ...amounts, [b.gstRate ?? ""]: e.target.value })} data-testid={`note-amount-${b.gstRate}`} />
            </Field>
          ))}
          <Field label="Reason" error={errors.notes} required><Input value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={200} data-testid="note-reason" /></Field>
          {side === "SALE" && (
            <Field label="Settled by" error={errors.settleMode} required>
              <Select value={settleMode} onValueChange={setSettle} options={(options.data?.settleModes ?? []).map((s) => ({ value: s.code ?? "", label: s.label ?? "" }))} placeholder="Choose" data-testid="note-settle" />
            </Field>
          )}
          <p className="text-right text-[13.5px] tabular-nums text-ink-2" data-testid="note-preview">Total with GST about {formatMoney(paise(preview))}</p>
          <div className="flex justify-end"><Button onClick={submit} loading={create.isPending} data-testid="note-save">Raise note</Button></div>
        </div>
      )}
    </div>
  );
}
