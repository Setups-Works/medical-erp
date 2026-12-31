/**
 * Desktop only (DSK-02): a restart without a connection stays signed in, as a restart with one would from the refresh
 * cookie. With a connection the app opens from it too, and the server confirms it meanwhile (ADR-0035). Who is signed in and what they may do are kept encrypted on the computer until they sign out, the server
 * refuses the session, or the offline copy gets too old. No password or token is kept, and there is no offline sign-in.
 */
import type { TokenResponse } from "@marunthagam/api-client";
import { deviceBridge, type KeptCopy } from "./desktopDevice";

export type OfflineSession = { user: NonNullable<TokenResponse["user"]>; me: unknown; savedAt: number; /** What the menu needs before the server answers. */ edition?: unknown };

const liveKey = (tenantId: string | undefined) => `meno.live.${tenantId ?? ""}`;
/** A business that finished its set-up stays finished, so the next start needn't ask before it opens the dashboard. */
export const shopIsLive = {
  remember(tenantId: string | undefined) {
    try {
      window.localStorage.setItem(liveKey(tenantId), "1");
    } catch {
      /* storage blocked: the server is asked at every start */
    }
  },
  known(tenantId: string | undefined): boolean {
    try {
      return window.localStorage.getItem(liveKey(tenantId)) === "1";
    } catch {
      return false;
    }
  },
};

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

/** An older desktop app can only hand over the whole copy. */
async function readKept(): Promise<{ session: string; copy: KeptCopy } | null> {
  const bridge = deviceBridge();
  if (bridge?.session?.kept) return bridge.session.kept();
  const [session, copy] = await Promise.all([bridge?.session?.load(), bridge?.catalogue?.load()]);
  return session && copy ? { session, copy: (JSON.parse(copy) as { catalogue: KeptCopy }).catalogue } : null;
}

/** The session to carry on with, or null: nothing kept, too old, or for another business than the offline copy. */
export async function restoreOfflineSession(now: number = Date.now()): Promise<OfflineSession | null> {
  try {
    const kept = await readKept();
    if (!kept) return null;
    const session = JSON.parse(kept.session) as OfflineSession;
    const { userId, tenantId, maxAgeHours } = kept.copy;
    if (!session.user.id || userId !== session.user.id || tenantId !== session.user.tenantId || typeof maxAgeHours !== "number") return null;
    return sessionStillUsable(session.savedAt, maxAgeHours, now) ? session : null;
  } catch {
    return null;
  }
}
