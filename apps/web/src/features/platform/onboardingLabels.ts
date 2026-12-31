import type { OnboardingBusiness } from "@marunthagam/api-client";
import { formatCount, formatInstantInZone, zonedParts } from "@marunthagam/ui";

const days = (n: number) => `${formatCount(n)} ${n === 1 ? "day" : "days"}`;

/** "Moved today", "12 days here". */
export const daysHereText = (n: number | undefined): string => ((n ?? 0) < 1 ? "Moved today" : `${days(n ?? 0)} here`);

/** Trial left in words; null when the business is not on a trial. */
export function trialText(left: number | null | undefined): string | null {
  if (left === null || left === undefined) return null;
  if (left < 0) return `Trial ended ${days(-left)} ago`;
  return left === 0 ? "Trial ends today" : `${days(left)} of trial left`;
}

/** How far it is: set-up steps before go-live, bills after. */
export const progressText = (b: OnboardingBusiness): string =>
  b.stage === "LIVE" || b.stage === "FIRST_BILLS"
    ? `${formatCount(b.bills ?? 0)} ${b.bills === 1 ? "bill" : "bills"}`
    : `${b.stepsDone ?? 0} of ${b.stepsTotal ?? 0} steps`;

/** Set-up calls are arranged in India time (the API's meno.platform.onboarding.call-zone). */
export const ZONE = "Asia/Kolkata";
export const helpCallWhen = (iso: string) => formatInstantInZone(iso, ZONE);
export const timeInZone = (iso: string) => zonedParts(iso, ZONE).time;
/** The API's codes in words: "AFTERNOON" is "afternoon". */
export const timeOfDay = (code: string | undefined) => (code ?? "").toLowerCase().replaceAll("_", " ");
