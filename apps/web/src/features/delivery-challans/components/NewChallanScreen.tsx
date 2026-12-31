"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useMemo, useState } from "react";
import { Controller, useFieldArray, useForm, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import { d } from "@marunthagam/billing-engine";
import { Button, Callout, ConfirmDialog, Field, Input, PageHeader, Select, Skeleton, Textarea, formatDate } from "@marunthagam/ui";
import { CHALLAN_DEFAULT_NOTES_MAX, challanFormFor, type ChallanForm, type ChallanValues } from "@marunthagam/validation";
import { BillingFrame } from "@/components/BillingFrame";
import { BillingSetupDialog } from "@/components/BillingSetupDialog";
import { countProblems } from "@/components/DocumentForm";
import { LinesTable } from "@/components/LinesTable";
import { PartyFacts } from "@/components/PartyFacts";
import { PartyPanel } from "@/components/PartyPanel";
import { PosPanel } from "@/features/pos/components/PosPanel";
import { useSalesOrders } from "@/features/sales-orders/queries";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { useChallanOptions, useChallanPending, useCreateChallan } from "../queries";
import { CHALLANS_HREF, NUMBER_SERIES_HREF, challanErrorMessage, isNumberSeriesMissing, trimDecimal } from "../utils";

const header = (
  <>
    Sales /{" "}
    <Link href={CHALLANS_HREF} className="hover:text-ink">
      Delivery challans
    </Link>{" "}
    / New
  </>
);

/**
 * Pack a confirmed order (/sales/challans/new): pick the order (or arrive with ?orderId=), see what is left to pack on
 * each line, enter what goes on this challan (it starts at everything that is left; set a line to 0 to leave it for a
 * later challan), the number of parcels and notes. The API keeps the quantities within what the order still has.
 */
export function NewChallanScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const canManage = permissions.has("sales.challan.manage");
  const options = useChallanOptions(canManage);
  const preset = useSearchParams().get("orderId") ?? "";
  const [orderId, setOrderId] = useState(preset);
  const confirmed = useSalesOrders({ status: "CONFIRMED" }, 0, canManage || permissions.isPending);
  const pending = useChallanPending(orderId);
  const create = useCreateChallan();
  const key = useIdempotencyKey();
  const notesMax = options.data?.notesMaxLength ?? CHALLAN_DEFAULT_NOTES_MAX;
  const schema = useMemo(() => challanFormFor({ notesMaxLength: notesMax }), [notesMax]);
  const form = useForm<ChallanForm, unknown, ChallanValues>({ resolver: zodResolver(schema), defaultValues: { orderId: preset, parcels: "1", notes: "", lines: [] } });
  const { fields, replace } = useFieldArray({ control: form.control, name: "lines" });
  const [formError, setFormError] = useState<string | null>(null);
  const [seriesError, setSeriesError] = useState<string | null>(null);
  const [leaving, setLeaving] = useState(false);
  const { errors, isSubmitting, isDirty } = form.formState;
  const notes = form.watch("notes");
  const lineOf = (orderLineId: string) => pending.data?.lines?.find((l) => l.orderLineId === orderLineId);

  // Fill the lines with what is left each time another order is picked (or the pending answer arrives).
  useEffect(() => {
    if (!pending.data) return;
    replace((pending.data.lines ?? []).map((l) => ({ orderLineId: l.orderLineId ?? "", itemName: l.itemName ?? "", qty: trimDecimal(l.left ?? "0"), freeQty: trimDecimal(l.leftFree ?? "0") })));
  }, [pending.data, replace]);

  // Arriving from an order (?orderId=) skips the first step.
  const [started, setStarted] = useState(Boolean(preset));
  const [choosing, setChoosing] = useState(!preset);
  const picked = confirmed.data?.items?.find((o) => o.id === orderId);
  const packing = form.watch("lines");
  const count = (v?: string) => d(/^\d+(\.\d+)?$/.test((v ?? "").trim()) ? (v ?? "").trim() : "0");
  const start = async () => {
    if (!(await form.trigger("orderId"))) return;
    setStarted(true);
    setChoosing(false);
    setTimeout(() => document.querySelector<HTMLInputElement>('[data-testid="dc-qty-0"]')?.focus(), 0);
  };

  const pick = (id: string) => {
    setOrderId(id);
    setFormError(null);
    form.setValue("orderId", id, { shouldValidate: true });
    replace([]);
  };

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setSeriesError(null);
    const lines = v.lines
      .filter((l) => (l.qty !== "" && l.qty !== "0") || (l.freeQty !== "" && l.freeQty !== "0"))
      .map((l) => ({ orderLineId: l.orderLineId, qty: l.qty, freeQty: l.freeQty && l.freeQty !== "0" ? l.freeQty : undefined }));
    try {
      const c = await create.mutateAsync({ body: { orderId: v.orderId, parcels: Number(v.parcels), notes: v.notes.trim() || undefined, lines }, idempotencyKey: key.get() });
      key.reset();
      toast.success(`Delivery challan ${c.docNo} packed.`);
      router.push(CHALLANS_HREF);
    } catch (e) {
      if (!isApiError(e)) return setFormError("Couldn't save the challan. Try again.");
      if (e.code === "COMMON_IDEMPOTENCY_MISMATCH") key.reset();
      if (isNumberSeriesMissing(e)) return setSeriesError(challanErrorMessage(e, "Numbering for delivery challans isn't set up."));
      for (const fe of e.fieldErrors) form.setError(fe.field as Path<ChallanForm>, { type: "server", message: fe.message ?? "Check this field." });
      const field = typeof e.problem.field === "string" ? e.problem.field : undefined;
      if (field) return form.setError(field as Path<ChallanForm>, { type: "server", message: challanErrorMessage(e, "Check this field.") });
      setFormError(e.fieldErrors.length > 0 ? "Some details need a fix. Check the highlighted fields." : challanErrorMessage(e, "Couldn't save the challan. Try again."));
      // The order may have been packed by someone else meanwhile: show the fresh quantities next time.
      if (e.code === "SALES_CHALLAN_QTY_EXCEEDS_ORDER" || e.code === "SALES_CHALLAN_ORDER_NOT_CONFIRMED") void pending.refetch();
    }
  }, (e) => {
    if (e.orderId) setChoosing(true);
  });

  const leave = () => (isDirty ? setLeaving(true) : router.push(CHALLANS_HREF));
  useGridShortcuts({ party: () => setChoosing(true), save: () => void onSubmit() }, canManage && !choosing && !leaving && !isSubmitting);
  const orderOptions = (confirmed.data?.items ?? []).map((o) => ({ value: o.id ?? "", label: `${o.docNo} · ${o.customerName}` }));
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;

  if (!permissions.isPending && !canManage) {
    return (
      <div className="flex flex-col gap-4" data-testid="dc-form">
        <PageHeader eyebrow={header} title="New delivery challan" className="mb-0" />
        <Callout tone="warning" data-testid="dc-no-permission">
          You don&rsquo;t have permission to make delivery challans. Ask the business owner if you need it.
        </Callout>
      </div>
    );
  }

  return (
    <>
      <BillingFrame
        title="New delivery challan"
        meta="Numbered when saved"
        onSubmit={() => void onSubmit()}
        onCancel={leave}
        error={formError ?? linesError}
        errorTestId={formError ? "dc-error" : "dc-lines-error"}
        notices={seriesError && (
          <Callout
            tone="critical"
            title="Challan numbering isn't set up"
            action={
              permissions.has("tenancy.numbering.manage") ? (
                <Link href={NUMBER_SERIES_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">
                  Open Number series
                </Link>
              ) : undefined
            }
          >
            <span data-testid="dc-series-error">{seriesError}</span>
          </Callout>
        )}
        search={<p className="text-[13px] text-ink-3">Everything still left to pack is filled in. Set a line to 0 to leave it for a later challan.</p>}
        emptyText="Choose a confirmed sales order to see what is left to pack."
        keys="F3 order · Enter next cell · ↑ ↓ line"
        side={
          <>
            <PartyPanel title="Sales order" name={picked?.docNo ?? pending.data?.orderNo} nameTestId="dc-order" onChange={() => setChoosing(true)} changeTestId="dc-change-order">
              {picked?.customerName && <p>{picked.customerName}</p>}
            </PartyPanel>
            <PosPanel title="Parcels and notes" data-testid="dc-details">
              <Field label="Parcels" error={errors.parcels?.message} hint="How many cases or bundles." required>
              <Input inputMode="numeric" autoComplete="off" {...form.register("parcels")} data-testid="dc-parcels" />
            </Field>
              <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${notesMax}`} optional>
            <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="dc-notes" />
          </Field>
            </PosPanel>
          </>
        }
        totals={[
          { label: "Lines to pack", value: String(packing.filter((l) => count(l.qty).plus(count(l.freeQty)).gt(0)).length) },
          { label: "Billed quantity", value: packing.reduce((sum, l) => sum.plus(count(l.qty)), d(0)).toString() },
          { label: "Free quantity", value: packing.reduce((sum, l) => sum.plus(count(l.freeQty)), d(0)).toString() },
        ]}
        totalLabel="Packing now"
        total={packing.reduce((sum, l) => sum.plus(count(l.qty)).plus(count(l.freeQty)), d(0)).toString()}
        totalTestId="dc-total"
        problems={countProblems(errors)}
        submitLabel="Save challan"
        submitTestId="dc-submit"
        saving={isSubmitting}
        data-testid="dc-form"
      >
        {orderId && (
          pending.isPending ? (
            <Skeleton className="m-4 h-32" />
          ) : pending.isError ? (
            <div className="border-t border-line p-4">
              <Callout tone="critical" action={<Button type="button" variant="outline" size="sm" onClick={() => void pending.refetch()}>Try again</Button>}>
                {challanErrorMessage(pending.error, "Couldn't load the order's lines.")}
              </Callout>
            </div>
          ) : (
            <>
              {pending.data && pending.data.orderStatus !== "CONFIRMED" && (
                <div className="border-t border-line p-4">
                  <Callout tone="warning">This order is {pending.data.orderStatus?.toLowerCase()}. Only a confirmed order can be packed.</Callout>
                </div>
              )}
              <LinesTable
                label="Lines to pack"
                data-testid="dc-lines"
                rowTestId="dc-line"
                rows={fields}
                getKey={(f) => f.id}
                columns={[
                  { key: "item", header: "Item", cell: (f) => f.itemName },
                  { key: "ordered", header: "Ordered", numeric: true, cell: (f) => lineOf(f.orderLineId)?.ordered },
                  { key: "packed", header: "Already packed", numeric: true, cell: (f) => lineOf(f.orderLineId)?.packed },
                  { key: "left", header: "Left", numeric: true, cell: (f) => lineOf(f.orderLineId)?.left },
                  {
                    key: "qty",
                    header: "Pack now",
                    numeric: true,
                    cell: (f, i) => (
                      <>
                        <Input aria-label={`Quantity to pack for ${f.itemName}`} inputMode="decimal" autoComplete="off" className="w-24" aria-invalid={Boolean(errors.lines?.[i]?.qty)} {...form.register(`lines.${i}.qty`)} data-testid={`dc-qty-${i}`} />
                        {errors.lines?.[i]?.qty?.message && <p role="alert" className="mt-1 font-sans text-[12px] text-critical">{errors.lines[i]?.qty?.message}</p>}
                      </>
                    ),
                  },
                  {
                    key: "free",
                    header: "Free now",
                    numeric: true,
                    cell: (f, i) => (
                      <>
                        <Input aria-label={`Free quantity to pack for ${f.itemName}`} inputMode="decimal" autoComplete="off" className="w-24" aria-invalid={Boolean(errors.lines?.[i]?.freeQty)} {...form.register(`lines.${i}.freeQty`)} />
                        {errors.lines?.[i]?.freeQty?.message && <p role="alert" className="mt-1 font-sans text-[12px] text-critical">{errors.lines[i]?.freeQty?.message}</p>}
                      </>
                    ),
                  },
                ]}
              />
            </>
          )
        )}
      </BillingFrame>
      <BillingSetupDialog
        open={choosing}
        started={started}
        title="New delivery challan"
        changeTitle="Sales order"
        description="Choose the confirmed order to pack. What is left of it is filled in for you."
        startLabel="Create challan"
        onStart={() => void start()}
        onClose={() => {
          if (!started) return router.push(CHALLANS_HREF);
          setChoosing(false);
        }}
        data-testid="dc-setup"
        startTestId="dc-start"
      >
          <Field label="Sales order" error={errors.orderId?.message} hint="Only confirmed orders can be packed." required>
            <Controller control={form.control} name="orderId" render={({ field }) => <Select value={field.value} onValueChange={(v) => { field.onChange(v); pick(v); }} options={orderOptions} placeholder={confirmed.isPending ? "Loading orders…" : orderOptions.length === 0 ? "No confirmed orders" : "Choose an order"} />} />
          </Field>
        {picked && (
          <PartyFacts
            data-testid="dc-order-facts"
            facts={[
              ["Customer", picked.customerName ?? "—"],
              ["Order date", picked.docDate ? formatDate(picked.docDate) : "—"],
              ["Expected by", picked.expectedDate ? formatDate(picked.expectedDate) : "Not set"],
              ["Lines left to pack", pending.isFetching ? "…" : String((pending.data?.lines ?? []).filter((l) => d(l.left ?? "0").plus(l.leftFree ?? "0").gt(0)).length)],
            ]}
          />
        )}
      </BillingSetupDialog>
      <ConfirmDialog open={leaving} onOpenChange={setLeaving} title="Discard this challan?" description="What you entered will be lost." confirmLabel="Discard" onConfirm={() => router.push(CHALLANS_HREF)} />
    </>
  );
}
