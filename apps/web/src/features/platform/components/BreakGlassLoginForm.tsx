"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Button, Callout, Field, Input, PasswordInput, Textarea } from "@marunthagam/ui";
import { breakGlassLogin, type BreakGlassLoginForm as FormValues, type BreakGlassLoginValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { usePlatformBreakGlass } from "../queries";

/** Emergency access (SEC-06): the sealed account, with a reason. It raises a critical alert and is reviewed afterwards. */
export function BreakGlassLoginForm({ onBack }: { onBack: () => void }) {
  const router = useRouter();
  const signIn = usePlatformBreakGlass();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<FormValues, unknown, BreakGlassLoginValues>({ resolver: zodResolver(breakGlassLogin), defaultValues: { email: "", password: "", reason: "" } });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await signIn.mutateAsync(v);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { PRIVILEGED_REASON_INVALID: "reason" }));
      return;
    }
    router.replace("/platform/privileged-access/");
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="break-glass-login-form">
      <Callout tone="warning">Use this only when nobody can sign in the usual way. Your use is recorded, raises an alert and is reviewed. The session is short.</Callout>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Emergency account email" error={errors.email?.message} required>
        <Input type="email" autoComplete="off" autoCapitalize="none" spellCheck={false} data-testid="bg-login-email" {...form.register("email")} />
      </Field>
      <Field label="Password" error={errors.password?.message} required>
        <PasswordInput autoComplete="off" data-testid="bg-login-password" {...form.register("password")} />
      </Field>
      <Field label="Why you need it" error={errors.reason?.message} required>
        <Textarea rows={2} data-testid="bg-login-reason" {...form.register("reason")} />
      </Field>
      <Button type="submit" size="lg" loading={isSubmitting} data-testid="bg-login-submit">
        Sign in with emergency access
      </Button>
      <Button type="button" variant="ghost" onClick={onBack}>
        Back to the normal sign-in
      </Button>
    </form>
  );
}
