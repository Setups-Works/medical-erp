import Constants from "expo-constants";
import { PROFILES, type ProfileName } from "./profile";

const extra: Record<string, unknown> = Constants.expoConfig?.extra ?? {};
const profile: ProfileName = extra.profile === "staging" || extra.profile === "production" ? extra.profile : "local";

/** What app.config.ts put into this build. */
export const env = {
  profile,
  appName: PROFILES[profile].name,
  /** "" when no address was set; the start screen then says what to do. */
  apiUrl: typeof extra.apiUrl === "string" ? extra.apiUrl : "",
  /** The app's project at Expo, which hands out push addresses. "" when this build has none: then there is no push. */
  easProjectId: typeof extra.easProjectId === "string" ? extra.easProjectId : "",
  version: Constants.expoConfig?.version ?? "",
};
