"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { Button, Callout, Field, Input, PasswordInput } from "@marunthagam/ui";
import { loginRequest, type LoginForm, type LoginRequest } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { isApiError } from "@marunthagam/api-client";
import { env } from "@/config/env";
import { useFetchChecklist, useLogin, useStepUpLogin } from "../queries";
import { appBridge } from "@/lib/publicAddress";
import { NoWebAddressError, passkeyBridge } from "@/features/platform/webauthn";
import { WebAddress } from "@/features/devices/components/WebAddress";
import { landingPath, safeNext, ssoKeyFrom } from "../utils";
import { AuthHeading, AuthShell } from "./AuthShell";
import { DesktopSso, rememberedSsoKey } from "./DesktopSso";
import { LocalMockHint } from "./LocalMockHint";

const SSO_ERRORS: Record<string, string> = {
  SSO_EXPIRED: "That sign-in took too long or was opened twice. Start again.",
  SSO_NOT_ALLOWED: "There is no account for you here. Ask the business owner to add you.",
  SSO_ACCOUNT_DISABLED: "This account is switched off.",
  SSO_RESPONSE_INVALID: "Your identity provider’s answer couldn’t be accepted.",
  SSO_PROVIDER_ERROR: "Your identity provider couldn’t be reached.",
  SUBSCRIPTION_LIMIT_REACHED: "Your business’s plan has no room for another user.",
};

export function LoginScreen() {
  const router = useRouter();
  const params = useSearchParams();
  const login = useLogin();
  const stepUp = useStepUpLogin();
  const fetchChecklist = useFetchChecklist();
  const [formError, setFormError] = useState<string | null>(null);
  const [confirming, setConfirming] = useState(false);
  const [needsAddress, setNeedsAddress] = useState(false);
  const form = useForm<LoginForm, unknown, LoginRequest>({
    resolver: zodResolver(loginRequest),
    defaultValues: { identifier: "", password: "" },
  });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (values) => {
    setFormError(null);
    try {
      await login.mutateAsync(values);
    } catch (e) {
      // A risky sign-in (new device or network) must answer a passkey before any token is issued (SEC-13).
      if (isApiError(e) && e.code === "AUTH_STEP_UP_REQUIRED") {
        if (desktop && !passkeyBridge()) {
          setFormError("This sign-in needs your passkey, and the desktop app can't ask for one. Sign in once in the browser on this computer, or ask the business owner.");
          return;
        }
        try {
          const p = e.problem as { challengeId: string; challenge: string; rpId: string; credentialIds: string[]; timeoutSeconds: number };
          setConfirming(desktop);
          await stepUp.mutateAsync(p);
        } catch (e2) {
          if (e2 instanceof NoWebAddressError) {
            setNeedsAddress(true);
            setFormError("This sign-in needs your passkey, which your browser asks for. Enter the web address you use for Marunthagam, save it, then sign in again.");
            return;
          }
          setFormError(isApiError(e2) ? (e2.detail ?? "The passkey check failed. Try again.") : "The passkey check was cancelled or failed. Try again.");
          return;
        } finally {
          setConfirming(false);
        }
      } else {
        setFormError(applyApiError(e, form.setError));
        form.setFocus("password");
        return;
      }
    }
    const next = safeNext(params.get("next"));
    // Staff without onboarding permission get 403 here: they go straight to the dashboard.
    let mfaSetup = false;
    const checklist = await fetchChecklist().catch((e) => {
      // A role the business made passkey-only, with no passkey yet: send them where they can register one (SEC-13, PLT-35).
      mfaSetup = isApiError(e) && e.code === "AUTH_MFA_SETUP_REQUIRED";
      return null;
    });
    if (mfaSetup) {
      router.replace("/admin/security-center/");
      return;
    }
    router.replace(next ?? (checklist ? landingPath(checklist) : "/dashboard/"));
  });

  // Single sign-on (PLT-33): the business's own link carries its key; a refused answer comes back with a code.
  const [desktop, setDesktop] = useState(false);
  const [remembered, setRemembered] = useState("");
  useEffect(() => {
    if (!appBridge()?.isDesktop) return;
    setDesktop(true);
    setRemembered(rememberedSsoKey());
  }, []);
  const ssoKey = ssoKeyFrom(params.get("sso") ?? "") ?? ssoKeyFrom(remembered);
  const ssoError = params.get("ssoError");

  return (
    <AuthShell>
      <AuthHeading title="Sign in" description="Welcome back. Sign in to your pharmacy." />
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="login-form">
        {formError && <Callout tone="critical">{formError}</Callout>}
        {ssoError && <Callout tone="critical" data-testid="sso-error">{SSO_ERRORS[ssoError] ?? "Single sign-on didn’t work. Try again or ask the business owner."}</Callout>}
        {ssoKey && (
          <a href={`${env.apiBaseUrl}/api/v1/auth/sso/${ssoKey}/start`} data-testid="sso-start"
            className="inline-flex h-11 items-center justify-center rounded-card border border-hair text-[14px] font-medium text-ink hover:bg-raised focus-visible:outline-2">
            Sign in with single sign-on
          </a>
        )}
        {desktop && <DesktopSso again={Boolean(ssoKey)} />}
        <Field label="Email or mobile" error={errors.identifier?.message} required>
          <Input
            type="text"
            autoComplete="username"
            autoCapitalize="none"
            spellCheck={false}
            autoFocus
            placeholder="you@pharmacy.in or 98765 43210"
            {...form.register("identifier")}
            data-testid="login-identifier"
          />
        </Field>
        <Field label="Password" error={errors.password?.message} required>
          <PasswordInput autoComplete="current-password" {...form.register("password")} data-testid="login-password" />
        </Field>
        <div className="-mt-1 flex justify-end">
          <Link href="/forgot-password/" className="text-[13px] text-ink-2 underline-offset-4 hover:text-ink hover:underline">
            Forgot password?
          </Link>
        </div>
        {confirming && (
          <Callout tone="info" data-testid="passkey-waiting" action={<Button type="button" size="sm" variant="outline" onClick={() => passkeyBridge()?.cancel()}>Cancel</Button>}>
            Your browser has opened. Use your passkey there, then come back here.
          </Callout>
        )}
        <Button type="submit" size="lg" loading={isSubmitting} data-testid="login-submit">
          Sign in
        </Button>
      </form>
      {needsAddress && <div className="mt-6"><WebAddress /></div>}
      <p className="mt-6 text-center text-[13.5px] text-ink-3">
        New to Marunthagam?{" "}
        <Link href="/signup/" className="font-medium text-ink underline-offset-4 hover:underline">
          Create an account
        </Link>
      </p>
      {process.env.NODE_ENV === "development" && (
        <LocalMockHint>Sign up first (data stays in this tab), then sign in with the same email or mobile and password.</LocalMockHint>
      )}
    </AuthShell>
  );
}
