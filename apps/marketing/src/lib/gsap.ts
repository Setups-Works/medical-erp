"use client";

import { useGSAP } from "@gsap/react";
import gsap from "gsap";
import { SplitText } from "gsap/SplitText";

/* One place registers the plugins, so every component imports gsap from here. */
gsap.registerPlugin(useGSAP, SplitText);

export const MOTION_OK = "(prefers-reduced-motion: no-preference)";

export const prefersMotion = () => typeof window !== "undefined" && window.matchMedia(MOTION_OK).matches;

export { gsap, SplitText, useGSAP };

/**
 * Runs `play` the first time `el` is on screen. Used for reveals instead of GSAP's ScrollTrigger, whose stored positions go
 * stale when a page changes height (search results, accordions, moving between pages) and would leave content hidden.
 */
export function onceInView(el: Element, play: () => void, rootMargin = "0px 0px -12% 0px"): () => void {
  const io = new IntersectionObserver((entries) => {
    if (!entries.some((e) => e.isIntersecting)) return;
    io.disconnect();
    play();
  }, { rootMargin });
  io.observe(el);
  return () => io.disconnect();
}
