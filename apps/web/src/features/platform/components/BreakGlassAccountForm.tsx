"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Button, Callout, Field, Input, PasswordInput } from "@marunthagam/ui";
import { breakGlassAccount, type BreakGlassAccountForm as FormValues, type BreakGlassAccountValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateBreakGlassAccount } from "../privilegedQueries";

/** A sealed emergency account. Keep its password offline (printed, in a safe); every use raises an alert. */
export function BreakGlassAccountForm({ onDone, onCancel }: { onDone: () => void; onCancel: () => void }) {
  const create = useCreateBreakGlassAccount();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<FormValues, unknown, BreakGlassAccountValues>({ resolver: zodResolver(breakGlassAccount), defaultValues: { email: "", fullName: "", password: "" } });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync(v);
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { PRIVILEGED_EMAIL_TAKEN: "email", PRIVILEGED_EMAIL_INVALID: "email", PRIVILEGED_PASSWORD_INVALID: "password" }));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="bg-account-form">
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Email" error={errors.email?.message} required>
          <Input type="email" autoComplete="off" data-testid="bg-email" {...form.register("email")} />
        </Field>
        <Field label="Name" error={errors.fullName?.message} required>
          <Input autoComplete="off" data-testid="bg-name" {...form.register("fullName")} />
        </Field>
      </div>
      <Field label="Password" hint="At least 20 characters. Write it down and seal it; nobody should know it." error={errors.password?.message} required>
        <PasswordInput autoComplete="new-password" data-testid="bg-password" {...form.register("password")} />
      </Field>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex gap-2">
        <Button type="submit" disabled={isSubmitting} data-testid="bg-account-save">
          Create account
        </Button>
        <Button type="button" variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  );
}
