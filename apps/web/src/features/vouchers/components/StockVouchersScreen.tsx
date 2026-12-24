"use client";

import { useEffect, useRef, useState } from "react";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import type { StockVoucherSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataTable, DatePicker, EmptyState, Field, FilterBar, Icon, Input, Pagination, ReportPage, SearchInput, Segmented, Select, Skeleton, Textarea, formatDate, type TableColumn, type Tint } from "@marunthagam/ui";
import { stockVoucherFormFor, voucherReverseForm, type StockVoucherForm, type StockVoucherValues } from "@marunthagam/validation";
import { ItemPicker } from "@/features/catalog/components/ItemPicker";
import { BatchPicker } from "@/features/inventory/components/BatchPicker";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { VOUCHER_PAGE_SIZE, usePostVoucher, useReverseVoucher, useVoucher, useVoucherOptions, useVouchers } from "../queries";

const ANY = "ANY";
const DIRECTION: Record<string, { label: string; tint: Tint }> = { IN: { label: "Inward", tint: "green" }, OUT: { label: "Outward", tint: "blue" } };
const STATUS: Record<string, { label: string; tint: Tint }> = { POSTED: { label: "Posted", tint: "green" }, REVERSED: { label: "Reversed", tint: "slate" } };
const DIRECTION_OPTIONS = [{ value: ANY, label: "Inward and outward" }, ...Object.entries(DIRECTION).map(([value, d]) => ({ value, label: d.label }))];
const STATUS_OPTIONS = [{ value: ANY, label: "Any status" }, ...Object.entries(STATUS).map(([value, d]) => ({ value, label: d.label }))];

/**
 * Stock vouchers (/inventory/stock-vouchers, IJX-01): stock that comes in or goes out without a purchase or a sale. Inward:
 * samples or free goods received from a company (a batch with its number, expiry, MRP and cost, which may be 0). Outward: samples
 * given, own use, a donation, from batches the branch holds. A voucher posts at once, changes stock only through the ledger, is
 * never edited, and a wrong one is reversed. Needs inventory.voucher.view; posting and reversing need .manage and work at the
 * branch. The API checks every call.
 */
