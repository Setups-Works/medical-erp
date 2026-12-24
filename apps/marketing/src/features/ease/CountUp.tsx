"use client";

import { animate, useInView, useReducedMotion } from "motion/react";
import { useEffect, useRef } from "react";
import { plus } from "@/content/ease";

/** A figure that counts up once when it is first seen. Screen readers get the final figure only. */
export function CountUp({ to }: { to: number }) {
  const ref = useRef<HTMLSpanElement>(null);
  const seen = useInView(ref, { once: true, amount: 0.8 });
  const still = useReducedMotion();
  useEffect(() => {
    if (!seen || still) return;
    const run = animate(to * 0.6, to, { duration: 1.6, ease: [0.16, 1, 0.3, 1], onUpdate: (v) => { if (ref.current) ref.current.textContent = plus(Math.round(v)); } });
    return () => { run.stop(); };
  }, [seen, still, to]);
  return <><span ref={ref} aria-hidden className="num">{plus(to)}</span><span className="sr-only">{plus(to)}</span></>;
}
