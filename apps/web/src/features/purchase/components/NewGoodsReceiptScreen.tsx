"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useMemo, useRef, useState } from "react";
import { Controller, useFieldArray, useForm, useWatch, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import type { GoodsReceiptDetail, GoodsReceiptOptions, PendingOrderLine } from "@marunthagam/api-client";
import { d } from "@marunthagam/billing-engine";
import { Button, Callout, Card, ConfirmDialog, DatePicker, Field, FormPage, Input, Select, Skeleton, Textarea } from "@marunthagam/ui";
import { goodsReceiptFormFor, GRN_DEFAULT_BATCH_NO_MAX, GRN_DEFAULT_CHALLAN_NO_MAX, GRN_DEFAULT_LINE_NOTES_MAX, GRN_DEFAULT_MAX_LINES, GRN_DEFAULT_NOTES_MAX, type GoodsReceiptForm, type GoodsReceiptValues } from "@marunthagam/validation";
import { setupNeedOf, type SetupNeed, SetupNotice } from "@/components/SetupFix";
import { useItemPick } from "@/features/catalog/queries";
import { packText, searchTerm } from "@/features/catalog/utils";
import { useSuppliers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCreateGoodsReceipt, useGoodsReceipt, useGrnOptions, useUpdateGoodsReceipt } from "../grnQueries";
import { GRN_HREF, GRN_STOCK_NOTE, canEditGrn, grnErrorMessage, qtyOrUndefined, showQty, sumQty, todayIso } from "../grnUtils";
import { PENDING_SUPPLIER_SIZE, usePendingOrderLines } from "../mergeQueries";
import { MERGE_HREF, orderIdsFrom, pendingByMedicine } from "../mergeUtils";
import { useTabReport } from "@/features/workTabs/scope";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { GrnLinesGrid } from "./GrnLinesGrid";
import { GrnPicker } from "./GrnPicker";

/** Error codes that belong to a field when the API did not say which (it normally sends `field`). */
const CODE_FIELD: Partial<Record<string, string>> = {
  PURCHASE_GRN_BRANCH_REQUIRED: "branchId",
  PURCHASE_GRN_BRANCH_INVALID: "branchId",
  PURCHASE_GRN_SUPPLIER_INACTIVE: "supplierId",
  PARTY_SUPPLIER_NOT_FOUND: "supplierId",
  PURCHASE_GRN_LINES_REQUIRED: "lines",
  PURCHASE_GRN_TOO_MANY_LINES: "lines",
  PURCHASE_GRN_CHALLAN_DATE_INVALID: "challanDate",
  PURCHASE_GRN_CHALLAN_NO_INVALID: "challanNo",
};

const plain = (v: string | undefined) => (v ? d(v).toString() : "");
/** A quantity of 0 is shown empty, as on a new note. */
const plainQty = (v: string | undefined) => (plain(v) === "0" ? "" : plain(v));
/** The form filled from a saved draft, to change it. */
const savedValues = (n: GoodsReceiptDetail): GoodsReceiptForm => ({
  supplierId: n.supplier?.id ?? "", branchId: n.branchId ?? "", challanNo: n.challanNo ?? "", challanDate: n.challanDate ?? "", notes: n.notes ?? "",
  lines: (n.lines ?? []).map((l) => ({ itemId: l.itemId ?? "", itemName: l.itemName ?? "This medicine", batchNo: l.batchNo ?? "", mfgDate: l.mfgDate ?? "", expiryDate: l.expiryDate ?? "", mrp: plain(l.mrp), receivedQty: plainQty(l.receivedQty), freeQty: plainQty(l.freeQty), shortQty: plainQty(l.shortQty), excessQty: plainQty(l.excessQty), damagedQty: plainQty(l.damagedQty), notes: l.notes ?? "" })),
});

const header = (last: string) => (
  <>
    Purchase /{" "}
    <Link href={GRN_HREF} className="hover:text-ink">
      Goods received
    </Link>{" "}
    / {last}
  </>
);

/**
 * New goods received note (/purchase/grn/new, PUR-03, DOC-02): pick the supplier, say which bill or challan came with the
 * goods, add each medicine with its batch, dates, printed MRP and quantities (received, free, short, excess, damaged),
 * see the running totals, and save. It moves no stock: the purchase invoice created from it does, when posted.
 * The number comes from the branch's Goods received note series. Needs purchase.grn.manage; the API checks everything
 * again. Ctrl+Enter saves, Esc leaves (asks first when something was entered). With `?orders=id,id` (from Merge purchase
 * orders, PUR-19) the supplier, branch and medicines come from those orders and the note is linked to them.
 */
export function NewGoodsReceiptScreen() {
  const permissions = usePermissions();
  const canManage = permissions.has("purchase.grn.manage");
  const options = useGrnOptions(canManage);
  const params = useSearchParams();
  const editId = params.get("edit");
  const saved = useGoodsReceipt(canManage ? editId : null);
  const orderIds = orderIdsFrom(params.get("orders"));
  const pending = usePendingOrderLines({ orderId: orderIds }, 0, PENDING_SUPPLIER_SIZE, canManage && orderIds.length > 0);
  const denied = !permissions.isPending && !permissions.isError && !canManage;

  if (denied) {
    return (
      <div className="flex flex-col gap-4" data-testid="grn-denied">
        <Callout tone="warning">You don&rsquo;t have permission to record goods received. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (options.isError) {
    return (
      <Callout
        tone="critical"
        action={
          <Button variant="outline" size="sm" onClick={() => void options.refetch()}>
            Try again
          </Button>
        }
      >
        {problemMessage(options.error, "Couldn't open the new goods received note form.")}
      </Callout>
    );
  }
  if (!options.data) return <Skeleton className="h-64" />;
  if (editId) {
    if (saved.isError) {
      return (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void saved.refetch()}>Try again</Button>}>
          {problemMessage(saved.error, "Couldn't open this goods received note.")}
        </Callout>
      );
    }
    if (!saved.data) return <Skeleton className="h-64" />;
    if (!canEditGrn(saved.data.status)) {
      return (
        <Callout tone="warning" action={<Link href={GRN_HREF} className="text-[13px] font-medium underline">Back to goods received</Link>}>
          <span data-testid="grn-edit-closed">{saved.data.docNo} is cancelled, so it can&rsquo;t be changed.</span>
        </Callout>
      );
    }
    return <NewGrnForm key={saved.data.id} options={options.data} editing={saved.data} />;
  }
  if (orderIds.length === 0) return <NewGrnForm options={options.data} />;
  if (pending.isError) return <Callout tone="critical">{problemMessage(pending.error, "Couldn't load the purchase orders.")}</Callout>;
  // Not the cached or previous answer: the pending quantities must be current before they fill the form.
  if (!pending.data || !pending.isFetchedAfterMount) return <Skeleton className="h-64" />;
  const from = pending.data.items ?? [];
  if (from.length === 0) {
    return (
      <Callout tone="warning" action={<Link href={MERGE_HREF} className="text-[13px] font-medium underline">Back to pending lines</Link>}>
        Nothing is pending on these orders any more.
      </Callout>
    );
  }
  return <NewGrnForm options={options.data} from={from} />;
}

function NewGrnForm({ options, from = [], editing }: { options: GoodsReceiptOptions; from?: PendingOrderLine[]; editing?: GoodsReceiptDetail }) {
  const router = useRouter();
  const permissions = usePermissions();
  const branches = options.branches ?? [];
  const maxLines = options.maxLines ?? GRN_DEFAULT_MAX_LINES;
  const notesMax = options.notesMaxLength ?? GRN_DEFAULT_NOTES_MAX;
  const lineNotesMax = options.lineNotesMaxLength ?? GRN_DEFAULT_LINE_NOTES_MAX;
  const challanMax = options.challanNoMaxLength ?? GRN_DEFAULT_CHALLAN_NO_MAX;
  const batchMax = options.batchNoMaxLength ?? GRN_DEFAULT_BATCH_NO_MAX;
  const schema = useMemo(
    () => goodsReceiptFormFor({ maxLines, notesMaxLength: notesMax, lineNotesMaxLength: lineNotesMax, challanNoMaxLength: challanMax, batchNoMaxLength: batchMax, branchRequired: branches.length > 1 }),
    [maxLines, notesMax, lineNotesMax, challanMax, batchMax, branches.length],
  );
  // What the chosen orders supply. Fixed when the form opens, so a later reload can't change what was typed.
  const [orders] = useState(() => ({
    ids: [...new Set(from.map((l) => l.orderId ?? ""))],
    numbers: [...new Set(from.map((l) => l.orderNo ?? ""))],
    supplier: from[0] ? { id: from[0].supplierId ?? "", name: from[0].supplierName ?? "", code: undefined as string | undefined } : null,
    branchId: from[0]?.branchId ?? "",
    lines: pendingByMedicine(from).map((m) => ({ itemId: m.itemId, itemName: m.itemName, batchNo: "", mfgDate: "", expiryDate: "", mrp: "", receivedQty: m.qty, freeQty: "", shortQty: "", excessQty: "", damagedQty: "", notes: "" })),
  }));
  const linked = editing ? Boolean(editing.orders?.length) : orders.ids.length > 0;
  const linkedNumbers = editing ? (editing.orders ?? []).map((o) => o.docNo) : orders.numbers;
  const form = useForm<GoodsReceiptForm, unknown, GoodsReceiptValues>({ resolver: zodResolver(schema), defaultValues: editing ? savedValues(editing) : { supplierId: orders.supplier?.id ?? "", branchId: orders.branchId, challanNo: "", challanDate: "", notes: "", lines: orders.lines } });
  const { fields, append, remove } = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting } = form.formState;
  const lines = useWatch({ control: form.control, name: "lines" });
  const notes = useWatch({ control: form.control, name: "notes" });

  const create = useCreateGoodsReceipt();
  const update = useUpdateGoodsReceipt();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [seriesError, setSeriesError] = useState<string | null>(null);
  const [setupNeed, setSetupNeed] = useState<SetupNeed>("numbering");
  const [leaving, setLeaving] = useState(false);

  // Supplier: search the active suppliers (the first page shows before anything is typed).
  const [supplier, setSupplier] = useState<{ id: string; name: string; code?: string } | null>(editing?.supplier?.id ? { id: editing.supplier.id, name: editing.supplier.name ?? "", code: editing.supplier.code } : orders.supplier);
  const [supplierText, setSupplierText] = useState("");
  const supplierQ = searchTerm(useDebouncedValue(supplierText));
  const supplierHits = useSuppliers({ q: supplierQ, active: true }, 0);

  // Medicines: search active medicines (2+ letters). The same medicine may be added again for another batch.
  const [medicineText, setMedicineText] = useState("");
  const medicineQ = searchTerm(useDebouncedValue(medicineText));
  const medicineHits = useItemPick(medicineQ);
  const [addError, setAddError] = useState<string | null>(null);
  const medicineInput = useRef<HTMLInputElement | null>(null);
  const focusBatch = (index: number) => requestAnimationFrame(() => document.querySelector<HTMLInputElement>(`[data-testid="grn-lines"] [data-cell="${index}:0"]`)?.focus());

  const addMedicine = (id: string) => {
    const item = medicineHits.data?.items?.find((i) => i.id === id);
    if (!item) return;
    const name = item.name ?? "This medicine";
    if (item.discontinued) return setAddError(`${name} is discontinued, so it can't be received.`);
    if (fields.length >= maxLines) return setAddError(`A goods received note can have at most ${maxLines} lines. Split it into two notes.`);
    append({ itemId: id, itemName: name, batchNo: "", mfgDate: "", expiryDate: "", mrp: "", receivedQty: "", freeQty: "", shortQty: "", excessQty: "", damagedQty: "", notes: "" }, { shouldFocus: false });
    setAddError(null);
    setMedicineText("");
    focusBatch(fields.length);
  };

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setSeriesError(null);
    try {
      const body = {
        supplierId: v.supplierId,
        branchId: linked && !editing ? orders.branchId : v.branchId || (branches.length === 1 ? branches[0]?.id : undefined),
        purchaseOrderIds: linked && !editing ? orders.ids : undefined,
        challanNo: v.challanNo.trim() || undefined,
        challanDate: v.challanDate || undefined,
        notes: v.notes.trim() || undefined,
        lines: v.lines.map((l) => ({
          itemId: l.itemId,
          batchNo: l.batchNo.trim(),
          mfgDate: l.mfgDate || undefined,
          expiryDate: l.expiryDate,
          mrp: l.mrp,
          receivedQty: qtyOrUndefined(l.receivedQty) ?? "0",
          freeQty: qtyOrUndefined(l.freeQty),
          shortQty: qtyOrUndefined(l.shortQty),
          excessQty: qtyOrUndefined(l.excessQty),
          damagedQty: qtyOrUndefined(l.damagedQty),
          notes: l.notes.trim() || undefined,
        })),
      };
      const note = editing ? await update.mutateAsync({ id: editing.id ?? "", version: editing.version ?? 0, body }) : await create.mutateAsync({ body, idempotencyKey: key.get() });
      key.reset();
      toast.success(`Goods received note ${note.docNo} ${editing ? "changed" : "recorded"}.`);
      router.push(GRN_HREF);
    } catch (e) {
      if (!isApiError(e)) return setFormError("Couldn't save the goods received note. Try again.");
      if (e.code === "COMMON_IDEMPOTENCY_MISMATCH") key.reset();
      const missing = setupNeedOf(e);
      if (missing) {
        setSetupNeed(missing);
        return setSeriesError(grnErrorMessage(e, "Numbering for goods received notes isn't set up."));
      }
      for (const fe of e.fieldErrors) form.setError(fe.field as Path<GoodsReceiptForm>, { type: "server", message: fe.message ?? "Check this field." });
      const field = typeof e.problem.field === "string" ? e.problem.field : CODE_FIELD[e.code];
      // The orders are not a field on this form: say it at the top.
      if (field === "purchaseOrderIds" || e.code === "PURCHASE_ORDER_NOT_FOUND") return setFormError(grnErrorMessage(e, "Check the purchase orders."));
      if (field) return form.setError(field as Path<GoodsReceiptForm>, { type: "server", message: grnErrorMessage(e, "Check this field.") });
      setFormError(e.fieldErrors.length > 0 ? "Some details need a fix. Check the highlighted fields." : grnErrorMessage(e, "Couldn't save the goods received note. Try again."));
    }
  });

  const dirty = editing ? form.formState.isDirty : linked || Boolean(supplier) || fields.length > 0 || Boolean(notes);
  useTabReport({ name: supplier?.name, dirty });
  const leave = () => (dirty ? setLeaving(true) : router.push(GRN_HREF));
  const today = todayIso();
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;
  const received = sumQty((lines ?? []).map((l) => l.receivedQty));
  const damaged = sumQty((lines ?? []).map((l) => l.damagedQty));

  // F2 item search, F10 save (KEYBOARD_SHORTCUTS.md, Transaction grids).
  useGridShortcuts({ item: () => medicineInput.current?.focus(), save: () => void onSubmit() });

  return (
    <>
      <FormPage
        eyebrow={header(editing?.docNo ?? "New")}
        title={editing ? `Edit ${editing.docNo}` : "New goods received note"}
        description="Record what a supplier delivered: the batch, expiry, MRP and quantities of each medicine."
        onSubmit={(e) => void onSubmit(e)}
        onCancel={leave}
        submitLabel={editing ? "Save changes" : "Save goods received note"}
        saving={isSubmitting}
        error={formError}
        data-testid="grn-form"
      >
        {seriesError && (
          <SetupNotice
            tone="critical"
            title={setupNeed === "numbering" ? "Numbering isn't set up" : "One thing is missing"} need={setupNeed} branchId={form.getValues("branchId")} onAdded={() => setSeriesError(null)} fixTestId="grn-series-link">
            <span data-testid="grn-series-error">{seriesError}</span>
          </SetupNotice>
        )}

        {linked && (
          <Callout tone="info">
            <span data-testid="grn-linked-orders">
              {editing
                ? `Received against ${linkedNumbers.join(", ")}. What counts against these orders is worked out again when you save.`
                : `Receiving against ${linkedNumbers.join(", ")}. Quantities start at what is pending: change them to what arrived, add a line for each extra batch, and remove what didn’t come.`}
            </span>
          </Callout>
        )}

        <Card className="flex flex-col gap-4" data-testid="grn-details">
          <h2 className="text-[13.5px] font-medium text-ink">Delivery details</h2>
          {supplier ? (
            <div className="flex flex-col gap-1.5" data-testid="grn-supplier">
              <span className="text-[12.5px] font-medium text-ink-2">Supplier</span>
              <div className="flex items-start justify-between gap-3 rounded-tile px-4 py-3 shadow-[inset_0_0_0_1px_var(--line)]">
                <div className="min-w-0">
                  <p className="break-words text-[13.5px] font-medium text-ink" data-testid="grn-supplier-name">
                    {supplier.name}
                  </p>
                  {supplier.code && <p className="mt-0.5 font-mono text-[12px] text-ink-3">{supplier.code}</p>}
                </div>
                {!linked && (
                  <Button type="button" variant="outline" size="sm" onClick={() => { setSupplier(null); form.setValue("supplierId", ""); setSupplierText(""); }} data-testid="grn-supplier-change">
                    Change
                  </Button>
                )}
              </div>
            </div>
          ) : (
            <GrnPicker
              label="Supplier"
              hint="Search by name, code, GSTIN or phone."
              placeholder="Search a supplier"
              testId="grn-supplier-picker"
              text={supplierText}
              onTextChange={setSupplierText}
              hits={supplierHits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: [s.gstin, s.phone].filter(Boolean).join(" · ") || undefined }))}
              searching={supplierHits.isFetching}
              active
              error={supplierHits.isError ? problemMessage(supplierHits.error, "Couldn't search the suppliers.") : null}
              emptyText="No active supplier matches." emptyAdd="supplier"
              onPick={(id) => {
                const s = supplierHits.data?.items?.find((x) => x.id === id);
                if (!s?.id) return;
                setSupplier({ id: s.id, name: s.name ?? "", code: s.code });
                form.setValue("supplierId", s.id, { shouldValidate: true });
              }}
              required
              fieldError={errors.supplierId?.message}
            />
          )}

          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {branches.length > 1 && !linked && !editing && (
              <Field label="Branch" error={errors.branchId?.message} required>
                <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={branches.map((b) => ({ value: b.id ?? "", label: [b.name, b.code].filter(Boolean).join(" · ") }))} placeholder="Choose a branch" />} />
              </Field>
            )}
            <Field label="Challan / bill no." error={errors.challanNo?.message} hint="The number on the supplier's challan or bill." optional>
              <Input {...form.register("challanNo")} autoComplete="off" maxLength={challanMax + 10} data-testid="grn-challan-no" />
            </Field>
            <Field label="Challan date" error={errors.challanDate?.message} hint="Not after today." optional>
              <Controller control={form.control} name="challanDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={today} placeholder="Pick a date" />} />
            </Field>
          </div>
          <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${notesMax}`} optional>
            <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="grn-notes" />
          </Field>
        </Card>

        <Card className="flex flex-col gap-4" data-testid="grn-medicines">
          <h2 className="text-[13.5px] font-medium text-ink">Medicines received</h2>
          <div className="flex flex-col gap-2">
            <GrnPicker
              label="Add a medicine"
              hint="Search by name, salt or code, then press Enter or pick one. Add it again for another batch."
              placeholder="Search a medicine"
              testId="grn-medicine-picker"
              text={medicineText}
              onTextChange={(t) => { setMedicineText(t); setAddError(null); }}
              hits={medicineQ ? medicineHits.data?.items?.map((i) => ({
                id: i.id ?? "",
                title: i.name ?? "",
                code: i.code,
                detail: [i.manufacturerName, [i.dosageForm, packText(i)].filter(Boolean).join(" · ")].filter(Boolean).join(" · ") || undefined,
                blocked: i.discontinued ? "Discontinued. It can't be received." : undefined,
              })) : undefined}
              searching={medicineHits.isFetching}
              active={Boolean(medicineQ)}
              error={medicineHits.isError ? problemMessage(medicineHits.error, "Couldn't search the medicines.") : null}
              emptyText="No active medicine matches. Try another name or code." emptyAdd="medicine"
              onPick={addMedicine}
              disabled={isSubmitting}
              inputRef={medicineInput}
            />
            {addError && (
              <p role="alert" className="text-[12.5px] text-critical" data-testid="grn-add-error">
                {addError}
              </p>
            )}
          </div>
          <GrnLinesGrid form={form} fields={fields} onRemove={remove} onNeedAnother={() => medicineInput.current?.focus()} disabled={isSubmitting} batchMax={batchMax} lineNotesMax={lineNotesMax} />
          {linesError && (
            <p role="alert" className="text-[12.5px] text-critical" data-testid="grn-lines-error">
              {linesError}
            </p>
          )}
          <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-1 border-t border-line pt-3">
            <span className="text-[12.5px] text-ink-3">
              {fields.length} of {maxLines} lines
            </span>
            <span className="flex flex-wrap items-center gap-x-6 gap-y-1 text-[14px] font-medium text-ink">
              <span>
                Received <span className="ml-2 font-mono tabular-nums" data-testid="grn-total-received">{showQty(received)}</span>
              </span>
              <span>
                Damaged <span className="ml-2 font-mono tabular-nums" data-testid="grn-total-damaged">{showQty(damaged)}</span>
              </span>
            </span>
          </div>
        </Card>
        <p className="text-[12.5px] text-ink-3" data-testid="grn-stock-note">
          {GRN_STOCK_NOTE} {editing ? "The number, the date and the branch stay as they are." : "A note can be changed until its check-in is completed."}
        </p>
      </FormPage>
      <ConfirmDialog
        open={leaving}
        onOpenChange={setLeaving}
        title="Leave without saving?"
        description={editing ? "Your changes are not saved. The note stays as it was." : "The goods received note you started is not saved. It will be lost."}
        confirmLabel="Leave"
        tone="destructive"
        onConfirm={() => router.push(GRN_HREF)}
      />
    </>
  );
}
