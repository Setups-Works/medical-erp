"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import Link from "next/link";
import { useState } from "react";
import { Controller, useForm, type FieldPath } from "react-hook-form";
import { Button, Callout, Card, Checkbox, ConfirmDialog, Field, FilterBar, Input, PageHeader, SearchInput, Segmented, Select, SuggestInput } from "@marunthagam/ui";
import { bulkUpdateForm, type BulkItemFieldKey, type BulkUpdateForm, type BulkUpdateValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import {
  BULK_ITEM_FIELDS,
  FIELD_LABELS,
  apiFieldErrors,
  bulkMessage,
  bulkProblemKind,
  bulkStatusMeta,
  categoryChoices,
  changedFieldsText,
  emptyBulkForm,
  medicineCount,
  requestFromForm,
  requestKey,
  type BulkJob,
  type BulkPreview,
} from "../bulk";
import { useCategories, useItemOptions } from "../queries";
import { usePreviewBulk, useStartBulk } from "../bulkQueries";
import { ANY, MIN_SEARCH, NO_SCHEDULE } from "../utils";
import { BulkJobsList } from "./BulkJobsList";
import { BulkPreviewPanel } from "./BulkPreviewPanel";

const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;

/** Hints per field: what a blank box does is the one thing people get wrong. */
const HINTS: Record<BulkItemFieldKey, string> = {
  hsnCode: "4, 6 or 8 digits. Leave blank to clear the HSN code.",
  brand: "Leave blank to clear the brand.",
  dosageForm: "Pick one or type a new one. Leave blank to clear the dosage form.",
  category: "One of your categories. Choose No category to clear it.",
  maxDiscountPct: "0 to 100. The most anyone may give on these medicines. Leave blank for no limit.",
};

/** Things people look for here that belong to a branch, a price list or a customer, not to the medicine. */
const ELSEWHERE = [
  { label: "Rack", why: "set per branch, many medicines at once", href: "/inventory/racks/" },
  { label: "Reorder level", why: "set per branch", href: "/inventory/low-stock/" },
  { label: "Price list", why: "each list holds its own prices", href: "/wholesale/price-lists/" },
  { label: "Salesman", why: "belongs to a customer", href: "/masters/customers/" },
];
/** Select has no empty value: this stands for "clear the category". */
const NO_CATEGORY = "NONE";

type Shown = { key: string; preview: BulkPreview };
type Notice = { tone: "success" | "warning" | "critical"; text: string; job?: BulkJob };

/**
 * /masters/bulk-update (PLT-25): change HSN code, brand, dosage form, category or maximum discount on many medicines at once. Pick the medicines
 * (the Medicine list's filters), tick the fields and give one new value each (blank clears), preview, then apply.
 * Above the approval threshold the update waits for a different owner. A preview belongs to one exact selection and
 * change: touching either makes it stale and the Apply button waits for a new preview. The rules shown here are the
 * API's; the API checks everything again.
 */
export function BulkUpdateScreen() {
  const permissions = usePermissions();
  const canUpdate = permissions.has("catalog.bulk.update");
  const form = useForm<BulkUpdateForm, unknown, BulkUpdateValues>({ resolver: zodResolver(bulkUpdateForm), defaultValues: emptyBulkForm });
  const { errors } = form.formState;
  const values = form.watch();
  const options = useItemOptions();
  const categories = useCategories();
  const preview = usePreviewBulk();
  const start = useStartBulk();
  const [shown, setShown] = useState<Shown | null>(null);
  const [problem, setProblem] = useState<{ tone: "warning" | "critical"; text: string } | null>(null);
  const [notice, setNotice] = useState<Notice | null>(null);
  const [confirming, setConfirming] = useState(false);

  const header = <PageHeader eyebrow="Masters" title="Master bulk update" description="Change HSN code, brand, dosage form, category or maximum discount on many medicines at once, after a preview." className="mb-0" />;

  if (!permissions.isPending && !permissions.isError && !canUpdate) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to change many medicines at once. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const key = requestKey(values);
  const fresh = shown !== null && shown.key === key;
  const current = fresh ? shown.preview : null;
  const stale = shown !== null && !fresh;
  const affected = current?.affectedCount ?? 0;
  const ticked = BULK_ITEM_FIELDS.filter((k) => values.changes?.[k] !== undefined);

  const manufacturers = [{ value: ANY, label: "All" }, ...(options.data?.manufacturers ?? []).map((m) => ({ value: m.id ?? "", label: m.name ?? "" }))];
  const forms = [{ value: ANY, label: "All" }, ...(options.data?.dosageForms ?? []).map((f) => ({ value: f, label: f }))];
  const schedules = [
    { value: ANY, label: "All" },
    ...(options.data?.schedules ?? []).map((s) => ({ value: s.code ?? "", label: s.label ?? "" })),
    { value: NO_SCHEDULE, label: "Not set yet" },
  ];
  const filtered = JSON.stringify(values.filter) !== JSON.stringify(emptyBulkForm.filter);
  const qText = values.filter?.q?.trim() ?? "";

  const toggle = (field: BulkItemFieldKey, on: boolean) => {
    form.setValue(`changes.${field}`, on ? "" : undefined, { shouldDirty: true });
    form.clearErrors(`changes.${field}`);
    form.clearErrors("changes");
  };

  const onPreview = form.handleSubmit(
    async (v) => {
      setProblem(null);
      setNotice(null);
      try {
        const result = await preview.mutateAsync(requestFromForm(v));
        setShown({ key: requestKey(v), preview: result });
      } catch (e) {
        setShown(null);
        for (const fe of apiFieldErrors(e)) form.setError(fe.path as FieldPath<BulkUpdateForm>, { type: "server", message: fe.message });
        const kind = bulkProblemKind(e);
        setProblem({ tone: kind === "too-many" ? "warning" : "critical", text: bulkMessage(e, "Couldn't preview the update. Try again.") });
      }
    },
    () => setProblem(null),
  );

  const apply = async () => {
    if (!current) return;
    setProblem(null);
    try {
      const job = await start.mutateAsync({ request: requestFromForm(values), expectedCount: affected });
      const waiting = job.status === "PENDING_APPROVAL";
      setNotice({
        tone: "success",
        job,
        text: waiting
          ? `${job.number} is waiting for approval. Another owner must approve it before ${medicineCount(job.affectedCount ?? affected)} change.`
          : `${job.number} applied: ${medicineCount(job.affectedCount ?? affected)} changed.`,
      });
      setShown(null);
    } catch (e) {
      const kind = bulkProblemKind(e);
      if (kind === "selection-changed") setShown(null);
      setProblem({ tone: kind === "other" ? "critical" : "warning", text: bulkMessage(e, "Couldn't start the update. Try again.") });
    }
    setConfirming(false);
  };

  const needsApproval = current?.approvalRequired === true;
  const changeErr = (errors.changes as { message?: string; root?: { message?: string } } | undefined);
  const noFieldMessage = changeErr?.message ?? changeErr?.root?.message;

  return (
    <div className="flex flex-col gap-6">
      {header}

      <Callout tone="info" title="How this works">
        <ul className="mt-1 list-disc pl-5" data-testid="bulk-rules">
          <li>Medicines only. Only HSN code, brand, dosage form, category and maximum discount can be changed.</li>
          <li>One new value for each field, the same on every medicine you pick. A blank value clears the field.</li>
          <li>Nothing changes until you apply. A large update waits for a different owner to approve it.</li>
          <li>Every changed medicine is recorded in its history.</li>
        </ul>
      </Callout>

      <form onSubmit={(e) => void onPreview(e)} className="flex flex-col gap-4" noValidate data-testid="bulk-form">
        <Card className="flex flex-col gap-4">
          <h2 className="text-[16px] font-medium text-ink">Which medicines</h2>
          <FilterBar onClear={() => form.setValue("filter", emptyBulkForm.filter, { shouldDirty: true })} canClear={filtered} data-testid="bulk-filters">
            <Field label="Search" error={errors.filter?.q?.message} hint={qText.length > 0 && qText.length < MIN_SEARCH ? undefined : "Name, salt or code"}>
              <Controller control={form.control} name="filter.q" render={({ field }) => <SearchInput value={field.value ?? ""} onChange={field.onChange} placeholder="Name, salt or code" label="Search medicines" slashToFocus={false} data-testid="bulk-search" className="sm:w-full" />} />
            </Field>
            <Field label="Manufacturer">
              <Controller control={form.control} name="filter.manufacturerId" render={({ field }) => <Select value={field.value ?? ANY} onValueChange={field.onChange} options={manufacturers} />} />
            </Field>
            <Field label="Dosage form">
              <Controller control={form.control} name="filter.dosageForm" render={({ field }) => <Select value={field.value ?? ANY} onValueChange={field.onChange} options={forms} />} />
            </Field>
            <Field label="Schedule">
              <Controller control={form.control} name="filter.schedule" render={({ field }) => <Select value={field.value ?? ANY} onValueChange={field.onChange} options={schedules} />} />
            </Field>
          </FilterBar>
          <Field label="Status">
            <Controller control={form.control} name="filter.status" render={({ field }) => <Segmented aria-label="Status" value={field.value ?? "ACTIVE"} onValueChange={field.onChange} options={STATUS_OPTIONS} />} />
          </Field>
          {options.isError && (
            <Callout tone="warning" action={<Button type="button" variant="outline" size="sm" onClick={() => void options.refetch()}>Try again</Button>}>
              Couldn&rsquo;t load the manufacturer and dosage form lists.
            </Callout>
          )}
        </Card>

        <Card className="flex flex-col gap-4">
          <div>
            <h2 className="text-[16px] font-medium text-ink">What to change</h2>
            <p className="mt-1 text-[13px] text-ink-3">Tick a field to change it. Each gets one new value for every medicine above.</p>
          </div>
          <div className="flex flex-col divide-y divide-line" data-testid="bulk-changes">
            {BULK_ITEM_FIELDS.map((field) => {
              const on = values.changes?.[field] !== undefined;
              const err = errors.changes?.[field]?.message;
              return (
                <div key={field} className="flex flex-col gap-2 py-3 first:pt-0 last:pb-0 sm:grid sm:grid-cols-[200px_minmax(0,1fr)] sm:items-start sm:gap-4">
                  <label className="flex min-h-9 items-center gap-2 text-[13.5px] font-medium text-ink">
                    <Checkbox checked={on} onChange={(e) => toggle(field, e.target.checked)} data-testid={`bulk-use-${field}`} />
                    Change {FIELD_LABELS[field]}
                  </label>
                  {on && (
                    <Field label={`New ${FIELD_LABELS[field]}`} error={err} hint={HINTS[field]}>
                      {field === "dosageForm" ? (
                        <Controller control={form.control} name="changes.dosageForm" render={({ field: f }) => <SuggestInput value={f.value ?? ""} onChange={f.onChange} suggestions={options.data?.dosageForms ?? []} maxLength={60} data-testid="bulk-value-dosageForm" />} />
                      ) : field === "category" ? (
                        <Controller control={form.control} name="changes.category" render={({ field: f }) => <Select value={f.value || NO_CATEGORY} onValueChange={(v) => f.onChange(v === NO_CATEGORY ? "" : v)} options={[{ value: NO_CATEGORY, label: "No category" }, ...categoryChoices(categories.data ?? []).map((c) => ({ value: c, label: c }))]} />} />
                      ) : (
                        <Input {...form.register(`changes.${field}`)} inputMode={field === "hsnCode" ? "numeric" : field === "maxDiscountPct" ? "decimal" : undefined} maxLength={field === "hsnCode" ? 8 : field === "maxDiscountPct" ? 6 : 120} data-testid={`bulk-value-${field}`} />
                      )}
                    </Field>
                  )}
                </div>
              );
            })}
          </div>
          {noFieldMessage && (
            <p className="text-[12.5px] text-critical" role="alert" data-testid="bulk-no-field">
              {noFieldMessage}
            </p>
          )}
        </Card>

        <Card className="flex flex-col gap-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="text-[16px] font-medium text-ink">Preview</h2>
            <Button type="submit" variant="outline" loading={preview.isPending} data-testid="bulk-preview-button">
              Preview
            </Button>
          </div>
          {problem && (
            <Callout tone={problem.tone}>
              <span data-testid="bulk-problem">{problem.text}</span>
            </Callout>
          )}
          {notice && (
            <Callout tone={notice.tone}>
              <span data-testid="bulk-notice">{notice.text}</span>
              {notice.job && <span className="sr-only"> Status: {bulkStatusMeta(notice.job.status).label}</span>}
            </Callout>
          )}
          {stale && <Callout tone="info">The medicines or fields changed. Preview again to apply.</Callout>}
          {current ? <BulkPreviewPanel preview={current} /> : !stale && !problem && !notice && <p className="text-[13px] text-ink-3">Preview shows how many medicines change and a sample of them. Nothing is written yet.</p>}
          <div className="flex justify-end">
            <Button type="button" disabled={!current || affected === 0 || ticked.length === 0} onClick={() => setConfirming(true)} data-testid="bulk-apply">
              {needsApproval ? "Send for approval" : "Apply changes"}
            </Button>
          </div>
        </Card>
      </form>

      <ConfirmDialog
        open={confirming}
        onOpenChange={setConfirming}
        title={needsApproval ? `Send ${medicineCount(affected)} for approval?` : `Apply to ${medicineCount(affected)}?`}
        description={
          needsApproval
            ? `${changedFieldsText(requestFromForm(values).changes)} will change on ${medicineCount(affected)} once another owner approves. Nothing changes before that.`
            : `${changedFieldsText(requestFromForm(values).changes)} will change on ${medicineCount(affected)} now. Every change is recorded in each medicine's history.`
        }
        confirmLabel={needsApproval ? "Send for approval" : "Apply now"}
        pending={start.isPending}
        onConfirm={() => void apply()}
      />

      <Card className="flex flex-col gap-2" data-testid="bulk-elsewhere">
        <h2 className="text-[13.5px] font-medium text-ink">Changed on their own pages</h2>
        <ul className="list-disc pl-5 text-[13px] text-ink-2">
          {ELSEWHERE.map((e) => (
            <li key={e.label}>
              <Link href={e.href} className="font-medium text-ink underline underline-offset-2">{e.label}</Link>: {e.why}.
            </li>
          ))}
        </ul>
      </Card>

      <BulkJobsList canApprove={permissions.has("catalog.bulk.approve")} />
    </div>
  );
}
