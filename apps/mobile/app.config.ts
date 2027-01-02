import type { ExpoConfig } from "expo/config";
import { version } from "./package.json";
import { readProfile } from "./src/config/profile";

const profile = readProfile(process.env);
const INK = "#242424"; // the icon's own background, as on the desktop app
const CAMERA = "Marunthagam reads the barcode on a pack and takes the photo of your licence with the camera.";
const BLUETOOTH = "Marunthagam prints bills on your receipt printer over Bluetooth.";
const FACE_ID = "Unlock Marunthagam with your face instead of your password.";

const config: ExpoConfig = {
  name: profile.name,
  slug: "marunthagam",
  owner: process.env.EXPO_OWNER || undefined, // The Expo account with the builds, when it is not the one signed in.
  version,
  scheme: profile.scheme,
  orientation: "default",
  userInterfaceStyle: "automatic",
  icon: "./assets/icon.png",
  platforms: ["ios", "android"],
  ios: { bundleIdentifier: profile.appId, supportsTablet: true },
  android: {
    package: profile.appId,
    // From Firebase, for push on Android. Never in git; a build without it has no push there.
    ...(process.env.GOOGLE_SERVICES_FILE ? { googleServicesFile: process.env.GOOGLE_SERVICES_FILE } : {}),
    adaptiveIcon: { backgroundColor: INK, foregroundImage: "./assets/icon-mark.png", monochromeImage: "./assets/icon-mark.png" },
  },
  plugins: [
    "expo-router",
    ["expo-splash-screen", { backgroundColor: INK, image: "./assets/icon-mark.png", imageWidth: 200 }],
    ["expo-secure-store", { configureAndroidBackup: true, faceIDPermission: FACE_ID }],
    // Encrypted (SQLCipher) in our own builds; Expo Go has the plain one, and src/offline/database.ts then keeps nothing on the phone.
    ["expo-sqlite", { useSQLCipher: true }],
    ["expo-local-authentication", { faceIDPermission: FACE_ID }],
    ["expo-camera", { cameraPermission: CAMERA, microphonePermission: false, recordAudioAndroid: false }],
    // Only src/devices/push.ts loads it: on Android it stops the whole app in Expo Go.
    ["expo-notifications", { icon: "./assets/icon-mark.png", color: INK, defaultChannel: "alerts" }],
    // Not in Expo Go: src/devices/bluetooth.ts loads it only where it exists.
    ["react-native-ble-manager", { bluetoothAlwaysPermission: BLUETOOTH, neverForLocation: true }],
    // Sends the source maps with a build, so a crash report names our own lines. Needs SENTRY_AUTH_TOKEN there too.
    ...(process.env.SENTRY_ORG && process.env.SENTRY_PROJECT
      ? [["@sentry/react-native/expo", { organization: process.env.SENTRY_ORG, project: process.env.SENTRY_PROJECT }] as [string, object]]
      : []),
  ],
  experiments: { typedRoutes: true },
  extra: { profile: profile.key, apiUrl: profile.apiUrl, sentryDsn: profile.sentryDsn, eas: { projectId: profile.easProjectId || undefined } },
};

export default config;
