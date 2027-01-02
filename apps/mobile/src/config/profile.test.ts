import { PROFILES, readProfile } from "./profile";

const URL = "https://api.example.com";

test("local is the default and may have no address yet", () => {
  expect(readProfile({})).toMatchObject({ key: "local", apiUrl: "", appId: PROFILES.local.appId });
  expect(readProfile({ EXPO_PUBLIC_API_URL: "http://192.168.1.5:8080/" }).apiUrl).toBe("http://192.168.1.5:8080");
});

test("the three builds can sit side by side on one phone", () => {
  const all = Object.values(PROFILES);
  expect(new Set(all.map((p) => p.appId)).size).toBe(3);
  expect(new Set(all.map((p) => p.scheme)).size).toBe(3);
});

test.each(["staging", "production"])("%s needs an https address", (APP_ENV) => {
  expect(readProfile({ APP_ENV, EXPO_PUBLIC_API_URL: URL }).apiUrl).toBe(URL);
  expect(() => readProfile({ APP_ENV })).toThrow("https://");
  expect(() => readProfile({ APP_ENV, EXPO_PUBLIC_API_URL: "http://api.example.com" })).toThrow("https://");
});

test("a wrong setting stops the build", () => {
  expect(() => readProfile({ APP_ENV: "prod" })).toThrow('APP_ENV is "prod"');
  expect(() => readProfile({ EXPO_PUBLIC_API_URL: `${URL}/api/v1` })).toThrow("without a path");
  expect(() => readProfile({ EXPO_PUBLIC_API_URL: "api.example.com" })).toThrow("without a path");
  expect(() => readProfile({ EXPO_PUBLIC_EAS_PROJECT_ID: "marunthagam" })).toThrow("expo.dev");
  expect(() => readProfile({ EXPO_PUBLIC_SENTRY_DSN: "sentry.io" })).toThrow("DSN from Sentry");
});
