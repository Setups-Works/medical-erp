"use client";

import { useEffect, useState } from "react";

/**
 * "Now" by the server's clock, ticking once a second: the server time from the last read plus the time that has passed
 * on this device since. A wrong clock on the person's computer therefore never changes how much access time is left.
 */
export function useServerClock(serverTime: string | undefined, receivedAtMs: number): number {
  const skew = serverTime ? Date.parse(serverTime) - receivedAtMs : 0;
  const [now, setNow] = useState(() => Date.now() + skew);
  useEffect(() => {
    setNow(Date.now() + skew);
    const timer = setInterval(() => setNow(Date.now() + skew), 1000);
    return () => clearInterval(timer);
  }, [skew]);
  return now;
}
