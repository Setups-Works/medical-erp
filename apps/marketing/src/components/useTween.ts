"use client";

import { useEffect, useRef, useState } from "react";

/** Eases a displayed number toward `target` (display effect only, never money maths). */
export function useTween(target: number, duration = 900) {
  const [v, setV] = useState(target);
  const from = useRef(target);
  useEffect(() => {
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
      from.current = target;
      setV(target);
      return;
    }
    const start = performance.now();
    const a = from.current;
    let raf = 0;
    const tick = (now: number) => {
      const t = Math.min(1, (now - start) / duration);
      const val = a + (target - a) * (1 - Math.pow(1 - t, 3));
      from.current = val;
      setV(val);
      if (t < 1) raf = requestAnimationFrame(tick);
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, [target, duration]);
  return v;
}

export const inr = (n: number) => "₹" + Math.round(n).toLocaleString("en-IN");

/** Small seeded generator so demo data is the same on server and client. */
export function rng(seed: number) {
  let s = seed >>> 0;
  return () => ((s = (s * 1664525 + 1013904223) >>> 0) / 4294967296);
}
