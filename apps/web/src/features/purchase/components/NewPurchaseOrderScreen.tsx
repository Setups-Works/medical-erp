"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useMemo, useRef, useState } from "react";
import { Controller, useFieldArray, useForm, useWatch, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError } from "@meno/api-client";
import type { PurchaseOrderOptions } from "@meno/api-client";
import { Button, Callout, Card, ConfirmDialog, DatePicker, Field, FormPage, Select, Skeleton, Textarea, formatMoney } from "@meno/ui";
import { purchaseOrderFormFor, type PurchaseOrderForm, type PurchaseOrderValues } from "@meno/validation";
import { useItemPick } from "@/features/catalog/queries";
import { searchTerm, packText } from "@/features/catalog/utils";
import { useSuppliers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCreateOrder, useOrderOptions, useRateLookup } from "../queries";
import { NUMBER_SERIES_HREF, ORDERS_HREF, isNumberSeriesMissing, orderErrorMessage, orderSubtotal, trimDecimal } from "../utils";
import { OrderLinesGrid } from "./OrderLinesGrid";
import { SearchPicker } from "./SearchPicker";

const CODE_FIELD: Partial<Record<string, string>> = {
  PURCHASE_ORDER_EXPECTED_DATE_INVALID: "expectedDate",
  PURCHASE_ORDER_BRANCH_REQUIRED: "branchId",
  PURCHASE_ORDER_BRANCH_INVALID: "branchId",
  PURCHASE_ORDER_SUPPLIER_INACTIVE: "supplierId",
  PARTY_SUPPLIER_NOT_FOUND: "supplierId",
  PURCHASE_ORDER_LINES_REQUIRED: "lines",
  PURCHASE_ORDER_TOO_MANY_LINES: "lines",
};

const header = (
  <>
    Purchase /{" "}
    <Link href={ORDERS_HREF} className="hover:text-ink">
      Purchase orders
    </Link>{" "}
    / New
  </>
);

/**
 * Add purchase order (/purchase/orders/new, PUR-01): pick the supplier, add medicines with quantity and the expected rate
 * (filled from the supplier's agreed rate when there is one), see the subtotal, and save a draft. The order number comes
 * from the branch's Purchase order series. Needs purchase.order.manage; the API checks everything again. Ctrl+Enter
 * saves, Esc leaves (asks first when something was entered). Sending it to the supplier, editing a draft and receiving
 * are not built yet.
 */
export function NewPurchaseOrderScreen() {
  const permissions = usePermissions();
  const canManage = permissions.has("purchase.order.manage");
  const options = useOrderOptions(canManage);
  const denied = !permissions.isPending && !permissions.isError && !canManage;

  if (denied) {
    return (
      <div className="flex flex-col gap-4" data-testid="po-denied">
        <Callout tone="warning">You don&rsquo;t have permission to create purchase orders. Ask the business owner if you need it.</Callout>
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
        {problemMessage(options.error, "Couldn't open the new order form.")}
      </Callout>
    );
  }
  if (!options.data) return <Skeleton className="h-64" />;
  return <NewOrderForm options={options.data} />;
}

