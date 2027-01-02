import { isRunningInExpoGo } from "expo";
import { Platform } from "react-native";
import { env } from "@/config/env";

/** The Android channel the server sends to (ConfiguredPushSender). Android shows nothing for a channel that was never made. */
const CHANNEL = "alerts";

export type PushAddress = { token: string; platform: "IOS" | "ANDROID" };

/** False in Expo Go, and in a build without a project at Expo: nobody could send to this phone. */
export const canPush = () => !isRunningInExpoGo() && env.easProjectId !== "";

/** Loaded only where it can work: in Expo Go on Android the library stops the app when it is loaded. */
function load() {
  // eslint-disable-next-line @typescript-eslint/no-require-imports -- an import at the top would stop the whole app in Expo Go
  return require("expo-notifications") as typeof import("expo-notifications");
}

export type PushPermission = "granted" | "askable" | "blocked";
const read = ({ granted, canAskAgain }: { granted: boolean; canAskAgain: boolean }): PushPermission => (granted ? "granted" : canAskAgain ? "askable" : "blocked");

export const pushPermission = async () => read(await load().getPermissionsAsync());

/** The phone's own question. Android 13 and later only asks once the channel is there. */
export async function askPushPermission(): Promise<PushPermission> {
  const push = load();
  await makeChannel(push);
  return read(await push.requestPermissionsAsync({ ios: { allowAlert: true, allowSound: true, allowBadge: false } }));
}

async function makeChannel(push: ReturnType<typeof load>) {
  if (Platform.OS === "android") await push.setNotificationChannelAsync(CHANNEL, { name: "Approvals and alerts", importance: push.AndroidImportance.HIGH });
}

let last = "";

/** Where a push for this phone goes. Needs a connection. Never log it. */
export async function pushAddress(): Promise<PushAddress> {
  const push = load();
  await makeChannel(push);
  const { data } = await push.getExpoPushTokenAsync({ projectId: env.easProjectId });
  last = data;
  return { token: data, platform: Platform.OS === "ios" ? "IOS" : "ANDROID" };
}

/** This phone stops getting pushes, even when the server can't be told, and those on the screen go: they were somebody's. */
export async function stopPush() {
  const push = load();
  last = "";
  await Promise.allSettled([push.dismissAllNotificationsAsync(), push.setAutoServerRegistrationEnabledAsync(false), push.unregisterForNotificationsAsync()]);
}

/** Apple or Google may give the phone a new address while the app runs. Asking for the address reports it again, so the same one is left out. */
export function onPushAddress(changed: () => void) {
  const push = load();
  return push.addPushTokenListener((device) => {
    if (!last) return;
    push.getExpoPushTokenAsync({ projectId: env.easProjectId, devicePushToken: device }).then(
      ({ data }) => {
        if (last && data !== last) changed();
      },
      () => undefined, // No connection; the address is sent again when the app opens next.
    );
  });
}

/** Shows a push while the app is open too, and reports each tap once: also the tap that started the app. */
export function onPushTap(tapped: (link: string) => void) {
  const push = load();
  push.setNotificationHandler({ handleNotification: async () => ({ shouldShowBanner: true, shouldShowList: true, shouldPlaySound: false, shouldSetBadge: false }) });
  const take = (response: import("expo-notifications").NotificationResponse | null) => {
    if (!response) return;
    push.clearLastNotificationResponse();
    const link: unknown = response.notification.request.content.data?.link;
    tapped(typeof link === "string" ? link : "");
  };
  take(push.getLastNotificationResponse());
  return push.addNotificationResponseReceivedListener(take);
}
