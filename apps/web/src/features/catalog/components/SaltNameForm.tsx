"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { Salt } from "@marunthagam/api-client";
import { Button, Callout, Field, Input } from "@marunthagam/ui";
import { saltForm, type SaltForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateSalt, useUpdateSalt } from "../queries";

/** Add or rename one salt, in the side drawer. The API's answer (already in the list, ...) shows under the field. */
export function SaltNameForm({ salt, onDone }: { salt?: Salt; onDone: () => void }) {
  const create = useCreateSalt();
  const update = useUpdateSalt();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<SaltForm>({ resolver: zodResolver(saltForm), defaultValues: { name: salt?.name ?? "" } });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (salt) await update.mutateAsync({ id: salt.id ?? "", body: { name: v.name, active: salt.active ?? true }, version: salt.version ?? 0 });
      else await create.mutateAsync({ name: v.name });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { CATALOG_SALT_NAME_TAKEN: "name" }));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="salt-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Salt name" error={errors.name?.message} required>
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
