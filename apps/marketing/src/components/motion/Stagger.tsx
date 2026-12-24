"use client";

import { useRef } from "react";
import { MOTION_OK, gsap, onceInView, useGSAP } from "@/lib/gsap";

/** Direct children arrive one after another when the group scrolls into view. For lists and grids below the fold. */
export function Stagger({ children, ...rest }: React.ComponentProps<"div">) {
  const ref = useRef<HTMLDivElement>(null);
  useGSAP(() => {
    const el = ref.current;
    if (!el) return;
    gsap.matchMedia().add(MOTION_OK, () => {
      const tween = gsap.from(el.children, {
        y: 36,
        autoAlpha: 0,
        duration: 0.8,
        ease: "expo.out",
        stagger: { amount: 0.35 },
        clearProps: "all",
        paused: true,
      });
      return onceInView(el, () => tween.play());
    });
  }, { scope: ref });
  return <div ref={ref} {...rest}>{children}</div>;
}
