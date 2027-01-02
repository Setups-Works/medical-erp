import { isRunningInExpoGo } from "expo";
import { env } from "@/config/env";
import { scrub } from "./scrub";

/** Our own builds with an address to report to. Never while developing: the red screen says more. */
const reports = () => !__DEV__ && !isRunningInExpoGo() && env.sentryDsn !== "";

function load() {
  // eslint-disable-next-line @typescript-eslint/no-require-imports -- its native part is not in Expo Go
  return require("@sentry/react-native") as typeof import("@sentry/react-native");
}

/** The library's parts we use: catch, say which build and phone it was, and find the line. The rest watches the person or the network. */
const PARTS = new Set(["ReactNativeErrorHandlers", "InboundFilters", "EventFilters", "Dedupe", "Release", "EventOrigin", "SdkInfo", "RewriteFrames", "DebugMeta", "DeviceContext"]);

/** Before the first screen, so that a crash at the start is reported too. */
export function startCrashReports() {
  if (!reports()) return;
  load().init({
    dsn: env.sentryDsn,
    environment: env.profile,
    beforeSend: scrub,
    beforeSendTransaction: () => null,
    beforeBreadcrumb: () => null,
    integrations: (all) => all.filter((i) => PARTS.has(i.name)),
    // A crash of the phone's own code does not pass through `scrub`, so nothing may be collected for it either.
    maxBreadcrumbs: 0,
    sendDefaultPii: false,
    attachScreenshot: false,
    attachViewHierarchy: false,
    enableCaptureFailedRequests: false,
    enableAutoBreadcrumbTracking: false,
    enableNetworkBreadcrumbs: false,
    enableNetworkEventBreadcrumbs: false,
    enableActivityLifecycleBreadcrumbs: false,
    enableAppLifecycleBreadcrumbs: false,
    enableSystemEventBreadcrumbs: false,
    enableAppComponentBreadcrumbs: false,
    enableMemoryIntrospection: false,
    enableAutoSessionTracking: false,
    enableAutoPerformanceTracing: false,
  });
}

/** An error a screen was stopped by. `screen` is the menu's key, never the path: that can hold a record's id. */
export function reportCrash(error: unknown, screen: string) {
  if (reports()) load().captureException(error, { tags: { screen } });
}
