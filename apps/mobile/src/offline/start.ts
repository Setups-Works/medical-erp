import { addNetworkStateListener } from "expo-network";
import { AppState } from "react-native";
import { queryClient } from "@/api/queryClient";
import { session } from "@/api/session";
import { clearPapers } from "@/devices/papers";
import { dropCopiesOfOthers } from "./copies";
import { outbox } from "./outbox";

const quietly = (job: () => Promise<unknown>) => void job().catch(() => undefined); // The phone's storage failed; the next moment below tries again.

/** Asks again for what is missing or came from a saved copy. */
const refresh = () => queryClient.refetchQueries({ type: "active", predicate: ({ state }) => state.status === "error" || !!(state.data as { savedAt?: string | null } | undefined)?.savedAt });

/** Ties the outbox and the saved copies to the person, the connection and the app coming to the front. Once, when the app opens. */
export function startOffline() {
  let before = "";
  const follow = () => {
    const { status, person } = session.get();
    if (status === "opening") return;
    const now = `${status} ${person?.id ?? ""}`;
    if (now === before) return;
    before = now;
    clearPapers();
    quietly(dropCopiesOfOthers);
    quietly(outbox.reload);
  };
  follow();
  const stop = session.subscribe(follow);
  const network = addNetworkStateListener(({ isConnected, isInternetReachable }) => {
    if (!isConnected || isInternetReachable === false) return;
    quietly(outbox.now);
    quietly(refresh);
  });
  const app = AppState.addEventListener("change", (next) => {
    if (next === "active") quietly(outbox.now);
  });
  return () => {
    stop();
    network.remove();
    app.remove();
  };
}
