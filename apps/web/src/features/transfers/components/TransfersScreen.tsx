"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import type { StockTransferSummary } from "@marunthagam/api-client";
import { Badge, Button, Callout, ConfirmDialog, DataTable, EmptyState, Field, FilterBar, Icon, Input, Pagination, ReportPage, Select, Skeleton, Textarea, formatDate, type TableColumn, type Tint } from "@marunthagam/ui";
import { transferFormFor, transferReasonForm, type TransferForm, type TransferValues } from "@marunthagam/validation";
import { ItemPicker } from "@/features/catalog/components/ItemPicker";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { TRANSFER_PAGE_SIZE, useCancelTransfer, useCreateTransfer, useMakeTransferInvoice, useReceiveTransfer, useTransfer, useTransferOptions, useTransfers } from "../queries";

const ANY = "ANY";
const transferInvoiceHref = (id: string) => `/inventory/transfers/invoice/?id=${encodeURIComponent(id)}`;
const STATUS: Record<string, { label: string; tint: Tint }> = {
  IN_TRANSIT: { label: "In transit", tint: "amber" },
  RECEIVED: { label: "Received", tint: "green" },
  CANCELLED: { label: "Cancelled", tint: "slate" },
};
const meta = (s: string | undefined) => STATUS[s ?? ""] ?? { label: s ?? "", tint: "slate" as Tint };
const STATUS_OPTIONS = [{ value: ANY, label: "Any status" }, ...Object.entries(STATUS).map(([value, m]) => ({ value, label: m.label }))];

/**
 * Stock transfers (/inventory/transfers, INV-08): send stock from one branch to another (it leaves the sender at once, earliest
 * expiry first), follow it in transit, receive it at the other branch or cancel it from the sender while it is on the way. Each
 * transfer prints as a GST delivery challan. A transfer between two GSTINs is a supply: its tax invoice is made from here and
 * printed at /inventory/transfers/invoice. Needs inventory.transfer.view; sending, receiving and cancelling need .manage and work at the
 * branch concerned. The API checks every call.
 */
