import { isApiError, type SignupRequest } from "@marunthagam/api-client";
import { useMutation, useQuery } from "@tanstack/react-query";
import type { LoginRequest } from "@marunthagam/validation";
import { api } from "@/api/client";
import { problemMessage } from "@/api/problem";
import { session } from "@/api/session";
import { startWith } from "@/features/setup/steps";
import { canUseBiometrics } from "./biometrics";

/**
 * A sign-in that was refused, in words. A passkey can't be used in the app yet. A 401 without a reason comes from a server that doesn't
 * know the app's sign-in: it is older than the app. The usual words for it, "Your session has ended", would be wrong here.
 */
export function signInProblem(error: unknown) {
  if (isApiError(error) && error.code === "AUTH_STEP_UP_REQUIRED") return "Your business asks for a passkey for this sign-in, and the app can't use one yet. Sign in on the web, or ask the business owner.";
  if (isApiError(error) && error.code === "HTTP_401") return "The Marunthagam server must be updated before you can sign in with the app. Your password is not the problem. Until then, sign in on the web.";
  return problemMessage(error, "Couldn't sign in. Try again.");
}

/** Ends a session on the server. Without a connection it stays there until it expires, or until Sign out everywhere. */
const endOnServer = (refreshToken: string) => api.post("/api/v1/auth/app/logout", { body: { refreshToken } }).catch(() => undefined);

/** Sign in, and also unlock with the password: then the session from before is ended. */
export const useSignIn = () =>
  useMutation({
    mutationFn: async (body: LoginRequest) => {
      const before = session.refreshTokenToEnd();
      const tokens = await api.post("/api/v1/auth/app/login", { body });
      await session.start(tokens, body.identifier);
      if (before) void endOnServer(before);
    },
  });

export const useSignupOptions = () => useQuery({ queryKey: ["signup-options"], queryFn: () => api.get("/api/v1/auth/signup/options"), staleTime: 10 * 60_000 });

/** The account was made, only signing in failed: the person signs in by hand, and must not be told that nothing was created. */
export class AccountReady extends Error {}

/**
 * A new business and its owner. The server answers a sign-up with the web's session, in a cookie the app doesn't keep, so the app then
 * signs in as it always does. Sent again with the same id, the server gives back the same account.
 */
export const useSignup = () =>
  useMutation({
    mutationFn: async ({ body, id }: { body: SignupRequest; id: string }) => {
      await api.post("/api/v1/auth/signup", { body, idempotencyKey: id });
      const tokens = await api.post("/api/v1/auth/app/login", { body: { identifier: body.email, password: body.password } }).catch(() => {
        throw new AccountReady();
      });
      startWith("/setup"); // A new shop has nothing yet: the set-up opens first.
      await session.start(tokens, body.email);
    },
  });

/** The server answers the same whether the email has an account or not. */
export const useForgotPassword = () => useMutation({ mutationFn: (email: string) => api.post("/api/v1/auth/password/forgot", { body: { email } }) });

/** Signs out of this phone at once, with or without a connection. */
export async function signOut() {
  const before = session.refreshTokenToEnd();
  await session.end();
  if (before) void endOnServer(before);
}

/** Every phone, browser and computer of this person. The server must answer: otherwise nothing has changed and they stay signed in. */
export const useSignOutEverywhere = () =>
  useMutation({
    mutationFn: async () => {
      await api.post("/api/v1/auth/logout-all");
      await session.end("You are signed out on all your devices.");
    },
  });

export const useCanUseBiometrics = () => useQuery({ queryKey: ["biometrics"], queryFn: canUseBiometrics, staleTime: 0, networkMode: "always" });
