import { useMutation, useQuery } from "@tanstack/react-query";
import { AppState } from "react-native";
import { api } from "@/api/client";
import { queryClient } from "@/api/queryClient";
import { pushStore } from "@/api/secureStore";
import { session, useSession } from "@/api/session";
import { askPushPermission, canPush, onPushAddress, pushAddress, pushPermission, stopPush } from "@/devices/push";

const PATH = "/api/v1/push-phone";
const KEY = ["push-phone"];

/** What the person of this phone chose; null when they were never asked here. */
async function choice(): Promise<boolean | null> {
  const person = session.get().person?.id;
  try {
    const saved = JSON.parse((await pushStore.read()) ?? "null") as { person: string; on: boolean } | null;
    return saved && saved.person === person ? saved.on : null;
  } catch {
    return null;
  }
}
const choose = (on: boolean) => pushStore.write(JSON.stringify({ person: session.get().person?.id, on }));

/** The server has this phone for the session that runs now. */
let known = false;
let telling = false;

/** Tells the server about this phone, when its person wants pushes and the phone allows them. */
async function tell() {
  if (telling || session.get().status !== "signedIn") return;
  telling = true;
  try {
    if ((await choice()) && (await pushPermission()) === "granted") {
      const person = session.get().person?.id;
      const body = await pushAddress();
      if (session.get().status !== "signedIn" || session.get().person?.id !== person) return;
      await api.put(PATH, { body });
      known = true;
      void queryClient.invalidateQueries({ queryKey: KEY });
    }
  } catch {
    // No connection, or the server refused: the app coming to the front tries again.
  } finally {
    telling = false;
  }
}

/**
 * Ties this phone's pushes to who is signed in. Every new sign-in tells the server again, because an address belongs to one sign-in;
 * however it ends, this phone stops by itself and the server forgets it with the session. Once, when the app opens.
 */
export function startPush() {
  if (!canPush()) return;
  let before = session.get().status;
  const follow = () => {
    const now = session.get().status;
    if (now === before) return;
    const had = before;
    before = now;
    if (now === "signedIn") {
      known = false;
      void tell();
    } else if (now === "signedOut" && had !== "opening") {
      known = false;
      void stopPush();
    }
  };
  if (before === "signedIn") void tell();
  const stop = session.subscribe(follow);
  const address = onPushAddress(() => void tell());
  const app = AppState.addEventListener("change", (next) => {
    if (next === "active" && !known) void tell();
  });
  return () => {
    stop();
    address.remove();
    app.remove();
  };
}

export type PushState =
  /** This build can't, or Marunthagam has not switched it on. */
  | "unavailable"
  /** Never asked on this phone. */
  | "new"
  | "off"
  /** Wanted, but the phone's settings say no. */
  | "blocked"
  | "on";

/** Whether this phone gets a push. `data` stays away until the server has answered. */
export const usePush = () =>
  useQuery({
    queryKey: KEY,
    enabled: useSession().status === "signedIn" && canPush(),
    queryFn: async ({ signal }): Promise<PushState> => {
      const server = await api.get(PATH, { signal });
      if (!server.available) return "unavailable";
      const wanted = await choice();
      if (wanted === null) return "new";
      if (!wanted) return "off";
      const permission = await pushPermission();
      return permission === "granted" ? (server.registered ? "on" : "off") : "blocked";
    },
    staleTime: 0,
  });

const again = () => queryClient.invalidateQueries({ queryKey: KEY });

/** Asks the phone's own question when needed. Gives "blocked" when the answer was no: then only the phone's settings can change it. */
export const useTurnOnPush = () =>
  useMutation({
    mutationFn: async () => {
      if ((await askPushPermission()) !== "granted") {
        await choose(true); // So that allowing it in the settings later is enough.
        return "blocked" as const;
      }
      await api.put(PATH, { body: await pushAddress() });
      known = true;
      await choose(true);
      return "on" as const;
    },
    onSettled: again,
  });

export const useTurnOffPush = () =>
  useMutation({
    mutationFn: async () => {
      await api.delete(PATH);
      await choose(false);
      known = false;
      await stopPush();
    },
    onSettled: again,
  });

/** "Not now" on Home. My account still has it. */
export const useLaterPush = () => useMutation({ mutationFn: () => choose(false), onSettled: again, networkMode: "always" });
