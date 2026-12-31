"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { isApiError, type BatchCategory } from "@marunthagam/api-client";
import { Button, Callout, Dialog, DialogClose, DialogContent, Field, Input, Textarea } from "@marunthagam/ui";
import {
  BATCH_CATEGORY_DESCRIPTION_MAX,
  batchCategoryForm,
  newBatchCategoryForm,
  type BatchCategoryForm,
  type BatchCategoryValues,
  type NewBatchCategoryForm,
  type NewBatchCategoryValues,
} from "@marunthagam/validation";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { applyApiError } from "@/lib/problem";
import { useCreateBatchCategory, useUpdateBatchCategory } from "../queries";
import { descriptionOrUndefined, emptyBatchCategoryForm } from "../utils";

const NAME_TAKEN = { INVENTORY_BATCH_CATEGORY_NAME_TAKEN: "name" } as const;
const API_FIELDS = { ...NAME_TAKEN, INVENTORY_BATCH_CATEGORY_CODE_TAKEN: "code" } as const;

/**
 * Add or edit one batch category in a dialog. Add: code (upper-cased, fixed once saved), name and an optional description,
 * with one Idempotency-Key per open dialog. Edit: the name and description; the code is shown, not editable. A taken code or
 * name is the API's answer, shown under its field. Esc and Cancel close it.
 */
export function BatchCategoryDialog({ category, onClose }: { category?: BatchCategory; onClose: () => void }) {
  return (
    <Dialog open onOpenChange={(o) => !o && onClose()}>
      <DialogContent title={category ? "Edit batch category" : "Add batch category"} description={category ? undefined : "Make a group for batches, such as cold chain or high value."}>
        {category ? <EditForm category={category} onDone={onClose} /> : <AddForm onDone={onClose} />}
      </DialogContent>
    </Dialog>
  );
}

function Actions({ submitting, label }: { submitting: boolean; label: string }) {
  return (
    <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
      <DialogClose asChild>
        <Button variant="outline" size="sm" disabled={submitting}>
          Cancel
        </Button>
      </DialogClose>
      <Button type="submit" size="sm" loading={submitting}>
        {label}
      </Button>
    </div>
  );
}

function AddForm({ onDone }: { onDone: () => void }) {
  const create = useCreateBatchCategory();
  const idem = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<NewBatchCategoryForm, unknown, NewBatchCategoryValues>({ resolver: zodResolver(newBatchCategoryForm), defaultValues: emptyBatchCategoryForm });
  const { errors, isSubmitting } = form.formState;
  const length = form.watch("description").length;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync({ body: { code: v.code, name: v.name, description: descriptionOrUndefined(v.description) }, idempotencyKey: idem.get() });
      idem.reset();
      onDone();
    } catch (e) {
      // A refusal means the next try is a different request; a network failure may be a retry of this one.
      if (isApiError(e) && e.status < 500 && e.code !== "NETWORK_ERROR") idem.reset();
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="batch-category-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Code" error={errors.code?.message} hint="1 to 30 letters, digits, hyphens, underscores or slashes, for example COLD-CHAIN. It cannot be changed later." required>
        <Input autoComplete="off" autoFocus maxLength={30} className="font-mono uppercase" {...form.register("code")} />
      </Field>
      <Field label="Name" error={errors.name?.message} required>
        <Input autoComplete="off" maxLength={100} {...form.register("name")} />
      </Field>
      <Field label="Description" error={errors.description?.message} hint={`${length} of ${BATCH_CATEGORY_DESCRIPTION_MAX}`} optional>
        <Textarea rows={3} maxLength={BATCH_CATEGORY_DESCRIPTION_MAX} {...form.register("description")} />
      </Field>
      <Actions submitting={isSubmitting} label="Add category" />
    </form>
  );
}

function EditForm({ category, onDone }: { category: BatchCategory; onDone: () => void }) {
  const update = useUpdateBatchCategory();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<BatchCategoryForm, unknown, BatchCategoryValues>({ resolver: zodResolver(batchCategoryForm), defaultValues: { name: category.name ?? "", description: category.description ?? "" } });
  const { errors, isSubmitting } = form.formState;
  const length = form.watch("description").length;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await update.mutateAsync({ id: category.id ?? "", body: { name: v.name, description: descriptionOrUndefined(v.description), active: category.active ?? true }, version: category.version ?? 0 });
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError("Someone else changed this category. The list has been refreshed; close this form and open the category again.");
        return;
      }
      setFormError(applyApiError(e, form.setError, NAME_TAKEN));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="batch-category-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <p className="text-[13.5px] text-ink-2">
        Code: <span className="font-mono font-medium text-ink">{category.code}</span> <span className="text-ink-3">(fixed once saved)</span>
      </p>
      <Field label="Name" error={errors.name?.message} required>
        <Input autoComplete="off" autoFocus maxLength={100} {...form.register("name")} />
      </Field>
      <Field label="Description" error={errors.description?.message} hint={`${length} of ${BATCH_CATEGORY_DESCRIPTION_MAX}`} optional>
        <Textarea rows={3} maxLength={BATCH_CATEGORY_DESCRIPTION_MAX} {...form.register("description")} />
      </Field>
      <Actions submitting={isSubmitting} label="Save" />
    </form>
  );
}
