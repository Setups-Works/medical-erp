"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useMemo, useState } from "react";
import { Controller, useFieldArray, useForm, useWatch, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import type { SalesOrderOptions } from "@marunthagam/api-client";
import { Button, Callout, Card, ConfirmDialog, DatePicker, Field, FormPage, Input, Select, Skeleton, Table, TBody, Td, Th, THead, Textarea, Tr, formatMoney } from "@marunthagam/ui";
import { salesOrderFormFor, type SalesOrderForm, type SalesOrderValues } from "@marunthagam/validation";
import { useItemPick } from "@/features/catalog/queries";
import { packText, searchTerm } from "@/features/catalog/utils";
import { useCustomers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { CreditStandingNote } from "@/features/credit/components/CreditStandingNote";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { fetchCustomerRate, useCreateSalesOrder, useCustomerTerms, useSalesOrderOptions } from "../queries";
import { NUMBER_SERIES_HREF, SALES_ORDERS_HREF, isNumberSeriesMissing, salesLineAmount, salesOrderErrorMessage, salesOrderSubtotal, trimDecimal } from "../utils";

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

const header = (
  <>
    Sales /{" "}
    <Link href={SALES_ORDERS_HREF} className="hover:text-ink">
      Sales orders
    </Link>{" "}
    / New
  </>
);

/**
 * Add sales order (/sales/orders/new, WHS-01): pick the customer (their credit position and discount cap show at once),
 * say how the order came in, add medicines with quantity, free quantity, rate and discount, see the subtotal, and save a
 * draft. The order number comes from the branch's Sales order series. Needs sales.order.manage; the API checks everything
 * again. Esc leaves (asks first when something was entered).
 */
export function NewSalesOrderScreen() {
  const permissions = usePermissions();
  const canManage = permissions.has("sales.order.manage");
  const options = useSalesOrderOptions(canManage);
  const denied = !permissions.isPending && !permissions.isError && !canManage;

  if (denied) {
    return (
      <div className="flex flex-col gap-4" data-testid="so-denied">
        <Callout tone="warning">You don&rsquo;t have permission to create sales orders. Ask the business owner if you need it.</Callout>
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

function NewOrderForm({ options }: { options: SalesOrderOptions }) {
  const router = useRouter();
  const permissions = usePermissions();
  const branches = options.branches ?? [];
  const sources = options.sources ?? [];
  const maxLines = options.maxLines ?? 200;
  const notesMax = options.notesMaxLength ?? 500;

  const [customer, setCustomer] = useState<{ id: string; name: string; code?: string } | null>(null);
  const terms = useCustomerTerms(customer?.id ?? "");
  const maxDiscountPct = terms.data?.maxDiscountPct;
  const schema = useMemo(() => salesOrderFormFor({ maxLines, notesMaxLength: notesMax, branchRequired: branches.length > 1, maxDiscountPct: maxDiscountPct ?? undefined }), [maxLines, notesMax, branches.length, maxDiscountPct]);
  const form = useForm<SalesOrderForm, unknown, SalesOrderValues>({ resolver: zodResolver(schema), defaultValues: { customerId: "", branchId: "", source: "", expectedDate: "", notes: "", lines: [] } });
  const { fields, append, remove } = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting } = form.formState;
  const lines = useWatch({ control: form.control, name: "lines" });
  const notes = useWatch({ control: form.control, name: "notes" });

  const create = useCreateSalesOrder();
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
    append({ itemId: id, itemName: name, qty: "", freeQty: "", rate: listed?.rate ?? "", discountPct: discount }, { shouldFocus: false });
    setAddError(null);
    setMedicineText("");
  };

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setSeriesError(null);
    try {
      const order = await create.mutateAsync({
        body: {
          customerId: v.customerId,
          branchId: v.branchId || (branches.length === 1 ? branches[0]?.id : undefined),
          source: v.source,
          expectedDate: v.expectedDate || undefined,
          notes: v.notes.trim() || undefined,
          lines: v.lines.map((l) => ({ itemId: l.itemId, qty: l.qty, freeQty: l.freeQty || undefined, rate: l.rate, discountPct: l.discountPct || undefined })),
        },
        idempotencyKey: key.get(),
      });
      key.reset();
      toast.success(`Sales order ${order.docNo} created as a draft.`);
      router.push(SALES_ORDERS_HREF);
    } catch (e) {
      if (!isApiError(e)) return setFormError("Couldn't create the order. Try again.");
      if (e.code === "COMMON_IDEMPOTENCY_MISMATCH") key.reset();
      if (isNumberSeriesMissing(e)) return setSeriesError(salesOrderErrorMessage(e, "Numbering for sales orders isn't set up."));
      for (const fe of e.fieldErrors) form.setError(fe.field as Path<SalesOrderForm>, { type: "server", message: fe.message ?? "Check this field." });
      const field = typeof e.problem.field === "string" ? e.problem.field : CODE_FIELD[e.code];
      if (field) return form.setError(field as Path<SalesOrderForm>, { type: "server", message: salesOrderErrorMessage(e, "Check this field.") });
      setFormError(e.fieldErrors.length > 0 ? "Some details need a fix. Check the highlighted fields." : salesOrderErrorMessage(e, "Couldn't create the order. Try again."));
    }
  });

  const dirty = Boolean(customer) || fields.length > 0 || Boolean(notes);
  const leave = () => (dirty ? setLeaving(true) : router.push(SALES_ORDERS_HREF));
  const today = new Date();
  const todayIso = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}-${String(today.getDate()).padStart(2, "0")}`;
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;
  const subtotal = salesOrderSubtotal((lines ?? []).map((l) => ({ qty: l.qty ?? "", rate: l.rate ?? "", discountPct: l.discountPct ?? "" })));
  const t = terms.data;

  return (
    <>
      <FormPage
        eyebrow={header}
        title="New sales order"
        description="Take an order from a customer or retailer. It is saved as a draft; you confirm it from the list, and the credit limit is checked then."
        onSubmit={(e) => void onSubmit(e)}
        onCancel={leave}
        submitLabel="Create order"
        saving={isSubmitting}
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

        <Card className="flex flex-col gap-4" data-testid="so-details">
          <h2 className="text-[13.5px] font-medium text-ink">Order details</h2>
          {customer ? (
            <div className="flex flex-col gap-1.5" data-testid="so-customer">
              <span className="text-[12.5px] font-medium text-ink-2">Customer</span>
              <div className="flex items-start justify-between gap-3 rounded-tile px-4 py-3 shadow-[inset_0_0_0_1px_var(--line)]">
                <div className="min-w-0">
                  <p className="break-words text-[13.5px] font-medium text-ink" data-testid="so-customer-name">
                    {customer.name}
                  </p>
                  {customer.code && <p className="mt-0.5 font-mono text-[12px] text-ink-3">{customer.code}</p>}
                </div>
                <Button type="button" variant="outline" size="sm" onClick={() => { setCustomer(null); form.setValue("customerId", ""); setCustomerText(""); }} data-testid="so-customer-change">
                  Change
                </Button>
              </div>
              <CreditStandingNote customerId={customer?.id ?? ""} />
              {t && (
                <p className="text-[12.5px] text-ink-3" data-testid="so-terms">
                  {t.creditLimit ? `Credit limit ${formatMoney(t.creditLimit)}, owes ${formatMoney(t.outstanding)}, other confirmed orders ${formatMoney(t.openOrders)}, available ${formatMoney(t.available)}.` : "No credit limit is set, so the credit check does not apply."}
                  {t.maxDiscountPct ? ` Discount up to ${t.maxDiscountPct} %.` : ""}
                  {t.priceListName ? ` Rates from the price list ${t.priceListName}.` : ""}
                </p>
              )}
            </div>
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
                form.setValue("customerId", c.id, { shouldValidate: true });
              }}
              required
              fieldError={errors.customerId?.message}
            />
          )}

          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <Field label="Came in by" error={errors.source?.message} required>
              <Controller control={form.control} name="source" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={sources.map((s) => ({ value: s.code ?? "", label: s.label ?? s.code ?? "" }))} placeholder="Choose" />} />
            </Field>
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
            <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="so-notes" />
          </Field>
        </Card>

        <Card className="flex flex-col gap-4" data-testid="so-medicines">
          <h2 className="text-[13.5px] font-medium text-ink">Medicines</h2>
          <div className="flex flex-col gap-2">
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
            />
            {addError && (
              <p role="alert" className="text-[12.5px] text-critical" data-testid="so-add-error">
                {addError}
              </p>
            )}
          </div>
          {fields.length > 0 && (
            <Table aria-label="Order lines" data-testid="so-lines">
              <THead>
                <tr>
                  <Th>Medicine</Th>
                  <Th numeric>Qty</Th>
                  <Th numeric>Free</Th>
                  <Th numeric>Rate</Th>
                  <Th numeric>Disc %</Th>
                  <Th numeric>Amount</Th>
                  <Th>
                    <span className="sr-only">Remove</span>
                  </Th>
                </tr>
              </THead>
              <TBody>
                {fields.map((f, i) => {
                  const row = lines?.[i];
                  const rowErrors = errors.lines?.[i];
                  const firstError = rowErrors?.itemId?.message ?? rowErrors?.qty?.message ?? rowErrors?.freeQty?.message ?? rowErrors?.rate?.message ?? rowErrors?.discountPct?.message;
                  return (
                    <Tr key={f.id} data-testid="so-line">
                      <Td>
                        <span className="block">{f.itemName}</span>
                        {firstError && (
                          <span role="alert" className="block text-[12px] text-critical" data-testid="so-line-error">
                            {firstError}
                          </span>
                        )}
                      </Td>
                      <Td numeric>
                        <Input inputMode="decimal" aria-label={`Quantity of ${f.itemName}`} className="w-24 text-right" {...form.register(`lines.${i}.qty`)} data-testid="so-qty" />
                      </Td>
                      <Td numeric>
                        <Input inputMode="decimal" aria-label={`Free quantity of ${f.itemName}`} className="w-20 text-right" {...form.register(`lines.${i}.freeQty`)} data-testid="so-free" />
                      </Td>
                      <Td numeric>
                        <Input inputMode="decimal" aria-label={`Rate of ${f.itemName}`} className="w-28 text-right" {...form.register(`lines.${i}.rate`)} data-testid="so-rate" />
                      </Td>
                      <Td numeric>
                        <Input inputMode="decimal" aria-label={`Discount percent of ${f.itemName}`} className="w-20 text-right" {...form.register(`lines.${i}.discountPct`)} data-testid="so-discount" />
                      </Td>
                      <Td numeric>
                        <span className="font-mono tabular-nums" data-testid="so-amount">
                          {formatMoney(salesLineAmount(row?.qty ?? "", row?.rate ?? "", row?.discountPct ?? "") || "0")}
                        </span>
                      </Td>
                      <Td>
                        <Button type="button" variant="ghost" size="sm" onClick={() => remove(i)} aria-label={`Remove ${f.itemName}`} data-testid="so-remove">
                          Remove
                        </Button>
                      </Td>
                    </Tr>
                  );
                })}
              </TBody>
            </Table>
          )}
          {linesError && (
            <p role="alert" className="text-[12.5px] text-critical" data-testid="so-lines-error">
              {linesError}
            </p>
          )}
          <div className="flex items-center justify-between gap-3 border-t border-line pt-3">
            <span className="text-[12.5px] text-ink-3">
              {fields.length} of {maxLines} medicines · rates are before GST · free quantity is not charged
            </span>
            <span className="text-[14px] font-medium text-ink">
              Subtotal <span className="ml-2 font-mono tabular-nums" data-testid="so-subtotal">{formatMoney(subtotal)}</span>
            </span>
          </div>
        </Card>
        <p className="text-[12.5px] text-ink-3">Pack and dispatch the confirmed order from Delivery challans. Editing a draft is not built yet.</p>
      </FormPage>
      <ConfirmDialog
        open={leaving}
        onOpenChange={setLeaving}
        title="Leave without saving?"
        description="The order you started is not saved. It will be lost."
        confirmLabel="Leave"
        tone="destructive"
        onConfirm={() => router.push(SALES_ORDERS_HREF)}
      />
    </>
  );
}
