"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useMemo, useRef, useState } from "react";
import { Controller, useFieldArray, useForm, useWatch, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError, type PurchaseReturnOptions } from "@marunthagam/api-client";
import { d, fixed } from "@marunthagam/billing-engine";
import { useTabReport } from "@/features/workTabs/scope";
import { Button, Callout, Card, ConfirmDialog, Field, FormPage, Icon, Input, Segmented, Select, Skeleton, Textarea, formatMoney } from "@marunthagam/ui";
import { RETURN_QTY_PATTERN, RETURN_RATE_PATTERN, purchaseReturnFormFor, type PurchaseReturnForm, type PurchaseReturnValues } from "@marunthagam/validation";
import { setupNeedOf, type SetupNeed, SetupNotice } from "@/components/SetupFix";
import { searchTerm } from "@/features/catalog/utils";
import { BatchPicker } from "@/features/inventory/components/BatchPicker";
import { useDamagedStock } from "@/features/inventory/queries";
import { DAMAGED_PERMISSION, plainQty } from "@/features/inventory/utils";
import { useSuppliers } from "@/features/party/queries";
import { GrnPicker } from "@/features/purchase/components/GrnPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCreateReturn, useReturnOptions } from "../queries";
import { EXPIRY_REPORT_HREF, RETURNS_HREF, SUPPLIER_CLAIMS_HREF, modeReason, returnErrorMessage, returnModeOf, type ReturnMode } from "../utils";

const DAMAGED_HREF = "/inventory/damaged/";

const header = (
  <>
    Purchase /{" "}
    <Link href={RETURNS_HREF} className="hover:text-ink">
      Supplier returns
    </Link>{" "}
    / New
  </>
);

/** Quantity x rate at 4 decimals, empty until both are numbers. The server works it out again. */
const linkClass = "text-ink underline underline-offset-2 hover:text-ink-2";

const lineAmount = (qty: string, rate: string) => (RETURN_QTY_PATTERN.test(qty) && RETURN_RATE_PATTERN.test(rate) ? fixed(d(qty).times(rate), 4) : "");

/**
 * New purchase return (/purchase/returns/new, RET-03): supplier, reason, then the stock batches going back with their
 * quantity and rate. It saves a draft only: no stock leaves, no debit note is raised and no GST is worked out. Needs
 * returns.purchase.manage; the API checks everything again. Ctrl+Enter saves, Esc leaves.
 *
 * `?type=expiry` (RET-04) is the same form for expired batches: the reason is locked to the API's "expired" option and the
 * batch picker lists only expired batches that still have stock. Both are conveniences; the API stays the authority and
 * accepts what it always accepted. An unknown `type` is the normal form.
 */
export function NewReturnScreen() {
  const mode = returnModeOf(useSearchParams().get("type"));
  const permissions = usePermissions();
  const canManage = permissions.has("returns.purchase.manage");
  const options = useReturnOptions(canManage);

  if (!permissions.isPending && !permissions.isError && !canManage) {
    return (
      <div className="flex flex-col gap-4" data-testid="prn-denied">
        <Callout tone="warning">You don&rsquo;t have permission to write purchase returns. Ask the business owner if you need it.</Callout>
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
        {problemMessage(options.error, "Couldn't open the new return form.")}
      </Callout>
    );
  }
  if (!options.data) return <Skeleton className="h-64" />;
  return <NewReturnForm key={mode?.type ?? "normal"} options={options.data} mode={mode} />;
}

