"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { JournalLedger } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, Input, Select, formatMoney, isoDateInZone } from "@marunthagam/ui";
import { journalForm, journalLinesProblem, journalTotals, type JournalKind, type JournalLineDraft } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useJournalOptions, usePostJournal } from "../queries";
import { KIND_LABEL } from "../labels";

const paise = (p: bigint) => `${p / 100n}.${String(p % 100n).padStart(2, "0")}`;
const SIDE_LABEL = { DR: "Debit", CR: "Credit" } as const;

/** Posts a journal, contra, receipt or payment voucher (ACX-01). The ledgers offered on each side follow the kind (cash and bank ledgers only where the kind allows them); the form checks Dr = Cr before the server does. One id per form, so a retry never posts twice. */
export function NewJournalSheet({ kind, onClose }: { kind: string | null; onClose: () => void }) {
  return (
    <FormSheet open={kind !== null} title={kind ? `New ${KIND_LABEL[kind]?.toLowerCase()} voucher` : ""} onClose={onClose}>
      {kind && <VoucherForm kind={kind as JournalKind} onDone={onClose} />}
    </FormSheet>
  );
}

/** Which sides a kind starts with, and whether each side takes cash / bank ledgers (true), other ledgers (false) or either (undefined). */
const SIDES: Record<JournalKind, { DR: boolean | undefined; CR: boolean | undefined }> = { JOURNAL: { DR: false, CR: false }, CONTRA: { DR: true, CR: true }, RECEIPT: { DR: true, CR: false }, PAYMENT: { DR: false, CR: true } };

function VoucherForm({ kind, onDone }: { kind: JournalKind; onDone: () => void }) {
  const options = useJournalOptions();
  const post = usePostJournal();
  const [date, setDate] = useState(() => isoDateInZone("Asia/Kolkata"));
  const [branchId, setBranch] = useState("");
  const [narration, setNarration] = useState("");
  const [reference, setReference] = useState("");
  const [lines, setLines] = useState<JournalLineDraft[]>([{ ledgerId: "", side: "DR", amount: "" }, { ledgerId: "", side: "CR", amount: "" }]);
  const [error, setError] = useState<string | null>(null);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [id] = useState(() => crypto.randomUUID());
  const ledgers: JournalLedger[] = options.data?.ledgers ?? [];
  const money = new Set(ledgers.filter((l) => l.money).map((l) => l.id ?? ""));
  const branches = options.data?.branches ?? [];
  const templates = (options.data?.templates ?? []).filter((t) => !t.kind || t.kind === kind);
  const totals = journalTotals(lines);
  const choices = (side: "DR" | "CR") => ledgers.filter((l) => SIDES[kind][side] === undefined || SIDES[kind][side] === Boolean(l.money)).map((l) => ({ value: l.id ?? "", label: l.name ?? "" }));
  const edit = (i: number, patch: Partial<JournalLineDraft>) => setLines((ls) => ls.map((l, k) => (k === i ? { ...l, ...patch } : l)));
  const submit = () => {
    const found: Record<string, string> = {};
    const check = journalForm.safeParse({ kind, date, narration, reference, lines });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = i.message; });
    const problem = journalLinesProblem(kind, lines, money);
    if (problem) found.lines = problem;
    if (branches.length > 1 && !branchId) found.branchId = "Choose the branch.";
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    post.mutate({ id, branchId: branchId || undefined, kind, date, narration: narration.trim(), reference: reference.trim() || undefined, lines: lines.map((l) => ({ ...l, amount: l.amount.trim() })) },
      { onSuccess: () => { toast.success("Voucher posted."); onDone(); }, onError: (e) => setError(problemMessage(e, "Couldn’t post the voucher.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="journal-form">
      {error && <Callout tone="critical" data-testid="journal-error">{error}</Callout>}
      <div className="grid grid-cols-2 gap-3">
        <Field label="Date" error={errors.date} required><DatePicker value={date} onChange={setDate} max={isoDateInZone("Asia/Kolkata")} /></Field>
        {branches.length > 1 && <Field label="Branch" error={errors.branchId} required><Select value={branchId} onValueChange={setBranch} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose" /></Field>}
      </div>
      {templates.length > 0 && <Field label="Narration template" optional><Select value="" onValueChange={(v) => setNarration(templates.find((t) => t.id === v)?.text ?? narration)} options={templates.map((t) => ({ value: t.id ?? "", label: t.name ?? "" }))} placeholder="Fill from a template" data-testid="journal-template" /></Field>}
      <Field label="Narration" error={errors.narration} required><Input value={narration} onChange={(e) => setNarration(e.target.value)} maxLength={200} data-testid="journal-narration" /></Field>
      <Field label="Reference" optional error={errors.reference}><Input value={reference} onChange={(e) => setReference(e.target.value)} maxLength={60} /></Field>
      <div className="flex flex-col gap-2">
        {lines.map((l, i) => (
          <div key={i} className="grid grid-cols-[6rem_1fr_7rem_auto] items-start gap-2" data-testid="journal-line">
            <Select value={l.side} onValueChange={(v) => edit(i, { side: v as "DR" | "CR", ledgerId: "" })} options={(["DR", "CR"] as const).map((s) => ({ value: s, label: SIDE_LABEL[s] }))} aria-label="Debit or credit" />
            <Select value={l.ledgerId} onValueChange={(v) => edit(i, { ledgerId: v })} options={choices(l.side)} placeholder="Ledger" aria-label="Ledger" data-testid="journal-ledger" />
            <Input inputMode="decimal" value={l.amount} onChange={(e) => edit(i, { amount: e.target.value })} aria-label="Amount" data-testid="journal-amount" />
            <Button size="sm" variant="ghost" disabled={lines.length <= 2} onClick={() => setLines((ls) => ls.filter((_, k) => k !== i))}>Remove</Button>
          </div>
        ))}
        <div className="flex flex-wrap items-center justify-between gap-2">
          <Button size="sm" variant="outline" onClick={() => setLines((ls) => [...ls, { ledgerId: "", side: "DR", amount: "" }])} data-testid="journal-add-line">Add a line</Button>
          <span className={`text-[13px] tabular-nums ${totals.dr === totals.cr ? "text-ink-2" : "text-critical"}`} data-testid="journal-totals">Debit {formatMoney(paise(totals.dr))} · Credit {formatMoney(paise(totals.cr))}</span>
        </div>
        {errors.lines && <p role="alert" className="text-[12.5px] text-critical">{errors.lines}</p>}
      </div>
      <div className="flex justify-end"><Button onClick={submit} loading={post.isPending} data-testid="journal-save">Post voucher</Button></div>
    </div>
  );
}
