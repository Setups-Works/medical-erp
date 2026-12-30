"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useMemo, useRef, useState } from "react";
import { Controller, useFieldArray, useForm, useWatch, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import type { SupplierClaimDetail, SupplierClaimOptions } from "@marunthagam/api-client";
import { d, fixed } from "@marunthagam/billing-engine";
import { Button, Callout, Card, ConfirmDialog, Field, FormPage, Select, Skeleton, Textarea, formatMoney } from "@marunthagam/ui";
import { CLAIM_DEFAULT_BATCH_NO_MAX, CLAIM_DEFAULT_LINE_NOTES_MAX, CLAIM_DEFAULT_MAX_LINES, CLAIM_DEFAULT_NOTES_MAX, supplierClaimFormFor, type SupplierClaimForm, type SupplierClaimValues } from "@marunthagam/validation";
import { useItemPick } from "@/features/catalog/queries";
import { packText, searchTerm } from "@/features/catalog/utils";
import { useSuppliers } from "@/features/party/queries";
import { GrnPicker } from "@/features/purchase/components/GrnPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useClaim, useClaimOptions, useCreateClaim, useUpdateClaim } from "../claimQueries";
import { CLAIMS_HREF, CLAIM_NOT_BUILT, CLAIM_NUMBER_SERIES_HREF, canEditClaim, claimErrorMessage, isClaimNumberSeriesMissing, parseClaimPrefill, type ClaimPrefill } from "../claimUtils";
import { ClaimLinesGrid, lineAmount } from "./ClaimLinesGrid";

/** Error codes that belong to a field when the API did not say which (it normally sends `field`). */
const CODE_FIELD: Partial<Record<string, string>> = {
  RETURNS_CLAIM_BRANCH_REQUIRED: "branchId",
  RETURNS_CLAIM_BRANCH_INVALID: "branchId",
  RETURNS_CLAIM_TYPE_INVALID: "claimType",
  RETURNS_CLAIM_SUPPLIER_INACTIVE: "supplierId",
  PARTY_SUPPLIER_NOT_FOUND: "supplierId",
  RETURNS_CLAIM_LINES_REQUIRED: "lines",
  RETURNS_CLAIM_TOO_MANY_LINES: "lines",
};

/** The form's starting values: a prefill only fills what the API's own lists offer (an unknown type or branch is left to choose). */
function initialValues(types: { code?: string }[], branches: { id?: string }[], prefill: ClaimPrefill | null): SupplierClaimForm {
  const claimType = types.length === 1 ? (types[0]?.code ?? "") : (types.find((t) => t.code === prefill?.claimType)?.code ?? "");
  const branchId = branches.find((b) => b.id === prefill?.branchId)?.id ?? "";
  const lines = prefill ? [{ itemId: prefill.itemId, itemName: prefill.itemName, batchNo: prefill.batchNo, expiryDate: prefill.expiryDate, qty: prefill.qty, rate: prefill.rate, notes: "" }] : [];
  return { supplierId: "", branchId, claimType, notes: "", lines };
}

const plain = (v: string | undefined) => (v ? d(v).toString() : "");
/** The form filled from a saved claim, to change it. */
const savedValues = (c: SupplierClaimDetail): SupplierClaimForm => ({
  supplierId: c.supplier?.id ?? "", branchId: c.branchId ?? "", claimType: c.claimType ?? "", notes: c.notes ?? "",
  lines: (c.lines ?? []).map((l) => ({ itemId: l.itemId ?? "", itemName: l.itemName ?? "This medicine", batchNo: l.batchNo ?? "", expiryDate: l.expiryDate ?? "", qty: plain(l.qty), rate: plain(l.rate), notes: l.notes ?? "" })),
});

const header = (last: string) => (
  <>
    Purchase /{" "}
    <Link href={CLAIMS_HREF} className="hover:text-ink">
      Supplier return claims
    </Link>{" "}
    / {last}
  </>
);

/**
 * New supplier claim (/purchase/claims/new, RET-04): pick the supplier and what the claim is for (expiry or breakage),
 * add each batch with its expiry, quantity and the rate you want credited, see the running total, and save. The claim
 * starts Open; marking it sent and recording the credit note happen on the list. It is a record only: no stock moves and
 * no voucher is posted. The number comes from the branch's Supplier claim series. Needs returns.claim.manage; the API
 * checks everything again. Ctrl+Enter saves, Esc leaves (asks first when something was entered). Opened from Damage management
 * (?type, branch, item, name, batch, expiry, qty, rate) it starts with that batch as the first line and the type and branch
 * chosen; the supplier is still picked here, and the rate (the batch's cost) can be changed.
 */
export function NewClaimScreen() {
  const permissions = usePermissions();
  const canManage = permissions.has("returns.claim.manage");
  const options = useClaimOptions(canManage);
  const params = useSearchParams();
  const editId = params.get("edit");
  const claim = useClaim(canManage ? editId : null);
  const prefill = parseClaimPrefill(params);
  const denied = !permissions.isPending && !permissions.isError && !canManage;

  if (denied) {
    return (
      <div className="flex flex-col gap-4" data-testid="clm-denied">
        <Callout tone="warning">You don&rsquo;t have permission to raise supplier claims. Ask the business owner if you need it.</Callout>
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
  if (claim.isError) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void claim.refetch()}>Try again</Button>}>
        {problemMessage(claim.error, "Couldn't open this claim.")}
      </Callout>
    );
  }
  if (!options.data || (editId && !claim.data)) return <Skeleton className="h-64" />;
  if (claim.data && !canEditClaim(claim.data.status)) {
    return (
      <Callout tone="warning" action={<Link href={CLAIMS_HREF} className="underline">Back to the claims</Link>}>
        <span data-testid="clm-edit-closed">Claim {claim.data.docNo} can&rsquo;t be edited. It was already sent to the supplier or closed, so it can&rsquo;t be changed.</span>
      </Callout>
    );
  }
  return <NewClaimForm key={claim.data?.id ?? "new"} options={options.data} prefill={prefill} editing={claim.data} />;
}

