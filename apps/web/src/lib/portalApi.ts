import { createApiClient } from "@marunthagam/api-client";
import { env } from "@/config/env";

/**
 * Client for /api/v1/public/portal/* (WHS-10). The session is an HttpOnly cookie the browser sends by itself; a Marunthagam
 * sign-in in the same browser is never attached and never refreshed here.
 */
export const portalApi = createApiClient({ baseUrl: env.apiBaseUrl, getAccessToken: () => null, onSession: () => {}, refreshOnUnauthorized: false });
