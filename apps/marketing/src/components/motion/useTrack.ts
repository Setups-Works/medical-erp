"use client";

import { useReducedMotion } from "motion/react";
import { useEffect, useRef, useState } from "react";

/** A row of cards that scrolls sideways: which card is first, moving to one, and dragging with a mouse. Spread `handlers` on the list. */
export function useTrack(count: number, onGrab?: () => void) {
  const track = useRef<HTMLOListElement>(null);
  const moved = useRef(false);
  const [active, setActive] = useState(0);
  const [atEnd, setAtEnd] = useState(false);
  const reduce = useReducedMotion();
  const clamp = (i: number) => Math.min(count - 1, Math.max(0, i));

  /** Distance from one card to the next. */
  const step = () => {
    const [a, b] = Array.from(track.current?.children ?? []) as HTMLElement[];
    return a && b ? b.offsetLeft - a.offsetLeft : 1;
  };
  const go = (i: number) => track.current?.scrollTo({ left: clamp(i) * step(), behavior: reduce ? "auto" : "smooth" });
  const measure = () => {
    const el = track.current;
    if (!el) return;
    setActive(clamp(Math.round(el.scrollLeft / step())));
    setAtEnd(el.scrollLeft >= el.scrollWidth - el.clientWidth - 2);
  };
  const latest = useRef(measure);
  latest.current = measure;
  useEffect(() => {
    if (!track.current) return;
    const ro = new ResizeObserver(() => latest.current());
    ro.observe(track.current);
    return () => ro.disconnect();
  }, []);

  /** Mouse only: touch and trackpads scroll the row natively. */
  const onPointerDown = (down: React.PointerEvent<HTMLOListElement>) => {
    moved.current = false;
    if (down.pointerType !== "mouse" || down.button !== 0) return;
    const el = down.currentTarget;
    const from = el.scrollLeft;
    const card = Math.round(from / step());
    const move = (e: PointerEvent) => {
      const dx = e.clientX - down.clientX;
      if (!moved.current) {
        if (Math.abs(dx) < 6) return;
        moved.current = true;
        onGrab?.();
        el.setPointerCapture(e.pointerId);
        el.dataset.drag = "on";
      }
      el.scrollLeft = from - dx;
    };
    const drop = (e: PointerEvent) => {
      window.removeEventListener("pointermove", move);
      window.removeEventListener("pointerup", drop);
      window.removeEventListener("pointercancel", drop);
      if (!moved.current) return;
      const dx = e.clientX - down.clientX;
      const near = Math.round(el.scrollLeft / step());
      // Snapping would jump to the nearest card, so it stays off until the slide has settled.
      el.dataset.drag = "settle";
      const settle = () => { if (el.dataset.drag === "settle") delete el.dataset.drag; };
      el.addEventListener("scrollend", settle, { once: true });
      setTimeout(settle, 900);
      go(near === card && Math.abs(dx) > 60 ? card - Math.sign(dx) : near);
    };
    window.addEventListener("pointermove", move);
    window.addEventListener("pointerup", drop);
    window.addEventListener("pointercancel", drop);
  };

  return {
    track, active, atEnd, go, reduce,
    handlers: {
      onPointerDown,
      onScroll: measure,
      onDragStart: (e: React.DragEvent) => e.preventDefault(),
      /** The click that ends a drag must not open what is under the mouse. */
      onClickCapture: (e: React.MouseEvent) => { if (moved.current) { e.preventDefault(); e.stopPropagation(); } },
    },
  };
}