function NewClaimForm({ options, prefill, editing }: { options: SupplierClaimOptions; prefill: ClaimPrefill | null; editing?: SupplierClaimDetail }) {
  const router = useRouter();
  const permissions = usePermissions();
  const branches = options.branches ?? [];
  const types = options.types ?? [];
  const maxLines = options.maxLines ?? CLAIM_DEFAULT_MAX_LINES;
  const notesMax = options.notesMaxLength ?? CLAIM_DEFAULT_NOTES_MAX;
  const lineNotesMax = options.lineNotesMaxLength ?? CLAIM_DEFAULT_LINE_NOTES_MAX;
  const batchMax = options.batchNoMaxLength ?? CLAIM_DEFAULT_BATCH_NO_MAX;
  const schema = useMemo(
    () => supplierClaimFormFor({ maxLines, notesMaxLength: notesMax, lineNotesMaxLength: lineNotesMax, batchNoMaxLength: batchMax, branchRequired: branches.length > 1 }),
    [maxLines, notesMax, lineNotesMax, batchMax, branches.length],
  );
  const form = useForm<SupplierClaimForm, unknown, SupplierClaimValues>({ resolver: zodResolver(schema), defaultValues: editing ? savedValues(editing) : initialValues(types, branches, prefill) });
  const { fields, append, remove } = useFieldArray({ control: form.control, name: "lines" });
  const { errors, isSubmitting } = form.formState;
  const lines = useWatch({ control: form.control, name: "lines" });
  const notes = useWatch({ control: form.control, name: "notes" });

  const create = useCreateClaim();
  const update = useUpdateClaim();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [seriesError, setSeriesError] = useState<string | null>(null);
  const [leaving, setLeaving] = useState(false);

  // Supplier: search the active suppliers (the first page shows before anything is typed).
  const [supplier, setSupplier] = useState<{ id: string; name: string; code?: string } | null>(editing?.supplier?.id ? { id: editing.supplier.id, name: editing.supplier.name ?? "", code: editing.supplier.code } : null);
  const [supplierText, setSupplierText] = useState("");
  const supplierQ = searchTerm(useDebouncedValue(supplierText));
  const supplierHits = useSuppliers({ q: supplierQ, active: true }, 0);

  // Medicines: search active medicines (2+ letters). The same medicine may be added again for another batch.
  const [medicineText, setMedicineText] = useState("");
  const medicineQ = searchTerm(useDebouncedValue(medicineText));
  const medicineHits = useItemPick(medicineQ);
  const [addError, setAddError] = useState<string | null>(null);
  const medicineInput = useRef<HTMLInputElement | null>(null);
  const focusBatch = (index: number) => requestAnimationFrame(() => document.querySelector<HTMLInputElement>(`[data-testid="clm-lines"] [data-cell="${index}:0"]`)?.focus());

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
      const body = {
        supplierId: v.supplierId,
        branchId: v.branchId || (branches.length === 1 ? branches[0]?.id : undefined),
        claimType: v.claimType,
        notes: v.notes.trim() || undefined,
        lines: v.lines.map((l) => ({ itemId: l.itemId, batchNo: l.batchNo.trim(), expiryDate: l.expiryDate, qty: l.qty, rate: l.rate, notes: l.notes.trim() || undefined })),
      };
      const claim = editing ? await update.mutateAsync({ id: editing.id ?? "", version: editing.version ?? 0, body }) : await create.mutateAsync({ body, idempotencyKey: key.get() });
      key.reset();
      toast.success(`Claim ${claim.docNo} ${editing ? "changed" : "raised"}.`);
      router.push(CLAIMS_HREF);
    } catch (e) {
      if (!isApiError(e)) return setFormError("Couldn't save the claim. Try again.");
      if (e.code === "COMMON_IDEMPOTENCY_MISMATCH") key.reset();
      if (isClaimNumberSeriesMissing(e)) return setSeriesError(claimErrorMessage(e, "Numbering for supplier claims isn't set up."));
      for (const fe of e.fieldErrors) form.setError(fe.field as Path<SupplierClaimForm>, { type: "server", message: fe.message ?? "Check this field." });
      const field = typeof e.problem.field === "string" ? e.problem.field : CODE_FIELD[e.code];
      if (field) return form.setError(field as Path<SupplierClaimForm>, { type: "server", message: claimErrorMessage(e, "Check this field.") });
      setFormError(e.fieldErrors.length > 0 ? "Some details need a fix. Check the highlighted fields." : claimErrorMessage(e, "Couldn't save the claim. Try again."));
    }
  });

  const dirty = editing ? form.formState.isDirty : Boolean(supplier) || fields.length > 0 || Boolean(notes);
  const leave = () => (dirty ? setLeaving(true) : router.push(CLAIMS_HREF));
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;
  const total = fixed((lines ?? []).reduce((sum, l) => sum.plus(lineAmount(l.qty, l.rate) || "0"), d(0)), 4);

  return (
    <>
      <FormPage
        eyebrow={header(editing?.docNo ?? "New")}
        title={editing ? `Edit claim ${editing.docNo}` : "New supplier claim"}
        description="Claim expired or broken stock back from a supplier: list the batches and the rate you want credited."
        onSubmit={(e) => void onSubmit(e)}
        onCancel={leave}
        submitLabel={editing ? "Save changes" : "Save claim"}
        saving={isSubmitting}
        error={formError}
        data-testid="clm-form"
      >
        {seriesError && (
          <Callout
            tone="critical"
            title="Numbering isn't set up"
            action={
              permissions.has("tenancy.numbering.manage") ? (
                <Link href={CLAIM_NUMBER_SERIES_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="clm-series-link">
                  Open Number series
                </Link>
              ) : undefined
            }
          >
            <span data-testid="clm-series-error">{seriesError}</span>
          </Callout>
        )}

        <Card className="flex flex-col gap-4" data-testid="clm-details">
          <h2 className="text-[13.5px] font-medium text-ink">Claim details</h2>
          {supplier ? (
            <div className="flex flex-col gap-1.5" data-testid="clm-supplier">
              <span className="text-[12.5px] font-medium text-ink-2">Supplier</span>
              <div className="flex items-start justify-between gap-3 rounded-tile px-4 py-3 shadow-[inset_0_0_0_1px_var(--line)]">
                <div className="min-w-0">
                  <p className="break-words text-[13.5px] font-medium text-ink" data-testid="clm-supplier-name">
                    {supplier.name}
                  </p>
                  {supplier.code && <p className="mt-0.5 font-mono text-[12px] text-ink-3">{supplier.code}</p>}
                </div>
                <Button type="button" variant="outline" size="sm" onClick={() => { setSupplier(null); form.setValue("supplierId", ""); setSupplierText(""); }} data-testid="clm-supplier-change">
                  Change
                </Button>
              </div>
            </div>
          ) : (
            <GrnPicker
              label="Supplier"
              hint="Search by name, code, GSTIN or phone."
              placeholder="Search a supplier"
              testId="clm-supplier-picker"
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

          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <Field label="Claim for" error={errors.claimType?.message} required>
              <Controller control={form.control} name="claimType" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={types.map((t) => ({ value: t.code ?? "", label: t.label ?? "" }))} placeholder="Choose" />} />
            </Field>
            {branches.length > 1 && !editing && (
              <Field label="Branch" error={errors.branchId?.message} required>
                <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={branches.map((b) => ({ value: b.id ?? "", label: [b.name, b.code].filter(Boolean).join(" · ") }))} placeholder="Choose a branch" />} />
              </Field>
            )}
          </div>
          <Field label="Notes" error={errors.notes?.message} hint={`${notes?.length ?? 0} / ${notesMax}`} optional>
            <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} data-testid="clm-notes" />
          </Field>
        </Card>

        <Card className="flex flex-col gap-4" data-testid="clm-medicines">
          <h2 className="text-[13.5px] font-medium text-ink">Batches claimed</h2>
          <div className="flex flex-col gap-2">
            <GrnPicker
              label="Add a medicine"
              hint="Search by name, salt or code, then press Enter or pick one. Add it again for another batch."
              placeholder="Search a medicine"
              testId="clm-medicine-picker"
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
              <p role="alert" className="text-[12.5px] text-critical" data-testid="clm-add-error">
                {addError}
              </p>
            )}
          </div>
          <ClaimLinesGrid form={form} fields={fields} onRemove={remove} onNeedAnother={() => medicineInput.current?.focus()} disabled={isSubmitting} batchMax={batchMax} lineNotesMax={lineNotesMax} />
          {linesError && (
            <p role="alert" className="text-[12.5px] text-critical" data-testid="clm-lines-error">
              {linesError}
            </p>
          )}
          <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-1 border-t border-line pt-3">
            <span className="text-[12.5px] text-ink-3">
              {fields.length} of {maxLines} lines
            </span>
            <span className="text-[14px] font-medium text-ink">
              Total claimed <span className="ml-2 font-mono tabular-nums" data-testid="clm-total">{formatMoney(total)}</span>
            </span>
          </div>
        </Card>
        <p className="text-[12.5px] text-ink-3" data-testid="clm-form-not-built">
          {CLAIM_NOT_BUILT} {editing ? "The number, the date and the branch stay as they are." : "A claim can be changed until it is sent."}
        </p>
      </FormPage>
      <ConfirmDialog
        open={leaving}
        onOpenChange={setLeaving}
        title="Leave without saving?"
        description={editing ? "Your changes are not saved. The claim stays as it was." : "The claim you started is not saved. It will be lost."}
        confirmLabel="Leave"
        tone="destructive"
        onConfirm={() => router.push(CLAIMS_HREF)}
      />
    </>
  );
}
