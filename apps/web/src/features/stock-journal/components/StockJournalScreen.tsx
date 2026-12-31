"use client";

import { useRef, useState } from "react";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import type { StockJournalSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataTable, DatePicker, EmptyState, Field, FilterBar, Icon, Input, Pagination, ReportPage, SearchInput, Select, Skeleton, Textarea, formatDate, type TableColumn } from "@marunthagam/ui";
import { stockJournalFormFor, voucherReverseForm, type StockJournalForm, type StockJournalValues } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { ItemPicker } from "@/features/catalog/components/ItemPicker";
import { BatchPicker } from "@/features/inventory/components/BatchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { JOURNAL_PAGE_SIZE, useJournal, useJournalOptions, useJournals, usePostJournal, useReverseJournal } from "../queries";

const newMake = { itemId: "", itemName: "", batchNo: "", expiry: "", mrp: "", qty: "" };
const statusBadge = (status?: string) => <Badge tint={status === "POSTED" ? "green" : "slate"}>{status === "POSTED" ? "Posted" : "Reversed"}</Badge>;

/** /inventory/stock-journal (IJX-02): take from batches, make other packs; posted journals are only ever reversed. */
export function StockJournalScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("inventory.journal.view");
  const options = useJournalOptions();
  const [search, setSearch] = useState("");
  const q = useDebouncedValue(search).trim();
  const [page, setPage] = useState(0);
  const [creating, setCreating] = useState(false);
  const [opened, setOpened] = useState<string | null>(null);
  const list = useJournals(q, page, canView);
  if (!permissions.isPending && !permissions.isError && !canView) {
    return (
      <ReportPage eyebrow="Inventory" title="Stock journal">
        <Callout tone="warning">You don&rsquo;t have permission to see stock journals. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const columns: TableColumn<StockJournalSummary>[] = [
    { key: "no", header: "Journal", cell: (r) => <Button variant="link" size="sm" className="h-auto p-0 font-mono text-[13px]" onClick={() => setOpened(r.id ?? null)}>{r.docNo}</Button> },
    { key: "branch", header: "Branch", cell: (r) => r.branchName },
    { key: "date", header: "Date", cell: (r) => formatDate(r.docDate ?? "") },
    { key: "status", header: "Status", cell: (r) => statusBadge(r.status) },
  ];
  return (
    <ReportPage
      eyebrow="Inventory"
      title="Stock journal"
      description="Convert or repack stock, for example bulk into loose packs. Repacking medicines needs a repacking licence from your state drug authority."
      actions={options.data?.canManage ? <Button onClick={() => setCreating(true)} data-testid="new-journal">New journal</Button> : undefined}
      filters={
        <FilterBar onClear={() => { setSearch(""); setPage(0); }} canClear={Boolean(search)}>
          <SearchInput value={search} onChange={(v) => { setSearch(v); setPage(0); }} placeholder="Search by number" label="Search journals" />
        </FilterBar>
      }
    >
      {list.isError ? (
        <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the journals.")}</Callout>
      ) : list.isPending ? (
        <Skeleton className="h-40" />
      ) : (list.data?.items ?? []).length === 0 ? (
        <EmptyState title={q ? "No journal matches." : "No journals yet."} />
      ) : (
        <DataTable label="Stock journals" emptyTitle="No journals." rows={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} data-testid="journal-list" />
      )}
      <Pagination page={page} size={JOURNAL_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="journals" />
      <FormSheet open={creating} title="New stock journal" onClose={() => setCreating(false)}>
        <JournalForm onDone={(id) => { setCreating(false); setOpened(id); }} />
      </FormSheet>
      <FormSheet open={opened !== null} title="Stock journal" onClose={() => setOpened(null)}>
        {opened && <JournalDetail id={opened} canManage={options.data?.canManage ?? false} />}
      </FormSheet>
    </ReportPage>
  );
}

function JournalForm({ onDone }: { onDone: (id: string) => void }) {
  const options = useJournalOptions();
  const post = usePostJournal();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const only = options.data?.branches?.length === 1 ? options.data.branches[0]?.id : undefined;
  const form = useForm<StockJournalForm, unknown, StockJournalValues>({
    resolver: zodResolver(stockJournalFormFor(options.data?.maxLines)),
    values: { branchId: only ?? "", notes: "", takes: [], makes: [newMake] },
  });
  const batchSearch = useRef<HTMLInputElement>(null);
  const takes = useFieldArray({ control: form.control, name: "takes" });
  const makes = useFieldArray({ control: form.control, name: "makes" });
  const branchId = form.watch("branchId");
  const taken = new Set(form.watch("takes").map((t) => t.batchId));
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      const res = await post.mutateAsync({
        body: {
          branchId: v.branchId,
          notes: v.notes || undefined,
          takes: v.takes.map((t) => ({ batchId: t.batchId, qty: t.qty })),
          makes: v.makes.map((m) => ({ itemId: m.itemId, batchNo: m.batchNo, expiry: m.expiry, mrp: m.mrp, qty: m.qty })),
        },
        key: key.get(),
      });
      key.reset();
      toast.success(`Journal ${res.docNo} posted.`);
      onDone(res.id ?? "");
    } catch (e) {
      setFormError(applyApiError(e, form.setError, {}) ?? problemMessage(e, "Couldn’t post the journal."));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="journal-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Branch" error={errors.branchId?.message} required>
        <Controller control={form.control} name="branchId" render={({ field }) => (
          <Select ref={field.ref} value={field.value} onValueChange={(v) => { field.onChange(v); takes.replace([]); }} options={(options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose the branch" />
        )} />
      </Field>
      <section className="flex flex-col gap-2" aria-label="Take from">
        <h3 className="text-[13px] font-medium text-ink">Take from</h3>
        {errors.takes?.message && <p role="alert" className="text-[12.5px] text-critical">{errors.takes.message}</p>}
        <BatchPicker branchId={branchId || undefined} taken={taken} inputRef={batchSearch} onPick={(b) => takes.append({ batchId: b.batchId ?? "", itemName: b.itemName ?? "", batchNo: b.batchNo ?? "", qty: "" })} />
        {takes.fields.map((f, i) => (
          <div key={f.id} className="grid grid-cols-[minmax(0,1fr)_7rem_auto] items-start gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]">
            <div className="min-w-0">
              <p className="text-[13.5px] text-ink">{f.itemName}</p>
              <p className="font-mono text-[12px] text-ink-3">{f.batchNo}</p>
            </div>
            <Field label="Quantity" error={errors.takes?.[i]?.qty?.message}><Input inputMode="decimal" className="text-right tabular-nums" {...form.register(`takes.${i}.qty`)} /></Field>
            <Button type="button" variant="ghost" size="sm" onClick={() => takes.remove(i)} aria-label="Remove this batch"><Icon name="x" /></Button>
          </div>
        ))}
      </section>
      <section className="flex flex-col gap-2" aria-label="Make">
        <h3 className="text-[13px] font-medium text-ink">Make</h3>
        {makes.fields.map((f, i) => (
          <div key={f.id} className="grid gap-3 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)] sm:grid-cols-2">
            <Field label="Medicine" error={errors.makes?.[i]?.itemId?.message} required>
              <Controller control={form.control} name={`makes.${i}.itemId`} render={({ field }) => (
                <ItemPicker value={field.value ? { id: field.value, name: form.getValues(`makes.${i}.itemName`) ?? "" } : null} onChange={(p) => { field.onChange(p?.id ?? ""); form.setValue(`makes.${i}.itemName`, p?.name ?? ""); }} testId={`journal-item-${i}`} />
              )} />
            </Field>
            <Field label="Batch number" error={errors.makes?.[i]?.batchNo?.message} required><Input className="font-mono" {...form.register(`makes.${i}.batchNo`)} /></Field>
            <Field label="Expiry" hint="Not later than the batch used." error={errors.makes?.[i]?.expiry?.message} required>
              <Controller control={form.control} name={`makes.${i}.expiry`} render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} placeholder="Pick a date" />} />
            </Field>
            <Field label="MRP" error={errors.makes?.[i]?.mrp?.message} required><Input prefix="₹" inputMode="decimal" {...form.register(`makes.${i}.mrp`)} /></Field>
            <Field label="Quantity (packs)" error={errors.makes?.[i]?.qty?.message} required><Input inputMode="decimal" className="text-right tabular-nums" {...form.register(`makes.${i}.qty`)} /></Field>
            <div className="flex items-end justify-end">
              <Button type="button" variant="ghost" size="sm" onClick={() => makes.remove(i)} disabled={makes.fields.length === 1}><Icon name="x" /> Remove</Button>
            </div>
          </div>
        ))}
        <div><Button type="button" variant="outline" size="sm" onClick={() => makes.append(newMake)}>Add a pack</Button></div>
      </section>
      <Field label="Notes" hint="Optional." error={errors.notes?.message}><Textarea rows={2} maxLength={300} {...form.register("notes")} /></Field>
      <div className="flex justify-end"><Button type="submit" loading={isSubmitting}>Post the journal</Button></div>
    </form>
  );
}

function JournalDetail({ id, canManage }: { id: string; canManage: boolean }) {
  const q = useJournal(id);
  const reverse = useReverseJournal();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | undefined>();
  const v = q.data;
  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn’t open this journal.")}</Callout>;
  if (!v) return <Skeleton className="h-48" />;
  const doReverse = () => {
    const check = voucherReverseForm.safeParse({ reason });
    if (!check.success) return setReasonError(check.error.issues[0]?.message);
    reverse.mutate({ id, version: v.version ?? 0, reason: check.data.reason }, { onSuccess: () => { toast.success("Journal reversed."); setOpen(false); }, onError: (e) => setReasonError(problemMessage(e, "Couldn’t reverse the journal.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="journal-detail">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-mono text-[13px] text-ink">{v.docNo}</span>
        {statusBadge(v.status)}
        <span className="text-[13px] text-ink-3">{`${v.branchName}, ${formatDate(v.docDate ?? "")}`}</span>
      </div>
      {v.notes && <p className="text-[13px] text-ink-2">{v.notes}</p>}
      {v.reverseReason && <p className="text-[13px] text-ink-2">Reversed because: {v.reverseReason}</p>}
      {(["OUT", "IN"] as const).map((side) => (
        <section key={side} className="flex flex-col gap-1">
          <h3 className="text-[13px] font-medium text-ink">{side === "OUT" ? "Taken" : "Made"}</h3>
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
            {(v.lines ?? []).filter((l) => l.side === side).map((l) => (
              <li key={l.lineNo} className="flex flex-wrap items-baseline gap-x-3 px-3 py-2 text-[13px]">
                <span className="min-w-0 flex-1 basis-40 text-ink">{l.itemName}</span>
                <span className="font-mono text-[12px] text-ink-3">{`${l.batchNo} · exp ${l.expiry ? formatDate(l.expiry) : "–"}`}</span>
                <span className="tabular-nums text-ink">{l.qty}</span>
              </li>
            ))}
          </ul>
        </section>
      ))}
      {canManage && v.status === "POSTED" && (
        <div className="flex justify-end"><Button variant="outline" onClick={() => { setReason(""); setReasonError(undefined); setOpen(true); }}>Reverse journal</Button></div>
      )}
      <ConfirmDialog
        open={open}
        onOpenChange={setOpen}
        title={`Reverse ${v.docNo}?`}
        description={<span className="flex flex-col gap-2"><span>The stock goes back as it was, only while everything made is still in stock.</span><Field label="Reason" error={reasonError}><Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} /></Field></span>}
        confirmLabel="Reverse"
        pending={reverse.isPending}
        onConfirm={doReverse}
      />
    </div>
  );
}