export function TransfersScreen() {
  const permissions = usePermissions();
  const options = useTransferOptions();
  const canView = permissions.has("inventory.transfer.view");
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const [status, setStatus] = useState(ANY);
  const [from, setFrom] = useState(ANY);
  const [to, setTo] = useState(ANY);
  const [page, setPage] = useState(0);
  const [opened, setOpened] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  useEffect(() => setPage(0), [status, from, to]);
  const list = useTransfers(status === ANY ? "" : status, from === ANY ? "" : from, to === ANY ? "" : to, page, canView);

  if (denied) {
    return (
      <ReportPage eyebrow="Inventory" title="Stock transfers">
        <Callout tone="warning">You don&rsquo;t have permission to see stock transfers. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  const branchChoices = [{ value: ANY, label: "Any branch" }, ...(options.data?.toBranches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const columns: TableColumn<StockTransferSummary>[] = [
    { key: "no", header: "Transfer", cell: (r) => <Button variant="link" size="sm" className="h-auto p-0 font-mono text-[13px]" onClick={() => setOpened(r.id ?? null)} data-testid="transfer-open">{r.docNo}</Button> },
    { key: "from", header: "From", cell: (r) => r.fromBranchName },
    { key: "to", header: "To", cell: (r) => r.toBranchName },
    { key: "date", header: "Date", cell: (r) => formatDate(r.docDate ?? "") },
    { key: "lines", header: "Medicines", numeric: true, cell: (r) => r.lines },
    { key: "status", header: "Status", cell: (r) => <Badge tint={meta(r.status).tint}>{meta(r.status).label}</Badge> },
  ];

  return (
    <ReportPage
      eyebrow="Inventory"
      title="Stock transfers"
      description="Stock sent from one branch to another: in transit until the receiving branch confirms it."
      actions={options.data?.canManage ? <Button onClick={() => setCreating(true)} data-testid="new-transfer">New transfer</Button> : undefined}
      filters={
        <FilterBar onClear={() => { setStatus(ANY); setFrom(ANY); setTo(ANY); }} canClear={status !== ANY || from !== ANY || to !== ANY} data-testid="transfer-filters">
          <Select value={status} onValueChange={setStatus} options={STATUS_OPTIONS} aria-label="Status" />
          <Select value={from} onValueChange={setFrom} options={branchChoices} aria-label="From branch" />
          <Select value={to} onValueChange={setTo} options={branchChoices} aria-label="To branch" />
        </FilterBar>
      }
    >
      {list.isError ? (
        <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the transfers.")}</Callout>
      ) : list.isPending ? (
        <Skeleton className="h-40" />
      ) : (list.data?.items ?? []).length === 0 ? (
        <EmptyState title={status !== ANY || from !== ANY || to !== ANY ? "No transfer matches." : "No transfers yet."} />
      ) : (
        <DataTable label="Stock transfers" emptyTitle="No transfers." rows={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} data-testid="transfer-list" />
      )}
      <Pagination page={page} size={TRANSFER_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="transfers" />
      <FormSheet open={creating} title="New stock transfer" onClose={() => setCreating(false)}>
        <TransferForm onDone={(id) => { setCreating(false); setOpened(id); }} />
      </FormSheet>
      <FormSheet open={opened !== null} title="Stock transfer" onClose={() => setOpened(null)}>
        {opened && <TransferDetail id={opened} />}
      </FormSheet>
    </ReportPage>
  );
}

/** Send stock: the branch it leaves, the branch it goes to, and each medicine with its quantity. The API takes it from unexpired batches, earliest expiry first. */
function TransferForm({ onDone }: { onDone: (id: string) => void }) {
  const options = useTransferOptions();
  const create = useCreateTransfer();
  const [formError, setFormError] = useState<string | null>(null);
  const only = options.data?.fromBranches?.length === 1 ? options.data.fromBranches[0]?.id : undefined;
  const form = useForm<TransferForm, unknown, TransferValues>({ resolver: zodResolver(transferFormFor(options.data?.maxLines)), values: { fromBranchId: only ?? "", toBranchId: "", notes: "", lines: [{ itemId: "", itemName: "", qty: "" }] } });
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting } = form.formState;
  const branchOptions = (list: { id?: string; name?: string }[] | undefined) => (list ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }));
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      const t = await create.mutateAsync({ fromBranchId: v.fromBranchId, toBranchId: v.toBranchId, notes: v.notes || undefined, lines: v.lines.map((l) => ({ itemId: l.itemId, qty: l.qty })) });
      toast.success(`Transfer ${t.docNo} sent. It is in transit until the other branch receives it.`);
      onDone(t.id ?? "");
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { INVENTORY_TRANSFER_BRANCHES_INVALID: "toBranchId", INVENTORY_TRANSFER_NOTES_INVALID: "notes" }) ?? problemMessage(e, "Couldn’t send the stock."));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="transfer-form">
      {formError && <Callout tone="critical" data-testid="transfer-error">{formError}</Callout>}
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Send from" error={errors.fromBranchId?.message} required>
          <Controller control={form.control} name="fromBranchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={branchOptions(options.data?.fromBranches)} placeholder="Choose the branch" data-testid="transfer-from" />} />
        </Field>
        <Field label="Send to" error={errors.toBranchId?.message} required>
          <Controller control={form.control} name="toBranchId" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={branchOptions(options.data?.toBranches)} placeholder="Choose the branch" data-testid="transfer-to" />} />
        </Field>
      </div>
      <Field label="Notes" hint="Optional." error={errors.notes?.message}>
        <Textarea rows={2} maxLength={300} {...form.register("notes")} />
      </Field>
      <section className="flex flex-col gap-2" aria-label="Medicines">
        {typeof errors.lines?.message === "string" && <p role="alert" className="text-[12.5px] text-critical">{errors.lines.message}</p>}
        <ul className="flex flex-col gap-2" data-testid="transfer-lines">
          {lines.fields.map((f, i) => (
            <li key={f.id} className="grid grid-cols-[minmax(0,1fr)_7rem_2.5rem] items-start gap-2">
              <Field label={i === 0 ? "Medicine" : undefined} error={errors.lines?.[i]?.itemId?.message}>
                <Controller control={form.control} name={`lines.${i}.itemId`} render={({ field }) => (
                  <ItemPicker value={field.value ? { id: field.value, name: form.getValues(`lines.${i}.itemName`) ?? "" } : null} onChange={(p) => { field.onChange(p?.id ?? ""); form.setValue(`lines.${i}.itemName`, p?.name ?? ""); }} testId={`transfer-item-${i}`} />
                )} />
              </Field>
              <Field label={i === 0 ? "Quantity" : undefined} error={errors.lines?.[i]?.qty?.message}>
                <Input inputMode="decimal" className="text-right tabular-nums" {...form.register(`lines.${i}.qty`)} data-testid={`transfer-qty-${i}`} />
              </Field>
              <Button type="button" variant="ghost" size="icon" className={i === 0 ? "mt-6" : ""} onClick={() => lines.remove(i)} disabled={lines.fields.length === 1} aria-label="Remove this medicine">
                <Icon name="x" />
              </Button>
            </li>
          ))}
        </ul>
        <div>
          <Button type="button" variant="outline" size="sm" onClick={() => lines.append({ itemId: "", itemName: "", qty: "" })}>Add a medicine</Button>
        </div>
      </section>
      <div className="flex justify-end">
        <Button type="submit" loading={isSubmitting} data-testid="transfer-send">Send the stock</Button>
      </div>
    </form>
  );
}

