"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useRouter } from "next/navigation";
import { useRef, useState } from "react";
import { Controller, useFieldArray, useForm } from "react-hook-form";
import { toast } from "sonner";
import { isApiError, type PickableBatch } from "@marunthagam/api-client";
import { Badge, Callout, Card, DocumentGrid, Field, FormPage, Input, Select, Textarea, formatDate, type GridColumn } from "@marunthagam/ui";
import { ADJUSTMENT_MAX_LINES, ADJUSTMENT_NOTE_MAX, adjustmentForm, type AdjustmentForm, type AdjustmentValues } from "@marunthagam/validation";
import { setupNeedOf, type SetupNeed, SetupNotice } from "@/components/SetupFix";
import { usePermissions } from "@/hooks/usePermissions";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { applyApiError } from "@/lib/problem";
import { useAdjustmentReasons, useCreateAdjustment } from "../queries";
import { ADJUSTMENTS_HREF, ADJUSTMENT_CREATE, RULE_SOMEONE_ELSE, adjustmentProblem, directionHint, exceedsOnHand, expiryBadge, fitsDirection, formatQty } from "../utils";
import { useGridShortcuts } from "@/hooks/useGridShortcuts";
import { BatchPicker } from "./BatchPicker";

type LineField = { id: string; batchId: string; qtyChange: string };

/**
 * New stock adjustment (/inventory/adjustments/new): pick a reason (from the API), write a note, add the batches and the
 * signed change for each (negative takes stock out, positive adds). All batches must be in one branch. Saving sends it for
 * approval: stock changes only when someone else approves. One Idempotency-Key per open form, so a retry never writes it
 * twice. The grid is keyboard-first: Enter moves to the next line (or back to the batch search on the last), ↑ ↓ change line,
 * Ctrl+Delete removes the line. Needs inventory.adjustment.create.
 */
