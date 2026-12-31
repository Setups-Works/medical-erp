import { createApiClient, isApiError, isNoAnswerStatus, type TokenResponse } from "@marunthagam/api-client";
import { connectionStore } from "@/stores/connection";
import { env } from "@/config/env";
import { deviceBridge } from "./desktopDevice";
import { forgetOfflineSession } from "./offlineSession";
import { isPractising, leavePractice } from "@/stores/practice";
import { sessionStore } from "./session";

// The desktop app's registered counter device (PLT-35): read once, then sent with every call. A browser has none.
let deviceId: string | null = null;
if (typeof window !== "undefined") {
  void deviceBridge()?.device.get().then((d) => { deviceId = d?.id ?? null; }).catch(() => { deviceId = null; });
}

/**
 * While this tab practises (AUT-12) every renewed session is swapped for the practice company's. When practice is over
 * the page reloads into the real business; it never goes on silently, or a "practice" bill would be a real one.
 */
async function practiceSession(real: TokenResponse): Promise<TokenResponse> {
  if (!isPractising()) return real;
  const asReal = createApiClient({ baseUrl: env.apiBaseUrl, getAccessToken: () => real.accessToken ?? null, onSession: () => undefined, refreshOnUnauthorized: false });
  try {
    return await asReal.post("/api/v1/auth/practice");
  } catch (e) {
    if (isApiError(e) && e.status >= 400 && e.status < 500) {
      leavePractice();
      return new Promise(() => undefined); // the page is reloading: nothing may go on with either session
    }
    throw e;
  }
}

/** Every call tells the connection store whether the server answered. */
const watchedFetch: typeof fetch = async (input, init) => {
  try {
    const res = await fetch(input, init);
    connectionStore.set(!isNoAnswerStatus(res.status));
    return res;
  } catch (e) {
    if (!(e instanceof DOMException && e.name === "AbortError")) connectionStore.set(false);
    throw e;
  }
};

/** The one configured client (apps/web AGENTS.md). Branch header comes with the app shell (useBranch). */
export const api = createApiClient({
  baseUrl: env.apiBaseUrl,
  getAccessToken: sessionStore.accessToken,
  isSignedIn: () => sessionStore.get() !== null,
  fetch: watchedFetch,
  onSession: (tokens) => {
    if (!tokens) {
      // No answer says nothing about the session (a counter billing offline stays signed in); a refusal ends it.
      if (api.isUnreachable() && sessionStore.get()) return;
      if (!api.isUnreachable()) void forgetOfflineSession();
    }
    sessionStore.set(tokens);
  },
  // The practice company knows no counter device.
  getDeviceId: () => (isPractising() ? null : deviceId),
  afterRefresh: practiceSession,
});
