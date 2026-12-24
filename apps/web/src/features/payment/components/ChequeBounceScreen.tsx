"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, DatePicker, Field, Input, PageHeader, Select, Skeleton, Textarea, formatDate, formatMoney, isoDateInZone } from "@marunthagam/ui";
import { BOUNCE_NOTE_MAX, chequeBounceForm, type ChequeBounceValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useBounceCheque, useBounceOptions, useChequeBounce, useCustomerBounces, useCustomerReceipt } from "../receiptQueries";
import { RECEIPT_MANAGE } from "../receiptUtils";

/**
 * /finance/receipts/bounce?id=… (ACC-14): the bank returned a customer's cheque. Marking it reverses the receipt (its invoices open
 * again), records the bank's reason and an optional bank charge, flags the customer after the configured number of bounces and tells the
 * people who manage receipts. Needs payment.customer.manage to mark; viewing needs payment.customer.view.
 */
export function ChequeBounceScreen() {
  const id = useSearchParams().get("id") ?? "";
  const permissions = usePermissions();
  const receipt = useCustomerReceipt(id);
  const bounce = useChequeBounce(id);
  const bounced = bounce.data;
  const customerId = receipt.data?.customerId ?? "";
  const history = useCustomerBounces(bounced ? customerId : "");

  return (
    <div className="flex flex-col gap-4" data-testid="cheque-bounce">
      <PageHeader eyebrow="Finance" title="Cheque bounce" description="The bank sent a customer's cheque back: reverse the receipt, reopen its invoices and note the reason." className="mb-0" />
      {id === "" ? (
        <p className="text-[13px] text-ink-3">Open a cheque receipt from <Link href="/finance/receipts/" className="underline">Receipts</Link> and choose Bounced.</p>
      ) : receipt.isPending ? (
        <Skeleton className="h-40" aria-busy="true" />
      ) : receipt.isError ? (
        <Callout tone="critical">{problemMessage(receipt.error, "Couldn't load this receipt.")}</Callout>
      ) : (
        <>
          <Card className="flex flex-col gap-2" data-testid="bounce-receipt">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-[15px] font-medium">{`${receipt.data.docNo} · ${receipt.data.customerName ?? ""}`}</h2>
              <Badge tint={receipt.data.status === "REVERSED" ? "red" : "slate"}>{receipt.data.status === "REVERSED" ? "Reversed" : receipt.data.status === "CLEARED" ? "Cleared" : "Recorded"}</Badge>
            </div>
            <p className="text-[13.5px] text-ink-2">
              {receipt.data.chequeNo ? `Cheque ${receipt.data.chequeNo} · ${receipt.data.chequeBank ?? ""} · dated ${formatDate(receipt.data.chequeDate ?? "")}` : "Not paid by cheque"} · {formatMoney(receipt.data.amount ?? "0")} · received {formatDate(receipt.data.receiptDate ?? "")}
            </p>
          </Card>
          {bounced ? (
            <>
              <Card className="flex flex-col gap-2" data-testid="bounce-result">
                <h2 className="text-[15px] font-medium">Marked as bounced</h2>
                <p className="text-[13.5px] text-ink-2">{`${bounced.reasonLabel} · came back on ${formatDate(bounced.bouncedOn ?? "")}${bounced.note ? ` · ${bounced.note}` : ""}`}</p>
                <p className="text-[13.5px] text-ink-2">{bounced.chargeBilled ? `Bank charge of ${formatMoney(bounced.charge ?? "0")} billed to the customer.` : "No bank charge was billed."} The receipt is reversed and its invoices are open again.</p>
              </Card>
              {history.data?.flagged && (
                <Callout tone="warning" title="Flagged customer" data-testid="bounce-flag">
                  {`${history.data.customerName ?? "This customer"} has ${history.data.count} bounced cheque${history.data.count === 1 ? "" : "s"}. Ask for cash or a demand draft.`}
                </Callout>
              )}
            </>
          ) : bounce.isError && !(isApiError(bounce.error) && bounce.error.code === "BOUNCE_NOT_FOUND") ? (
            <Callout tone="critical">{problemMessage(bounce.error, "Couldn't check whether this cheque bounced.")}</Callout>
          ) : bounce.isPending ? (
            <Skeleton className="h-40" aria-busy="true" />
          ) : !receipt.data.chequeNo ? (
            <Callout tone="warning">Only a receipt paid by cheque can bounce.</Callout>
          ) : receipt.data.status === "REVERSED" ? (
            <Callout tone="warning">This receipt has already been reversed.</Callout>
          ) : !permissions.has(RECEIPT_MANAGE) ? (
            <Callout tone="warning">You don&rsquo;t have permission to mark a cheque as bounced. Ask the business owner.</Callout>
          ) : (
            <BounceForm id={id} version={receipt.data.version ?? 0} />
          )}
        </>
      )}
    </div>
  );
}

