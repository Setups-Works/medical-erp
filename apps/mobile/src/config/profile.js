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
  return { key, apiUrl, ...PROFILES[key] };
}

module.exports = { PROFILES, readProfile };
