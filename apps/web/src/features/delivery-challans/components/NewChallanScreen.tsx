"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useMemo, useState } from "react";
import { Controller, useFieldArray, useForm, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, Card, ConfirmDialog, Field, FormPage, Input, Select, Skeleton, Table, TBody, Td, Th, THead, Textarea, Tr } from "@marunthagam/ui";
import { CHALLAN_DEFAULT_NOTES_MAX, challanFormFor, type ChallanForm, type ChallanValues } from "@marunthagam/validation";
import { useSalesOrders } from "@/features/sales-orders/queries";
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
  const left = pending.data?.lines ?? [];

  // Fill the lines with what is left each time another order is picked (or the pending answer arrives).
  useEffect(() => {
    if (!pending.data) return;
    replace((pending.data.lines ?? []).map((l) => ({ orderLineId: l.orderLineId ?? "", itemName: l.itemName ?? "", qty: trimDecimal(l.left ?? "0"), freeQty: trimDecimal(l.leftFree ?? "0") })));
  }, [pending.data, replace]);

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
  });

  const leave = () => (isDirty ? setLeaving(true) : router.push(CHALLANS_HREF));
  const orderOptions = (confirmed.data?.items ?? []).map((o) => ({ value: o.id ?? "", label: `${o.docNo} · ${o.customerName}` }));
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;

  if (!permissions.isPending && !canManage) {
    return (
      <FormPage eyebrow={header} title="New delivery challan" description="Pack a confirmed order." onSubmit={(e) => e.preventDefault()} onCancel={() => router.push(CHALLANS_HREF)} submitLabel="Save" saving={false} data-testid="dc-form">
        <Callout tone="warning" data-testid="dc-no-permission">
          You don&rsquo;t have permission to make delivery challans. Ask the business owner if you need it.
        </Callout>
      </FormPage>
    );
  }

  return (
    <>
      <FormPage
        eyebrow={header}
        title="New delivery challan"
        description="Pack the goods of a confirmed order into parcels. You can pack part of an order now and the rest on another challan."
        onSubmit={(e) => void onSubmit(e)}
        onCancel={leave}
        submitLabel="Create challan"
        saving={isSubmitting}
        error={formError}
        data-testid="dc-form"
      >
        {seriesError && (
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
        <Card className="flex flex-col gap-4" data-testid="dc-details">
          <h2 className="text-[13.5px] font-medium text-ink">Challan details</h2>
          <Field label="Sales order" error={errors.orderId?.message} hint="Only confirmed orders can be packed." required>
            <Controller control={form.control} name="orderId" render={({ field }) => <Select value={field.value} onValueChange={(v) => { field.onChange(v); pick(v); }} options={orderOptions} placeholder={confirmed.isPending ? "Loading orders…" : orderOptions.length === 0 ? "No confirmed orders" : "Choose an order"} />} />
          </Field>
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <Field label="Parcels" error={errors.parcels?.message} hint="How many cases or bundles." required>
              <Input inputMode="numeric" autoComplete="off" {...form.register("parcels")} data-testid="dc-parcels" />
            </Field>
          </div>
          <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${notesMax}`} optional>
            <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="dc-notes" />
          </Field>
        </Card>

        {orderId && (
          <Card className="flex flex-col gap-4" data-testid="dc-medicines">
            <h2 className="text-[13.5px] font-medium text-ink">What to pack</h2>
            {pending.isPending ? (
              <Skeleton className="h-32" />
            ) : pending.isError ? (
              <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void pending.refetch()}>Try again</Button>}>
                {challanErrorMessage(pending.error, "Couldn't load the order's lines.")}
              </Callout>
            ) : (
              <>
                {pending.data && pending.data.orderStatus !== "CONFIRMED" && <Callout tone="warning">This order is {pending.data.orderStatus?.toLowerCase()}. Only a confirmed order can be packed.</Callout>}
                <Table aria-label="Lines to pack" data-testid="dc-lines">
                  <THead>
                    <tr>
                      <Th>Medicine</Th>
                      <Th numeric>Ordered</Th>
                      <Th numeric>Already packed</Th>
                      <Th numeric>Left</Th>
                      <Th numeric>Pack now</Th>
                      <Th numeric>Free now</Th>
                    </tr>
                  </THead>
                  <TBody>
                    {fields.map((f, i) => {
                      const l = left.find((x) => x.orderLineId === f.orderLineId);
                      return (
                        <Tr key={f.id} data-testid="dc-line">
                          <Td>{f.itemName}</Td>
                          <Td numeric>{l?.ordered}</Td>
                          <Td numeric>{l?.packed}</Td>
                          <Td numeric>{l?.left}</Td>
                          <Td numeric>
                            <Input aria-label={`Quantity to pack for ${f.itemName}`} inputMode="decimal" className="w-24 text-right" aria-invalid={Boolean(errors.lines?.[i]?.qty)} {...form.register(`lines.${i}.qty`)} data-testid={`dc-qty-${i}`} />
                            {errors.lines?.[i]?.qty?.message && <p role="alert" className="mt-1 text-[12px] text-critical">{errors.lines[i]?.qty?.message}</p>}
                          </Td>
                          <Td numeric>
                            <Input aria-label={`Free quantity to pack for ${f.itemName}`} inputMode="decimal" className="w-24 text-right" aria-invalid={Boolean(errors.lines?.[i]?.freeQty)} {...form.register(`lines.${i}.freeQty`)} />
                            {errors.lines?.[i]?.freeQty?.message && <p role="alert" className="mt-1 text-[12px] text-critical">{errors.lines[i]?.freeQty?.message}</p>}
                          </Td>
                        </Tr>
                      );
                    })}
                  </TBody>
                </Table>
                {linesError && (
                  <p role="alert" className="text-[12.5px] text-critical" data-testid="dc-lines-error">
                    {linesError}
                  </p>
                )}
              </>
            )}
          </Card>
        )}
      </FormPage>
      <ConfirmDialog open={leaving} onOpenChange={setLeaving} title="Discard this challan?" description="What you entered will be lost." confirmLabel="Discard" onConfirm={() => router.push(CHALLANS_HREF)} />
    </>
  );
}
