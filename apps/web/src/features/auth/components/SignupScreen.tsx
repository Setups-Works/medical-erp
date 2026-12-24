"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { SignupOptions } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, ChoiceCards, Field, Input, PasswordInput, Progress, Select, Skeleton, cn } from "@marunthagam/ui";
import { signupForm, toSignupRequest, type SignupForm, type SignupValues } from "@marunthagam/validation";
import { useIdempotencyKey } from "@/hooks/useIdempotencyKey";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useSignup, useSignupOptions } from "../queries";
import { startOption } from "../utils";
import { AuthHeading, AuthShell } from "./AuthShell";
import { PasswordMeter } from "./PasswordMeter";

/** ONBOARDING.md step 1 (PLT-01, AUT-04). Error codes from SignupController that belong to one field: */
const CODE_FIELDS = {
  IDENTITY_EMAIL_TAKEN: "email",
  IDENTITY_MOBILE_TAKEN: "mobile",
  IDENTITY_PASSWORD_TOO_SHORT: "password",
  IDENTITY_START_OPTION_INVALID: "startWith",
  IDENTITY_TERMS_NOT_ACCEPTED: "acceptTerms",
  TENANCY_STATE_UNKNOWN: "stateCode",
} as const;

export function SignupScreen() {
  const options = useSignupOptions();
  return (
    <AuthShell wide>
      <AuthHeading title="Create your Marunthagam account" description="Takes about two minutes. You can finish setting up your pharmacy later." />
      {options.isPending && (
        <div className="flex flex-col gap-3" aria-busy="true">
          <Skeleton className="h-9" />
          <Skeleton className="h-9" />
          <Skeleton className="h-9" />
        </div>
      )}
      {options.isError && <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => options.refetch()}>Try again</Button>}>{problemMessage(options.error, "Couldn't load the sign-up form.")}</Callout>}
      {options.data && !options.data.open && <Callout tone="warning" title="Sign-up is closed right now">Ask us for an invitation, or try again later.</Callout>}
      {options.data?.open && <SignupFormView options={options.data} />}
      <p className="mt-6 text-center text-[13.5px] text-ink-3">
        Already have an account?{" "}
        <Link href="/login/" className="font-medium text-ink underline-offset-4 hover:underline">
          Sign in
        </Link>
      </p>
    </AuthShell>
  );
}

/** Fields on each step, in order. A step can only be left when these validate. */
const STEPS = [
  { title: "About you", fields: ["ownerName", "mobile", "email", "password"] },
  { title: "Your business", fields: ["businessName", "stateCode"] },
  { title: "Get started", fields: ["startWith", "partnerCode", "acceptTerms"] },
] as const satisfies readonly { title: string; fields: readonly (keyof SignupForm)[] }[];
const LAST = STEPS.length - 1;

