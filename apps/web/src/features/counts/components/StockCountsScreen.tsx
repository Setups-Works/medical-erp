"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import type { StockCountSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataTable, EmptyState, Field, FilterBar, Input, Pagination, ReportPage, Segmented, Select, Skeleton, Textarea, formatDate, type TableColumn, type Tint } from "@marunthagam/ui";
import { countCancelForm, countedQtyField, newCountFormFor, type NewCountForm } from "@marunthagam/validation";
import { ItemPicker } from "@/features/catalog/components/ItemPicker";
import { FormSheet } from "@/components/FormSheet";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { CountScanner } from "./CountScanner";
import { addOne } from "../scan";
import { COUNT_PAGE_SIZE, useCancelCount, useCount, useCountOptions, useCounts, useEnterCounts, usePostCount, useStartCount } from "../queries";

const ANY = "ANY";
const STATUS: Record<string, { label: string; tint: Tint }> = { COUNTING: { label: "Counting", tint: "amber" }, POSTED: { label: "Posted", tint: "green" }, CANCELLED: { label: "Cancelled", tint: "slate" } };
const STATUS_OPTIONS = [{ value: ANY, label: "Any status" }, ...Object.entries(STATUS).map(([value, s]) => ({ value, label: s.label }))];

/**
 * Stock audit (/inventory/audit, INV-09): count what is on the shelf against what the system says. Start a count of the whole
 * branch or of chosen medicines (a cycle count); enter the counted quantities; the differences and their value show at once;
 * posting writes each difference into the stock ledger (a manager's step). Posted counts are final. Needs inventory.count.view;
 * counting needs .manage and posting .post, both at a branch the person works at. The API checks every call.
 */
