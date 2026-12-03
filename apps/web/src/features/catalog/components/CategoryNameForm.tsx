"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { Category } from "@meno/api-client";
import { Button, Callout, Field, Input } from "@meno/ui";
import { categoryForm, type CategoryForm } from "@meno/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateCategory, useUpdateCategory } from "../queries";

const NAME_ERRORS = { CATALOG_CATEGORY_NAME_TAKEN: "name" } as const;

/** Add, add under a parent, or rename one category / therapeutic class, in the side drawer. The API's answer shows under the field. */
export function CategoryNameForm({ kind, parentId, group, label, onDone }: { kind: string; parentId?: string; group?: Category; label: string; onDone: () => void }) {
  const create = useCreateCategory();
  const update = useUpdateCategory();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CategoryForm>({ resolver: zodResolver(categoryForm), defaultValues: { name: group?.name ?? "" } });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (group) await update.mutateAsync({ id: group.id ?? "", body: { name: v.name, active: group.active ?? true }, version: group.version ?? 0 });
      else await create.mutateAsync({ kind, parentId, name: v.name });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, NAME_ERRORS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="category-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label={label} error={errors.name?.message} required>
        <Input autoComplete="off" autoFocus {...form.register("name")} />
      </Field>
      <div className="flex items-center justify-end gap-2">
        <Button variant="ghost" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting}>
          Save
        </Button>
      </div>
    </form>
  );
}
