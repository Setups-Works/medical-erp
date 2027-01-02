import { createApiClient } from "@marunthagam/api-client";
import { Platform } from "react-native";
import { env } from "@/config/env";
import { session } from "./session";

/** As the list of sign-ins names this phone (`deviceName` in packages/ui). No version: after every update it would look like a new device. */
function userAgent() {
  const model = Platform.OS === "ios" ? (Platform.isPad ? "iPad" : "iPhone") : Platform.OS === "android" ? Platform.constants.Model : "phone";
  return `MarunthagamApp (${model.replace(/[^\x20-\x7e]|[;()]/g, "") || "phone"}; ${Platform.OS === "ios" ? "iOS" : "Android"})`;
}

/** The only way the app talks to the server. It adds the access token and branch, and renews the session once for all calls that need it. */
export const api = createApiClient({
  baseUrl: env.apiUrl,
  userAgent: userAgent(),
  getAccessToken: session.accessToken,
  getRefreshToken: session.refreshToken,
  getBranchId: session.branchId,
  isSignedIn: () => session.get().status === "signedIn",
  afterRefresh: (tokens) => session.keep(tokens),
  onSession: session.renewed,
});
