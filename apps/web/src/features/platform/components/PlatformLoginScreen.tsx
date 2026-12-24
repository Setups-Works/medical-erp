"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useRouter, useSearchParams } from "next/navigation";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Button, Callout, Field, Input, PasswordInput } from "@marunthagam/ui";
import { platformLogin, type PlatformLogin, type PlatformLoginForm } from "@marunthagam/validation";
import { AuthHeading, AuthShell } from "@/features/auth/components/AuthShell";
import { safeNext } from "@/features/auth/utils";
import { applyApiError } from "@/lib/problem";
import { usePlatformLogin, usePlatformMfaVerify } from "../queries";
import { signChallenge } from "../webauthn";
import { BreakGlassLoginForm } from "./BreakGlassLoginForm";

type Challenge = { challengeId: string; challenge: string; rpId: string; credentialIds: string[]; timeoutSeconds: number };

/** Marunthagam staff sign-in (ADR-0020). Separate from the pharmacy sign-in: different accounts, different token. */
export function PlatformLoginScreen() {
  const router = useRouter();
  const params = useSearchParams();
  const login = usePlatformLogin();
  const verify = usePlatformMfaVerify();
  const [formError, setFormError] = useState<string | null>(null);
  const [challenge, setChallenge] = useState<Challenge | null>(null);
  const [emergency, setEmergency] = useState(false);
  const [touching, setTouching] = useState(false);
  const form = useForm<PlatformLoginForm, unknown, PlatformLogin>({
    resolver: zodResolver(platformLogin),
    defaultValues: { email: "", password: "" },
  });
  const { errors, isSubmitting } = form.formState;

  const finish = (enrolmentRequired: boolean | undefined) => {
    if (enrolmentRequired) {
      router.replace("/platform/privileged-access/");
      return;
    }
    const next = safeNext(params.get("next"));
    router.replace(next?.startsWith("/platform/") ? next : "/platform/reference-data/");
  };

  /** Asks the person's key to sign the server's challenge, then finishes the sign-in. */
  const answerWithKey = async (c: Challenge) => {
    setFormError(null);
    setTouching(true);
    try {
      const answer = await signChallenge(c);
      const session = await verify.mutateAsync({ challengeId: c.challengeId, ...answer });
      finish(session.enrolmentRequired);
    } catch (e) {
      setFormError(e instanceof DOMException ? "The key was not used. Touch it when it blinks, or try again." : applyApiError(e, form.setError));
    } finally {
      setTouching(false);
    }
  };

  const onSubmit = form.handleSubmit(async (values) => {
    setFormError(null);
    try {
      const session = await login.mutateAsync(values);
      if (session.mfaRequired && session.mfa) {
        const c: Challenge = { challengeId: session.mfa.challengeId ?? "", challenge: session.mfa.challenge ?? "", rpId: session.mfa.rpId ?? "", credentialIds: session.mfa.credentialIds ?? [], timeoutSeconds: session.mfa.timeoutSeconds ?? 300 };
        setChallenge(c);
        await answerWithKey(c);
        return;
      }
      finish(session.enrolmentRequired);
    } catch (e) {
      setFormError(applyApiError(e, form.setError));
      form.setFocus("password");
    }
  });

  return (
    <AuthShell>
      <AuthHeading title={emergency ? "Emergency access" : "Marunthagam staff sign-in"} description={emergency ? "For when nobody can sign in the usual way." : "For the Marunthagam team only. Pharmacies sign in on the main sign-in page."} />
      {emergency ? (
        <BreakGlassLoginForm onBack={() => setEmergency(false)} />
      ) : challenge ? (
        <div className="flex flex-col gap-4" data-testid="platform-key-step">
          <p className="text-[13.5px] text-ink-2">Your password is right. Now touch your security key.</p>
          {formError && <Callout tone="critical">{formError}</Callout>}
          <Button size="lg" loading={touching} onClick={() => void answerWithKey(challenge)} data-testid="platform-key-use">
            Use my security key
          </Button>
          <Button variant="ghost" onClick={() => { setChallenge(null); setFormError(null); }}>
            Start again
          </Button>
        </div>
      ) : (
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="platform-login-form">
        {formError && <Callout tone="critical">{formError}</Callout>}
        <Field label="Work email" error={errors.email?.message} required>
          <Input type="email" autoComplete="username" autoCapitalize="none" spellCheck={false} autoFocus {...form.register("email")} data-testid="platform-login-email" />
        </Field>
        <Field label="Password" error={errors.password?.message} required>
          <PasswordInput autoComplete="current-password" {...form.register("password")} data-testid="platform-login-password" />
        </Field>
        <Button type="submit" size="lg" loading={isSubmitting} data-testid="platform-login-submit">
          Sign in
        </Button>
        <Button type="button" variant="ghost" onClick={() => setEmergency(true)} data-testid="platform-emergency">
          Emergency access
        </Button>
      </form>
      )}
    </AuthShell>
  );
}
