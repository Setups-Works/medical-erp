import { createApiClient } from "@meno/api-client";
import { env } from "@/config/env";
import { deviceBridge } from "./desktopDevice";
import { sessionStore } from "./session";

// The desktop app's registered counter device (PLT-35): read once, then sent with every call. A browser has none.
let deviceId: string | null = null;
if (typeof window !== "undefined") {
  void deviceBridge()?.device.get().then((d) => { deviceId = d?.id ?? null; }).catch(() => { deviceId = null; });
}

/** The one configured client (apps/web AGENTS.md). Branch header comes with the app shell (useBranch). */
export const api = createApiClient({
  baseUrl: env.apiBaseUrl,
  getAccessToken: sessionStore.accessToken,
  onSession: sessionStore.set,
  getDeviceId: () => deviceId,
});