function BounceForm({ id, version }: { id: string; version: number }) {
  const options = useBounceOptions();
  const mark = useBounceCheque();
  const form = useForm<ChequeBounceValues>({ resolver: zodResolver(chequeBounceForm), defaultValues: { bouncedOn: isoDateInZone("Asia/Kolkata"), reasonCode: "", note: "", charge: "" } });
  const { errors, isSubmitting } = form.formState;
  const length = form.watch("note").length;

  const onSubmit = form.handleSubmit(async (v) => {
    try {
      await mark.mutateAsync({ id, version, body: { bouncedOn: v.bouncedOn, reasonCode: v.reasonCode, note: v.note.trim() || undefined, charge: v.charge.trim() || undefined } });
      toast.success("Cheque marked as bounced. The receipt is reversed.");
    } catch (e) {
      if (isApiError(e) && e.fieldErrors.length > 0) {
        const message = applyApiError(e, form.setError);
        if (message) form.setError("root", { message });
        return;
      }
      form.setError("root", { message: problemMessage(e, "Couldn't mark the cheque as bounced.") });
    }
  });

  if (options.isPending) return <Skeleton className="h-40" aria-busy="true" />;
  if (options.isError) return <Callout tone="critical">{problemMessage(options.error, "Couldn't load the bounce reasons.")}</Callout>;
  const chargeOn = options.data.chargeEnabled === true;
  return (
    <Card>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="bounce-form">
        <Callout tone="warning">Marking the cheque as bounced reverses this receipt: the customer owes the invoices again. It cannot be undone.</Callout>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="Came back on" required error={errors.bouncedOn?.message}>
            <Controller control={form.control} name="bouncedOn" render={({ field }) => <DatePicker ref={field.ref} value={field.value} onChange={field.onChange} max={isoDateInZone("Asia/Kolkata")} />} />
          </Field>
          <Field label="Reason the bank gave" required error={errors.reasonCode?.message}>
            <Controller control={form.control} name="reasonCode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={(options.data.reasons ?? []).map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))} placeholder="Choose a reason" />} />
          </Field>
        </div>
        {chargeOn && (
          <Field label="Bank charge to bill the customer" error={errors.charge?.message} hint="Leave blank if you are not charging them. GST on this charge is not worked out.">
            <Input inputMode="decimal" autoComplete="off" placeholder="0.00" data-testid="bounce-charge" {...form.register("charge")} />
          </Field>
        )}
        <Field label="Note" error={errors.note?.message} hint={`${length} of ${BOUNCE_NOTE_MAX}`}>
          <Textarea rows={2} maxLength={BOUNCE_NOTE_MAX} data-testid="bounce-note" {...form.register("note")} />
        </Field>
        {errors.root?.message && <Callout tone="critical">{errors.root.message}</Callout>}
        <div className="flex justify-end">
          <Button type="submit" variant="destructive" loading={isSubmitting} data-testid="bounce-submit">Mark as bounced</Button>
        </div>
      </form>
    </Card>
  );
}
