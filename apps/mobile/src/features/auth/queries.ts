import { isApiError } from "@marunthagam/api-client";
import { useMutation, useQuery } from "@tanstack/react-query";
import type { LoginRequest } from "@marunthagam/validation";
import { api } from "@/api/client";
import { problemMessage } from "@/api/problem";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { canUseBiometrics } from "./biometrics";

/** A sign-in that was refused, in words. A passkey can't be used in the app yet. */
export const signInProblem = (error: unknown) =>
  isApiError(error) && error.code === "AUTH_STEP_UP_REQUIRED"
    ? "Your business asks for a passkey for this sign-in, and the app can't use one yet. Sign in on the web, or ask the business owner."
    : problemMessage(error, "Couldn't sign in. Try again.");

/** Ends a session on the server. Without a connection it stays there until it expires, or until Sign out everywhere. */
const endOnServer = (refreshToken: string) => api.post("/api/v1/auth/app/logout", { body: { refreshToken } }).catch(() => undefined);

/** Sign in, and also unlock with the password: then the session from before is ended. */
export const useSignIn = () =>
  useMutation({
    mutationFn: async (body: LoginRequest) => {
      const before = session.refreshTokenToEnd();
      const samePerson = session.get().person?.id;
      const tokens = await api.post("/api/v1/auth/app/login", { body });
      if (samePerson !== tokens.user?.id) queryClient.clear();
      await session.start(tokens, body.identifier);
      if (before) void endOnServer(before);
    },
  });

/** Signs out of this phone at once, with or without a connection. */
export async function signOut() {
  const before = session.refreshTokenToEnd();
  await session.end();
  queryClient.clear();
  if (before) void endOnServer(before);
}

/** Every phone, browser and computer of this person. The server must answer: otherwise nothing has changed and they stay signed in. */
export const useSignOutEverywhere = () =>
  useMutation({
    mutationFn: async () => {
      await api.post("/api/v1/auth/logout-all");
      await session.end("You are signed out on all your devices.");
      queryClient.clear();
    },
  });

export const useMe = () => useQuery({ queryKey: ["me"], queryFn: ({ signal }) => api.get("/api/v1/auth/me", { signal }) });

export const useCanUseBiometrics = () => useQuery({ queryKey: ["biometrics"], queryFn: canUseBiometrics, staleTime: 0, networkMode: "always" });
