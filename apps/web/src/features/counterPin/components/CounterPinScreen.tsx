"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { toast } from "sonner";
import { useKeyText, Button, Callout, Field, Input, PageHeader, PasswordInput, Skeleton } from "@marunthagam/ui";
import { counterPinForm, removeCounterPinForm, type CounterPinForm, type RemoveCounterPinForm } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useMyCounterPin, useRemoveCounterPin, useSetCounterPin } from "../queries";

/** My counter PIN (/me/counter-pin, PLT-10): set, change or remove it, proving the password each time. */
export function CounterPinScreen() {
  const keyText = useKeyText();
  const status = useMyCounterPin();
  return (
    <div className="flex max-w-[480px] flex-col gap-4" data-testid="counter-pin">
      <PageHeader eyebrow="Profile" title="My counter PIN" description={keyText("Switch user on a counter computer without signing out. Ctrl+Alt+L locks the screen.")} className="mb-0" />
      {status.isPending && <Skeleton className="h-48" />}
      {status.isError && (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void status.refetch()}>Try again</Button>}>
          {problemMessage(status.error, "Couldn't load your counter PIN.")}
        </Callout>
      )}
      {status.data && !status.data.allowed && (
        <div data-testid="pin-not-allowed">
          <Callout tone="info">Your account signs in with a passkey, so it can’t use a counter PIN.</Callout>
        </div>
      )}
      {status.data?.allowed && (
        <>
          <p className="text-[13.5px] text-ink-3" data-testid="pin-state">
            {status.data.set ? "You have a counter PIN." : "You don’t have a counter PIN yet."} After {status.data.maxAttempts} wrong tries it is locked for {status.data.lockMinutes} minutes.
          </p>
          <SetPin minLength={status.data.minLength ?? 0} maxLength={status.data.maxLength ?? 0} has={status.data.set === true} />
          {status.data.set && <RemovePin />}
        </>
      )}
    </div>
  );
}

function SetPin({ minLength, maxLength, has }: { minLength: number; maxLength: number; has: boolean }) {
  const save = useSetCounterPin();
  const [formError, setFormError] = useState<string | null>(null);
  const empty = { password: "", pin: "", confirmPin: "" };
  const form = useForm<CounterPinForm>({ resolver: zodResolver(counterPinForm(minLength, maxLength)), defaultValues: empty });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async ({ password, pin }) => {
    setFormError(null);
    try {
      await save.mutateAsync({ password, pin });
      form.reset(empty);
      toast.success("Counter PIN saved.");
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { IDENTITY_PASSWORD_WRONG: "password", IDENTITY_PIN_INVALID: "pin" }));
    }
  });
  const digits = { type: "password", inputMode: "numeric", autoComplete: "off", maxLength } as const;
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="pin-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Password" required error={errors.password?.message}>
        <PasswordInput autoComplete="current-password" {...form.register("password")} data-testid="pin-password" />
      </Field>
      <Field label="New PIN" required error={errors.pin?.message} hint={`${minLength} to ${maxLength} digits.`}>
        <Input {...digits} {...form.register("pin")} data-testid="pin-new" />
      </Field>
      <Field label="Repeat the PIN" required error={errors.confirmPin?.message}>
        <Input {...digits} {...form.register("confirmPin")} data-testid="pin-confirm" />
      </Field>
      <Button type="submit" className="self-start" loading={isSubmitting} data-testid="pin-save">
        {has ? "Change PIN" : "Set PIN"}
      </Button>
    </form>
  );
}

function RemovePin() {
  const remove = useRemoveCounterPin();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<RemoveCounterPinForm>({ resolver: zodResolver(removeCounterPinForm), defaultValues: { password: "" } });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (values) => {
    setFormError(null);
    try {
      await remove.mutateAsync(values);
      form.reset({ password: "" });
      toast.success("Counter PIN removed.");
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { IDENTITY_PASSWORD_WRONG: "password" }));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 border-t border-line pt-4" data-testid="pin-remove-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Password, to remove the PIN" required error={errors.password?.message}>
        <PasswordInput autoComplete="current-password" {...form.register("password")} data-testid="pin-remove-password" />
      </Field>
      <Button type="submit" variant="outline" className="self-start" loading={isSubmitting} data-testid="pin-remove">
        Remove PIN
      </Button>
    </form>
  );
}