function SignupFormView({ options }: { options: SignupOptions }) {
  const router = useRouter();
  const signup = useSignup();
  const idem = useIdempotencyKey();
  const [formError, setFormError] = useState<string | null>(null);
  const [step, setStep] = useState(0);
  const schema = useMemo(() => signupForm(options.minPasswordLength), [options.minPasswordLength]);
  const form = useForm<SignupForm, unknown, SignupValues>({
    resolver: zodResolver(schema),
    defaultValues: { ownerName: "", mobile: "", email: "", password: "", businessName: "", stateCode: "", partnerCode: "", startWith: options.startOptions[0] ?? "", acceptTerms: false, website: "" },
  });
  const { errors, isSubmitting } = form.formState;
  const stateOptions = options.states.map((s) => ({ value: s.code, label: s.name }));
  const startOptions = options.startOptions.map((code) => ({ value: code, ...startOption(code) }));

  /** Opens the first step that still has an error (after the server or the schema rejected the form). */
  const showFirstError = () => {
    const i = STEPS.findIndex((s) => s.fields.some((f) => form.getFieldState(f).error));
    if (i >= 0) setStep(i);
  };

  const next = async () => {
    if (await form.trigger([...STEPS[step]!.fields])) setStep((s) => Math.min(LAST, s + 1));
  };

  const submit = form.handleSubmit(
    async (values) => {
      setFormError(null);
      try {
        await signup.mutateAsync({ body: toSignupRequest(values, options.termsVersion), idempotencyKey: idem.get() });
      } catch (e) {
        setFormError(applyApiError(e, form.setError, CODE_FIELDS));
        showFirstError();
        return;
      }
      idem.reset();
      router.replace("/verify/");
    },
    () => showFirstError(),
  );

  // Enter on a middle step goes to the next step instead of submitting early.
  const onSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (step < LAST) void next();
    else void submit();
  };

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-6" data-testid="signup-form">
      <nav aria-label="Sign-up progress" className="flex flex-col gap-2.5">
        <ol className="flex gap-3">
          {STEPS.map((s, i) => (
            <li key={s.title} aria-current={i === step ? "step" : undefined} className={cn("flex flex-1 items-center gap-2 text-[12.5px]", i === step ? "font-medium text-ink" : i < step ? "text-ink-2" : "text-ink-4")}>
              <span className={cn("grid size-5 shrink-0 place-items-center rounded-pill text-[11px]", i <= step ? "bg-accent text-paper" : "shadow-[inset_0_0_0_1px_var(--line-2)]")}>{i < step ? "✓" : i + 1}</span>
              <span className="truncate">{s.title}</span>
            </li>
          ))}
        </ol>
        <Progress value={step + 1} max={STEPS.length} label={`Step ${step + 1} of ${STEPS.length}: ${STEPS[step]!.title}`} />
      </nav>

      {formError && <Callout tone="critical">{formError}</Callout>}

      {step === 0 && (
        <div className="flex flex-col gap-4">
          <Field label="Your name" error={errors.ownerName?.message} required>
            <Input autoComplete="name" autoFocus {...form.register("ownerName")} />
          </Field>
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="Mobile" error={errors.mobile?.message} hint="We'll send a code to confirm it." required>
              <Input prefix="+91" type="tel" inputMode="numeric" autoComplete="tel-national" {...form.register("mobile")} />
            </Field>
            <Field label="Email" error={errors.email?.message} hint="You'll sign in with this." required>
              <Input type="email" inputMode="email" autoComplete="email" {...form.register("email")} />
            </Field>
          </div>
          <Field label="Password" error={errors.password?.message} hint={`At least ${options.minPasswordLength} characters.`} required>
            <PasswordInput autoComplete="new-password" {...form.register("password")} />
          </Field>
          <PasswordMeter password={form.watch("password")} minLength={options.minPasswordLength} />
        </div>
      )}

      {step === 1 && (
        <div className="flex flex-col gap-4">
          <p className="text-[13.5px] text-ink-3">The legal name is filled from your GSTIN in the next steps.</p>
          <Field label="Business name" error={errors.businessName?.message} required>
            <Input autoComplete="organization" autoFocus {...form.register("businessName")} />
          </Field>
          <Field label="State" error={errors.stateCode?.message} required>
            <Controller control={form.control} name="stateCode" render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={stateOptions} placeholder="Choose your state" />} />
          </Field>
        </div>
      )}

      {step === 2 && (
        <div className="flex flex-col gap-5">
          <div className="flex flex-col gap-2">
            <p className="text-[13px] font-medium text-ink">How would you like to start?</p>
            <Controller
              control={form.control}
              name="startWith"
              render={({ field }) => <ChoiceCards ref={field.ref} value={field.value} onValueChange={field.onChange} options={startOptions} columns={startOptions.length >= 3 ? 3 : 2} aria-label="How would you like to start?" />}
            />
            {errors.startWith?.message && <p role="alert" className="text-[12.5px] text-critical">{errors.startWith.message}</p>}
          </div>
          <Field label="Partner code" error={errors.partnerCode?.message} hint="If an implementation partner referred you." optional>
            <Input autoCapitalize="characters" {...form.register("partnerCode")} className="sm:max-w-[240px]" />
          </Field>
          <div className="flex flex-col gap-1.5">
            <label className="flex items-start gap-2.5 text-[13.5px] text-ink-2">
              <Checkbox className="mt-0.5" {...form.register("acceptTerms")} aria-invalid={errors.acceptTerms ? true : undefined} />
              <span>
                I accept the Marunthagam terms of service and privacy notice <span className="text-ink-4">(version {options.termsVersion})</span>. My details are used to run my account, as the DPDP Act 2023 requires.
              </span>
            </label>
            {errors.acceptTerms?.message && <p role="alert" className="text-[12.5px] text-critical">{errors.acceptTerms.message}</p>}
          </div>
        </div>
      )}

      {/* Bot trap (ONBOARDING.md anti-abuse): hidden from people and screen readers; bots fill it. */}
      <div aria-hidden="true" className="absolute -left-[9999px] h-px w-px overflow-hidden">
        <label>
          Website
          <input tabIndex={-1} autoComplete="off" {...form.register("website")} /> {/* design-ok: hidden honeypot field for bots, never shown */}
        </label>
      </div>

      <div className="flex gap-3">
        {step > 0 && (
          <Button type="button" variant="outline" size="lg" onClick={() => setStep((s) => s - 1)} data-testid="signup-back">
            Back
          </Button>
        )}
        {step < LAST ? (
          <Button type="submit" size="lg" className="flex-1" data-testid="signup-next">
            Continue
          </Button>
        ) : (
          <Button type="submit" size="lg" className="flex-1" loading={isSubmitting} data-testid="signup-submit">
            Create account
          </Button>
        )}
      </div>
    </form>
  );
}