export function StockVouchersScreen() {
  const permissions = usePermissions();
  const options = useVoucherOptions();
  const canView = permissions.has("inventory.voucher.view");
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const [direction, setDirection] = useState(ANY);
  const [status, setStatus] = useState(ANY);
  const [search, setSearch] = useState("");
  const q = useDebouncedValue(search).trim();
  const [page, setPage] = useState(0);
  const [opened, setOpened] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  useEffect(() => setPage(0), [direction, status, q]);
  const list = useVouchers(direction === ANY ? "" : direction, status === ANY ? "" : status, q, page, canView);

  if (denied) {
    return (
      <ReportPage eyebrow="Inventory" title="Stock vouchers">
        <Callout tone="warning">You don&rsquo;t have permission to see stock vouchers. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const columns: TableColumn<StockVoucherSummary>[] = [
    { key: "no", header: "Voucher", cell: (r) => <Button variant="link" size="sm" className="h-auto p-0 font-mono text-[13px]" onClick={() => setOpened(r.id ?? null)} data-testid="voucher-open">{r.docNo}</Button> },
    { key: "dir", header: "Kind", cell: (r) => <Badge tint={DIRECTION[r.direction ?? ""]?.tint ?? "slate"}>{DIRECTION[r.direction ?? ""]?.label ?? r.direction}</Badge> },
    { key: "reason", header: "Reason", cell: (r) => r.reasonLabel },
    { key: "party", header: "Company / person", cell: (r) => r.partyName ?? "" },
    { key: "branch", header: "Branch", cell: (r) => r.branchName },
    { key: "date", header: "Date", cell: (r) => formatDate(r.docDate ?? "") },
    { key: "status", header: "Status", cell: (r) => <Badge tint={STATUS[r.status ?? ""]?.tint ?? "slate"}>{STATUS[r.status ?? ""]?.label ?? r.status}</Badge> },
  ];

  return (
    <ReportPage
      eyebrow="Inventory"
      title="Stock vouchers"
      description="Samples and free goods coming in, samples and own use going out: stock that moves without a purchase or a sale."
      actions={options.data?.canManage ? <Button onClick={() => setCreating(true)} data-testid="new-voucher">New voucher</Button> : undefined}
      filters={
        <FilterBar onClear={() => { setDirection(ANY); setStatus(ANY); setSearch(""); }} canClear={direction !== ANY || status !== ANY || Boolean(search)} data-testid="voucher-filters">
          <SearchInput value={search} onChange={setSearch} placeholder="Search number, company or reference" label="Search vouchers" data-testid="voucher-search" />
          <Select value={direction} onValueChange={setDirection} options={DIRECTION_OPTIONS} aria-label="Kind" />
          <Select value={status} onValueChange={setStatus} options={STATUS_OPTIONS} aria-label="Status" />
        </FilterBar>
      }
    >
      {list.isError ? (
        <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the vouchers.")}</Callout>
      ) : list.isPending ? (
        <Skeleton className="h-40" />
      ) : (list.data?.items ?? []).length === 0 ? (
        <EmptyState title={q || direction !== ANY || status !== ANY ? "No voucher matches." : "No vouchers yet."} />
      ) : (
        <DataTable label="Stock vouchers" emptyTitle="No vouchers." rows={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} data-testid="voucher-list" />
      )}
      <Pagination page={page} size={VOUCHER_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="vouchers" />
      <FormSheet open={creating} title="New stock voucher" onClose={() => setCreating(false)}>
        <VoucherForm onDone={(id) => { setCreating(false); setOpened(id); }} />
      </FormSheet>
      <FormSheet open={opened !== null} title="Stock voucher" onClose={() => setOpened(null)}>
        {opened && <VoucherDetail id={opened} canManage={options.data?.canManage ?? false} />}
      </FormSheet>
    </ReportPage>
  );
}

const API_FIELDS = { INVENTORY_VOUCHER_REASON_INVALID: "reasonCode", INVENTORY_VOUCHER_BRANCH_INVALID: "branchId", INVENTORY_VOUCHER_TEXT_INVALID: "notes" } as const;
const blank = (direction: "IN" | "OUT") => (direction === "IN" ? { itemId: "", itemName: "", batchNo: "", expiry: "", mrp: "", unitCost: "", qty: "" } : { batchId: "", itemName: "", batchNo: "", qty: "" });

/** Post a voucher: inward lines name the batch received, outward lines pick a batch the branch holds. One Idempotency-Key per voucher. */
function VoucherForm({ onDone }: { onDone: (id: string) => void }) {
  const options = useVoucherOptions();
  const post = usePostVoucher();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const only = options.data?.branches?.length === 1 ? options.data.branches[0]?.id : undefined;
  const form = useForm<StockVoucherForm, unknown, StockVoucherValues>({ resolver: zodResolver(stockVoucherFormFor(options.data?.maxLines)), values: { branchId: only ?? "", direction: "IN", reasonCode: "", partyName: "", reference: "", notes: "", lines: [blank("IN")] } });
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const batchSearch = useRef<HTMLInputElement>(null);
  const direction = form.watch("direction");
  const branchId = form.watch("branchId");
  const { errors, isSubmitting } = form.formState;
  const reasons = (direction === "IN" ? options.data?.inReasons : options.data?.outReasons) ?? [];
  const taken = new Set(form.watch("lines").map((l) => l.batchId ?? "").filter(Boolean));

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      const body = { branchId: v.branchId, direction: v.direction, reasonCode: v.reasonCode, partyName: v.partyName || undefined, reference: v.reference || undefined, notes: v.notes || undefined,
        lines: v.lines.map((l) => (v.direction === "IN" ? { itemId: l.itemId, batchNo: l.batchNo, expiry: l.expiry, mrp: l.mrp, unitCost: l.unitCost || undefined, qty: l.qty } : { batchId: l.batchId, qty: l.qty })) };
      const res = await post.mutateAsync({ body, key: key.get() });
      key.reset();
      toast.success(`Voucher ${res.docNo} posted.`);
      onDone(res.id ?? "");
    } catch (e) {
      setFormError(applyApiError(e, form.setError, API_FIELDS) ?? problemMessage(e, "Couldn’t post the voucher."));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="voucher-form">
      {formError && <Callout tone="critical" data-testid="voucher-error">{formError}</Callout>}
      <Controller control={form.control} name="direction" render={({ field }) => (
        <Segmented aria-label="Kind" value={field.value} onValueChange={(v) => { field.onChange(v); form.setValue("reasonCode", ""); form.setValue("lines", [blank(v as "IN" | "OUT")] as never); }} options={[{ value: "IN", label: "Stock inward" }, { value: "OUT", label: "Stock outward" }]} data-testid="voucher-direction" />
      )} />
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Branch" error={errors.branchId?.message} required>
          <Controller control={form.control} name="branchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={(v) => { field.onChange(v); if (direction === "OUT") form.setValue("lines", [blank("OUT")] as never); }} options={(options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose the branch" data-testid="voucher-branch" />} />
        </Field>
        <Field label="Reason" error={errors.reasonCode?.message} required>
          <Controller control={form.control} name="reasonCode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={reasons.map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))} placeholder="Choose the reason" data-testid="voucher-reason" />} />
        </Field>
        <Field label={direction === "IN" ? "Received from" : "Given to"} hint="Optional: the company or person." error={errors.partyName?.message}>
          <Input {...form.register("partyName")} data-testid="voucher-party" />
        </Field>
        <Field label="Reference" hint="Optional: their challan or note number." error={errors.reference?.message}>
          <Input {...form.register("reference")} />
        </Field>
      </div>
      <Field label="Notes" hint="Optional." error={errors.notes?.message}>
        <Textarea rows={2} maxLength={300} {...form.register("notes")} />
      </Field>
      <section className="flex flex-col gap-2" aria-label="Medicines">
        {typeof errors.lines?.message === "string" && <p role="alert" className="text-[12.5px] text-critical">{errors.lines.message}</p>}
        {direction === "OUT" && (
          <BatchPicker
            branchId={branchId || undefined}
            taken={taken}
            inputRef={batchSearch}
            onPick={(b) => {
              const row = { batchId: b.batchId ?? "", itemName: b.itemName ?? "", batchNo: b.batchNo ?? "", qty: "" };
              const current = form.getValues("lines");
              if (current.length === 1 && !current[0]?.batchId) lines.replace([row as never]);
              else lines.append(row as never);
            }}
          />
        )}
        <ul className="flex flex-col gap-3" data-testid="voucher-lines">
          {lines.fields.map((f, i) => (
            <li key={f.id} className="flex flex-col gap-2 rounded-card p-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="voucher-line">
              {direction === "IN" ? (
                <div className="grid gap-3 sm:grid-cols-2">
                  <Field label="Medicine" error={errors.lines?.[i]?.itemId?.message} required>
                    <Controller control={form.control} name={`lines.${i}.itemId`} render={({ field }) => (
                      <ItemPicker value={field.value ? { id: field.value, name: form.getValues(`lines.${i}.itemName`) ?? "" } : null} onChange={(p) => { field.onChange(p?.id ?? ""); form.setValue(`lines.${i}.itemName`, p?.name ?? ""); }} testId={`voucher-item-${i}`} />
                    )} />
                  </Field>
                  <Field label="Batch number" error={errors.lines?.[i]?.batchNo?.message} required><Input className="font-mono" {...form.register(`lines.${i}.batchNo`)} data-testid={`voucher-batch-${i}`} /></Field>
                  <Field label="Expiry" error={errors.lines?.[i]?.expiry?.message} required>
                    <Controller control={form.control} name={`lines.${i}.expiry`} render={({ field }) => <DatePicker ref={field.ref} value={field.value ?? ""} onChange={field.onChange} placeholder="Pick a date" />} />
                  </Field>
                  <Field label="MRP" error={errors.lines?.[i]?.mrp?.message} required><Input prefix="₹" inputMode="decimal" {...form.register(`lines.${i}.mrp`)} data-testid={`voucher-mrp-${i}`} /></Field>
                  <Field label="Cost per pack" hint="Empty or 0 for free goods." error={errors.lines?.[i]?.unitCost?.message}><Input prefix="₹" inputMode="decimal" {...form.register(`lines.${i}.unitCost`)} /></Field>
                  <Field label="Quantity (packs)" error={errors.lines?.[i]?.qty?.message} required><Input inputMode="decimal" className="text-right tabular-nums" {...form.register(`lines.${i}.qty`)} data-testid={`voucher-qty-${i}`} /></Field>
                </div>
              ) : (
                <div className="grid grid-cols-[minmax(0,1fr)_7rem] items-start gap-3">
                  <div className="min-w-0">
                    <p className="text-[13.5px] text-ink">{form.getValues(`lines.${i}.itemName`) || "Search a batch above"}</p>
                    <p className="font-mono text-[12px] text-ink-3">{form.getValues(`lines.${i}.batchNo`)}</p>
                    {errors.lines?.[i]?.batchId?.message && <p role="alert" className="text-[12.5px] text-critical">{errors.lines[i]?.batchId?.message}</p>}
                  </div>
                  <Field label="Quantity" error={errors.lines?.[i]?.qty?.message}><Input inputMode="decimal" className="text-right tabular-nums" {...form.register(`lines.${i}.qty`)} data-testid={`voucher-qty-${i}`} /></Field>
                </div>
              )}
              <div className="flex justify-end">
                <Button type="button" variant="ghost" size="sm" onClick={() => lines.remove(i)} disabled={lines.fields.length === 1 && direction === "IN"} aria-label="Remove this line"><Icon name="x" /> Remove</Button>
              </div>
            </li>
          ))}
        </ul>
        {direction === "IN" && <div><Button type="button" variant="outline" size="sm" onClick={() => lines.append(blank("IN") as never)} data-testid="voucher-add-line">Add a medicine</Button></div>}
      </section>
      <div className="flex justify-end">
        <Button type="submit" loading={isSubmitting} data-testid="voucher-post">Post the voucher</Button>
      </div>
    </form>
  );
}

/** One voucher with its batches; a posted one can be reversed with a reason. */
function VoucherDetail({ id, canManage }: { id: string; canManage: boolean }) {
  const q = useVoucher(id);
  const reverse = useReverseVoucher();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | undefined>();
  const v = q.data;
  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn’t open this voucher.")}</Callout>;
  if (!v) return <Skeleton className="h-48" />;
  const dir = DIRECTION[v.direction ?? ""];
  const doReverse = () => {
    const check = voucherReverseForm.safeParse({ reason });
    if (!check.success) return setReasonError(check.error.issues[0]?.message);
    reverse.mutate({ id, version: v.version ?? 0, reason: check.data.reason }, { onSuccess: () => { toast.success("Voucher reversed. The stock is back as it was."); setOpen(false); }, onError: (e) => setReasonError(problemMessage(e, "Couldn’t reverse the voucher.")) });
  };
  return (
    <div className="flex flex-col gap-4" data-testid="voucher-detail">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-mono text-[13px] text-ink">{v.docNo}</span>
        <Badge tint={dir?.tint ?? "slate"}>{dir?.label ?? v.direction}</Badge>
        <Badge tint={STATUS[v.status ?? ""]?.tint ?? "slate"}>{STATUS[v.status ?? ""]?.label ?? v.status}</Badge>
        <span className="text-[13px] text-ink-3">{`${v.branchName}, ${formatDate(v.docDate ?? "")}`}</span>
      </div>
      <dl className="grid grid-cols-2 gap-x-4 gap-y-1 text-[13px]">
        <dt className="text-ink-3">Reason</dt><dd className="text-ink">{v.reasonLabel}</dd>
        {v.partyName && (<><dt className="text-ink-3">{v.direction === "IN" ? "Received from" : "Given to"}</dt><dd className="text-ink">{v.partyName}</dd></>)}
        {v.reference && (<><dt className="text-ink-3">Reference</dt><dd className="text-ink">{v.reference}</dd></>)}
        {v.notes && (<><dt className="text-ink-3">Notes</dt><dd className="text-ink">{v.notes}</dd></>)}
        {v.reverseReason && (<><dt className="text-ink-3">Reversed because</dt><dd className="text-ink" data-testid="voucher-reverse-reason">{v.reverseReason}</dd></>)}
      </dl>
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="voucher-detail-lines">
        {(v.lines ?? []).map((l) => (
          <li key={l.lineNo} className="flex flex-wrap items-baseline gap-x-3 px-3 py-2 text-[13px]">
            <span className="min-w-0 flex-1 basis-40 text-ink">{l.itemName}</span>
            <span className="font-mono text-[12px] text-ink-3">{`${l.batchNo} · exp ${l.expiry ? formatDate(l.expiry) : "–"}`}</span>
            <span className="tabular-nums text-ink">{l.qty}</span>
          </li>
        ))}
      </ul>
      {canManage && v.status === "POSTED" && (
        <div className="flex justify-end">
          <Button variant="outline" onClick={() => { setReason(""); setReasonError(undefined); setOpen(true); }} data-testid="voucher-reverse">Reverse voucher</Button>
        </div>
      )}
      <ConfirmDialog
        open={open}
        onOpenChange={setOpen}
        title={`Reverse ${v.docNo}?`}
        description={<span className="flex flex-col gap-2"><span>The stock goes back as it was. An inward voucher can only be reversed while its stock is still there.</span><Field label="Reason" error={reasonError}><Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} data-testid="voucher-reason-text" /></Field></span>}
        confirmLabel="Reverse"
        pending={reverse.isPending}
        onConfirm={doReverse}
      />
    </div>
  );
}
