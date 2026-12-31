"use client";

import { animate, useMotionValue, useMotionValueEvent, useReducedMotion } from "motion/react";
import { useEffect, useRef } from "react";
import { rupees } from "@/lib/money";

/** A rupee amount that counts to its new value. Screen readers get the final figure only. */
export function Amount({ paise, decimals = true }: { paise: number; decimals?: boolean }) {
  const ref = useRef<HTMLSpanElement>(null);
  const value = useMotionValue(paise);
  const reduce = useReducedMotion();
  useMotionValueEvent(value, "change", (v) => {
    if (ref.current) ref.current.textContent = rupees(Math.round(v), decimals);
  });
  useEffect(() => {
    const run = animate(value, paise, { duration: reduce ? 0 : 0.45, ease: [0.16, 1, 0.3, 1] });
    return () => run.stop();
  }, [paise, reduce, value]);
  return (
    <>
      <span ref={ref} aria-hidden className="num" suppressHydrationWarning>{rupees(value.get(), decimals)}</span>
      <span className="sr-only">{rupees(paise, decimals)}</span>
    </>
  );
}