function NewReturnForm({ options, mode }: { options: PurchaseReturnOptions; mode: ReturnMode | null }) {
  const router = useRouter();
  const permissions = usePermissions();
  const branches = options.branches ?? [];
  const reasons = options.reasons ?? [];
  const lockedReason = modeReason(reasons, mode);
  // A locked form with no such option can't be saved: say so, never fall back to another reason.
  const reasonMissing = Boolean(mode) && !lockedReason;
  const maxLines = options.maxLines ?? 200;
  const notesMax = options.notesMaxLength ?? 500;
  const schema = useMemo(() => purchaseReturnFormFor({ maxLines, notesMaxLength: notesMax, branchRequired: branches.length > 1 }), [maxLines, notesMax, branches.length]);
  const form = useForm<PurchaseReturnForm, unknown, PurchaseReturnValues>({ resolver: zodResolver(schema), defaultValues: { supplierId: "", branchId: branches.length === 1 ? (branches[0]?.id ?? "") : "", reason: lockedReason?.code ?? "", notes: "", lines: [] } });
  const { fields, append, remove, replace } = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting } = form.formState;
  const lines = useWatch({ control: form.control, name: "lines" });
  const notes = useWatch({ control: form.control, name: "notes" });
  const branchId = useWatch({ control: form.control, name: "branchId" });

  const create = useCreateReturn();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [seriesError, setSeriesError] = useState<string | null>(null);
  const [setupNeed, setSetupNeed] = useState<SetupNeed>("numbering");
  // Damage return: the goods are in damaged stock unless the person says they are still on the shelf (or nothing tells us what is damaged).
  const canSeeDamaged = mode?.type === "damage" && permissions.has(DAMAGED_PERMISSION);
  const [damagedText, setDamagedText] = useState("");
  const damaged = useDamagedStock({ q: searchTerm(useDebouncedValue(damagedText)), branchId: branchId || undefined, view: "ALL" }, 0, canSeeDamaged && Boolean(branchId));
  const [source, setSource] = useState<"damaged" | "shelf">("damaged");
  const hasDamagedStock = canSeeDamaged && Boolean(damaged.data?.movable);
  const fromDamaged = hasDamagedStock && source === "damaged";
  const [leaving, setLeaving] = useState(false);
  const batchInput = useRef<HTMLInputElement>(null);

  const [supplier, setSupplier] = useState<{ id: string; name: string } | null>(null);
  const [supplierText, setSupplierText] = useState("");
  const supplierHits = useSuppliers({ q: searchTerm(useDebouncedValue(supplierText)), active: true }, 0);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setSeriesError(null);
    try {
      const saved = await create.mutateAsync({
        body: {
          supplierId: v.supplierId,
          branchId: v.branchId || undefined,
          reason: v.reason,
          notes: v.notes.trim() || undefined,
          lines: v.lines.map((l) => ({ batchId: l.batchId, qty: l.qty, rate: l.rate })),
          fromDamaged: fromDamaged || undefined,
        },
        idempotencyKey: key.get(),
      });
      key.reset();
      toast.success(`Draft return ${saved.docNo} saved.`);
      router.push(RETURNS_HREF);
    } catch (e) {
      if (!isApiError(e)) return setFormError("Couldn't save the return. Try again.");
      if (e.code === "COMMON_IDEMPOTENCY_MISMATCH") key.reset();
      const missing = setupNeedOf(e);
      if (missing) {
        setSetupNeed(missing);
        return setSeriesError(returnErrorMessage(e, "Numbering for purchase returns isn't set up."));
      }
      for (const fe of e.fieldErrors) form.setError(fe.field as Path<PurchaseReturnForm>, { type: "server", message: fe.message ?? "Check this field." });
      const field = typeof e.problem.field === "string" ? e.problem.field : undefined;
      // A batch problem is shown under the line's quantity: the batch itself has no input.
      if (field) return form.setError(field.replace(/\.batchId$/, ".qty") as Path<PurchaseReturnForm>, { type: "server", message: returnErrorMessage(e, "Check this field.") });
      setFormError(e.fieldErrors.length > 0 ? "Some details need a fix. Check the highlighted fields." : returnErrorMessage(e, "Couldn't save the return. Try again."));
    }
  });

  const dirty = Boolean(supplier) || fields.length > 0 || Boolean(notes);
  useTabReport({ name: supplier?.name, dirty });
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;
  const total = fixed((lines ?? []).reduce((sum, l) => sum.plus(lineAmount(l.qty, l.rate) || "0"), d(0)), 4);

  return (
    <>
      <FormPage
        eyebrow={header}
        title={mode?.title ?? "New purchase return"}
        description={mode?.description ?? "List the batches going back to a supplier. This saves a draft: stock does not change yet."}
        onSubmit={(e) => void onSubmit(e)}
        onCancel={() => (dirty ? setLeaving(true) : router.push(RETURNS_HREF))}
        submitLabel="Save draft"
        canSubmit={!reasonMissing}
        saving={isSubmitting}
        error={formError}
        data-testid="prn-form"
      >
        {seriesError && (
          <SetupNotice
            tone="critical"
            title={setupNeed === "numbering" ? "Numbering isn't set up" : "One thing is missing"} need={setupNeed} branchId={form.getValues("branchId")} onAdded={() => setSeriesError(null)}>
            <span data-testid="prn-series-error">{seriesError}</span>
          </SetupNotice>
        )}

        {reasonMissing && mode && (
          <Callout tone="critical" title={`The "${mode.reasonName}" reason isn't available`}>
            <span data-testid="prn-reason-missing">This return can&rsquo;t be saved because the reason list has no &ldquo;{mode.reasonName}&rdquo; option. Ask the business owner to check the return reasons.</span>
          </Callout>
        )}

        <Card className="flex flex-col gap-4">
          <h2 className="text-[13.5px] font-medium text-ink">Return details</h2>
          {supplier ? (
            <div className="flex items-center justify-between gap-3 rounded-tile px-4 py-3 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="prn-supplier">
              <p className="min-w-0 break-words text-[13.5px] font-medium text-ink">{supplier.name}</p>
              <Button type="button" variant="outline" size="sm" onClick={() => { setSupplier(null); form.setValue("supplierId", ""); setSupplierText(""); }}>
                Change supplier
              </Button>
            </div>
          ) : (
            <GrnPicker
              label="Supplier"
              hint="Search by name, code, GSTIN or phone."
              placeholder="Search a supplier"
              testId="prn-supplier-picker"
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
                setSupplier({ id: s.id, name: s.name ?? "" });
                form.setValue("supplierId", s.id, { shouldValidate: true });
              }}
              required
              fieldError={errors.supplierId?.message}
            />
          )}
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <Field label="Reason" error={errors.reason?.message} hint={mode && !reasonMissing ? `Fixed for ${mode.title.toLowerCase()}s.` : undefined} required>
              <Controller
                control={form.control}
                name="reason"
                render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={reasons.map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))} placeholder="Choose" disabled={Boolean(mode)} />}
              />
            </Field>
            {branches.length > 1 && (
              <Field label="Branch" hint="Changing it clears the batches." error={errors.branchId?.message} required>
                <Controller
                  control={form.control}
                  name="branchId"
                  render={({ field }) => <Select value={field.value} onValueChange={(v) => { field.onChange(v); replace([]); }} options={branches.map((b) => ({ value: b.id ?? "", label: [b.name, b.code].filter(Boolean).join(" · ") }))} placeholder="Choose a branch" />}
                />
              </Field>
            )}
          </div>
          <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${notesMax}`} optional>
            <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="prn-notes" />
          </Field>
        </Card>

        <Card className="flex flex-col gap-4">
          <h2 className="text-[13.5px] font-medium text-ink">{mode?.expiredOnly ? "Expired batches going back" : mode ? "Damaged batches going back" : "Batches going back"}</h2>
          {mode?.expiredOnly && (
            <p className="text-[12.5px] text-ink-3" data-testid="prn-expiry-note">
              Only expired batches that still have stock are listed. See all expiring stock in the{" "}
              <Link href={EXPIRY_REPORT_HREF} className={linkClass}>
                Expiry report
              </Link>
              . Tracking the supplier&rsquo;s credit note is on{" "}
              <Link href={SUPPLIER_CLAIMS_HREF} className={linkClass}>
                Supplier claims
              </Link>
              .
            </p>
          )}
          {mode && !mode.expiredOnly && (
            <p className="text-[12.5px] text-ink-3" data-testid="prn-damage-note">
              Goods already written off as damaged, or returned by a customer, are in{" "}
              <Link href={DAMAGED_HREF} className={linkClass}>
                damaged stock
              </Link>
              . Tracking the supplier&rsquo;s credit note is on{" "}
              <Link href={SUPPLIER_CLAIMS_HREF} className={linkClass}>
                Supplier claims
              </Link>
              .
            </p>
          )}
          {hasDamagedStock && (
            <Segmented
              aria-label="Where the goods are"
              value={source}
              onValueChange={(v) => {
                setSource(v as "damaged" | "shelf");
                replace([]);
              }}
              options={[
                { value: "damaged", label: "In damaged stock" },
                { value: "shelf", label: "Still on the shelf" },
              ]}
            />
          )}
          {!branchId ? (
            <p className="text-[13px] text-ink-3">Choose the branch first.</p>
          ) : canSeeDamaged && damaged.isPending ? (
            <Skeleton className="h-10" />
          ) : fromDamaged ? (
            <GrnPicker
              label="Damaged batch"
              hint="Search by medicine, code or batch number."
              placeholder="Search damaged stock"
              testId="prn-damaged-picker"
              text={damagedText}
              onTextChange={setDamagedText}
              hits={damaged.data?.items
                ?.filter((l) => !(lines ?? []).some((x) => x.batchId === l.batchId))
                .map((l) => ({ id: l.batchId ?? "", title: l.itemName ?? "", code: l.batchNo, detail: `${plainQty(l.damagedQty)} damaged` }))}
              searching={damaged.isFetching}
              active
              error={damaged.isError ? problemMessage(damaged.error, "Couldn't load the damaged stock.") : null}
              emptyText="No damaged batch to add."
              onPick={(id) => {
                const l = damaged.data?.items?.find((x) => x.batchId === id);
                if (!l?.batchId || fields.length >= maxLines) return;
                setDamagedText("");
                append({ batchId: l.batchId, itemName: l.itemName ?? "This medicine", batchNo: l.batchNo ?? "", onHand: plainQty(l.damagedQty), qty: "", rate: "" }, { focusName: `lines.${fields.length}.qty` });
              }}
            />
          ) : (
            <BatchPicker
              branchId={branchId}
              taken={new Set((lines ?? []).map((l) => l.batchId))}
              inputRef={batchInput}
              expiredOnly={mode?.expiredOnly}
              emptyText={mode?.emptyPickerText}
              onPick={(b) => {
                if (!b.batchId || fields.length >= maxLines) return;
                append({ batchId: b.batchId, itemName: b.itemName ?? "This medicine", batchNo: b.batchNo ?? "", onHand: d(b.qty || "0").toString(), qty: "", rate: "" }, { focusName: `lines.${fields.length}.qty` });
              }}
            />
          )}
          {fields.length > 0 && (
            <ul className="flex flex-col divide-y divide-line border-t border-line" data-testid="prn-lines">
              {fields.map((f, i) => {
                const amount = lineAmount(lines?.[i]?.qty ?? "", lines?.[i]?.rate ?? "");
                return (
                  <li key={f.id} className="grid items-start gap-3 py-3 sm:grid-cols-[minmax(0,1fr)_8rem_9rem_8rem_auto]">
                    <div className="min-w-0">
                      <p className="break-words text-[13.5px] font-medium text-ink">{f.itemName}</p>
                      <p className="mt-0.5 text-[12px] text-ink-3">
                        Batch <span className="font-mono">{f.batchNo}</span> · {f.onHand} {fromDamaged ? "damaged" : "on hand"}
                      </p>
                    </div>
                    <Field label="Quantity" error={errors.lines?.[i]?.qty?.message} required>
                      <Input inputMode="decimal" autoComplete="off" className="text-right" {...form.register(`lines.${i}.qty`)} data-testid="prn-qty" />
                    </Field>
                    <Field label="Rate before GST (₹)" error={errors.lines?.[i]?.rate?.message} required>
                      <Input inputMode="decimal" autoComplete="off" className="text-right" {...form.register(`lines.${i}.rate`)} data-testid="prn-rate" />
                    </Field>
                    <div className="flex flex-col gap-1.5 text-right">
                      <span className="text-[12.5px] font-medium text-ink-2">Amount</span>
                      <span className="font-mono text-[13.5px] tabular-nums text-ink" data-testid="prn-amount">
                        {amount ? formatMoney(amount) : "—"}
                      </span>
                    </div>
                    <Button type="button" variant="ghost" size="icon" onClick={() => remove(i)} aria-label={`Remove ${f.itemName} batch ${f.batchNo}`} data-testid="prn-remove">
                      <Icon name="trash" />
                    </Button>
                  </li>
                );
              })}
            </ul>
          )}
          {linesError && (
            <p role="alert" className="text-[12.5px] text-critical" data-testid="prn-lines-error">
              {linesError}
            </p>
          )}
          <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-1 border-t border-line pt-3">
            <span className="text-[12.5px] text-ink-3">
              {fields.length} of {maxLines} lines
            </span>
            <span className="text-[14px] font-medium text-ink">
              Total before GST{" "}
              <span className="ml-2 font-mono tabular-nums" data-testid="prn-total">
                {formatMoney(total)}
              </span>
            </span>
          </div>
        </Card>
        <p className="text-[12.5px] text-ink-3">
          A draft does not take stock out, raise a debit note or work out GST; posting it does. A saved draft can&rsquo;t be edited; cancel it and write it again.
        </p>
      </FormPage>
      <ConfirmDialog
        open={leaving}
        onOpenChange={setLeaving}
        title="Leave without saving?"
        description="The return you started is not saved. It will be lost."
        confirmLabel="Leave"
        tone="destructive"
        onConfirm={() => router.push(RETURNS_HREF)}
      />
    </>
  );
}
