"use client";

import Link from "next/link";
import { useState } from "react";
import { Button, Callout, Dialog, DialogContent, Field, Input, Textarea } from "@marunthagam/ui";
import { REPLACEMENT_NOTES_DEFAULT_MAX, replacementNotesFor, replacementQty } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useCustomers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { useCreateReplacement, useReplacementOptions, useReturnLines } from "../queries";
import { NUMBER_SERIES_HREF, isSeriesMissing, replacementError } from "../utils";

/** Promise replacement goods: find the customer, then type how many of each returned line will be replaced. The server re-checks every quantity. */
export function NewReplacementDialog({ open, onClose, onCreated }: { open: boolean; onClose: () => void; onCreated: (id: string, docNo: string) => void }) {
  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()}>
      {open && <Form onClose={onClose} onCreated={onCreated} />}
    </Dialog>
  );
}

function Form({ onClose, onCreated }: { onClose: () => void; onCreated: (id: string, docNo: string) => void }) {
  const options = useReplacementOptions();
  const create = useCreateReplacement();
  const [text, setText] = useState("");
  const [customer, setCustomer] = useState<{ id: string; name: string } | null>(null);
  const [qtys, setQtys] = useState<Record<string, string>>({});
  const [notes, setNotes] = useState("");
  const [error, setError] = useState<{ message: string; series: boolean } | null>(null);
  const [key] = useState(() => crypto.randomUUID());
  const q = searchTerm(useDebouncedValue(text));
  const hits = useCustomers({ q, active: true }, 0);
  const lines = useReturnLines(customer?.id ?? "");
  const maxNotes = options.data?.notesMaxLength ?? REPLACEMENT_NOTES_DEFAULT_MAX;
  const rows = lines.data ?? [];

  const problems = (): Record<string, string> => {
    const out: Record<string, string> = {};
    for (const r of rows) {
      const v = (qtys[r.returnLineId ?? ""] ?? "").trim();
      if (!v) continue;
      const res = replacementQty(r.available).safeParse(v);
      if (!res.success) out[r.returnLineId ?? ""] = res.error.issues[0]?.message ?? "Check the quantity.";
    }
    const n = replacementNotesFor(maxNotes).safeParse(notes);
    if (!n.success) out.notes = n.error.issues[0]?.message ?? "Check the notes.";
    return out;
  };
  const errs = problems();
  const chosen = rows.filter((r) => (qtys[r.returnLineId ?? ""] ?? "").trim() !== "");

  const submit = async () => {
    setError(null);
    if (!customer) return setError({ message: "Choose the customer.", series: false });
    if (chosen.length === 0) return setError({ message: "Type a quantity for at least one returned line.", series: false });
    if (Object.keys(errs).length > 0) return setError({ message: "Check the highlighted fields.", series: false });
    try {
      const r = await create.mutateAsync({ idempotencyKey: key, body: { customerId: customer.id, notes: notes.trim() || undefined, lines: chosen.map((c) => ({ returnLineId: c.returnLineId ?? "", qty: (qtys[c.returnLineId ?? ""] ?? "").trim() })) } });
      onCreated(r.id ?? "", r.docNo ?? "");
    } catch (e) {
      setError({ message: replacementError(e, "Couldn’t save the replacement. Try again."), series: isSeriesMissing(e) });
    }
  };

  return (
    <DialogContent
      title="Replace returned goods"
      description="Promise the same goods back to a customer instead of a credit note. Pick the customer, then say how many of each returned line you will replace."
      footer={
        <>
          <Button type="button" variant="outline" onClick={onClose} disabled={create.isPending}>Not now</Button>
          <Button type="button" onClick={() => void submit()} loading={create.isPending} data-testid="rpl-create">Save replacement</Button>
        </>
      }
    >
      <div className="flex flex-col gap-3" data-testid="rpl-new-form">
        {error && (
          <Callout tone="critical">
            {error.message}
            {error.series && <> <Link href={NUMBER_SERIES_HREF} className="underline underline-offset-4">Set up the number series</Link>.</>}
          </Callout>
        )}
        {customer ? (
          <div className="flex flex-wrap items-center gap-2">
            <span className="text-[12.5px] text-ink-3">Customer</span>
            <span className="text-[13.5px] font-medium text-ink" data-testid="rpl-customer-name">{customer.name}</span>
            <Button type="button" variant="ghost" size="sm" onClick={() => { setCustomer(null); setText(""); setQtys({}); }}>Another customer</Button>
          </div>
        ) : (
          <SearchPicker
            label="Find a customer"
            placeholder="Search by name, code, GSTIN or phone"
            testId="rpl-customer-picker"
            text={text}
            onTextChange={setText}
            hits={hits.data?.items?.map((c) => ({ id: c.id ?? "", title: c.name ?? "", code: c.code, detail: c.gstin }))}
            searching={hits.isFetching}
            active={Boolean(q)}
            error={hits.isError ? problemMessage(hits.error, "Couldn’t search the customers.") : null}
            emptyText="No active customer matches."
            onPick={(id) => setCustomer({ id, name: hits.data?.items?.find((c) => c.id === id)?.name ?? "" })}
          />
        )}
        {customer && lines.isError && <Callout tone="critical">{problemMessage(lines.error, "Couldn’t load the returns.")}</Callout>}
        {customer && lines.data && rows.length === 0 && <Callout tone="info" data-testid="rpl-no-returns">This customer has no returned goods left to replace.</Callout>}
        {rows.length > 0 && (
          <ul className="flex flex-col divide-y divide-line rounded-card border border-line" data-testid="rpl-return-lines">
            {rows.map((r) => {
              const id = r.returnLineId ?? "";
              return (
                <li key={id} className="flex flex-col gap-2 p-3 sm:flex-row sm:items-center sm:justify-between">
                  <span className="min-w-0 text-[13.5px]">
                    <span className="block truncate font-medium text-ink">{r.itemName}</span>
                    <span className="block text-[12.5px] text-ink-3">Return {r.returnNo} · returned {r.returned} · left to replace {r.available}</span>
                  </span>
                  <Field label="Replace" error={errs[id]} className="sm:w-32">
                    <Input inputMode="decimal" autoComplete="off" value={qtys[id] ?? ""} onChange={(e) => setQtys((cur) => ({ ...cur, [id]: e.target.value }))} data-testid="rpl-qty" />
                  </Field>
                </li>
              );
            })}
          </ul>
        )}
        <Field label="Notes" error={errs.notes} hint={`${notes.length} / ${maxNotes}`} optional>
          <Textarea rows={2} value={notes} onChange={(e) => setNotes(e.target.value)} data-testid="rpl-notes" />
        </Field>
      </div>
    </DialogContent>
  );
}
