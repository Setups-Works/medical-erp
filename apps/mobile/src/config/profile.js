// @ts-check
// Plain JavaScript: app.config.ts loads this file in Node, which cannot load a second TypeScript file on every version.

/** The three builds of the app. Each has its own app id, so all of them can sit on one phone. */
const PROFILES = Object.freeze({
  local: { name: "Marunthagam Local", appId: "com.setupsworks.marunthagam.local", scheme: "marunthagam-local" },
  staging: { name: "Marunthagam Staging", appId: "com.setupsworks.marunthagam.staging", scheme: "marunthagam-staging" },
  production: { name: "Marunthagam", appId: "com.setupsworks.marunthagam", scheme: "marunthagam" },
});

/** @typedef {keyof typeof PROFILES} ProfileName */

/** @type {(v: string) => v is ProfileName} */
const isProfile = (v) => Object.prototype.hasOwnProperty.call(PROFILES, v);

/**
 * Reads the build settings. Throws on a wrong one, so a bad build stops on the computer and not in a shop.
 * @param {Record<string, string | undefined>} env
 */
function readProfile(env) {
  const key = env.APP_ENV || "local";
  if (!isProfile(key)) throw new Error(`APP_ENV is "${key}". Use ${Object.keys(PROFILES).join(", ")}.`);

  const apiUrl = (env.EXPO_PUBLIC_API_URL ?? "").trim().replace(/\/+$/, "");
  if (apiUrl && !/^https?:\/\/[^/\s]+$/.test(apiUrl)) {
    throw new Error("EXPO_PUBLIC_API_URL must be only the address, such as https://api.example.com, without a path.");
  }
  if (key !== "local" && !apiUrl.startsWith("https://")) {
    throw new Error(`EXPO_PUBLIC_API_URL must be set and start with https:// for ${key}.`);
  }
  const easProjectId = (env.EXPO_PUBLIC_EAS_PROJECT_ID ?? "").trim();
  if (easProjectId && !/^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(easProjectId)) {
    throw new Error("EXPO_PUBLIC_EAS_PROJECT_ID must be the project's id from expo.dev, such as 01234567-89ab-cdef-0123-456789abcdef.");
  }
  const sentryDsn = (env.EXPO_PUBLIC_SENTRY_DSN ?? "").trim();
  if (sentryDsn && !/^https:\/\/\w+@[\w.-]+\/\d+$/.test(sentryDsn)) {
    throw new Error("EXPO_PUBLIC_SENTRY_DSN must be the project's DSN from Sentry, such as https://key@o1.ingest.sentry.io/1.");
  }
  return { key, apiUrl, easProjectId, sentryDsn, ...PROFILES[key] };
}

module.exports = { PROFILES, readProfile };
