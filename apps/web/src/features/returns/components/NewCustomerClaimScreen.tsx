"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useMemo, useRef, useState } from "react";
import { Controller, useFieldArray, useForm, useWatch, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import type { CustomerClaimOptions } from "@marunthagam/api-client";
import { d, fixed } from "@marunthagam/billing-engine";
import { Button, Callout, Card, ConfirmDialog, DatePicker, Field, FormPage, Input, Select, Skeleton, Textarea, formatMoney } from "@marunthagam/ui";
import { CUSTOMER_CLAIM_BREAKAGE_TYPE, CUSTOMER_CLAIM_EXPIRY_TYPE, CLAIM_DEFAULT_BATCH_NO_MAX, CLAIM_DEFAULT_LINE_NOTES_MAX, CLAIM_DEFAULT_MAX_LINES, CLAIM_DEFAULT_NOTES_MAX, CUSTOMER_CLAIM_DEFAULT_INVOICE_REF_MAX, customerClaimFormFor, type CustomerClaimForm, type CustomerClaimPolicy, type CustomerClaimValues } from "@marunthagam/validation";
import { useItemPick } from "@/features/catalog/queries";
import { packText, searchTerm } from "@/features/catalog/utils";
import { useCustomers } from "@/features/party/queries";
import { GrnPicker } from "@/features/purchase/components/GrnPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCreateCustomerClaim, useCustomerClaimOptions } from "../customerClaimQueries";
import { CUSTOMER_CLAIMS_HREF, CUSTOMER_CLAIM_NOT_BUILT, CUSTOMER_CLAIM_NUMBER_SERIES_HREF, customerClaimErrorMessage, isCustomerClaimNumberSeriesMissing, todayIso } from "../customerClaimUtils";
import { lineAmount } from "./ClaimLinesGrid";
import { CustomerClaimLinesGrid } from "./CustomerClaimLinesGrid";

/** Error codes that belong to a field when the API did not say which (it normally sends `field`). */
const CODE_FIELD: Partial<Record<string, string>> = {
  RETURNS_CLAIM_BRANCH_REQUIRED: "branchId",
  RETURNS_CLAIM_BRANCH_INVALID: "branchId",
  RETURNS_CLAIM_TYPE_INVALID: "claimType",
  RETURNS_CUSTOMER_CLAIM_CUSTOMER_INACTIVE: "customerId",
  PARTY_CUSTOMER_NOT_FOUND: "customerId",
  RETURNS_CUSTOMER_CLAIM_INVOICE_REF_INVALID: "invoiceRef",
  RETURNS_CUSTOMER_CLAIM_POLICY_OFF: "claimType",
  RETURNS_CUSTOMER_CLAIM_INVOICE_DATE_REQUIRED: "invoiceDate",
  RETURNS_CUSTOMER_CLAIM_INVOICE_DATE_INVALID: "invoiceDate",
  RETURNS_CLAIM_LINES_REQUIRED: "lines",
  RETURNS_CLAIM_TOO_MANY_LINES: "lines",
};

const header = (
  <>
    Wholesale /{" "}
    <Link href={CUSTOMER_CLAIMS_HREF} className="hover:text-ink">
      Customer claims
    </Link>{" "}
    / New
  </>
);

/**
 * New customer claim (/wholesale/claims/new, WHS-13): pick the customer or retailer and what the claim is for (short
 * supply, damage or rate difference), optionally their bill number, add each medicine with its quantity and the credit
 * per unit, see the running total, and save. The claim starts Open; resolving it with a credit note happens on the list.
 * It is a record only: no stock moves and no credit note is posted. The number comes from the branch's Customer claim
 * series. Needs returns.customerclaim.manage; the API checks everything again. Esc leaves (asks first when something was entered).
 */
export function NewCustomerClaimScreen() {
  const permissions = usePermissions();
  const canManage = permissions.has("returns.customerclaim.manage");
  const options = useCustomerClaimOptions(canManage);
  const denied = !permissions.isPending && !permissions.isError && !canManage;

  if (denied) {
    return (
      <div className="flex flex-col gap-4" data-testid="ccl-denied">
        <Callout tone="warning">You don&rsquo;t have permission to record customer claims. Ask the business owner if you need it.</Callout>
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
        {problemMessage(options.error, "Couldn't open the new claim form.")}
      </Callout>
    );
  }
  if (!options.data) return <Skeleton className="h-64" />;
  return <NewCustomerClaimForm options={options.data} />;
}

function NewCustomerClaimForm({ options }: { options: CustomerClaimOptions }) {
  const router = useRouter();
  const permissions = usePermissions();
  const branches = options.branches ?? [];
  const types = options.types ?? [];
  const maxLines = options.maxLines ?? CLAIM_DEFAULT_MAX_LINES;
  const notesMax = options.notesMaxLength ?? CLAIM_DEFAULT_NOTES_MAX;
  const lineNotesMax = options.lineNotesMaxLength ?? CLAIM_DEFAULT_LINE_NOTES_MAX;
  const batchMax = options.batchNoMaxLength ?? CLAIM_DEFAULT_BATCH_NO_MAX;
  const refMax = options.invoiceRefMaxLength ?? CUSTOMER_CLAIM_DEFAULT_INVOICE_REF_MAX;
  const p = options.policy;
  const policy = useMemo<CustomerClaimPolicy | undefined>(
    () => (p ? { expiryEnabled: p.expiryEnabled ?? false, expiryDaysBefore: p.expiryDaysBefore ?? 0, expiryDaysAfter: p.expiryDaysAfter ?? 0, breakageEnabled: p.breakageEnabled ?? false, breakageDays: p.breakageDays ?? 0 } : undefined),
    [p],
  );
  const schema = useMemo(
    () => customerClaimFormFor({ maxLines, notesMaxLength: notesMax, lineNotesMaxLength: lineNotesMax, batchNoMaxLength: batchMax, invoiceRefMaxLength: refMax, branchRequired: branches.length > 1, policy }),
    [maxLines, notesMax, lineNotesMax, batchMax, refMax, branches.length, policy],
  );
  const form = useForm<CustomerClaimForm, unknown, CustomerClaimValues>({
    resolver: zodResolver(schema),
    defaultValues: { customerId: "", branchId: "", claimType: types.length === 1 ? (types[0]?.code ?? "") : "", invoiceRef: "", invoiceDate: "", notes: "", lines: [] },
  });
  const { fields, append, remove } = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting } = form.formState;
  const lines = useWatch({ control: form.control, name: "lines" });
  const notes = useWatch({ control: form.control, name: "notes" });
  const claimType = useWatch({ control: form.control, name: "claimType" });
  const isExpiry = claimType === CUSTOMER_CLAIM_EXPIRY_TYPE;
  const isBreakage = claimType === CUSTOMER_CLAIM_BREAKAGE_TYPE;

  const create = useCreateCustomerClaim();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [seriesError, setSeriesError] = useState<string | null>(null);
  const [leaving, setLeaving] = useState(false);

  // Customer: search the active customers and retailers (the first page shows before anything is typed).
  const [customer, setCustomer] = useState<{ id: string; name: string; code?: string } | null>(null);
  const [customerText, setCustomerText] = useState("");
  const customerQ = searchTerm(useDebouncedValue(customerText));
  const customerHits = useCustomers({ q: customerQ, active: true }, 0);

  // Medicines: search active medicines (2+ letters). The same medicine may be added again for another batch.
  const [medicineText, setMedicineText] = useState("");
  const medicineQ = searchTerm(useDebouncedValue(medicineText));
  const medicineHits = useItemPick(medicineQ);
  const [addError, setAddError] = useState<string | null>(null);
  const medicineInput = useRef<HTMLInputElement | null>(null);
  const focusBatch = (index: number) => requestAnimationFrame(() => document.querySelector<HTMLInputElement>(`[data-testid="ccl-lines"] [data-cell="${index}:0"]`)?.focus());

  const addMedicine = (id: string) => {
    const item = medicineHits.data?.items?.find((i) => i.id === id);
    if (!item) return;
    if (fields.length >= maxLines) return setAddError(`A claim can have at most ${maxLines} lines. Split it into two claims.`);
    append({ itemId: id, itemName: item.name ?? "This medicine", batchNo: "", expiryDate: "", qty: "", rate: "", notes: "" }, { shouldFocus: false });
    setAddError(null);
    setMedicineText("");
    focusBatch(fields.length);
  };

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setSeriesError(null);
    try {
      const claim = await create.mutateAsync({
        body: {
          customerId: v.customerId,
          branchId: v.branchId || (branches.length === 1 ? branches[0]?.id : undefined),
          claimType: v.claimType,
          invoiceRef: v.invoiceRef.trim() || undefined,
          invoiceDate: isBreakage || v.invoiceDate ? v.invoiceDate || undefined : undefined,
          notes: v.notes.trim() || undefined,
          lines: v.lines.map((l) => ({ itemId: l.itemId, batchNo: l.batchNo.trim() || undefined, expiryDate: isExpiry ? l.expiryDate || undefined : undefined, qty: l.qty, rate: l.rate, notes: l.notes.trim() || undefined })),
        },
        idempotencyKey: key.get(),
      });
      key.reset();
      toast.success(`Claim ${claim.docNo} recorded.`);
      router.push(CUSTOMER_CLAIMS_HREF);
    } catch (e) {
      if (!isApiError(e)) return setFormError("Couldn't save the claim. Try again.");
      if (e.code === "COMMON_IDEMPOTENCY_MISMATCH") key.reset();
      if (isCustomerClaimNumberSeriesMissing(e)) return setSeriesError(customerClaimErrorMessage(e, "Numbering for customer claims isn't set up."));
      for (const fe of e.fieldErrors) form.setError(fe.field as Path<CustomerClaimForm>, { type: "server", message: fe.message ?? "Check this field." });
      const field = typeof e.problem.field === "string" ? e.problem.field : CODE_FIELD[e.code];
      if (field) return form.setError(field as Path<CustomerClaimForm>, { type: "server", message: customerClaimErrorMessage(e, "Check this field.") });
      setFormError(e.fieldErrors.length > 0 ? "Some details need a fix. Check the highlighted fields." : customerClaimErrorMessage(e, "Couldn't save the claim. Try again."));
    }
  });

  const dirty = Boolean(customer) || fields.length > 0 || Boolean(notes);
  const leave = () => (dirty ? setLeaving(true) : router.push(CUSTOMER_CLAIMS_HREF));
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;
  const total = fixed((lines ?? []).reduce((sum, l) => sum.plus(lineAmount(l.qty, l.rate) || "0"), d(0)), 4);

  return (
    <>
      <FormPage
        eyebrow={header}
        title="New customer claim"
        description="Record a claim a customer or retailer made for short supply, damaged goods or a rate difference."
        onSubmit={(e) => void onSubmit(e)}
        onCancel={leave}
        submitLabel="Save claim"
        saving={isSubmitting}
        error={formError}
        data-testid="ccl-form"
      >
        {seriesError && (
          <Callout
            tone="critical"
            title="Numbering isn't set up"
            action={
              permissions.has("tenancy.numbering.manage") ? (
                <Link href={CUSTOMER_CLAIM_NUMBER_SERIES_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="ccl-series-link">
                  Open Number series
                </Link>
              ) : undefined
            }
          >
            <span data-testid="ccl-series-error">{seriesError}</span>
          </Callout>
        )}

        <Card className="flex flex-col gap-4" data-testid="ccl-details">
          <h2 className="text-[13.5px] font-medium text-ink">Claim details</h2>
          {customer ? (
            <div className="flex flex-col gap-1.5" data-testid="ccl-customer">
              <span className="text-[12.5px] font-medium text-ink-2">Customer</span>
              <div className="flex items-start justify-between gap-3 rounded-tile px-4 py-3 shadow-[inset_0_0_0_1px_var(--line)]">
                <div className="min-w-0">
                  <p className="break-words text-[13.5px] font-medium text-ink" data-testid="ccl-customer-name">
                    {customer.name}
                  </p>
                  {customer.code && <p className="mt-0.5 font-mono text-[12px] text-ink-3">{customer.code}</p>}
                </div>
                <Button type="button" variant="outline" size="sm" onClick={() => { setCustomer(null); form.setValue("customerId", ""); setCustomerText(""); }} data-testid="ccl-customer-change">
                  Change
                </Button>
              </div>
            </div>
          ) : (
            <GrnPicker
              label="Customer"
              hint="Search by name, code, GSTIN or phone."
              placeholder="Search a customer or retailer"
              testId="ccl-customer-picker"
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
            <Field label="Claim for" error={errors.claimType?.message} required>
              <Controller control={form.control} name="claimType" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={types.map((t) => ({ value: t.code ?? "", label: t.label ?? "" }))} placeholder="Choose" />} />
            </Field>
            {branches.length > 1 && (
              <Field label="Branch" error={errors.branchId?.message} required>
                <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={branches.map((b) => ({ value: b.id ?? "", label: [b.name, b.code].filter(Boolean).join(" · ") }))} placeholder="Choose a branch" />} />
              </Field>
            )}
            {isBreakage && (
              <Field label="Their bill date" error={errors.invoiceDate?.message} hint={policy ? `Report breakage within ${policy.breakageDays} days of the bill.` : undefined} required>
                <Controller control={form.control} name="invoiceDate" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} max={todayIso()} placeholder="Pick a date" />} />
              </Field>
            )}
            <Field label="Their bill no." error={errors.invoiceRef?.message} hint="The bill the claim is about." optional>
              <Input autoComplete="off" maxLength={refMax + 10} {...form.register("invoiceRef")} data-testid="ccl-invoice-ref" />
            </Field>
          </div>
          {policy && ((isExpiry && !policy.expiryEnabled) || (isBreakage && !policy.breakageEnabled)) && (
            <Callout tone="warning" data-testid="ccl-policy-off">
              {isExpiry ? "Expiry returns" : "Breakage returns"} from retailers are not switched on. Ask the owner to turn them on in Settings, under Returns and claims.
            </Callout>
          )}
          {policy && isExpiry && policy.expiryEnabled && (
            <p className="text-[12.5px] text-ink-3" data-testid="ccl-policy-expiry">
              We take back stock that expires within {policy.expiryDaysBefore} days, or expired up to {policy.expiryDaysAfter} days ago.
            </p>
          )}
          <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${notesMax}`} optional>
            <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="ccl-notes" />
          </Field>
        </Card>

        <Card className="flex flex-col gap-4" data-testid="ccl-medicines">
          <h2 className="text-[13.5px] font-medium text-ink">Medicines claimed</h2>
          <div className="flex flex-col gap-2">
            <GrnPicker
              label="Add a medicine"
              hint="Search by name, salt or code, then press Enter or pick one. Add it again for another batch."
              placeholder="Search a medicine"
              testId="ccl-medicine-picker"
              text={medicineText}
              onTextChange={(t) => { setMedicineText(t); setAddError(null); }}
              hits={medicineQ ? medicineHits.data?.items?.map((i) => ({
                id: i.id ?? "",
                title: i.name ?? "",
                code: i.code,
                detail: [i.manufacturerName, [i.dosageForm, packText(i)].filter(Boolean).join(" · ")].filter(Boolean).join(" · ") || undefined,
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
              <p role="alert" className="text-[12.5px] text-critical" data-testid="ccl-add-error">
                {addError}
              </p>
            )}
          </div>
          <CustomerClaimLinesGrid form={form} fields={fields} onRemove={remove} onNeedAnother={() => medicineInput.current?.focus()} disabled={isSubmitting} batchMax={batchMax} lineNotesMax={lineNotesMax} showExpiry={isExpiry} />
          {linesError && (
            <p role="alert" className="text-[12.5px] text-critical" data-testid="ccl-lines-error">
              {linesError}
            </p>
          )}
          <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-1 border-t border-line pt-3">
            <span className="text-[12.5px] text-ink-3">
              {fields.length} of {maxLines} lines
            </span>
            <span className="text-[14px] font-medium text-ink">
              Total claimed <span className="ml-2 font-mono tabular-nums" data-testid="ccl-total">{formatMoney(total)}</span>
            </span>
          </div>
        </Card>
        <p className="text-[12.5px] text-ink-3" data-testid="ccl-form-not-built">
          {CUSTOMER_CLAIM_NOT_BUILT} A saved claim can&rsquo;t be edited yet; cancel it and record it again.
        </p>
      </FormPage>
      <ConfirmDialog
        open={leaving}
        onOpenChange={setLeaving}
        title="Leave without saving?"
        description="The claim you started is not saved. It will be lost."
        confirmLabel="Leave"
        tone="destructive"
        onConfirm={() => router.push(CUSTOMER_CLAIMS_HREF)}
      />
    </>
  );
}
