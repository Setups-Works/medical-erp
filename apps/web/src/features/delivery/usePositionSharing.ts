"use client";

import { useEffect, useRef, useState } from "react";

type Position = { latitude: number; longitude: number };

/** While on, follows the phone's position and sends the newest one every few seconds. Keeps the screen awake if it can. */
export function usePositionSharing(on: boolean, seconds: number, send: (p: Position) => void): string | null {
  const [problem, setProblem] = useState<string | null>(null);
  const latest = useRef<Position | null>(null);
  const sender = useRef(send);
  useEffect(() => { sender.current = send; });
  useEffect(() => {
    if (!on) return;
    if (!("geolocation" in navigator)) {
      setProblem("This phone can’t share its location.");
      return;
    }
    let first = true;
    const watch = navigator.geolocation.watchPosition(
      ({ coords }) => {
        setProblem(null);
        latest.current = { latitude: coords.latitude, longitude: coords.longitude };
        if (first) {
          first = false;
          sender.current(latest.current);
        }
      },
      (e) => setProblem(e.code === e.PERMISSION_DENIED ? "Allow this page to use your location in the browser’s settings, then try again." : "Can’t find your location yet. Stay in the open for a moment."),
      { enableHighAccuracy: true },
    );
    const timer = setInterval(() => latest.current && sender.current(latest.current), seconds * 1000);
    let lock: WakeLockSentinel | undefined;
    let ended = false;
    // A phone that sleeps stops sending. Not every browser can hold the screen on; the page says to keep it open.
    navigator.wakeLock?.request("screen").then((l) => { if (ended) void l.release(); else lock = l; }).catch(() => undefined);
    return () => {
      ended = true;
      latest.current = null;
      navigator.geolocation.clearWatch(watch);
      clearInterval(timer);
      void lock?.release();
    };
  }, [on, seconds]);
  return on ? problem : null;
}
