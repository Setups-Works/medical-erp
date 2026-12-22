import { useSyncExternalStore } from "react";

const subscribe = (notify: () => void) => {
  window.addEventListener("online", notify);
  window.addEventListener("offline", notify);
  return () => {
    window.removeEventListener("online", notify);
    window.removeEventListener("offline", notify);
  };
};

/** Whether this computer has a network connection, as the browser reports it (not whether the server answers). */
export const useOnline = () => useSyncExternalStore(subscribe, () => navigator.onLine, () => true);
