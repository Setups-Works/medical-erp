"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useMemo, useRef, useState } from "react";
import { Controller, useController, useFieldArray, useForm, useWatch, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import type { SalesOrderDetail, SalesOrderOptions } from "@marunthagam/api-client";
import { Button, Callout, Card, ConfirmDialog, DatePicker, Field, Input, Select, Skeleton, Textarea, formatMoney } from "@marunthagam/ui";
import { salesOrderFormFor, type SalesOrderForm, type SalesOrderValues } from "@marunthagam/validation";
import { DocumentForm, countProblems } from "@/components/DocumentForm";
import { DocumentLines } from "@/components/DocumentLines";
import { DocumentTotals } from "@/components/DocumentTotals";
import { LinesTable } from "@/components/LinesTable";
import { PickedParty } from "@/components/PickedParty";
import { useItemPick } from "@/features/catalog/queries";
import { packText, searchTerm } from "@/features/catalog/utils";
import { useCustomers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { CreditStandingNote } from "@/features/credit/components/CreditStandingNote";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { fetchCustomerRate, useCreateSalesOrder, useCustomerTerms, useSalesOrder, useSalesOrderOptions, useUpdateSalesOrder } from "../queries";
import { NUMBER_SERIES_HREF, SALES_ORDERS_HREF, canEdit, isNumberSeriesMissing, isStale, salesLineAmount, salesOrderErrorMessage, salesOrderSubtotal, trimDecimal } from "../utils";

const CODE_FIELD: Partial<Record<string, string>> = {
  SALES_ORDER_EXPECTED_DATE_INVALID: "expectedDate",
  SALES_ORDER_BRANCH_REQUIRED: "branchId",
  SALES_ORDER_BRANCH_INVALID: "branchId",
  SALES_ORDER_SOURCE_INVALID: "source",
  SALES_ORDER_CUSTOMER_INACTIVE: "customerId",
  PARTY_CUSTOMER_NOT_FOUND: "customerId",
  SALES_ORDER_LINES_REQUIRED: "lines",
  SALES_ORDER_TOO_MANY_LINES: "lines",
};

const header = (last: string) => (
  <>
    Sales /{" "}
    <Link href={SALES_ORDERS_HREF} className="hover:text-ink">
      Sales orders
    </Link>{" "}
    / {last}
  </>
);

/**
 * Add sales order (/sales/orders/new, WHS-01): pick the customer (their credit position and discount cap show at once),
 * say how the order came in, add medicines with quantity, free quantity, rate and discount, see the subtotal, and save a
 * draft. The order number comes from the branch's Sales order series. Needs sales.order.manage; the API checks everything
 * again. Esc leaves (asks first when something was entered).
 *
 * With an `orderId` (/sales/orders/edit?id=) the same form changes a draft: its number, branch and date stay, and saving
 * sends the version the person opened (If-Match).
 */
export function NewSalesOrderScreen({ orderId }: { orderId?: string }) {
  const permissions = usePermissions();
  const canManage = permissions.has("sales.order.manage");
  const options = useSalesOrderOptions(canManage);
  const order = useSalesOrder(orderId !== undefined && canManage ? orderId : null);
  const denied = !permissions.isPending && !permissions.isError && !canManage;

  if (denied) {
    return (
      <div className="flex flex-col gap-4" data-testid="so-denied">
        <Callout tone="warning">You don&rsquo;t have permission to {orderId === undefined ? "create" : "change"} sales orders. Ask the business owner if you need it.</Callout>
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
  if (orderId === "" || (order.isError && isApiError(order.error) && order.error.status === 404)) {
    return (
      <Callout tone="critical" data-testid="so-edit-missing">
        This order doesn&rsquo;t exist. Open it again from the list.
      </Callout>
    );
  }
  if (order.isError) {
    return (
      <Callout
        tone="critical"
        action={
          <Button variant="outline" size="sm" onClick={() => void order.refetch()}>
            Try again
          </Button>
        }
      >
        {problemMessage(order.error, "Couldn't open this order.")}
      </Callout>
    );
  }
  if (!options.data || (orderId !== undefined && !order.data)) return <Skeleton className="h-64" />;
  if (order.data && !canEdit(order.data, options.data.sources)) {
    return (
      <Callout tone="warning" data-testid="so-edit-closed">
        {order.data.status === "DRAFT" ? "The retailer sent this order, so it can’t be changed here. Confirm it, or cancel it with a reason." : "Only a draft order can be changed."}{" "}
        <Link href={SALES_ORDERS_HREF} className="underline underline-offset-2">
          Back to sales orders
        </Link>
      </Callout>
    );
  }
  // Keyed by id, not version: a background refetch must not throw away what the person has typed.
  return <OrderForm key={orderId ?? "new"} options={options.data} opened={order.data} />;
}

function OrderForm({ options, opened }: { options: SalesOrderOptions; opened?: SalesOrderDetail }) {
  // The order as it was when the form opened: its version goes back in If-Match, so a change made meanwhile is noticed.
  const [order] = useState(opened);
  const router = useRouter();
  const permissions = usePermissions();
  const branches = options.branches ?? [];
  const sources = options.sources ?? [];
  const maxLines = options.maxLines ?? 200;
  const notesMax = options.notesMaxLength ?? 500;

  const [customer, setCustomer] = useState<{ id: string; name: string; code?: string } | null>(order?.customer ? { id: order.customer.id ?? "", name: order.customer.name ?? "", code: order.customer.code } : null);
  const terms = useCustomerTerms(customer?.id ?? "");
  const maxDiscountPct = terms.data?.maxDiscountPct;
  const schema = useMemo(() => salesOrderFormFor({ maxLines, notesMaxLength: notesMax, branchRequired: branches.length > 1 && !order, maxDiscountPct: maxDiscountPct ?? undefined, today: order?.docDate }), [maxLines, notesMax, branches.length, maxDiscountPct, order]);
  const form = useForm<SalesOrderForm, unknown, SalesOrderValues>({ resolver: zodResolver(schema), defaultValues: {
      customerId: order?.customer?.id ?? "",
      branchId: "",
      source: order?.source ?? "",
      expectedDate: order?.expectedDate ?? "",
      notes: order?.notes ?? "",
      lines: (order?.lines ?? []).map((l) => ({
        itemId: l.itemId ?? "",
        itemName: l.itemName ?? "",
        qty: trimDecimal(l.qty ?? ""),
        freeQty: Number(l.freeQty) ? trimDecimal(l.freeQty ?? "") : "",
        rate: trimDecimal(l.rate ?? ""),
        discountPct: Number(l.discountPct) ? trimDecimal(l.discountPct ?? "") : "",
      })),
    },
  });
  const { fields, append, remove } = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting, isDirty } = form.formState;
  const lines = useWatch({ control: form.control, name: "lines" });
  const notes = useWatch({ control: form.control, name: "notes" });

  const create = useCreateSalesOrder();
  const update = useUpdateSalesOrder();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [seriesError, setSeriesError] = useState<string | null>(null);
  const [leaving, setLeaving] = useState(false);

  // Customer: search the active customers and retailers (the first page shows before anything is typed).
  const [customerText, setCustomerText] = useState("");
  const customerQ = searchTerm(useDebouncedValue(customerText));
  const customerHits = useCustomers({ q: customerQ, active: true }, 0);

  // Medicines: search active medicines (2+ letters) and add one line each.
  const [medicineText, setMedicineText] = useState("");
  const medicineQ = searchTerm(useDebouncedValue(medicineText));
  const medicineHits = useItemPick(medicineQ);
  const [addError, setAddError] = useState<string | null>(null);
  const onOrder = new Set((lines ?? []).map((l) => l.itemId));

  const customerInput = useRef<HTMLInputElement | null>(null);
  const medicineInput = useRef<HTMLInputElement | null>(null);
  // The customer comes first, as the supplier does on a purchase bill.
  useEffect(() => (order ? medicineInput : customerInput).current?.focus(), [order]);
  // The search box stands in for customerId, so a missing customer gets the focus when the form is checked.
  const { ref: customerRef } = useController({ control: form.control, name: "customerId" }).field;
  useEffect(() => customerRef({ focus: () => customerInput.current?.focus(), select: () => customerInput.current?.select(), setCustomValidity: () => undefined, reportValidity: () => undefined }), [customerRef]);
  const changeCustomer = () => {
    setCustomer(null);
    form.setValue("customerId", "", { shouldDirty: true });
    setCustomerText("");
    setTimeout(() => customerInput.current?.focus(), 0);
  };

  const addMedicine = async (id: string) => {
    const item = medicineHits.data?.items?.find((i) => i.id === id);
    if (!item) return;
    const name = item.name ?? "This medicine";
    if (onOrder.has(id)) return setAddError(`${name} is already on the order. Change its quantity instead.`);
    if (item.discontinued) return setAddError(`${name} is discontinued, so it can't be ordered.`);
    if (fields.length >= maxLines) return setAddError(`An order can have at most ${maxLines} medicines. Split it into two orders.`);
    // The rate starts from the customer group's price list, when it has one; the discount from the customer's default.
    const listed = terms.data?.priceListName && customer ? await fetchCustomerRate(customer.id, id).catch(() => undefined) : undefined;
    // PRC-11: the manufacturer's company discount for this customer's rate level replaces the customer's default discount.
    const discount = listed?.companyDiscountPct ?? (terms.data?.discountPct ? trimDecimal(terms.data.discountPct) : "");
    append({ itemId: id, itemName: name, qty: "", freeQty: "", rate: listed?.rate ?? "", discountPct: discount }, { focusName: `lines.${fields.length}.qty` });
    setAddError(null);
    setMedicineText("");
  };

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setSeriesError(null);
    const body = {
      customerId: v.customerId,
      source: v.source,
      expectedDate: v.expectedDate || undefined,
      notes: v.notes.trim() || undefined,
      lines: v.lines.map((l) => ({ itemId: l.itemId, qty: l.qty, freeQty: l.freeQty || undefined, rate: l.rate, discountPct: l.discountPct || undefined })),
    };
    try {
      if (order) {
        await update.mutateAsync({ id: order.id ?? "", version: order.version ?? 0, body });
        toast.success(`Sales order ${order.docNo} changed.`);
      } else {
        const created = await create.mutateAsync({ body: { ...body, branchId: v.branchId || (branches.length === 1 ? branches[0]?.id : undefined) }, idempotencyKey: key.get() });
        key.reset();
        toast.success(`Sales order ${created.docNo} created as a draft.`);
      }
      router.push(SALES_ORDERS_HREF);
    } catch (e) {
      const failed = order ? "Couldn't save the changes. Try again." : "Couldn't create the order. Try again.";
      if (!isApiError(e)) return setFormError(failed);
      if (order && isStale(e)) return setFormError("Someone else changed this order just now, so your changes were not saved. Open it again from the list to see the latest.");
      if (e.code === "COMMON_IDEMPOTENCY_MISMATCH") key.reset();
      if (isNumberSeriesMissing(e)) return setSeriesError(salesOrderErrorMessage(e, "Numbering for sales orders isn't set up."));
      for (const fe of e.fieldErrors) form.setError(fe.field as Path<SalesOrderForm>, { type: "server", message: fe.message ?? "Check this field." });
      const field = typeof e.problem.field === "string" ? e.problem.field : CODE_FIELD[e.code];
      if (field) return form.setError(field as Path<SalesOrderForm>, { type: "server", message: salesOrderErrorMessage(e, "Check this field.") });
      setFormError(e.fieldErrors.length > 0 ? "Some details need a fix. Check the highlighted fields." : salesOrderErrorMessage(e, failed));
    }
  });

  const dirty = order ? isDirty : Boolean(customer) || fields.length > 0 || Boolean(notes);
  const leave = () => (dirty ? setLeaving(true) : router.push(SALES_ORDERS_HREF));
  useGridShortcuts({ item: () => medicineInput.current?.focus(), party: () => (customer ? changeCustomer() : customerInput.current?.focus()), save: () => void onSubmit(), newLine: () => medicineInput.current?.focus() }, !leaving && !isSubmitting);
  const today = new Date();
  const todayIso = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}-${String(today.getDate()).padStart(2, "0")}`;
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;
  const subtotal = salesOrderSubtotal((lines ?? []).map((l) => ({ qty: l.qty ?? "", rate: l.rate ?? "", discountPct: l.discountPct ?? "" })));
  const t = terms.data;

  return (
    <>
      <DocumentForm
        eyebrow={header(order ? "Change" : "New")}
        title={order ? `Change ${order.docNo}` : "New sales order"}
        onSubmit={(e) => void onSubmit(e)}
        onCancel={leave}
        submitLabel={order ? "Save changes" : "Create order"}
        saving={isSubmitting}
        dirty={dirty}
        problems={countProblems(errors)}
        keys="F2 medicine · F3 customer · Enter next cell · Ctrl+Delete remove line"
        error={formError}
        data-testid="so-form"
      >
        {seriesError && (
          <Callout
            tone="critical"
            title="Order numbering isn't set up"
            action={
              permissions.has("tenancy.numbering.manage") ? (
                <Link href={NUMBER_SERIES_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="so-series-link">
                  Open Number series
                </Link>
              ) : undefined
            }
          >
            <span data-testid="so-series-error">{seriesError}</span>
          </Callout>
        )}

        <Card className="grid items-start gap-x-4 gap-y-3.5 sm:grid-cols-2 xl:grid-cols-4" data-testid="so-details">
          <div className="sm:col-span-2 xl:row-span-2">
          {customer ? (
            <PickedParty label="Customer" name={customer.name} code={customer.code} onChange={changeCustomer} testId="so-customer">
              <CreditStandingNote customerId={customer.id} />
              {t && (
                <p className="text-[12.5px] text-ink-3" data-testid="so-terms">
                  {t.creditLimit ? `Credit limit ${formatMoney(t.creditLimit)}, owes ${formatMoney(t.outstanding)}, other confirmed orders ${formatMoney(t.openOrders)}, available ${formatMoney(t.available)}.` : "No credit limit is set, so the credit check does not apply."}
                  {t.maxDiscountPct ? ` Discount up to ${t.maxDiscountPct} %.` : ""}
                  {t.priceListName ? ` Rates from the price list ${t.priceListName}.` : ""}
                </p>
              )}
            </PickedParty>
          ) : (
            <SearchPicker
              label="Customer"
              hint="Search by name, code, GSTIN or phone."
              placeholder="Search a customer or retailer"
              testId="so-customer-picker"
              text={customerText}
              onTextChange={setCustomerText}
              hits={customerHits.data?.items?.map((c) => ({ id: c.id ?? "", title: c.name ?? "", code: c.code, detail: [c.gstin, c.phone].filter(Boolean).join(" · ") || undefined }))}
              searching={customerHits.isFetching}
              active
              error={customerHits.isError ? problemMessage(customerHits.error, "Couldn't search the customers.") : null}
              emptyText="No active customer matches."
              onPick={(id) => {
                const c = customerHits.data?.items?.find((x) => x.id === id);
                if (!c?.id) return;
                setCustomer({ id: c.id, name: c.name ?? "", code: c.code });
                form.setValue("customerId", c.id, { shouldValidate: true, shouldDirty: true });
              }}
              required
              floating
              inputRef={customerInput}
              fieldError={errors.customerId?.message}
            />
          )}
          </div>
            <Field label="Came in by" error={errors.source?.message} required>
              <Controller control={form.control} name="source" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={sources.map((s) => ({ value: s.code ?? "", label: s.label ?? s.code ?? "" }))} placeholder="Choose" />} />
            </Field>
            {branches.length > 1 && !order && (
              <Field label="Branch" error={errors.branchId?.message} required>
                <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={branches.map((b) => ({ value: b.id ?? "", label: [b.name, b.code].filter(Boolean).join(" · ") }))} placeholder="Choose a branch" />} />
              </Field>
            )}
            <Field label="Expected by" error={errors.expectedDate?.message} hint={order ? "Not before the order date." : "Not before today."} optional>
              <Controller control={form.control} name="expectedDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} min={order?.docDate ?? todayIso} placeholder="Pick a date" />} />
            </Field>
        </Card>

        <DocumentLines
          data-testid="so-medicines"
          search={
            <SearchPicker
              label="Add a medicine"
              hint="Search by name, salt or code, then press Enter or pick one."
              placeholder="Search a medicine"
              testId="so-medicine-picker"
              text={medicineText}
              onTextChange={(v) => { setMedicineText(v); setAddError(null); }}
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
              floating
              inputRef={medicineInput}
            />
          }
          count={`${fields.length} of ${maxLines} medicines`}
          note="Rates are before GST. Free quantity is not charged."
          empty={fields.length === 0 ? { title: "No items yet", text: "Search above to add the first medicine." } : undefined}
          error={addError ? <span data-testid="so-add-error">{addError}</span> : linesError ? <span data-testid="so-lines-error">{linesError}</span> : undefined}
        >
          <LinesTable
            label="Order lines"
            data-testid="so-lines"
            rowTestId="so-line"
            rows={fields}
            getKey={(f) => f.id}
            onRemove={(i) => { remove(i); medicineInput.current?.focus(); }}
            removeLabel={(f) => `Remove ${f.itemName}`}
            removeTestId="so-remove"
            onDone={() => medicineInput.current?.focus()}
            columns={[
              {
                key: "item",
                header: "Item",
                cell: (f, i) => {
                  const e = errors.lines?.[i];
                  const message = e?.itemId?.message ?? e?.qty?.message ?? e?.freeQty?.message ?? e?.rate?.message ?? e?.discountPct?.message;
                  return (
                    <>
                      <span className="block">{f.itemName}</span>
                      {message && <span role="alert" className="block text-[12px] font-normal text-critical" data-testid="so-line-error">{message}</span>}
                    </>
                  );
                },
              },
              { key: "qty", header: "Qty", numeric: true, cell: (f, i) => <Input inputMode="decimal" autoComplete="off" aria-label={`Quantity of ${f.itemName}`} aria-invalid={errors.lines?.[i]?.qty ? true : undefined} className="w-24" {...form.register(`lines.${i}.qty`)} data-testid="so-qty" /> },
              { key: "free", header: "Free", numeric: true, cell: (f, i) => <Input inputMode="decimal" autoComplete="off" aria-label={`Free quantity of ${f.itemName}`} aria-invalid={errors.lines?.[i]?.freeQty ? true : undefined} className="w-20" {...form.register(`lines.${i}.freeQty`)} data-testid="so-free" /> },
              { key: "rate", header: "Rate", numeric: true, cell: (f, i) => <Input inputMode="decimal" autoComplete="off" aria-label={`Rate of ${f.itemName}`} aria-invalid={errors.lines?.[i]?.rate ? true : undefined} className="w-28" {...form.register(`lines.${i}.rate`)} data-testid="so-rate" /> },
              { key: "disc", header: "Disc %", numeric: true, cell: (f, i) => <Input inputMode="decimal" autoComplete="off" aria-label={`Discount percent of ${f.itemName}`} aria-invalid={errors.lines?.[i]?.discountPct ? true : undefined} className="w-20" {...form.register(`lines.${i}.discountPct`)} data-testid="so-discount" /> },
              { key: "amount", header: "Amount", numeric: true, cell: (_, i) => <span className="font-medium" data-testid="so-amount">{formatMoney(salesLineAmount(lines?.[i]?.qty ?? "", lines?.[i]?.rate ?? "", lines?.[i]?.discountPct ?? "") || "0")}</span> },
            ]}
          />
        </DocumentLines>

        <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_400px]">
          <Card>
          <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${notesMax}`} optional>
            <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="so-notes" />
          </Field>
          </Card>
          <DocumentTotals rows={[{ label: "Medicines", value: String(fields.length) }]} label="Subtotal" value={formatMoney(subtotal)} valueTestId="so-subtotal" note="Before GST. The order is saved as a draft; the credit limit is checked when you confirm it from the list." />
        </div>
      </DocumentForm>
      <ConfirmDialog
        open={leaving}
        onOpenChange={setLeaving}
        title="Leave without saving?"
        description={order ? "Your changes are not saved. They will be lost." : "The order you started is not saved. It will be lost."}
        confirmLabel="Leave"
        tone="destructive"
        onConfirm={() => router.push(SALES_ORDERS_HREF)}
      />
    </>
  );
}
