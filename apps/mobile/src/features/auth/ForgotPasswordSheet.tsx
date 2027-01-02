import { zodResolver } from "@hookform/resolvers/zod";
import { forgotPasswordRequest, type ForgotPasswordRequest } from "@marunthagam/validation";
import { Controller, useForm } from "react-hook-form";
import { problemMessage } from "@/api/problem";
import { Button, Callout, Field, Input, Sheet } from "@/ui";
import { useForgotPassword } from "./queries";

/** The link opens in the browser; afterwards the person signs in here with the new password. `typed`: what the sign-in form already has. */
export function ForgotPasswordSheet({ typed, onClose }: { typed: string; onClose: () => void }) {
  const forgot = useForgotPassword();
  const form = useForm<ForgotPasswordRequest>({ resolver: zodResolver(forgotPasswordRequest), defaultValues: { email: typed.includes("@") ? typed : "" } });
  const submit = form.handleSubmit(({ email }) => forgot.mutate(email));
  return (
    <Sheet open onClose={onClose} title="Reset your password" description="Enter the email you sign in with. We'll send a link to choose a new password.">
      {forgot.isSuccess ? (
        <>
          <Callout tone="success" title="Check your email">{`If ${forgot.variables} has a Marunthagam account, a reset link is on its way. It works once.`}</Callout>
          <Button size="lg" block title="Back to sign in" onPress={onClose} />
          <Button block variant="outline" title="Use a different email" onPress={() => forgot.reset()} />
        </>
      ) : (
        <>
          {forgot.isError ? <Callout tone="critical">{problemMessage(forgot.error, "Couldn't send the link. Try again.")}</Callout> : null}
          <Controller
            control={form.control}
            name="email"
            render={({ field, fieldState }) => (
              <Field label="Email" error={fieldState.error?.message}>
                <Input value={field.value} onChangeText={field.onChange} onBlur={field.onBlur} autoCapitalize="none" autoCorrect={false} autoComplete="email" textContentType="emailAddress" keyboardType="email-address" returnKeyType="send" onSubmitEditing={() => void submit()} />
              </Field>
            )}
          />
          <Button size="lg" block title="Send reset link" loading={forgot.isPending} onPress={() => void submit()} />
        </>
      )}
    </Sheet>
  );
}
