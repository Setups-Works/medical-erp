import { type Href, router, usePathname } from "expo-router";
import { useEffect, useReducer, useRef } from "react";
import { useAccess } from "@/access/queries";
import { screenFor } from "@/access/webLinks";
import { useSession } from "@/api/session";
import { canPush, onPushTap } from "@/devices/push";

/**
 * Opens the screen of a tapped push, also when the tap started the app. It waits until the app is unlocked and the person's
 * menu is known. With nobody signed in there is nothing to open.
 */
export function PushTap() {
  const { status } = useSession();
  const { known, has, edition } = useAccess();
  const starting = usePathname() === "/"; // The start page is about to open Home, which would cover the screen.
  const waiting = useRef<string | null>(null);
  const [tap, tapped] = useReducer((n: number) => n + 1, 0);

  useEffect(() => {
    if (!canPush()) return;
    const taps = onPushTap((link) => {
      waiting.current = link;
      tapped();
    });
    return () => taps.remove();
  }, []);

  useEffect(() => {
    const link = waiting.current;
    if (link === null) return;
    if (status === "signedOut") waiting.current = null;
    else if (status === "signedIn" && known && !starting) {
      waiting.current = null;
      router.navigate(screenFor(link, has, edition) as Href);
    }
  }, [tap, status, known, starting, has, edition]);
  return null;
}
