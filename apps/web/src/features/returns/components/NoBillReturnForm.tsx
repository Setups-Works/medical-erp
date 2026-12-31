"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useMemo, useState } from "react";
import { Controller, useFieldArray, useForm, useWatch, type Path } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { toast } from "sonner";
import { isApiError, type SalesReturnOptions } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, ConfirmDialog, Field, Input, Select, Textarea, formatDate, formatMoney } from "@marunthagam/ui";
import { noBillReturnFormFor, type NoBillReturnForm as FormValues, type NoBillReturnValues } from "@marunthagam/validation";
import { DocumentForm, countProblems } from "@/components/DocumentForm";
import { DocumentLines } from "@/components/DocumentLines";
import { DocumentTotals } from "@/components/DocumentTotals";
import { LinesTable } from "@/components/LinesTable";
import { searchTerm } from "@/features/catalog/utils";
import { GrnPicker } from "@/features/purchase/components/GrnPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { useStoredBranch } from "@/stores/activeBranch";
import { useCreateNoBillReturn, useNoBillGoods } from "../salesReturnQueries";
import { NEW_SALES_RETURN_HREF, SALES_RETURNS_HREF, estimatedLineRefund, estimatedRefundTotal, plainNumber, restockChoiceLabel, salesReturnErrorMessage, salesReturnHref } from "../salesReturnUtils";

/**
 * A return without the bill (RET-09), when the shop allows it: what this branch sold lately stands in for the bill. The
 * API says what may come back, how much and at what price, and checks it all again. It saves a draft; a manager posts it.
 */
