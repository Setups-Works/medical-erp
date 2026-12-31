/**
 * LIC-07: may the desktop app take a new bill while the server can't be reached? Decided from the signed certificate it
 * kept and the latest server time it has seen. It only ever restricts on a certificate it can read: the server is the
 * real enforcement point (ADR-0015) and restricted mode never stops viewing, export or syncing bills already made.
 */
import { deviceBridge } from "./desktopDevice";
import { readLicenseCertificate, type LicenseClaims } from "./licenseCertificate";
import { sessionStore } from "./session";

export type OfflineLicenseState = "OK" | "CLOCK" | "STALE" | "ENDED";

export const OFFLINE_LICENSE_MESSAGE: Record<Exclude<OfflineLicenseState, "OK">, string> = {
  CLOCK: "This computer's date looks wrong. Set the correct date and time, then connect to Marunthagam.",
  STALE: "This computer has been offline too long to check the license. Connect to Marunthagam to keep billing.",
  ENDED: "The license and its grace days have ended. New bills can't be made until it is renewed.",
};

/** A time zone or a slightly wrong clock is not tampering. */
const CLOCK_TOLERANCE_MS = 6 * 60 * 60 * 1000;

export function offlineLicenseState(claims: LicenseClaims | null, lastServerTime: number | null, now: number): OfflineLicenseState {
  if (lastServerTime !== null && lastServerTime - now > CLOCK_TOLERANCE_MS) return "CLOCK";
  if (!claims) return "OK";
  // The grace date is a calendar day of the business (India): it lasts until that day ends there.
  const graceEnd = Date.parse(`${claims.graceUntil}T23:59:59+05:30`);
  if (Number.isFinite(graceEnd) && now > graceEnd) return "ENDED";
  return claims.exp * 1000 <= now ? "STALE" : "OK";
}

export async function currentOfflineLicense(now: number = Date.now()): Promise<OfflineLicenseState> {
  const bridge = deviceBridge();
  const tenantId = sessionStore.get()?.user?.tenantId;
  if (!bridge?.license || !tenantId) return "OK";
  const certificate = await bridge.license.get();
  const claims = certificate ? await readLicenseCertificate(certificate, tenantId) : null;
  return offlineLicenseState(claims, (await bridge.serverTime?.()) ?? null, now);
}
