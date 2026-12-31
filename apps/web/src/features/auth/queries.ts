"use client";

import { setActiveBranch } from "@/stores/activeBranch";
import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import type { AcceptInvitationRequest, SignupRequest } from "@marunthagam/api-client";
import { signChallenge } from "@/features/platform/webauthn";
import { clearDay } from "@/features/fieldSales/device";
import { api } from "@/lib/api";
import { forgetOfflineSession, restoreOfflineSession } from "@/lib/offlineSession";
import { keys } from "@/lib/query/keys";
import { sessionStore } from "@/lib/session";
import { forgetPractice, isPractising } from "@/stores/practice";
import { counterLock, languageHold } from "@/stores/counterLock";

let opened = false;

/**
 * The desktop app opens as the person still signed in on this computer, without waiting for the server (ADR-0035); it did so
 * before only when there was no connection (DSK-02). Only the frame and the menu come from here: every call waits for the token
 * the server is asked for at the same moment, and a refusal ends the session. Once per start.
 */
async function keptSession(qc: QueryClient) {
  if (opened || isPractising() || counterLock.isLocked()) return null;
  opened = true;
  const kept = await restoreOfflineSession();
  if (!kept) return null;
  const session = { user: kept.user };
  sessionStore.set(session);
  // Marked as out of date, so both are asked for again as soon as the token is there.
  const from = { updatedAt: 0 };
  qc.setQueryData([...keys.me, kept.user.id ?? ""], kept.me, from);
  if (kept.edition) qc.setQueryData(keys.myEdition, kept.edition, from);
  void confirmKept(qc, kept.user);
  return session;
}

async function confirmKept(qc: QueryClient, user: { id?: string; tenantId?: string }) {
  const tokens = await api.refresh();
  if (tokens) {
    if (tokens.user?.id === user.id && tokens.user?.tenantId === user.tenantId) return void qc.setQueryData(keys.session, tokens);
    // The sign-in cookie is another person's: nothing of the one kept here may stay on the screen.
    await forgetOfflineSession();
    window.location.replace("/");
    return;
  }
  if (api.isUnreachable()) return; // carries on offline, as before
  qc.removeQueries({ queryKey: keys.me });
  qc.removeQueries({ queryKey: keys.myEdition });
  qc.setQueryData(keys.session, null);
}

/** Restores the session on load from the meno_refresh cookie (one refresh call per page load). */
export function useSession() {
  const qc = useQueryClient();
  return useQuery({
    queryKey: keys.session,
    queryFn: async () => sessionStore.get() ?? (await keptSession(qc)) ?? (await api.refresh()),
    staleTime: Infinity,
    retry: false,
    // Without a connection it must answer "nobody", not wait: a page that works offline then opens.
    networkMode: "always",
  });
}

function useSignedIn() {
  const qc = useQueryClient();
  return (tokens: Parameters<typeof sessionStore.set>[0]) => {
    counterLock.unlock();
    languageHold.set(null);
    sessionStore.set(tokens);
    qc.setQueryData(keys.session, tokens);
    qc.removeQueries({ queryKey: keys.onboarding.all });
  };
}

export function useLogin() {
  const signedIn = useSignedIn();
  return useMutation({
    mutationFn: (body: { identifier: string; password: string }) => api.post("/api/v1/auth/login", { body }),
    onSuccess: signedIn,
  });
}

/** The second step of a risky sign-in (SEC-13): the browser's passkey signs the challenge the sign-in sent; the server checks the answer and issues the tokens. */
export function useStepUpLogin() {
  const signedIn = useSignedIn();
  return useMutation({
    mutationFn: async (c: { challengeId: string; challenge: string; rpId: string; credentialIds: string[]; timeoutSeconds: number }) => {
      const answer = await signChallenge(c);
      return api.post("/api/v1/auth/step-up", { body: { challengeId: c.challengeId, credentialId: answer.credentialId, clientDataJSON: answer.clientDataJSON, authenticatorData: answer.authenticatorData, signature: answer.signature } });
    },
    onSuccess: signedIn,
  });
}