export function NoBillReturnForm({ options }: { options: SalesReturnOptions }) {
  const router = useRouter();
  const branches = options.branches ?? [];
  const stored = useStoredBranch();
  const [chosen, setChosen] = useState<string | null>(null);
  const branchId = chosen ?? branches.find((b) => b.id === stored)?.id ?? (branches.length === 1 ? branches[0]?.id : undefined) ?? "";
  const maxLines = options.maxLines ?? 200;
  const notesMax = options.notesMaxLength ?? 500;
  const restockStates = options.restockStates ?? [];
  const schema = useMemo(() => noBillReturnFormFor({ maxLines, notesMaxLength: notesMax }), [maxLines, notesMax]);
  const form = useForm<FormValues, unknown, NoBillReturnValues>({ resolver: zodResolver(schema), defaultValues: { customerName: "", reasonCode: "", notes: "", sealed: false, lines: [] } });
  const { fields, append, remove, replace } = useFieldArray({ control: form.control, name: "lines" });
  const lines = useWatch({ control: form.control, name: "lines" });
  const { errors, isSubmitting, isDirty } = form.formState;
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const goods = useNoBillGoods(branchId, q);
  const create = useCreateNoBillReturn();
  const key = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [pickError, setPickError] = useState<string | null>(null);
  const [leaving, setLeaving] = useState(false);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      const saved = await create.mutateAsync({
        body: { branchId, customerName: v.customerName, reasonCode: v.reasonCode, notes: v.notes.trim() || undefined, sealed: v.sealed, lines: v.lines.map((l) => ({ batchId: l.batchId, qty: l.qty, restockState: l.restockState })) },
        idempotencyKey: key.get(),
      });
      key.reset();
      toast.success(`Draft return ${saved.returnNo} saved.`);
      router.push(salesReturnHref(saved.id ?? ""));
    } catch (e) {
      if (!isApiError(e)) return setFormError("Couldn't save the return. Try again.");
      if (e.code === "COMMON_IDEMPOTENCY_MISMATCH") key.reset();
      const field = typeof e.problem.field === "string" ? e.problem.field.replace(/\[(\d+)\]/, ".$1").replace(/\.batchId$/, ".qty") : "";
      const message = salesReturnErrorMessage(e, "Couldn't save the return. Try again.");
      if (field && (field in v || /^lines\.\d+\.(qty|restockState)$/.test(field))) return form.setError(field as Path<FormValues>, { type: "server", message });
      setFormError(message);
    }
  });
  useGridShortcuts({ save: () => void onSubmit() }, !leaving && !isSubmitting);

  const estimates = fields.map((f, i) => estimatedLineRefund(lines?.[i]?.qty ?? "", f.refundEach, "0"));
  const linesError = errors.lines?.message ?? errors.lines?.root?.message;

  return (
    <>
      <DocumentForm
        eyebrow={
          <>
            Sales / <Link href={SALES_RETURNS_HREF} className="hover:text-ink">Sales returns</Link> / New
          </>
        }
        title="Return without the bill"
        onSubmit={(e) => void onSubmit(e)}
        onCancel={() => (isDirty ? setLeaving(true) : router.push(NEW_SALES_RETURN_HREF))}
        submitLabel="Save as draft"
        saving={isSubmitting}
        dirty={isDirty}
        problems={countProblems(errors)}
        keys="Enter next cell · ↑ ↓ line"
        error={formError}
        data-testid="nbr-form"
      >
        <Callout tone="warning">
          Look for the bill first: with it, the GST on the sale is taken back too. Without it, only sealed medicines that need no prescription and no cold storage come back, sold here in the last {options.noBillDays} days.
        </Callout>
        <Card className="grid items-start gap-x-4 gap-y-3.5 sm:grid-cols-2">
          <Field label="Brought back by" error={errors.customerName?.message} required>
            <Input autoComplete="off" maxLength={200} {...form.register("customerName")} data-testid="nbr-customer" />
          </Field>
          <Field label="Reason" error={errors.reasonCode?.message} required>
            <Controller control={form.control} name="reasonCode" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={(options.reasons ?? []).map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))} placeholder="Choose" />} />
          </Field>
        </Card>

        <Card className="flex flex-col gap-2">
          {branches.length > 1 && (
            <Field label="Branch" hint="Changing it clears the lines." required className="sm:max-w-sm">
              <Select value={branchId} onValueChange={(v) => { setChosen(v); replace([]); setPickError(null); }} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} placeholder="Choose a branch" />
            </Field>
          )}
          <GrnPicker
            disabled={!branchId}
            label="Medicine"
            hint={`Sold by ${branches.find((b) => b.id === branchId)?.name ?? "this branch"} in the last ${options.noBillDays ?? ""} days. Search by name or batch number.`}
            placeholder="Search what was sold"
            testId="nbr-picker"
            text={text}
            onTextChange={(t) => {
              setText(t);
              setPickError(null);
            }}
            hits={goods.data?.items?.map((g) => ({
              id: g.batchId ?? "",
              title: g.itemName ?? "",
              code: g.batchNo,
              detail: [`${plainNumber(g.available)} can come back`, `${formatMoney(g.refundEach)} each`, g.expiryDate ? `expires ${formatDate(g.expiryDate)}` : null].filter(Boolean).join(" · "),
              blocked: g.problem ?? undefined,
            }))}
            searching={goods.isFetching}
            active={Boolean(q)}
            error={goods.isError ? salesReturnErrorMessage(goods.error, "Couldn't search what was sold.") : null}
            emptyText="Not sold here in these days. Ask for the bill."
            onPick={(id) => {
              const g = goods.data?.items?.find((x) => x.batchId === id);
              if (!g?.batchId) return;
              if (g.problem) return setPickError(`${g.itemName}: ${g.problem}`);
              if (fields.some((f) => f.batchId === id)) return setPickError(`${g.itemName}, batch ${g.batchNo}, is already on the return.`);
              if (fields.length >= maxLines) return setPickError(`A return can have at most ${maxLines} lines.`);
              setText("");
              append(
                { batchId: g.batchId, itemName: g.itemName ?? "", batchNo: g.batchNo ?? "", available: g.available ?? "0", refundEach: g.refundEach ?? "0", qty: "", restockState: restockStates.includes("PENDING") ? "PENDING" : (restockStates[0] ?? "") },
                { focusName: `lines.${fields.length}.qty` },
              );
            }}
          />
          {pickError && <p role="alert" className="text-[12.5px] text-critical" data-testid="nbr-pick-error">{pickError}</p>}
        </Card>

        <DocumentLines
          heading="What is coming back"
          count={`${fields.length} of up to ${maxLines} lines`}
          empty={fields.length === 0 ? { title: "Search a medicine above to add it." } : undefined}
          error={linesError && <span data-testid="nbr-lines-error">{linesError}</span>}
        >
          <LinesTable
            label="Medicines coming back"
            data-testid="nbr-lines"
            rowTestId="nbr-line"
            rows={fields}
            getKey={(f) => f.id}
            columns={[
              {
                key: "item",
                header: "Item",
                cell: (f) => (
                  <>
                    <span className="block">{f.itemName}</span>
                    <span className="block text-[12px] font-normal text-ink-3">
                      Batch <span className="font-mono">{f.batchNo}</span> · {plainNumber(f.available)} can come back · {formatMoney(f.refundEach)} each
                    </span>
                  </>
                ),
              },
              {
                key: "qty",
                header: "Quantity",
                numeric: true,
                cell: (f, i) => (
                  <>
                    <Input inputMode="decimal" autoComplete="off" aria-label={`Quantity of ${f.itemName}`} aria-invalid={errors.lines?.[i]?.qty ? true : undefined} className="w-24 text-right" {...form.register(`lines.${i}.qty`)} data-testid="nbr-qty" />
                    {errors.lines?.[i]?.qty?.message && <p role="alert" className="mt-1 font-sans text-[12px] text-critical">{errors.lines[i]?.qty?.message}</p>}
                  </>
                ),
              },
              {
                key: "stock",
                header: "Stock",
                cell: (f, i) => (
                  <Controller control={form.control} name={`lines.${i}.restockState`} render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={restockStates.map((s) => ({ value: s, label: restockChoiceLabel(s) }))} aria-label={`Stock for ${f.itemName}`} className="min-w-40" />} />
                ),
              },
              { key: "amount", header: "Refund", numeric: true, cell: (_, i) => <span className="font-medium">{estimates[i] ? formatMoney(estimates[i]) : "—"}</span> },
              { key: "remove", header: "", cell: (f, i) => <Button type="button" variant="ghost" size="sm" aria-label={`Remove ${f.itemName}`} onClick={() => remove(i)}>Remove</Button> },
            ]}
          />
        </DocumentLines>

        <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_400px]">
          <Card className="flex flex-col gap-3.5">
            <label className="flex items-start gap-2 text-[13.5px] text-ink">
              <Checkbox {...form.register("sealed")} data-testid="nbr-sealed" />
              Every pack is sealed. I looked at each one.
            </label>
            {errors.sealed?.message && <p role="alert" className="text-[12px] text-critical">{errors.sealed.message}</p>}
            <Field label="Notes" error={errors.notes?.message} optional>
              <Textarea rows={2} maxLength={notesMax + 50} {...form.register("notes")} />
            </Field>
          </Card>
          <DocumentTotals label="Refund" value={formatMoney(estimatedRefundTotal(estimates))} valueTestId="nbr-total" note="The last price paid here, never above the MRP. No GST is taken back: a GST credit note must name its bill." />
        </div>
        <p className="text-[12.5px] text-ink-3">This saves a draft. Someone who may post returns without a bill checks it and pays it out.</p>
      </DocumentForm>
      <ConfirmDialog open={leaving} onOpenChange={setLeaving} title="Leave without saving?" description="The return you started is not saved. It will be lost." confirmLabel="Leave" tone="destructive" onConfirm={() => router.push(NEW_SALES_RETURN_HREF)} />
    </>
  );
}