/** Between two GSTINs: the tax invoice that must travel with the goods, or the button that makes it. */
function TaxInvoiceNote({ id, docNo, canMake, cancelled }: { id: string; docNo?: string; canMake: boolean; cancelled: boolean }) {
  const router = useRouter();
  const make = useMakeTransferInvoice();
  const href = transferInvoiceHref(id);
  if (docNo)
    return (
      <Callout tone="success" title={`Tax invoice ${docNo}`} data-testid="transfer-supply" action={<Button size="sm" variant="outline" onClick={() => router.push(href)} data-testid="transfer-invoice-open">Open and print</Button>}>
        The two branches have different GSTINs, so the goods travel with this tax invoice.
      </Callout>
    );
  if (cancelled) return null;
  return (
    <Callout
      tone="warning"
      title="Needs a tax invoice"
      data-testid="transfer-supply"
      action={canMake ? <Button size="sm" loading={make.isPending} onClick={() => make.mutate(id, { onSuccess: (v) => { toast.success(`Tax invoice ${v.docNo} made.`); router.push(href); } })} data-testid="transfer-invoice-make">Make tax invoice</Button> : undefined}
    >
      The two branches have different GSTINs, so this is a supply. The tax invoice should travel with the goods.
      {make.isError && <span className="mt-1 block text-critical" data-testid="transfer-invoice-error">{problemMessage(make.error, "Couldn’t make the tax invoice.")}</span>}
    </Callout>
  );
}

