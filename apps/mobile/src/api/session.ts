import { isApiError, type AppTokenResponse, type TokenResponse } from "@marunthagam/api-client";
import { useSyncExternalStore } from "react";
import { secureStore } from "./secureStore";

export type Person = { id: string; tenantId: string; fullName: string; email: string };

/** What the secure store holds. The access token is never part of it. */
type Saved = {
  refreshToken: string;
  person: Person;
  /** The email or mobile they signed in with, so unlocking asks for the password only. */
  identifier: string;
  /** The business's idle limit; 0 = none. */
  idleMinutes: number;
  /** This person unlocks with fingerprint or face. */
  biometrics: boolean;
  branchId: string | null;
  activeAt: number;
};

export type SessionState = {
  /** `opening`: the secure store is being read. `locked`: signed in, but this phone must be unlocked first. */
  status: "opening" | "signedOut" | "signedIn" | "locked";
  person: Person | null;
  identifier: string;
  biometrics: boolean;
  /** The chosen branch, `ALL_BRANCHES`, or null when nothing was chosen on this phone. */
  branch: string | null;
  /** Why the person has to sign in again. */
  notice: string | null;
};

/** Chosen on purpose, so the person is not asked again. Never sent to the server. */
export const ALL_BRANCHES = "all";

const MINUTE = 60_000;
const SIGNED_OUT: SessionState = { status: "signedOut", person: null, identifier: "", biometrics: false, branch: null, notice: null };

let saved: Saved | null = null;
let accessToken: string | null = null;
let renewedAt = 0;
/** The refresh token of the renewal under way: its answer counts only while this is still the session. */
let sent: string | null = null;
let state: SessionState = { ...SIGNED_OUT, status: "opening" };
const listeners = new Set<() => void>();

function show(status: SessionState["status"], notice: string | null = null) {
  state = saved ? { status, person: saved.person, identifier: saved.identifier, biometrics: saved.biometrics, branch: saved.branchId, notice } : { ...SIGNED_OUT, notice };
  listeners.forEach((l) => l());
}

/** If the phone can't save it, the old copy goes too: its token is used up, and sending it again looks like theft to the server. */
async function save() {
  if (!saved) return;
  try {
    await secureStore.write(JSON.stringify(saved));
  } catch {
    await secureStore.remove().catch(() => undefined);
  }
}

function idleFor(now: number) {
  return saved && saved.idleMinutes > 0 ? now - saved.activeAt >= saved.idleMinutes * MINUTE : false;
}

const isAppSession = (t: TokenResponse): t is AppTokenResponse => "refreshToken" in t && typeof t.refreshToken === "string";

/** The signed-in person on this phone. Screens use `useSession()` and the actions in `features/auth`. */
export const session = {
  get: () => state,
  subscribe(listener: () => void) {
    listeners.add(listener);
    return () => void listeners.delete(listener);
  },

  accessToken: () => (state.status === "signedIn" ? accessToken : null),
  /** Asked once at the start of each renewal. */
  refreshToken: () => (sent = state.status === "signedIn" ? (saved?.refreshToken ?? null) : null),
  /** For ending the session on the server, which a locked phone may do too. */
  refreshTokenToEnd: () => saved?.refreshToken ?? null,
  branchId: () => (saved && saved.branchId !== ALL_BRANCHES ? saved.branchId : null),
  setBranch(branchId: string | null) {
    if (!saved) return;
    saved = { ...saved, branchId };
    void save();
    show(state.status);
  },

  /** When the app opens: signed in as before, locked first if the person chose that or was away too long. */
  async open(now = Date.now()) {
    try {
      const text = await secureStore.read();
      saved = text ? (JSON.parse(text) as Saved) : null;
    } catch {
      saved = null; // Unreadable: the phone's keys changed, for example after a restore.
      await secureStore.remove().catch(() => undefined);
    }
    show(!saved ? "signedOut" : saved.biometrics || idleFor(now) ? "locked" : "signedIn");
  },

  /** After the password was right. The same person keeps their choices. */
  async start(tokens: AppTokenResponse, identifier: string, now = Date.now()) {
    const user = tokens.user;
    if (!tokens.accessToken || !tokens.refreshToken || !user?.id || !user.tenantId) throw new Error("The server's sign-in answer is not complete");
    const same = saved?.person.id === user.id ? saved : null;
    saved = {
      refreshToken: tokens.refreshToken,
      person: { id: user.id, tenantId: user.tenantId, fullName: user.fullName ?? "", email: user.email ?? "" },
      identifier,
      idleMinutes: tokens.idleMinutes ?? 0,
      biometrics: same?.biometrics ?? false,
      branchId: same?.branchId ?? null,
      activeAt: now,
    };
    accessToken = tokens.accessToken;
    renewedAt = now;
    await save();
    show("signedIn");
  },

  /** A renewed session, saved before anything uses it: the token it replaces no longer works. */
  async keep(tokens: TokenResponse, now = Date.now()) {
    if (!isAppSession(tokens) || !tokens.refreshToken || !saved || saved.refreshToken !== sent) throw new Error("This session has ended");
    saved = { ...saved, refreshToken: tokens.refreshToken, idleMinutes: tokens.idleMinutes ?? 0 };
    renewedAt = now;
    await save();
    return tokens;
  },

  /** The client's answer to every refresh. Only the server's refusal ends the session; no signal does not. */
  renewed(tokens: TokenResponse | null, error?: unknown) {
    if (tokens) {
      if (state.status === "signedIn") accessToken = tokens.accessToken ?? null;
    } else if (isApiError(error) && error.status === 401 && saved?.refreshToken === sent) {
      void session.end(error.detail ?? "Your session has ended. Please sign in again.");
    }
  },

  /** Opens a locked phone after fingerprint or face. The server still has its say at the next call. */
  unlock(now = Date.now()) {
    if (!saved || state.status !== "locked") return;
    saved = { ...saved, activeAt: now };
    void save();
    show("signedIn");
  },

  lock() {
    if (state.status !== "signedIn") return;
    accessToken = null;
    show("locked");
  },

  setBiometrics(on: boolean) {
    if (!saved) return;
    saved = { ...saved, biometrics: on };
    void save();
    show(state.status);
  },

  /** Clears this phone. Telling the server is the caller's part. */
  async end(notice: string | null = null) {
    saved = null;
    accessToken = null;
    show("signedOut", notice);
    await secureStore.remove().catch(() => undefined);
  },

  /**
   * The person touched the screen. True when the session should be renewed now: the server counts idle time from the last renewal, so
   * someone at work renews well within the limit.
   */
  touched(now = Date.now()) {
    if (!saved || state.status !== "signedIn" || idleFor(now)) return false;
    saved.activeAt = now;
    return saved.idleMinutes > 0 && now - renewedAt >= (saved.idleMinutes * MINUTE) / 5;
  },

  /** Locks when the business's idle time has passed. */
  checkIdle(now = Date.now()) {
    if (state.status === "signedIn" && idleFor(now)) session.lock();
  },

  /** The app goes to the background and may be closed there: remember when it was last used. */
  rest() {
    if (saved && saved.idleMinutes > 0) void secureStore.write(JSON.stringify(saved)).catch(() => undefined);
  },
};

export const useSession = () => useSyncExternalStore(session.subscribe, session.get);