function NewOrderForm({ options }: { options: PurchaseOrderOptions }) {
  const router = useRouter();
  const permissions = usePermissions();
  const branches = options.branches ?? [];
  const maxLines = options.maxLines ?? 200;
  const notesMax = options.notesMaxLength ?? 500;
  const schema = useMemo(() => purchaseOrderFormFor({ maxLines, notesMaxLength: notesMax, branchRequired: branches.length > 1 }), [maxLines, notesMax, branches.length]);
  const form = useForm<PurchaseOrderForm, unknown, PurchaseOrderValues>({ resolver: zodResolver(schema), defaultValues: { supplierId: "", branchId: "", expectedDate: "", notes: "", lines: [] } });
  const { fields, append, remove } = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting } = form.formState;
  const lines = useWatch({ control: form.control, name: "lines" });
  const notes = useWatch({ control: form.control, name: "notes" });

  const create = useCreateOrder();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [seriesError, setSeriesError] = useState<string | null>(null);
  const [leaving, setLeaving] = useState(false);

  // Supplier: search the active suppliers (the first page shows before anything is typed).
  const [supplier, setSupplier] = useState<{ id: string; name: string; code?: string } | null>(null);
  const [supplierText, setSupplierText] = useState("");
  const supplierQ = searchTerm(useDebouncedValue(supplierText));
  const supplierHits = useSuppliers({ q: supplierQ, active: true }, 0);
  const rates = useRateLookup(supplier?.id ?? "");
  const agreed = useMemo(() => new Map((rates.data?.items ?? []).filter((r) => r.itemId && r.agreedRate).map((r) => [r.itemId as string, r.agreedRate as string])), [rates.data]);

  // Medicines: search active medicines (2+ letters) and add one line each.
  const [medicineText, setMedicineText] = useState("");
  const medicineQ = searchTerm(useDebouncedValue(medicineText));
  const medicineHits = useItemPick(medicineQ);
  const [addError, setAddError] = useState<string | null>(null);
  const medicineInput = useRef<HTMLInputElement | null>(null);
  const onOrder = new Set((lines ?? []).map((l) => l.itemId));
  const focusQty = (index: number) => requestAnimationFrame(() => document.querySelector<HTMLInputElement>(`[data-testid="po-lines"] [data-cell="${index}:0"]`)?.focus());

  const addMedicine = (id: string) => {
    const item = medicineHits.data?.items?.find((i) => i.id === id);
    if (!item) return;
    const name = item.name ?? "This medicine";
    const existing = (form.getValues("lines") ?? []).findIndex((l) => l.itemId === id);
    if (existing >= 0) {
      setAddError(`${name} is already on the order. Change its quantity instead.`);
      focusQty(existing);
      return;
    }
    if (item.discontinued) return setAddError(`${name} is discontinued, so it can't be ordered.`);
    if (fields.length >= maxLines) return setAddError(`An order can have at most ${maxLines} medicines. Split it into two orders.`);
    const rate = agreed.get(id);
    append({ itemId: id, itemName: name, qty: "", rate: rate ? trimDecimal(rate) : "" }, { shouldFocus: false });
    setAddError(null);
    setMedicineText("");
    focusQty(fields.length);
  };

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setSeriesError(null);
    try {
      const order = await create.mutateAsync({
        body: {
          supplierId: v.supplierId,
          branchId: v.branchId || (branches.length === 1 ? branches[0]?.id : undefined),
          expectedDate: v.expectedDate || undefined,
          notes: v.notes.trim() || undefined,
          lines: v.lines.map((l) => ({ itemId: l.itemId, qty: l.qty, rate: l.rate })),
        },
        idempotencyKey: key.get(),
      });
      key.reset();
      toast.success(`Purchase order ${order.docNo} created as a draft.`);
      router.push(ORDERS_HREF);
    } catch (e) {
      if (!isApiError(e)) return setFormError("Couldn't create the order. Try again.");
      if (e.code === "COMMON_IDEMPOTENCY_MISMATCH") key.reset();
      if (isNumberSeriesMissing(e)) return setSeriesError(orderErrorMessage(e, "Numbering for purchase orders isn't set up."));
      for (const fe of e.fieldErrors) form.setError(fe.field as Path<PurchaseOrderForm>, { type: "server", message: fe.message ?? "Check this field." });
      const field = typeof e.problem.field === "string" ? e.problem.field : CODE_FIELD[e.code];
      if (field) return form.setError(field as Path<PurchaseOrderForm>, { type: "server", message: orderErrorMessage(e, "Check this field.") });
      setFormError(e.fieldErrors.length > 0 ? "Some details need a fix. Check the highlighted fields." : orderErrorMessage(e, "Couldn't create the order. Try again."));
    }
  });

  const dirty = Boolean(supplier) || fields.length > 0 || Boolean(notes);
  const leave = () => (dirty ? setLeaving(true) : router.push(ORDERS_HREF));
  const today = new Date();
  const todayIso = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}-${String(today.getDate()).padStart(2, "0")}`;
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;
  const subtotal = orderSubtotal((lines ?? []).map((l) => ({ qty: l.qty ?? "", rate: l.rate ?? "" })));

  return (
    <>
      <FormPage
        eyebrow={header}
        title="New purchase order"
        description="Order medicines from a supplier. It is saved as a draft; you issue it from the list when it is ready."
        onSubmit={(e) => void onSubmit(e)}
        onCancel={leave}
        submitLabel="Create order"
        saving={isSubmitting}
        error={formError}
        data-testid="po-form"
      >
        {seriesError && (
          <Callout
            tone="critical"
            title="Order numbering isn't set up"
            action={
              permissions.has("tenancy.numbering.manage") ? (
                <Link href={NUMBER_SERIES_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="po-series-link">
                  Open Number series
                </Link>
              ) : undefined
            }
          >
            <span data-testid="po-series-error">{seriesError}</span>
          </Callout>
        )}

        <Card className="flex flex-col gap-4" data-testid="po-details">
          <h2 className="text-[13.5px] font-medium text-ink">Order details</h2>
          {supplier ? (
            <div className="flex flex-col gap-1.5" data-testid="po-supplier">
              <span className="text-[12.5px] font-medium text-ink-2">Supplier</span>
              <div className="flex items-start justify-between gap-3 rounded-tile px-4 py-3 shadow-[inset_0_0_0_1px_var(--line)]">
                <div className="min-w-0">
                  <p className="break-words text-[13.5px] font-medium text-ink" data-testid="po-supplier-name">
                    {supplier.name}
                  </p>
                  {supplier.code && <p className="mt-0.5 font-mono text-[12px] text-ink-3">{supplier.code}</p>}
                </div>
                <Button type="button" variant="outline" size="sm" onClick={() => { setSupplier(null); form.setValue("supplierId", ""); setSupplierText(""); }} data-testid="po-supplier-change">
                  Change
                </Button>
              </div>
              {rates.isSuccess && agreed.size > 0 && <p className="text-[12.5px] text-ink-3">Rates are filled from this supplier&rsquo;s agreed rates where there is one.</p>}
            </div>
          ) : (
            <SearchPicker
              label="Supplier"
              hint="Search by name, code, GSTIN or phone."
              placeholder="Search a supplier"
              testId="po-supplier-picker"
              text={supplierText}
              onTextChange={setSupplierText}
              hits={supplierHits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code, detail: [s.gstin, s.phone].filter(Boolean).join(" · ") || undefined }))}
              searching={supplierHits.isFetching}
              active
              error={supplierHits.isError ? problemMessage(supplierHits.error, "Couldn't search the suppliers.") : null}
              emptyText="No active supplier matches."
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

          <div className="grid gap-4 sm:grid-cols-2">
            {branches.length > 1 && (
              <Field label="Branch" error={errors.branchId?.message} required>
                <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={branches.map((b) => ({ value: b.id ?? "", label: [b.name, b.code].filter(Boolean).join(" · ") }))} placeholder="Choose a branch" />} />
              </Field>
            )}
            <Field label="Expected by" error={errors.expectedDate?.message} hint="Optional. Not before today." optional>
              <Controller control={form.control} name="expectedDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={todayIso} placeholder="Pick a date" />} />
            </Field>
          </div>
          <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${notesMax}`} optional>
            <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="po-notes" />
          </Field>
        </Card>

        <Card className="flex flex-col gap-4" data-testid="po-medicines">
          <h2 className="text-[13.5px] font-medium text-ink">Medicines</h2>
          <div className="flex flex-col gap-2">
            <SearchPicker
              label="Add a medicine"
              hint="Search by name, salt or code, then press Enter or pick one."
              placeholder="Search a medicine"
              testId="po-medicine-picker"
              text={medicineText}
              onTextChange={(t) => { setMedicineText(t); setAddError(null); }}
              hits={medicineQ ? medicineHits.data?.items?.map((i) => ({
                id: i.id ?? "",
                title: i.name ?? "",
                code: i.code,
                detail: [i.manufacturerName, [i.dosageForm, packText(i)].filter(Boolean).join(" · ")].filter(Boolean).join(" · ") || undefined,
                blocked: i.discontinued ? "Discontinued. It can't be ordered." : onOrder.has(i.id ?? "") ? "Already on the order." : undefined,
              })) : undefined}
              searching={medicineHits.isFetching}
              active={Boolean(medicineQ)}
              error={medicineHits.isError ? problemMessage(medicineHits.error, "Couldn't search the medicines.") : null}
              emptyText="No active medicine matches. Try another name or code."
              onPick={addMedicine}
              disabled={isSubmitting}
              inputRef={medicineInput}
            />
            {addError && (
              <p role="alert" className="text-[12.5px] text-critical" data-testid="po-add-error">
                {addError}
              </p>
            )}
          </div>
          <OrderLinesGrid form={form} fields={fields} onRemove={remove} onNeedAnother={() => medicineInput.current?.focus()} disabled={isSubmitting} />
          {linesError && (
            <p role="alert" className="text-[12.5px] text-critical" data-testid="po-lines-error">
              {linesError}
            </p>
          )}
          <div className="flex items-center justify-between gap-3 border-t border-line pt-3">
            <span className="text-[12.5px] text-ink-3">
              {fields.length} of {maxLines} medicines · rates are before GST
            </span>
            <span className="text-[14px] font-medium text-ink">
              Subtotal <span className="ml-2 font-mono tabular-nums" data-testid="po-subtotal">{formatMoney(subtotal)}</span>
            </span>
          </div>
        </Card>
        <p className="text-[12.5px] text-ink-3">Not built yet: sending the order by email or WhatsApp, editing a draft, and receiving goods against it.</p>
      </FormPage>
      <ConfirmDialog
        open={leaving}
        onOpenChange={setLeaving}
        title="Leave without saving?"
        description="The order you started is not saved. It will be lost."
        confirmLabel="Leave"
        tone="destructive"
        onConfirm={() => router.push(ORDERS_HREF)}
      />
    </>
  );
}
