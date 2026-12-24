/**
 * Desktop only (DSK-02): a restart without a connection stays signed in, as a restart with one would from the refresh
 * cookie. Who is signed in and what they may do are kept encrypted on the computer until they sign out, the server
 * refuses the session, or the offline copy gets too old. No password or token is kept, and there is no offline sign-in.
 */
import type { TokenResponse } from "@marunthagam/api-client";
import { deviceBridge } from "./desktopDevice";

export type OfflineSession = { user: NonNullable<TokenResponse["user"]>; me: unknown; savedAt: number };

export async function rememberOfflineSession(session: OfflineSession): Promise<void> {
  await deviceBridge()?.session?.save(JSON.stringify(session));
}

export async function forgetOfflineSession(): Promise<void> {
  await deviceBridge()?.session?.clear();
}

/** A clock set back would stretch the time allowed. */
const CLOCK_TOLERANCE_MS = 6 * 60 * 60 * 1000;

export function sessionStillUsable(savedAt: number, maxAgeHours: number, now: number): boolean {
  return now >= savedAt - CLOCK_TOLERANCE_MS && now - savedAt <= maxAgeHours * 3_600_000;
}

/** The session to carry on with, or null: nothing kept, too old, or for another business than the offline copy. */
export async function restoreOfflineSession(now: number = Date.now()): Promise<OfflineSession | null> {
  const bridge = deviceBridge();
  const [raw, copy] = await Promise.all([bridge?.session?.load(), bridge?.catalogue?.load()]);
  if (!raw || !copy) return null;
  try {
    const session = JSON.parse(raw) as OfflineSession;
    const { catalogue } = JSON.parse(copy) as { catalogue: { tenantId: string; userId: string; maxAgeHours: number } };
    if (catalogue.userId !== session.user.id || catalogue.tenantId !== session.user.tenantId) return null;
    return sessionStillUsable(session.savedAt, catalogue.maxAgeHours, now) ? session : null;
  } catch {
    return null;
  }
}
