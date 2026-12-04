"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";

/** Inside the Electron shell the native Go menu (NAV-03) asks the SPA to change route; in a browser this does nothing. */
type MenoBridge = { onNavigate?: (handler: (route: string) => void) => () => void };

export function DesktopBridge() {
  const router = useRouter();
  useEffect(() => {
    const bridge = (window as unknown as { meno?: MenoBridge }).meno;
    return bridge?.onNavigate?.((route) => router.push(route));
  }, [router]);
  return null;
}
