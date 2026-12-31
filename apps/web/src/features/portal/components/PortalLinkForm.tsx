"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import Link from "next/link";
import { useMemo, useState } from "react";
import { useForm } from "react-hook-form";
import { isApiError, type PortalLinkView } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, PasswordInput, Skeleton } from "@marunthagam/ui";
import { portalPasswordForm, type PortalPasswordValues } from "@marunthagam/validation";
import { AuthHeading } from "@/features/auth/components/AuthShell";
import { PasswordMeter } from "@/features/auth/components/PasswordMeter";
import { applyApiError, problemMessage } from "@/lib/problem";
import { usePortalLink, useUsePortalLink } from "../queries";

/** The one-time link: say whose it is, choose a password, and the shop is signed in. */
export function PortalLinkForm({ token, onDone }: { token: string; onDone: () => void }) {
  const link = usePortalLink(token);
  if (link.isError)
    return isApiError(link.error) && link.error.status === 404 ? (
      <Callout tone="warning" title="This link doesn’t work any more">
        It was already used or has expired. If you chose a password,{" "}
        <Link href="/portal/" className="underline">
          sign in with your shop code
        </Link>
        . Otherwise ask your distributor for a new link.
      </Callout>
    ) : (
      <Callout tone="critical">{problemMessage(link.error, "Couldn't open this link.")}</Callout>
    );
  if (!link.data) return <Skeleton className="h-64" />;
  return <PasswordForm token={token} link={link.data} onDone={onDone} />;
}

function PasswordForm({ token, link, onDone }: { token: string; link: PortalLinkView; onDone: () => void }) {
  const use = useUsePortalLink(token);
  const [error, setError] = useState<string | null>(null);
  const min = link.passwordMinLength ?? 0;
  const schema = useMemo(() => portalPasswordForm(min, link.shopCode ?? ""), [min, link.shopCode]);
  const form = useForm<PortalPasswordValues>({ resolver: zodResolver(schema), defaultValues: { password: "", confirmPassword: "" } });
  const { errors } = form.formState;
  const submit = form.handleSubmit(async ({ password }) => {
    setError(null);
    try {
      await use.mutateAsync(password);
      onDone();
    } catch (e) {
      setError(applyApiError(e, form.setError, { PORTAL_PASSWORD_LENGTH: "password", PORTAL_PASSWORD_WEAK: "password" }));
    }
  });
  return (
    <>
      <AuthHeading title={`Order from ${link.distributorName}`} description={`For ${link.shopName}. Choose a password. Next time, sign in with it and your shop code.`} />
      <form onSubmit={(e) => void submit(e)} noValidate className="flex flex-col gap-4" data-testid="portal-link-form">
        {error && <Callout tone="critical">{error}</Callout>}
        <div>
          <p className="text-[13px] text-ink-3">Your shop code. Write it down.</p>
          <p className="mt-1 select-all font-mono text-[20px] tracking-wider text-ink" data-testid="portal-shop-code">
            {link.shopCode}
          </p>
        </div>
        {/* Lets a password manager save the shop code with the password. */}
        <Input type="text" name="username" autoComplete="username" value={link.shopCode ?? ""} readOnly hidden />
        <Field label="Password" error={errors.password?.message} hint={`At least ${min} characters.`} required>
          <PasswordInput autoComplete="new-password" autoFocus {...form.register("password")} />
        </Field>
        <PasswordMeter password={form.watch("password")} minLength={min} />
        <Field label="Type it again" error={errors.confirmPassword?.message} required>
          <PasswordInput autoComplete="new-password" {...form.register("confirmPassword")} />
        </Field>
        <Button type="submit" size="lg" loading={use.isPending}>
          Save and start ordering
        </Button>
      </form>
    </>
  );
}