export function useLogout() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => api.post("/api/v1/auth/logout"),
    onSettled: () => {
      sessionStore.set(null);
      void forgetOfflineSession();
      qc.clear();
      void clearDay();
      // The next sign-in asks which branch again.
      setActiveBranch(undefined);
      forgetPractice();
      languageHold.set(null);
      counterLock.unlock();
    },
  });
}

/** PLT-08: ends every session of this user (all browsers and counter PCs), then this one. */
export function useLogoutAll() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async () => {
      // From practice (AUT-12) this must end the person's real sessions, not the practice account's.
      if (isPractising()) {
        forgetPractice();
        await api.refresh();
      }
      return api.post("/api/v1/auth/logout-all");
    },
    onSettled: () => {
      sessionStore.set(null);
      void forgetOfflineSession();
      qc.clear();
      void clearDay();
      // The next sign-in asks which branch again.
      setActiveBranch(undefined);
      forgetPractice();
      languageHold.set(null);
      counterLock.unlock();
    },
  });
}

export function useSignupOptions() {
  return useQuery({ queryKey: keys.signupOptions, queryFn: () => api.get("/api/v1/auth/signup/options"), staleTime: 10 * 60_000 });
}

export function useSignup() {
  const signedIn = useSignedIn();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: SignupRequest; idempotencyKey: string }) => api.post("/api/v1/auth/signup", { body, idempotencyKey }),
    onSuccess: signedIn,
  });
}

export function useVerificationStatus(enabled = true) {
  return useQuery({ queryKey: keys.verification, queryFn: () => api.get("/api/v1/auth/verification"), enabled });
}

/**
 * Confirms the email link once per token. A query (not a mutation) so the single-use POST is de-duplicated across
 * re-renders and Strict Mode remounts; never retried or refetched.
 */
export function useConfirmEmail(token: string) {
  const qc = useQueryClient();
  return useQuery({
    queryKey: ["auth", "verify-email", token],
    queryFn: async () => {
      await api.post("/api/v1/auth/verify-email", { body: { token } });
      await qc.invalidateQueries({ queryKey: keys.verification });
      return true;
    },
    retry: false,
    staleTime: Infinity,
    gcTime: Infinity,
    refetchOnMount: false,
    refetchOnReconnect: false,
  });
}

export function useResendEmail() {
  return useMutation({ mutationFn: () => api.post("/api/v1/auth/verify-email/resend") });
}

export function useForgotPassword() {
  return useMutation({ mutationFn: (email: string) => api.post("/api/v1/auth/password/forgot", { body: { email } }) });
}

export function useResetPassword() {
  return useMutation({ mutationFn: (body: { token: string; password: string }) => api.post("/api/v1/auth/password/reset", { body }) });
}

export function useSendMobileOtp() {
  return useMutation({ mutationFn: () => api.post("/api/v1/auth/verify-mobile/send") });
}

export function useVerifyMobile() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (code: string) => api.post("/api/v1/auth/verify-mobile", { body: { code } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.verification }),
  });
}

// Accept invitation (identity / auth InvitationController, PLT-06): public, the link token is the key.
export function useInvitation(token: string | null) {
  return useQuery({
    queryKey: keys.invitation(token ?? ""),
    queryFn: () => api.get("/api/v1/invitations/{token}", { params: { token: token ?? "" } }),
    enabled: Boolean(token),
    retry: false,
  });
}

export function useAcceptInvitation(token: string) {
  const signedIn = useSignedIn();
  return useMutation({
    mutationFn: (body: AcceptInvitationRequest) => api.post("/api/v1/invitations/{token}/accept", { params: { token }, body }),
    onSuccess: signedIn,
  });
}

/** Login / sign-up finish: read the checklist to know where to land. */
export function useFetchChecklist() {
  const qc = useQueryClient();
  return () => qc.fetchQuery({ queryKey: keys.onboarding.checklist, queryFn: () => api.get("/api/v1/onboarding") });
}
