"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { PlatformFlag } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Textarea } from "@marunthagam/ui";
import { flagCreate, type FlagCreate, type FlagCreateForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateFlag, useUpdateFlag } from "../queries";

type Props = { mode: "create"; onDone: () => void; onCancel: () => void } | { mode: "edit"; flag: PlatformFlag; onDone: () => void; onCancel: () => void };

/** Create a flag (code, name, description, on for everyone, on for early access) or change one (everything but the code). */
export function FlagForm(props: Props) {
  const edit = props.mode === "edit" ? props.flag : null;
  const create = useCreateFlag();
  const update = useUpdateFlag();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<FlagCreateForm, unknown, FlagCreate>({
    // Editing keeps the flag's own (valid) code in the form, so one schema covers both.
    resolver: zodResolver(flagCreate),
    defaultValues: { code: edit?.code ?? "", name: edit?.name ?? "", description: edit?.description ?? "", enabled: edit?.enabled ?? false, earlyAccessEnabled: edit?.earlyAccessEnabled ?? false },
  });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      const body = { name: v.name, description: v.description, enabled: v.enabled, earlyAccessEnabled: v.earlyAccessEnabled };
      if (edit) await update.mutateAsync({ code: edit.code ?? "", version: edit.version ?? 0, body });
      else await create.mutateAsync({ ...body, code: v.code });
      props.onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { PLATFORM_FLAG_CODE_INVALID: "code", PLATFORM_FLAG_EXISTS: "code" }));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="flag-form">
      {!edit && (
        <Field label="Code" hint="Lower-case, for example billing.new-printing." error={errors.code?.message} required>
          <Input autoComplete="off" spellCheck={false} data-testid="flag-code" {...form.register("code")} />
        </Field>
      )}
      <Field label="Name" error={errors.name?.message} required>
        <Input autoComplete="off" data-testid="flag-name" {...form.register("name")} />
      </Field>
      <Field label="Description" error={errors.description?.message} optional>
        <Textarea rows={2} {...form.register("description")} />
      </Field>
      <div className="flex flex-wrap gap-x-6 gap-y-2">
        <label className="flex cursor-pointer items-center gap-2 text-[13.5px] text-ink">
          <Checkbox data-testid="flag-enabled" {...form.register("enabled")} />
          On for everyone
        </label>
        <label className="flex cursor-pointer items-center gap-2 text-[13.5px] text-ink">
          <Checkbox data-testid="flag-early" {...form.register("earlyAccessEnabled")} />
          On for early access
        </label>
      </div>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex gap-2">
        <Button type="submit" disabled={isSubmitting} data-testid="flag-save">
          {edit ? "Save flag" : "Create flag"}
        </Button>
        <Button type="button" variant="ghost" onClick={props.onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  );
}
