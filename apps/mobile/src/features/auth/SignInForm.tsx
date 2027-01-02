import { zodResolver } from "@hookform/resolvers/zod";
import { loginRequest, type LoginForm, type LoginRequest } from "@marunthagam/validation";
import { useRef } from "react";
import { Controller, useForm } from "react-hook-form";
import type { TextInput } from "react-native";
import { Button, Callout, Field, Input } from "@/ui";
import { signInProblem, useSignIn } from "./queries";

/** Email or mobile and password. With `identifier` only the password is asked: the same person unlocks the app. */
export function SignInForm({ identifier, action }: { identifier?: string; action: string }) {
  const signIn = useSignIn();
  const password = useRef<React.ComponentRef<typeof TextInput>>(null);
  const form = useForm<LoginForm, unknown, LoginRequest>({ resolver: zodResolver(loginRequest), defaultValues: { identifier: identifier ?? "", password: "" } });
  const { errors } = form.formState;
  const submit = form.handleSubmit((values) => signIn.mutate(values, { onError: () => form.resetField("password") }));
  return (
    <>
      {signIn.isError ? <Callout tone="critical">{signInProblem(signIn.error)}</Callout> : null}
      {identifier ? null : (
        <Controller
          control={form.control}
          name="identifier"
          render={({ field }) => (
            <Field label="Email or mobile" error={errors.identifier?.message}>
              <Input
                value={field.value}
                onChangeText={field.onChange}
                onBlur={field.onBlur}
                autoCapitalize="none"
                autoCorrect={false}
                autoComplete="username"
                textContentType="username"
                keyboardType="email-address"
                returnKeyType="next"
                submitBehavior="submit"
                onSubmitEditing={() => password.current?.focus()}
              />
            </Field>
          )}
        />
      )}
      <Controller
        control={form.control}
        name="password"
        render={({ field }) => (
          <Field label="Password" error={errors.password?.message}>
            <Input
              ref={password}
              value={field.value}
              onChangeText={field.onChange}
              onBlur={field.onBlur}
              secureTextEntry
              autoCapitalize="none"
              autoCorrect={false}
              autoComplete="current-password"
              textContentType="password"
              returnKeyType="go"
              onSubmitEditing={() => void submit()}
            />
          </Field>
        )}
      />
      <Button size="lg" block title={action} loading={signIn.isPending} onPress={() => void submit()} />
    </>
  );
}
