"use client";

import { useRef } from "react";
import { MOTION_OK, SplitText, gsap, onceInView, useGSAP } from "@/lib/gsap";

/** A heading whose lines rise into place: on load for page titles, on scroll for sections. */
export function SplitHeading({ as: Tag = "h2", onLoad = false, className, id, children }: {
  as?: "h1" | "h2" | "h3";
  onLoad?: boolean;
  className?: string;
  id?: string;
  children: React.ReactNode;
}) {
  const ref = useRef<HTMLHeadingElement>(null);
  useGSAP(() => {
    const el = ref.current;
    if (!el) return;
    const mm = gsap.matchMedia();
    mm.add(MOTION_OK, () => {
      let seen = onLoad;
      let tween: gsap.core.Tween | undefined;
      const split = SplitText.create(el, {
        type: "lines",
        mask: "lines",
        linesClass: "split-line",
        autoSplit: true,
        onSplit: (self) => {
          gsap.set(el, { visibility: "visible" });
          tween = gsap.from(self.lines, { yPercent: 115, duration: 1.1, ease: "expo.out", stagger: 0.09, paused: !seen });
          return tween;
        },
      });
      const stop = onLoad ? undefined : onceInView(el, () => { seen = true; tween?.play(); });
      return () => { stop?.(); split.revert(); };
    });
  }, { scope: ref });
  return <Tag ref={ref} id={id} data-split className={className}>{children}</Tag>;
}
