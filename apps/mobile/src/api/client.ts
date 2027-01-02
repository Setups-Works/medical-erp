import { createApiClient } from "@marunthagam/api-client";
import { env } from "@/config/env";
import { session } from "./session";

/** The only way the app talks to the server. It adds the access token and branch, and renews the session once for all calls that need it. */
export const api = createApiClient({
  baseUrl: env.apiUrl,
  getAccessToken: session.accessToken,
  getRefreshToken: session.refreshToken,
  getBranchId: session.branchId,
  isSignedIn: () => session.get().status === "signedIn",
  afterRefresh: (tokens) => session.keep(tokens),
  onSession: session.renewed,
});