export function NewAdjustmentScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const reasons = useAdjustmentReasons();
  const create = useCreateAdjustment();
  const idem = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [setupNeed, setSetupNeed] = useState<SetupNeed | undefined>();
  // What the person picked, to show each line (the form itself holds only batchId and the change).
  const [picked, setPicked] = useState<Record<string, PickableBatch>>({});
  const pickerRef = useRef<HTMLInputElement>(null);
  const gridRef = useRef<HTMLDivElement>(null);
  const form = useForm<AdjustmentForm, unknown, AdjustmentValues>({ resolver: zodResolver(adjustmentForm), defaultValues: { reasonCode: "", note: "", lines: [] } });
  const lines = useFieldArray({ control: form.control, name: "lines" });
  const { errors } = form.formState;
  const reasonCode = form.watch("reasonCode");
  const noteLength = form.watch("note").length;
  const reasonList = reasons.data?.items ?? [];
  const direction = reasonList.find((r) => r.code === reasonCode)?.direction;
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(ADJUSTMENT_CREATE);
  const leave = () => router.push(ADJUSTMENTS_HREF);
  // F2 item search (the batch picker), F10 save (KEYBOARD_SHORTCUTS.md, Transaction grids). Called before the denied
  // return so the hook count never changes; the ref points at the submit defined below.
  const submitRef = useRef<() => void>(() => undefined);
  useGridShortcuts({ item: () => pickerRef.current?.focus(), save: () => submitRef.current() }, !denied);

  const header = { eyebrow: "Inventory", title: "New stock adjustment", description: "Change the stock of a batch with a reason. " + RULE_SOMEONE_ELSE };
  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        <h1 className="font-display text-[22px] font-semibold text-ink">{header.title}</h1>
        <Callout tone="warning">You don&rsquo;t have permission to write stock adjustments. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const watched = form.watch("lines");
  const branchOfLines = watched.length > 0 ? picked[watched[0]?.batchId ?? ""] : undefined;
  const taken = new Set(watched.map((l) => l.batchId));

  const addBatch = (b: PickableBatch) => {
    if (!b.batchId || taken.has(b.batchId) || lines.fields.length >= ADJUSTMENT_MAX_LINES) return;
    setPicked((p) => ({ ...p, [b.batchId as string]: b }));
    const row = lines.fields.length;
    lines.append({ batchId: b.batchId, qtyChange: "" });
    // The new line's change box takes the focus once it has rendered, so a batch is picked and its quantity typed without the mouse.
    setTimeout(() => gridRef.current?.querySelector<HTMLElement>(`td[data-cell="${row}:0"] input`)?.focus(), 0);
  };

  /** The checks the API repeats (it has the last word): fits the reason's direction, a decrease fits what is on hand. */
  const localProblems = (values: AdjustmentValues): boolean => {
    let bad = false;
    values.lines.forEach((l, i) => {
      const batch = picked[l.batchId];
      if (!fitsDirection(direction, l.qtyChange)) {
        form.setError(`lines.${i}.qtyChange`, { type: "direction", message: direction === "DECREASE" ? "This reason takes stock out: use a negative number." : "This reason adds stock: use a positive number." });
        bad = true;
      } else if (exceedsOnHand(l.qtyChange, batch?.qty)) {
        form.setError(`lines.${i}.qtyChange`, { type: "onhand", message: `Only ${formatQty(batch?.qty) || "0"} on hand in this batch.` });
        bad = true;
      }
    });
    return bad;
  };

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    setSetupNeed(undefined);
    if (localProblems(v)) return;
    try {
      const done = await create.mutateAsync({ body: { reasonCode: v.reasonCode, note: v.note, lines: v.lines.map((l) => ({ batchId: l.batchId, qtyChange: l.qtyChange })) }, idempotencyKey: idem.get() });
      idem.reset();
      toast.success(`${done.docNo ?? "Adjustment"} sent for approval. Stock changes when someone else approves it.`);
      leave();
    } catch (e) {
      // A refused request was not stored, so a corrected retry is a new intent; a network failure keeps the key.
      if (isApiError(e) && e.status < 500 && e.code !== "NETWORK_ERROR") idem.reset();
      setSetupNeed(setupNeedOf(e));
      const mapped = isApiError(e) ? adjustmentProblem(e.code, e.detail) : undefined;
      setFormError(mapped ?? applyApiError(e, form.setError));
    }
  });
  submitRef.current = () => void onSubmit();

  const columns: GridColumn<LineField>[] = [
    {
      key: "line",
      header: "Batch and change",
      cell: (row, i) => {
        const b = picked[row.batchId];
        const expiry = expiryBadge(b?.expiryState);
        const fieldError = errors.lines?.[i]?.qtyChange?.message ?? errors.lines?.[i]?.batchId?.message;
        return (
          <div className="flex flex-col gap-1 py-1 sm:flex-row sm:items-start sm:gap-3" data-testid="adjustment-new-line">
            <div className="min-w-0 flex-1 py-1">
              <span className="block truncate text-[13.5px] text-ink">{b?.itemName}</span>
              <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
                <span>
                  Batch <span className="font-mono">{b?.batchNo}</span>
                </span>
                <span>{b?.expiryDate ? `Expires ${formatDate(b.expiryDate)}` : "No expiry"}</span>
                <span>{formatQty(b?.qty) || "0"} on hand</span>
                {expiry && <Badge tint={expiry.tint}>{expiry.label}</Badge>}
              </span>
            </div>
            <div className="flex flex-col gap-1 sm:w-40">
              <Input
                inputMode="decimal"
                autoComplete="off"
                aria-label={`Change for ${b?.itemName ?? "batch"} batch ${b?.batchNo ?? ""}`}
                aria-invalid={fieldError ? true : undefined}
                placeholder="-3 or 5"
                data-testid="adjustment-qty"
                {...form.register(`lines.${i}.qtyChange`)}
              />
              {fieldError && (
                <span role="alert" className="text-[12px] text-critical">
                  {fieldError}
                </span>
              )}
            </div>
          </div>
        );
      },
    },
  ];

  return (
    <FormPage {...header} error={setupNeed ? null : formError} onSubmit={(e) => void onSubmit(e)} submitLabel="Send for approval" onCancel={leave} saving={create.isPending} data-testid="adjustment-form">
      {setupNeed && formError && <SetupNotice tone="critical" need={setupNeed} onAdded={() => setSetupNeed(undefined)}>{formError}</SetupNotice>}
      <Card className="flex flex-col gap-4 p-4">
        <div className="grid gap-4 md:grid-cols-2">
          <Field label="Reason" error={errors.reasonCode?.message} hint={reasonCode ? directionHint(direction) : undefined} required>
            <Controller
              control={form.control}
              name="reasonCode"
              render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={reasonList.map((r) => ({ value: r.code ?? "", label: r.label ?? "" }))} placeholder={reasons.isPending ? "Loading reasons…" : "Choose a reason"} />}
            />
          </Field>
          <Field label="Note" error={errors.note?.message} hint={`${noteLength} of ${ADJUSTMENT_NOTE_MAX}`} required>
            <Textarea rows={2} maxLength={ADJUSTMENT_NOTE_MAX} placeholder="What happened, in a few words" data-testid="adjustment-note" {...form.register("note")} />
          </Field>
        </div>
        {reasons.isError && <Callout tone="critical">Couldn&rsquo;t load the reasons. Reload the page to try again.</Callout>}
      </Card>

      <Card className="flex flex-col gap-3 p-4">
        <div>
          <h2 className="font-display text-[15px] font-semibold text-ink">Batches</h2>
          <p className="text-[12.5px] text-ink-3" data-testid="adjustment-branch-rule">
            {branchOfLines?.branchName ? `All batches must be in one branch. This adjustment is for ${branchOfLines.branchName}, so only its batches are listed.` : "All batches must be in one branch. The first batch you add decides the branch."}
          </p>
        </div>
        <BatchPicker branchId={branchOfLines?.branchId} taken={taken} onPick={addBatch} inputRef={pickerRef} />
        {typeof errors.lines?.message === "string" && (
          <p role="alert" className="text-[12.5px] text-critical" data-testid="adjustment-lines-error">
            {errors.lines.message}
          </p>
        )}
        {errors.lines?.root?.message && (
          <p role="alert" className="text-[12.5px] text-critical">
            {errors.lines.root.message}
          </p>
        )}
        {lines.fields.length > 0 && (
          <div ref={gridRef}>
            <DocumentGrid<LineField>
              rows={lines.fields as LineField[]}
              getKey={(r) => r.id}
              columns={columns}
              onAddRow={() => pickerRef.current?.focus()}
              onRemoveRow={(i) => lines.remove(i)}
              label="Adjustment lines"
              addLabel="Add a batch"
              data-testid="adjustment-grid"
            />
          </div>
        )}
      </Card>
    </FormPage>
  );
}
