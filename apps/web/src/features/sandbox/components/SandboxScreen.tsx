"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Button, Callout, Card, Checkbox, Field, Input, PageHeader, Skeleton } from "@marunthagam/ui";
import { sandboxForm, type SandboxValues } from "@marunthagam/validation";
import { useSignupOptions } from "@/features/auth/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useCreateSandbox, useSandbox } from "../queries";

/** /admin/sandbox (PLT-38): a practice copy of the business with its own sign-in. */
export function SandboxScreen() {
  const permissions = usePermissions();
  const sandbox = useSandbox();
  if (!permissions.isPending && !permissions.has("tenancy.sandbox.manage")) return <Callout tone="critical">You don&rsquo;t have permission to manage the practice copy.</Callout>;
  const data = sandbox.data;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title="Sandbox" description="A practice copy of your business to train and try things. Nothing is emailed or texted from it." />
      {sandbox.isError && <Callout tone="critical">{problemMessage(sandbox.error, "Couldn't load the practice copy.")}</Callout>}
      {sandbox.isPending && <Skeleton className="h-32" />}
      {data?.practiceCopy && <Callout tone="warning">You are in the practice copy.</Callout>}
      {data && !data.practiceCopy && data.exists && (
        <Card className="flex flex-col gap-1 p-4" data-testid="sandbox-exists">
          <h2 className="text-[14px] font-medium text-ink">Your practice copy is ready</h2>
          <p className="text-[12.5px] text-ink-3">Sign out, then sign in with {data.ownerEmail}.</p>
        </Card>
      )}
      {data && !data.practiceCopy && !data.exists && <CreateForm />}
    </div>
  );
}

function CreateForm() {
  const options = useSignupOptions();
  const create = useCreateSandbox();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<SandboxValues>({ resolver: zodResolver(sandboxForm), defaultValues: { email: "", mobile: "", password: "", accepted: false } });
  const errors = form.formState.errors;

  const submit = form.handleSubmit(async ({ email, mobile, password }) => {
    setError(null);
    try {
      await create.mutateAsync({ email, mobile, password, acceptedTermsVersion: options.data?.termsVersion ?? "" });
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });

  return (
    <Card className="p-4">
      <form onSubmit={submit} noValidate className="flex flex-col gap-3" data-testid="sandbox-form">
        <p className="text-[12.5px] text-ink-3">Your products, tax rates and settings are copied. Customers, suppliers, stock and bills are not. It needs an email and mobile number not already used in Marunthagam.</p>
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Email for the practice copy" error={errors.email?.message}>
          <Input type="email" autoComplete="off" {...form.register("email")} />
        </Field>
        <Field label="Mobile number" error={errors.mobile?.message}>
          <Input inputMode="numeric" maxLength={10} {...form.register("mobile")} />
        </Field>
        <Field label="Password" error={errors.password?.message}>
          <Input type="password" autoComplete="new-password" {...form.register("password")} />
        </Field>
        <label className="flex items-center gap-2 text-[12.5px] text-ink">
          <Checkbox {...form.register("accepted")} />
          I accept the terms and privacy notice for the practice copy.
        </label>
        {errors.accepted && <p className="text-[12px] text-red-ink">{errors.accepted.message}</p>}
        <div>
          <Button type="submit" size="sm" loading={create.isPending}>
            Create practice copy
          </Button>
        </div>
      </form>
    </Card>
  );
}
