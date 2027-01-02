import { zodResolver } from "@hookform/resolvers/zod";
import { isApiError, type SignupOptions } from "@marunthagam/api-client";
import { SIGNUP_CODE_FIELDS, SIGNUP_STEPS, signupForm, startOption, toSignupRequest, type SignupForm, type SignupValues } from "@marunthagam/validation";
import { router } from "expo-router";
import { useEffect, useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { BackHandler } from "react-native";
import { applyApiError, problemMessage } from "@/api/problem";
import { session } from "@/api/session";
import { useDocumentId } from "@/offline/id";
import { Button, Callout, Checkbox, Field, Header, Input, type InputProps, Screen, Select, Skeleton, Text } from "@/ui";
import { AccountReady, useSignup, useSignupOptions } from "./queries";

const LAST = SIGNUP_STEPS.length - 1;
const TITLE = "Create a new shop";
const leave = () => (router.canGoBack() ? router.back() : router.replace("/login"));

/** The start of Set up my shop: the business and its owner. Same steps, rules and words as the web's /signup. */
export function SignupScreen() {
  const options = useSignupOptions();
  if (options.data?.open) return <Steps options={options.data} />;
  return (
    <Screen header={<Header title={TITLE} onBack={leave} />}>
      {options.data ? (
        <Callout tone="warning" title="Sign-up is closed right now">
          Ask us for an invitation, or try again later.
        </Callout>
      ) : options.isError ? (
        <>
          <Callout tone="critical">{problemMessage(options.error, "Couldn't load the sign-up form.")}</Callout>
          <Button variant="outline" title="Try again" loading={options.isFetching} onPress={() => void options.refetch()} />
        </>
      ) : (
        [0, 1, 2, 3].map((i) => <Skeleton key={i} height={44} />)
      )}
    </Screen>
  );
}

function Steps({ options }: { options: SignupOptions }) {
  const signup = useSignup();
  const { id, renew } = useDocumentId();
  const [step, setStep] = useState(0);
  const [problem, setProblem] = useState<string | null>(null);
  const schema = useMemo(() => signupForm(options.minPasswordLength), [options.minPasswordLength]);
  const form = useForm<SignupForm, unknown, SignupValues>({
    resolver: zodResolver(schema),
    // `website` is the server's trap for bots and stays empty.
    defaultValues: { ownerName: "", mobile: "", email: "", password: "", businessName: "", stateCode: "", partnerCode: "", startWith: options.startOptions[0] ?? "", acceptTerms: false, website: "" },
  });

  const back = () => (step ? setStep(step - 1) : leave());
  useEffect(() => {
    if (!step) return;
    // Android's back button goes one step back and keeps what was typed.
    const button = BackHandler.addEventListener("hardwareBackPress", () => {
      setStep(step - 1);
      return true;
    });
    return () => button.remove();
  }, [step]);

  /** Opens the first step that has an error. */
  const showFirstError = () => {
    const i = SIGNUP_STEPS.findIndex((s) => s.fields.some((f) => form.getFieldState(f).error));
    if (i >= 0) setStep(i);
  };
  const create = form.handleSubmit((values) => {
    setProblem(null);
    signup.mutate(
      { body: toSignupRequest(values, options.termsVersion), id },
      {
        onError: (error) => {
          if (error instanceof AccountReady) return void session.end("Your account is ready. Sign in with your email and password.").then(leave);
          // The server has answered no, so a corrected form is a new sign-up. Without an answer the same one is sent again.
          const placed = applyApiError(error, form.setError, SIGNUP_CODE_FIELDS);
          if (isApiError(error) && error.status >= 400 && error.status < 500) renew();
          setProblem(placed);
          showFirstError();
        },
      },
    );
  }, showFirstError);
  const next = async () => {
    if (step === LAST) return create();
    if (await form.trigger([...SIGNUP_STEPS[step]!.fields])) setStep(step + 1);
  };

  const text = (name: "ownerName" | "mobile" | "email" | "password" | "businessName" | "partnerCode", label: string, input: InputProps, hint?: string) => (
    <Controller
      key={name}
      control={form.control}
      name={name}
      render={({ field, fieldState }) => (
        <Field label={label} hint={hint} error={fieldState.error?.message} optional={name === "partnerCode"}>
          <Input {...input} value={field.value} onChangeText={field.onChange} onBlur={field.onBlur} />
        </Field>
      )}
    />
  );
  const choice = (name: "stateCode" | "startWith", label: string, placeholder: string, list: { value: string; label: string; sub?: string }[]) => (
    <Controller
      key={name}
      control={form.control}
      name={name}
      render={({ field, fieldState }) => (
        <Field label={label} error={fieldState.error?.message}>
          <Select value={field.value} onValueChange={field.onChange} options={list} placeholder={placeholder} />
        </Field>
      )}
    />
  );

  return (
    <Screen
      header={<Header title={TITLE} sub={`Step ${step + 1} of ${SIGNUP_STEPS.length}: ${SIGNUP_STEPS[step]!.title}`} onBack={back} />}
      footer={<Button size="lg" block title={step === LAST ? "Create account" : "Continue"} loading={signup.isPending} onPress={() => void next()} />}
    >
      {problem ? <Callout tone="critical">{problem}</Callout> : null}
      {step === 0
        ? [
            text("ownerName", "Your name", { autoComplete: "name", textContentType: "name", autoCapitalize: "words" }),
            text("mobile", "Mobile", { prefix: "+91", keyboardType: "phone-pad", autoComplete: "tel", textContentType: "telephoneNumber" }),
            text("email", "Email", { keyboardType: "email-address", autoCapitalize: "none", autoCorrect: false, autoComplete: "email", textContentType: "emailAddress" }, "You'll sign in with this."),
            text("password", "Password", { secureTextEntry: true, autoCapitalize: "none", autoCorrect: false, autoComplete: "new-password", textContentType: "newPassword" }, `At least ${options.minPasswordLength} characters.`),
          ]
        : null}
      {step === 1
        ? [
            text("businessName", "Business name", { autoComplete: "organization", textContentType: "organizationName", autoCapitalize: "words" }, "The legal name is filled from your GSTIN later."),
            choice("stateCode", "State", "Choose your state", options.states.map((s) => ({ value: s.code, label: s.name }))),
          ]
        : null}
      {step === 2 ? (
        <>
          {choice("startWith", "How would you like to start?", "Choose how to start", options.startOptions.map((code) => ({ value: code, label: startOption(code).label, sub: startOption(code).description || undefined })))}
          {text("partnerCode", "Partner code", { autoCapitalize: "characters", autoCorrect: false }, "If an implementation partner referred you.")}
          <Controller
            control={form.control}
            name="acceptTerms"
            render={({ field, fieldState }) => (
              <Checkbox checked={field.value} onChange={field.onChange} error={fieldState.error?.message}>
                {`I accept the Marunthagam terms of service and privacy notice (version ${options.termsVersion}). My details are used to run my account, as the DPDP Act 2023 requires.`}
              </Checkbox>
            )}
          />
          <Text variant="small" color="ink3">
            We send a link to your email to confirm it.
          </Text>
        </>
      ) : null}
    </Screen>
  );
}
