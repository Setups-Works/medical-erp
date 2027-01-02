"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useMemo, useRef, useState } from "react";
import { Controller, useFieldArray, useForm, useWatch, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import type { ItemDetail, SalesOrderDetail, SalesOrderOptions } from "@marunthagam/api-client";
import { d, fixed } from "@marunthagam/billing-engine";
import { Button, Callout, ConfirmDialog, DatePicker, Field, Input, Select, Skeleton, Textarea, formatDate, formatMoney } from "@marunthagam/ui";
import { salesOrderFormFor, type SalesOrderForm, type SalesOrderValues } from "@marunthagam/validation";
import { setupNeedOf, type SetupNeed, SetupNotice } from "@/components/SetupFix";
import { BillingFrame } from "@/components/BillingFrame";
import { BillingSetupDialog } from "@/components/BillingSetupDialog";
import { countProblems } from "@/components/DocumentForm";
import { FieldRow } from "@/components/FieldRow";
import { LinesTable } from "@/components/LinesTable";
import { PartyFacts } from "@/components/PartyFacts";
import { PartyPanel } from "@/components/PartyPanel";
import { PickedParty } from "@/components/PickedParty";
import { useItemPick } from "@/features/catalog/queries";
import { packText, searchTerm } from "@/features/catalog/utils";
import { useCustomers } from "@/features/party/queries";
import { PosPanel } from "@/features/pos/components/PosPanel";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useLineItems } from "@/features/purchase/entryQueries";
import { qtyWithFree } from "@/features/sales/invoiceForm";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { CreditStandingNote } from "@/features/credit/components/CreditStandingNote";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { fetchCustomerRate, useCreateSalesOrder, useCustomerTerms, useSalesOrder, useSalesOrderOptions, useUpdateSalesOrder } from "../queries";
import { useOrderStock } from "../orderStock";
import { SALES_ORDERS_HREF, canEdit, isStale, salesLineAmount, salesLineTax, salesOrderErrorMessage, salesOrderSubtotal, trimDecimal } from "../utils";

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

/** The fields asked for in the dialog, not on the billing screen. */
const HEAD_FIELDS = ["customerId", "branchId", "source", "expectedDate"];

