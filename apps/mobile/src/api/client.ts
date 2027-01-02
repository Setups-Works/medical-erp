import { createApiClient } from "@marunthagam/api-client";
import { env } from "@/config/env";

/** The only way the app talks to the server. Sign-in and the saved session arrive with MF-03; until then every call is signed out. */
export const api = createApiClient({
  baseUrl: env.apiUrl,
  getAccessToken: () => null,
  onSession: () => undefined,
  refreshOnUnauthorized: false,
});
