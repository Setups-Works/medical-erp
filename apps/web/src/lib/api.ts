import { createApiClient, isApiError, type TokenResponse } from "@meno/api-client";
import { env } from "@/config/env";
import { deviceBridge } from "./desktopDevice";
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

/** The one configured client (apps/web AGENTS.md). Branch header comes with the app shell (useBranch). */
export const api = createApiClient({
  baseUrl: env.apiBaseUrl,
  getAccessToken: sessionStore.accessToken,
  onSession: sessionStore.set,
  // The practice company knows no counter device.
  getDeviceId: () => (isPractising() ? null : deviceId),
  afterRefresh: practiceSession,
});
