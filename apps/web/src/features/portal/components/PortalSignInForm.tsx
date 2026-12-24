"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Button, Callout, Field, Input, PasswordInput } from "@marunthagam/ui";
import { portalSignInForm, type PortalSignInValues } from "@marunthagam/validation";
import { AuthHeading } from "@/features/auth/components/AuthShell";
import { applyApiError } from "@/lib/problem";
import { usePortalSignIn } from "../queries";

export function PortalSignInForm() {
  const signIn = usePortalSignIn();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<PortalSignInValues>({ resolver: zodResolver(portalSignInForm), defaultValues: { shopCode: "", password: "" } });
  const { errors } = form.formState;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await signIn.mutateAsync(v);
    } catch (e) {
      setError(applyApiError(e, form.setError, {}));
    }
  });
  return (
    <>
      <AuthHeading title="Order from your distributor" description="Sign in with the shop code your distributor gave you." />
      <form onSubmit={(e) => void submit(e)} noValidate className="flex flex-col gap-4" data-testid="portal-sign-in">
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Shop code" error={errors.shopCode?.message} required>
          <Input autoComplete="username" autoCapitalize="characters" spellCheck={false} placeholder="XXXX-XXXX-XXXX" autoFocus className="font-mono" {...form.register("shopCode")} />
        </Field>
        <Field label="Password" error={errors.password?.message} required>
          <PasswordInput autoComplete="current-password" {...form.register("password")} />
        </Field>
        <Button type="submit" size="lg" loading={signIn.isPending}>
          Sign in
        </Button>
      </form>
      <p className="mt-4 text-[13px] text-ink-3">Forgot the password or have no shop code? Ask your distributor for a new link.</p>
    </>
  );
}