/** One transfer as its delivery challan: consignor, consignee, every batch with its HSN, quantity and value, and what to do next. Print uses the browser's print of the drawer. */
function TransferDetail({ id }: { id: string }) {
  const permissions = usePermissions();
  const options = useTransferOptions();
  const q = useTransfer(id);
  const receive = useReceiveTransfer();
  const cancel = useCancelTransfer();
  const [cancelling, setCancelling] = useState(false);
  const [reason, setReason] = useState("");
  const [reasonError, setReasonError] = useState<string | undefined>();
  const [error, setError] = useState<string | null>(null);
  const t = q.data;
  if (q.isError) return <Callout tone="critical">{problemMessage(q.error, "Couldn’t open this transfer.")}</Callout>;
  if (!t) return <Skeleton className="h-48" />;
  const m = meta(t.status);
  const canManage = permissions.has("inventory.transfer.manage");
  const mine = (b: string | undefined) => (options.data?.fromBranches ?? []).some((x) => x.id === b);
  const canReceive = canManage && t.status === "IN_TRANSIT" && mine(t.toBranchId);
  const canCancel = canManage && t.status === "IN_TRANSIT" && mine(t.fromBranchId);
  const version = t.version ?? 0;
  const doCancel = () => {
    const check = transferReasonForm.safeParse({ reason });
    if (!check.success) return setReasonError(check.error.issues[0]?.message);
    cancel.mutate({ id, version, reason: check.data.reason }, { onSuccess: () => { toast.success("Transfer cancelled. The stock is back."); setCancelling(false); }, onError: (e) => setReasonError(problemMessage(e, "Couldn’t cancel the transfer.")) });
  };

  return (
    <div className="flex flex-col gap-4" data-testid="transfer-detail">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-mono text-[13px] text-ink">{t.docNo}</span>
        <Badge tint={m.tint}>{m.label}</Badge>
        <span className="text-[13px] text-ink-3">{formatDate(t.docDate ?? "")}</span>
        <span className="ml-auto flex flex-wrap gap-2 print:hidden">
          <Button size="sm" variant="outline" onClick={() => window.print()} data-testid="transfer-print">Print challan</Button>
          {canReceive && <Button size="sm" onClick={() => { setError(null); receive.mutate({ id, version }, { onSuccess: () => toast.success("Received. The stock is now at this branch."), onError: (e) => setError(problemMessage(e, "Couldn’t receive the transfer.")) }); }} loading={receive.isPending} data-testid="transfer-receive">Receive</Button>}
          {canCancel && <Button size="sm" variant="outline" onClick={() => { setReason(""); setReasonError(undefined); setCancelling(true); }} data-testid="transfer-cancel">Cancel transfer</Button>}
        </span>
      </div>
      {error && <Callout tone="critical">{error}</Callout>}
      {t.taxInvoiceNeeded && (
        <TaxInvoiceNote id={id} docNo={t.taxInvoiceNo} canMake={canManage && t.status !== "CANCELLED" && mine(t.fromBranchId)} cancelled={t.status === "CANCELLED"} />
      )}
      <h3 className="text-[13.5px] font-semibold text-ink">Delivery challan</h3>
      <dl className="grid gap-x-4 gap-y-3 text-[13px] sm:grid-cols-2">
        {([["Consignor", t.from], ["Consignee", t.to]] as const).map(([label, s]) => (
          <div key={label} className="flex flex-col gap-0.5" data-testid={`challan-${label.toLowerCase()}`}>
            <dt className="text-ink-3">{label}</dt>
            <dd className="text-ink">{s?.legalName} ({s?.branchName})</dd>
            <dd className="text-ink-2">{s?.address}</dd>
            <dd className="font-mono text-[12.5px] text-ink-2">{s?.gstin ? `GSTIN ${s.gstin}` : "No GSTIN"}</dd>
          </div>
        ))}
      </dl>
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="challan-lines">
        {(t.lines ?? []).map((l) => (
          <li key={l.lineNo} className="flex flex-wrap items-baseline gap-x-3 gap-y-0.5 px-3 py-2 text-[13px]" data-testid="challan-line">
            <span className="min-w-0 flex-1 basis-40 text-ink">{l.itemName}</span>
            <span className="font-mono text-[12px] text-ink-3">{l.hsn ? `HSN ${l.hsn}` : "No HSN"}</span>
            <span className="font-mono text-[12px] text-ink-3">{`${l.batchNo} · exp ${l.expiry ? formatDate(l.expiry) : "–"}`}</span>
            <span className="tabular-nums text-ink">{l.qty}</span>
            <span className="tabular-nums text-ink-2">{`₹${l.value}`}</span>
          </li>
        ))}
      </ul>
      <p className="text-right text-[13px] text-ink" data-testid="challan-total">{`Value of goods ₹${t.totalValue}`}</p>
      <p className="text-[12px] text-ink-3">{t.taxInvoiceNeeded ? "The tax is on the tax invoice, not on this challan." : "Moved between branches, not sold: no tax is charged on this challan."} The value is the batch&rsquo;s purchase rate.</p>
      {t.notes && <p className="text-[13px] text-ink-2">{t.notes}</p>}
      {t.cancelReason && <Callout tone="warning">{`Cancelled: ${t.cancelReason}`}</Callout>}
      <ConfirmDialog
        open={cancelling}
        onOpenChange={setCancelling}
        title={`Cancel ${t.docNo}?`}
        description={<span className="flex flex-col gap-2"><span>The stock goes back to {t.fromBranchName}, each batch to its own.</span><Field label="Reason" error={reasonError}><Textarea rows={2} value={reason} onChange={(e) => setReason(e.target.value)} data-testid="transfer-reason" /></Field></span>}
        confirmLabel="Cancel transfer"
        pending={cancel.isPending}
        onConfirm={doCancel}
      />
    </div>
  );
}
