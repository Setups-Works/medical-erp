import type { ExpoConfig } from "expo/config";
import { version } from "./package.json";
import { readProfile } from "./src/config/profile";

const profile = readProfile(process.env);
const INK = "#242424"; // the icon's own background, as on the desktop app

const config: ExpoConfig = {
  name: profile.name,
  slug: "marunthagam",
  version,
  scheme: profile.scheme,
  orientation: "default",
  userInterfaceStyle: "automatic",
  icon: "./assets/icon.png",
  platforms: ["ios", "android"],
  ios: { bundleIdentifier: profile.appId, supportsTablet: true },
  android: {
    package: profile.appId,
    adaptiveIcon: { backgroundColor: INK, foregroundImage: "./assets/icon-mark.png", monochromeImage: "./assets/icon-mark.png" },
  },
  plugins: ["expo-router", ["expo-splash-screen", { backgroundColor: INK, image: "./assets/icon-mark.png", imageWidth: 200 }]],
  experiments: { typedRoutes: true },
  extra: { profile: profile.key, apiUrl: profile.apiUrl },
};

export default config;