export function StockCountsScreen() {
  const permissions = usePermissions();
  const options = useCountOptions();
  const canView = permissions.has("inventory.count.view");
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const [status, setStatus] = useState(ANY);
  const [branch, setBranch] = useState(ANY);
  const [page, setPage] = useState(0);
  const [opened, setOpened] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  useEffect(() => setPage(0), [status, branch]);
  const list = useCounts(status === ANY ? "" : status, branch === ANY ? "" : branch, page, canView);

  if (denied) {
    return (
      <ReportPage eyebrow="Inventory" title="Stock audit">
        <Callout tone="warning">You don&rsquo;t have permission to see stock counts. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const columns: TableColumn<StockCountSummary>[] = [
    { key: "no", header: "Count", cell: (r) => <Button variant="link" size="sm" className="h-auto p-0 font-mono text-[13px]" onClick={() => setOpened(r.id ?? null)} data-testid="count-open">{r.docNo}</Button> },
    { key: "branch", header: "Branch", cell: (r) => r.branchName },
    { key: "scope", header: "Counted", cell: (r) => (r.scope === "ALL" ? "Whole branch" : "Chosen medicines") },
    { key: "date", header: "Started", cell: (r) => formatDate(r.docDate ?? "") },
    { key: "progress", header: "Progress", cell: (r) => `${r.counted ?? 0} of ${r.lines ?? 0} counted, ${r.differences ?? 0} differ` },
    { key: "status", header: "Status", cell: (r) => <Badge tint={STATUS[r.status ?? ""]?.tint ?? "slate"}>{STATUS[r.status ?? ""]?.label ?? r.status}</Badge> },
  ];

  return (
    <ReportPage
      eyebrow="Inventory"
      title="Stock audit"
      description="Count what is on the shelf against the system, then post the differences into the stock ledger."
      actions={options.data?.canManage ? <Button onClick={() => setCreating(true)} data-testid="new-count">Start a count</Button> : undefined}
      filters={
        <FilterBar onClear={() => { setStatus(ANY); setBranch(ANY); }} canClear={status !== ANY || branch !== ANY} data-testid="count-filters">
          <Select value={status} onValueChange={setStatus} options={STATUS_OPTIONS} aria-label="Status" />
          <Select value={branch} onValueChange={setBranch} options={[{ value: ANY, label: "Any branch" }, ...(options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))]} aria-label="Branch" />
        </FilterBar>
      }
    >
      {list.isError ? (
        <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the counts.")}</Callout>
      ) : list.isPending ? (
        <Skeleton className="h-40" />
      ) : (list.data?.items ?? []).length === 0 ? (
        <EmptyState title={status !== ANY || branch !== ANY ? "No count matches." : "No counts yet."} />
      ) : (
        <DataTable label="Stock counts" emptyTitle="No counts." rows={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} data-testid="count-list" />
      )}
      <Pagination page={page} size={COUNT_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="counts" />
      <FormSheet open={creating} title="Start a stock count" onClose={() => setCreating(false)}>
        <StartForm onDone={(id) => { setCreating(false); setOpened(id); }} />
      </FormSheet>
      <FormSheet open={opened !== null} title="Stock count" onClose={() => setOpened(null)}>
        {opened && <CountSheet id={opened} canManage={options.data?.canManage ?? false} canPost={options.data?.canPost ?? false} />}
      </FormSheet>
    </ReportPage>
  );
}

/** Start a count: a branch, the whole branch or chosen medicines, and a note. The system's quantities are fixed at this moment. */
function StartForm({ onDone }: { onDone: (id: string) => void }) {
  const options = useCountOptions();
  const start = useStartCount();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [picked, setPicked] = useState<{ id: string; name: string }[]>([]);
  const only = options.data?.branches?.length === 1 ? options.data.branches[0]?.id : undefined;
  const form = useForm<NewCountForm>({ resolver: zodResolver(newCountFormFor(options.data?.maxItems)), values: { branchId: only ?? "", scope: "ALL", itemIds: [], notes: "" } });
  const { errors, isSubmitting } = form.formState;
  const scope = form.watch("scope");
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      const c = await start.mutateAsync({ body: { branchId: v.branchId, scope: v.scope, itemIds: v.scope === "ITEMS" ? v.itemIds : undefined, notes: v.notes || undefined }, key: key.get() });
      key.reset();
      toast.success(`Count ${c.docNo} started with ${c.lines?.length ?? 0} batches.`);
      onDone(c.id ?? "");
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { INVENTORY_COUNT_BRANCH_INVALID: "branchId", INVENTORY_COUNT_ITEMS_INVALID: "itemIds", INVENTORY_COUNT_NOTES_INVALID: "notes" }) ?? problemMessage(e, "Couldn’t start the count."));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="count-form">
      {formError && <Callout tone="critical" data-testid="count-error">{formError}</Callout>}
      <Field label="Branch" error={errors.branchId?.message} required>
        <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={(options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose the branch" data-testid="count-branch" />} />
      </Field>
      <Controller control={form.control} name="scope" render={({ field }) => (
        <Segmented aria-label="What to count" value={field.value} onValueChange={field.onChange} options={[{ value: "ALL", label: "Whole branch" }, { value: "ITEMS", label: "Chosen medicines" }]} data-testid="count-scope" />
      )} />
      {scope === "ITEMS" && (
        <Field label="Medicines to count" hint="A cycle count: only these." error={typeof errors.itemIds?.message === "string" ? errors.itemIds.message : undefined}>
          <div className="flex flex-col gap-2">
            <ItemPicker value={null} onChange={(p) => { if (p && !picked.some((x) => x.id === p.id)) { const next = [...picked, p]; setPicked(next); form.setValue("itemIds", next.map((x) => x.id), { shouldValidate: true }); } }} testId="count-item" />
            <ul className="flex flex-wrap gap-1.5" data-testid="count-items">
              {picked.map((p) => (
                <li key={p.id}>
                  <Button type="button" variant="outline" size="sm" onClick={() => { const next = picked.filter((x) => x.id !== p.id); setPicked(next); form.setValue("itemIds", next.map((x) => x.id), { shouldValidate: true }); }} aria-label={`Remove ${p.name}`}>{p.name} ×</Button>
                </li>
              ))}
            </ul>
          </div>
        </Field>
      )}
      <Field label="Notes" hint="Optional." error={errors.notes?.message}>
        <Textarea rows={2} maxLength={300} {...form.register("notes")} />
      </Field>
      <div className="flex justify-end">
        <Button type="submit" loading={isSubmitting} data-testid="count-start">Start the count</Button>
      </div>
    </form>
  );
}

/** One count: a row per batch with what the system holds, a box for what was counted, the difference and its value. Posted counts are read-only. */
function CountSheet({ id, canManage, canPost }: { id: string; canManage: boolean; canPost: boolean }) {
  const q = useCount(id);
  const enter = useEnterCounts();
  const post = usePostCount();
  const cancel = useCancelCount();
  const [typed, setTyped] = useState<Record<string, string>>({});
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [posting, setPosting] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | undefined>();
  const [scanned, setScanned] = useState<string | null>(null);
  // What the boxes hold right now, so two scans before the next render still add 2.
  const boxes = useRef<Record<string, string>>({});
  useEffect(() => {
    boxes.current = Object.fromEntries((q.data?.lines ?? []).map((l) => [l.id ?? "", typed[l.id ?? ""] ?? l.countedQty ?? ""]));
  }, [q.data, typed]);
  const scanAdd = useCallback((lineId: string) => {
    const next = addOne(boxes.current[lineId]);
    boxes.current[lineId] = next;
    setTyped((t) => ({ ...t, [lineId]: next }));
    setScanned(lineId);
    document.getElementById(`count-line-${lineId}`)?.scrollIntoView({ block: "nearest" });
    return next;
  }, []);
  const c = q.data;
  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn’t open this count.")}</Callout>;
  if (!c) return <Skeleton className="h-48" />;
  const open = c.status === "COUNTING";
  const version = c.version ?? 0;
  const shown = (l: { id?: string; countedQty?: string }) => typed[l.id ?? ""] ?? l.countedQty ?? "";
  const changed = (c.lines ?? []).filter((l) => l.id && typed[l.id] !== undefined && typed[l.id] !== (l.countedQty ?? ""));

  const save = () => {
    const bad: Record<string, string> = {};
    changed.forEach((l) => {
      const r = countedQtyField.safeParse(typed[l.id ?? ""] ?? "");
      if (!r.success) bad[l.id ?? ""] = r.error.issues[0]?.message ?? "Check this number.";
    });
    setErrors(bad);
    if (Object.keys(bad).length > 0) return;
    setError(null);
    enter.mutate({ id, version, entries: changed.map((l) => ({ lineId: l.id ?? "", countedQty: (typed[l.id ?? ""] ?? "").trim() })) }, { onSuccess: () => { setTyped({}); toast.success("Counts saved."); }, onError: (e) => setError(problemMessage(e, "Couldn’t save the counts.")) });
  };
  const doPost = () => post.mutate({ id, version }, { onSuccess: () => { toast.success("Posted. The differences are in the stock ledger."); setPosting(false); }, onError: (e) => { setError(problemMessage(e, "Couldn’t post the count.")); setPosting(false); } });
  const doCancel = () => {
    const check = countCancelForm.safeParse({ reason });
    if (!check.success) return setReasonError(check.error.issues[0]?.message);
    cancel.mutate({ id, version, reason: check.data.reason }, { onSuccess: () => { toast.success("Count cancelled. Stock is unchanged."); setCancelling(false); }, onError: (e) => setReasonError(problemMessage(e, "Couldn’t cancel the count.")) });
  };

  return (
    <div className="flex flex-col gap-4" data-testid="count-detail">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-mono text-[13px] text-ink">{c.docNo}</span>
        <Badge tint={STATUS[c.status ?? ""]?.tint ?? "slate"}>{STATUS[c.status ?? ""]?.label ?? c.status}</Badge>
        <span className="text-[13px] text-ink-3">{`${c.branchName}, started ${formatDate(c.docDate ?? "")}`}</span>
      </div>
      {c.notes && <p className="text-[13px] text-ink-2">{c.notes}</p>}
      {c.cancelReason && <Callout tone="warning">{`Cancelled: ${c.cancelReason}`}</Callout>}
      {error && <Callout tone="critical" data-testid="count-detail-error">{error}</Callout>}
      <p className="text-[13px] text-ink" data-testid="count-summary">{`${c.counted ?? 0} of ${c.lines?.length ?? 0} counted · ${c.differences ?? 0} differ · difference in value ₹${c.totalVarianceValue}`}</p>
      {open && canManage && <CountScanner lines={c.lines ?? []} onAdd={scanAdd} />}
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="count-lines">
        {(c.lines ?? []).map((l) => (
          <li key={l.id} id={`count-line-${l.id}`} className={`grid grid-cols-[minmax(0,1fr)_5rem_6rem] items-center gap-x-3 gap-y-1 px-3 py-2 text-[13px] ${scanned === l.id ? "bg-hover" : ""}`} data-testid="count-line">
            <span className="min-w-0">
              <span className="block text-ink">{l.itemName}</span>
              <span className="font-mono text-[12px] text-ink-3">{`${l.batchNo} · exp ${l.expiry ? formatDate(l.expiry) : "–"}`}</span>
            </span>
            <span className="text-right tabular-nums text-ink-3" aria-label="In the system">{l.systemQty}</span>
            {open && canManage ? (
              <Input inputMode="decimal" className="text-right tabular-nums" aria-label={`Counted ${l.itemName} ${l.batchNo}`} value={shown(l)} onChange={(e) => setTyped((t) => ({ ...t, [l.id ?? ""]: e.target.value }))} data-testid="count-input" />
            ) : (
              <span className="text-right tabular-nums text-ink">{l.countedQty ?? "–"}</span>
            )}
            <span className="col-span-3 text-right text-[12px] text-ink-3" data-testid="count-variance">
              {errors[l.id ?? ""] ? <span className="text-critical">{errors[l.id ?? ""]}</span> : l.varianceQty == null ? "Not counted" : l.varianceQty === "0" ? "Matches" : `Difference ${l.varianceQty} (₹${l.varianceValue})`}
            </span>
          </li>
        ))}
      </ul>
      {open && (
        <div className="flex flex-wrap justify-end gap-2">
          {canManage && <Button variant="ghost" onClick={() => { setReason(""); setReasonError(undefined); setCancelling(true); }} data-testid="count-cancel">Cancel count</Button>}
          {canManage && <Button variant="outline" onClick={save} loading={enter.isPending} disabled={changed.length === 0} data-testid="count-save">Save counts</Button>}
          {canPost && <Button onClick={() => setPosting(true)} disabled={changed.length > 0 || (c.counted ?? 0) === 0} title={changed.length > 0 ? "Save the counts first." : undefined} data-testid="count-post">Post the differences</Button>}
        </div>
      )}
      <ConfirmDialog open={posting} onOpenChange={setPosting} title={`Post ${c.docNo}?`} description={`Each difference goes into the stock ledger and the count is closed. Batches left uncounted are not changed. Difference in value ₹${c.totalVarianceValue}. This can't be undone; a wrong count is corrected with a stock adjustment.`} confirmLabel="Post" pending={post.isPending} onConfirm={doPost} />
      <ConfirmDialog
        open={cancelling}
        onOpenChange={setCancelling}
        title={`Cancel ${c.docNo}?`}
        description={<span className="flex flex-col gap-2"><span>Stock is not changed.</span><Field label="Reason" error={reasonError}><Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} data-testid="count-reason" /></Field></span>}
        confirmLabel="Cancel count"
        pending={cancel.isPending}
        onConfirm={doCancel}
      />
    </div>
  );
}