/**
 * Add sales order (/sales/orders/new, WHS-01), typed like a counter bill: a dialog asks for the customer (their credit
 * position and discount cap show at once) and how the order came in, then medicines are added with quantity, free quantity, rate and discount beside their stock, MRP and GST,
 * see what it comes to, and save a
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
  const source = useWatch({ control: form.control, name: "source" });
  const expected = useWatch({ control: form.control, name: "expectedDate" });

  const create = useCreateSalesOrder();
  const update = useUpdateSalesOrder();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [seriesError, setSeriesError] = useState<string | null>(null);
  const [setupNeed, setSetupNeed] = useState<SetupNeed>("numbering");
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

  const branchId = useWatch({ control: form.control, name: "branchId" }) || order?.branchId || (branches.length === 1 ? branches[0]?.id : undefined);
  const about = (item: ItemDetail | undefined) => [item?.packLabel, item?.manufacturerName].filter(Boolean).join(" · ");
  const itemIds = (lines ?? []).map((l) => l.itemId ?? "").filter(Boolean);
  const { items, gstOf } = useLineItems(itemIds);
  const shelf = useOrderStock(itemIds, branchId);

  const customerInput = useRef<HTMLInputElement | null>(null);
  const medicineInput = useRef<HTMLInputElement | null>(null);
  // A new order starts with its customer in a dialog; Change (F3) opens it again.
  const [started, setStarted] = useState(Boolean(order));
  const [choosing, setChoosing] = useState(!order);
  const toSearch = () => setTimeout(() => medicineInput.current?.focus(), 0);
  useEffect(() => { if (order) medicineInput.current?.focus(); }, [order]);
  const changeCustomer = () => {
    setCustomer(null);
    form.setValue("customerId", "", { shouldDirty: true });
    setCustomerText("");
    setTimeout(() => customerInput.current?.focus(), 0);
  };

  const startOrder = async () => {
    if (!(await form.trigger(["customerId", "branchId", "source", "expectedDate"]))) return;
    setStarted(true);
    setChoosing(false);
    toSearch();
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
    // Without a price list the batch's trade rate (PTR) is the usual one. It can be typed over.
    const ptr = listed?.rate ? undefined : (await shelf.fetch(id))?.ptr;
    append({ itemId: id, itemName: name, qty: "", freeQty: "", rate: listed?.rate ?? (ptr && Number(ptr) ? trimDecimal(ptr) : ""), discountPct: discount }, { focusName: `lines.${fields.length}.qty` });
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
      const missing = setupNeedOf(e);
      if (missing) {
        setSetupNeed(missing);
        return setSeriesError(salesOrderErrorMessage(e, "Numbering for sales orders isn't set up."));
      }
      for (const fe of e.fieldErrors) form.setError(fe.field as Path<SalesOrderForm>, { type: "server", message: fe.message ?? "Check this field." });
      const field = typeof e.problem.field === "string" ? e.problem.field : CODE_FIELD[e.code];
      if (field && HEAD_FIELDS.includes(field)) setChoosing(true);
      if (field) return form.setError(field as Path<SalesOrderForm>, { type: "server", message: salesOrderErrorMessage(e, "Check this field.") });
      if (e.fieldErrors.some((f) => HEAD_FIELDS.includes(f.field))) setChoosing(true);
      setFormError(e.fieldErrors.length > 0 ? "Some details need a fix. Check the highlighted fields." : salesOrderErrorMessage(e, failed));
    }
  }, (e) => {
    if (HEAD_FIELDS.some((f) => f in e)) setChoosing(true);
  });

  const dirty = order ? isDirty : Boolean(customer) || fields.length > 0 || Boolean(notes);
  const leave = () => (dirty ? setLeaving(true) : router.push(SALES_ORDERS_HREF));
  useGridShortcuts({ item: () => medicineInput.current?.focus(), party: () => setChoosing(true), save: () => void onSubmit(), newLine: () => medicineInput.current?.focus() }, !choosing && !leaving && !isSubmitting);
  const today = new Date();
  const todayIso = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}-${String(today.getDate()).padStart(2, "0")}`;
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;
  const subtotal = salesOrderSubtotal((lines ?? []).map((l) => ({ qty: l.qty ?? "", rate: l.rate ?? "", discountPct: l.discountPct ?? "" })));
  const t = terms.data;
  const lineMoney = (i: number) => {
    const l = lines?.[i];
    const taxable = salesLineAmount(l?.qty ?? "", l?.rate ?? "", l?.discountPct ?? "") || "0";
    const tax = salesLineTax(taxable, gstOf(l?.itemId ?? ""));
    return { taxable, tax, total: fixed(d(taxable).plus(tax), 4) };
  };
  const taxTotal = fixed((lines ?? []).reduce((sum, _, i) => sum.plus(lineMoney(i).tax), d(0)), 4);
  const gstMissing = itemIds.some((id) => gstOf(id) === undefined);
  const sumOf = (field: "qty" | "freeQty") => (lines ?? []).reduce((sum, l) => sum.plus(/^\d+(\.\d+)?$/.test((l[field] ?? "").trim()) ? (l[field] ?? "").trim() : "0"), d(0)).toString();

  return (
    <>
      <BillingFrame
        title={order ? `Change ${order.docNo}` : "New sales order"}
        dirty={dirty}
        party={customer?.name}
        meta={`${formatDate(order?.docDate ?? todayIso)}${order ? "" : " · numbered when saved"}`}
        onSubmit={() => void onSubmit()}
        onCancel={leave}
        error={formError ?? addError ?? linesError}
        errorTestId={formError ? "so-error" : addError ? "so-add-error" : "so-lines-error"}
        notices={seriesError && (
          <SetupNotice
            tone="critical"
            title={setupNeed === "numbering" ? "Order numbering isn't set up" : "One thing is missing"} need={setupNeed} branchId={form.getValues("branchId")} onAdded={() => setSeriesError(null)} fixTestId="so-series-link">
            <span data-testid="so-series-error">{seriesError}</span>
          </SetupNotice>
        )}
        search={
          <SearchPicker
              label="Add a medicine"
              placeholder="Search by name, salt or code, then press Enter"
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
              emptyText="No active medicine matches. Try another name or code." emptyAdd="medicine"
              onPick={addMedicine}
              disabled={isSubmitting}
              floating
              inputRef={medicineInput}
            />
        }
        keys="F2 medicine · F3 customer · Enter next cell · Ctrl+Delete remove line"
        side={
          <>
            <PartyPanel title="Customer" name={customer?.name} nameTestId="so-party-name" onChange={() => setChoosing(true)} changeTestId="so-change-party">
              {t && <p>{t.creditLimit ? `Credit left ${formatMoney(t.available)} of ${formatMoney(t.creditLimit)}` : "No credit limit set"}</p>}
              {t?.priceListName && <p>Rates from the price list {t.priceListName}</p>}
              <p>{[sources.find((x) => x.code === source)?.label, expected && `expected by ${formatDate(expected)}`].filter(Boolean).join(" · ")}</p>
            </PartyPanel>
            <PosPanel title="Notes (optional)">
              <Field label={<span className="sr-only">Notes</span>} error={errors.notes?.message} hint={notes ? `${notes.length} / ${notesMax}` : undefined}>
            <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="so-notes" />
          </Field>
            </PosPanel>
          </>
        }
        totals={[
          { label: "Medicines", value: String(fields.length) },
          { label: "Quantity", value: `${sumOf("qty")} + ${sumOf("freeQty")} free` },
          { label: "Taxable value", value: formatMoney(subtotal), testId: "so-subtotal" },
          { label: "GST", value: formatMoney(taxTotal) },
        ]}
        totalLabel="Order value"
        total={formatMoney(fixed(d(subtotal).plus(taxTotal), 2))}
        totalTestId="so-total"
        note={`${gstMissing ? "Some medicines have no GST rate yet, so their GST is left out. " : ""}Rates are before GST. The order is saved as a draft.`}
        problems={countProblems(errors)}
        submitLabel={order ? "Save changes" : "Save order"}
        submitTestId="so-submit"
        saving={isSubmitting}
        data-testid="so-form"
      >
        {fields.length > 0 && (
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
                  const stock = shelf.of(f.itemId)?.stock;
                  const over = stock !== undefined && d(qtyWithFree({ qty: lines?.[i]?.qty ?? "", freeQty: lines?.[i]?.freeQty })).gt(stock);
                  const message = e?.itemId?.message ?? e?.qty?.message ?? e?.freeQty?.message ?? e?.rate?.message ?? e?.discountPct?.message;
                  return (
                    <>
                      <span className="block">{f.itemName}</span>
                      <span className="block text-[12px] font-normal text-ink-3">
                        {[about(items.get(f.itemId)), items.get(f.itemId)?.hsnCode && `HSN ${items.get(f.itemId)?.hsnCode}`].filter(Boolean).join(" · ")}
                        {stock !== undefined && <span className={over ? "text-warning" : undefined} data-testid="so-stock"> · stock {stock}{over && " (less than ordered)"}</span>}
                      </span>
                      {message && <span role="alert" className="block text-[12px] font-normal text-critical" data-testid="so-line-error">{message}</span>}
                    </>
                  );
                },
              },
              { key: "mrp", header: "MRP", numeric: true, cell: (f) => (shelf.of(f.itemId)?.mrp ? formatMoney(shelf.of(f.itemId)?.mrp) : "—") },
              { key: "qty", header: "Qty", numeric: true, cell: (f, i) => <Input inputMode="decimal" autoComplete="off" aria-label={`Quantity of ${f.itemName}`} aria-invalid={errors.lines?.[i]?.qty ? true : undefined} className="w-20" {...form.register(`lines.${i}.qty`)} data-testid="so-qty" /> },
              { key: "free", header: "Free", numeric: true, cell: (f, i) => <Input inputMode="decimal" autoComplete="off" aria-label={`Free quantity of ${f.itemName}`} aria-invalid={errors.lines?.[i]?.freeQty ? true : undefined} className="w-16" {...form.register(`lines.${i}.freeQty`)} data-testid="so-free" /> },
              { key: "rate", header: "Rate", numeric: true, cell: (f, i) => <Input inputMode="decimal" autoComplete="off" aria-label={`Rate of ${f.itemName}`} aria-invalid={errors.lines?.[i]?.rate ? true : undefined} className="w-24" {...form.register(`lines.${i}.rate`)} data-testid="so-rate" /> },
              { key: "disc", header: "Disc %", numeric: true, cell: (f, i) => <Input inputMode="decimal" autoComplete="off" aria-label={`Discount percent of ${f.itemName}`} aria-invalid={errors.lines?.[i]?.discountPct ? true : undefined} className="w-16" {...form.register(`lines.${i}.discountPct`)} data-testid="so-discount" /> },
              { key: "gst", header: "GST", numeric: true, cell: (f) => <span className="text-ink-3">{gstOf(f.itemId) === undefined ? "—" : `${gstOf(f.itemId)}%`}</span> },
              {
                key: "amount",
                header: "Amount",
                numeric: true,
                cell: (_, i) => (
                  <>
                    <span className="block font-medium" data-testid="so-line-total">{formatMoney(lineMoney(i).total)}</span>
                    <span className="block text-[12px] whitespace-nowrap text-ink-3"><span data-testid="so-amount">{formatMoney(lineMoney(i).taxable)}</span> + {formatMoney(lineMoney(i).tax)}</span>
                  </>
                ),
              },
            ]}
          />
        )}
      </BillingFrame>
      <BillingSetupDialog
        open={choosing}
        started={started}
        title="New sales order"
        changeTitle="Customer and order details"
        description="Choose the customer, check their credit and terms, then add the medicines."
        startLabel="Create order"
        onStart={() => void startOrder()}
        onClose={() => {
          if (!started) return router.push(SALES_ORDERS_HREF);
          setChoosing(false);
          toSearch();
        }}
        data-testid="so-details"
        startTestId="so-start"
      >
          {customer ? (
            <PickedParty label="Customer" name={customer.name} code={customer.code} onChange={changeCustomer} testId="so-customer">
              <CreditStandingNote customerId={customer.id} />
              <PartyFacts
                data-testid="so-terms"
                facts={[
                  ["Credit limit", !t ? "…" : t.creditLimit ? formatMoney(t.creditLimit) : "No limit set"],
                  ["Credit left", !t ? "…" : t.creditLimit ? formatMoney(t.available) : "—"],
                  ["Owes now", !t ? "…" : formatMoney(t.outstanding)],
                  ["Other confirmed orders", !t ? "…" : formatMoney(t.openOrders)],
                  ["Price list", !t ? "…" : (t.priceListName ?? "None, rates start from PTR")],
                  ["Discount up to", !t ? "…" : t.maxDiscountPct ? `${t.maxDiscountPct} %` : "No cap"],
                ]}
              />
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
              emptyText="No active customer matches." emptyAdd="customer"
              onPick={(id) => {
                const c = customerHits.data?.items?.find((x) => x.id === id);
                if (!c?.id) return;
                setCustomer({ id: c.id, name: c.name ?? "", code: c.code });
                form.setValue("customerId", c.id, { shouldValidate: true, shouldDirty: true });
                setTimeout(() => document.querySelector<HTMLElement>("[data-billing-start]")?.focus(), 0);
              }}
              required
              inputRef={customerInput}
              fieldError={errors.customerId?.message}
            />
          )}
        <FieldRow className="sm:grid-cols-2">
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
        </FieldRow>
      </BillingSetupDialog>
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
