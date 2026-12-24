"use client";

import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "react";

const ADVANCE_MS = 5000;
const SWIPE_PX = 50;
const GAP = 20; // keep in sync with .carousel__track gap

/**
 * design.md §5.7 + §7: centre card in focus, neighbours peek and fade at the edges, dot pagination, auto-advance.
 * A transform-driven track (native scroll-snap re-snaps on layout changes and fights programmatic moves).
 * Swipe/drag, trackpad, ← → keys, dots and arrows all work. Auto-advance pauses on hover/focus, stops once the
 * visitor drives it, and is off for reduced motion.
 */
export function ProductCarousel({ children, labels }: { children: React.ReactNode[]; labels: string[] }) {
  const viewport = useRef<HTMLDivElement>(null);
  const [active, setActive] = useState(0);
  const [paused, setPaused] = useState(false);
  const [stopped, setStopped] = useState(false);
  const [geom, setGeom] = useState({ vw: 0, sw: 0 });
  const [drag, setDrag] = useState<number | null>(null);
  const startX = useRef(0);
  const moved = useRef(false);
  const wheelAcc = useRef(0);
  const wheelLock = useRef(0);
  const count = children.length;

  const measure = useCallback(() => {
    const vp = viewport.current;
    const slide = vp?.querySelector<HTMLElement>(".carousel__slide");
    if (vp && slide) setGeom({ vw: vp.clientWidth, sw: slide.offsetWidth });
  }, []);

  useLayoutEffect(() => {
    measure();
    const ro = new ResizeObserver(measure);
    if (viewport.current) ro.observe(viewport.current);
    return () => ro.disconnect();
  }, [measure]);

  const go = useCallback((i: number) => setActive(Math.max(0, Math.min(count - 1, i))), [count]);
  const drive = (i: number) => {
    setStopped(true);
    go(i);
  };

  useEffect(() => {
    if (paused || stopped || window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const id = window.setTimeout(() => setActive((a) => (a + 1) % count), ADVANCE_MS);
    return () => window.clearTimeout(id);
  }, [active, paused, stopped, count]);

  const offset = geom.vw / 2 - geom.sw / 2 - active * (geom.sw + GAP) + (drag ?? 0);

  const onPointerDown = (e: React.PointerEvent) => {
    if (e.pointerType === "mouse" && e.button !== 0) return;
    startX.current = e.clientX;
    moved.current = false;
    setStopped(true);
    setDrag(0);
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
  };
  const onPointerMove = (e: React.PointerEvent) => {
    if (drag === null) return;
    const dx = e.clientX - startX.current;
    if (Math.abs(dx) > 4) moved.current = true;
    // Resist past the ends.
    const atEdge = (active === 0 && dx > 0) || (active === count - 1 && dx < 0);
    setDrag(atEdge ? dx * 0.3 : dx);
  };
  const onPointerUp = () => {
    if (drag === null) return;
    if (drag <= -SWIPE_PX) go(active + 1);
    else if (drag >= SWIPE_PX) go(active - 1);
    setDrag(null);
  };

  const onWheel = (e: React.WheelEvent) => {
    if (Math.abs(e.deltaX) <= Math.abs(e.deltaY)) return; // vertical scroll belongs to the page
    setStopped(true);
    const now = Date.now();
    if (now < wheelLock.current) return;
    wheelAcc.current += e.deltaX;
    if (Math.abs(wheelAcc.current) > 60) {
      go(active + (wheelAcc.current > 0 ? 1 : -1));
      wheelAcc.current = 0;
      wheelLock.current = now + 500;
    }
  };

  return (
    <div
      className="carousel"
      onMouseEnter={() => setPaused(true)}
      onMouseLeave={() => setPaused(false)}
      onFocusCapture={() => setPaused(true)}
      onBlurCapture={() => setPaused(false)}
      onKeyDown={(e) => {
        if (e.key === "ArrowRight") {
          e.preventDefault();
          drive(active + 1);
        } else if (e.key === "ArrowLeft") {
          e.preventDefault();
          drive(active - 1);
        }
      }}
    >
      <div
        ref={viewport}
        className={drag !== null ? "carousel__viewport is-dragging" : "carousel__viewport"}
        tabIndex={0}
        aria-roledescription="carousel"
        aria-label="Marunthagam editions and modules"
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerCancel={onPointerUp}
        onWheel={onWheel}
        // A drag must not also follow the card's link.
        onClickCapture={(e) => {
          if (moved.current) {
            e.preventDefault();
            e.stopPropagation();
            moved.current = false;
          }
        }}
      >
        <div className="carousel__track" style={{ transform: `translate3d(${offset}px,0,0)`, visibility: geom.vw ? "visible" : "hidden" }}>
          {children.map((child, i) => (
            <div
              key={labels[i] ?? i}
              className={i === active ? "carousel__slide is-active" : "carousel__slide"}
              aria-roledescription="slide"
              aria-label={`${i + 1} of ${count}: ${labels[i] ?? ""}`}
              aria-hidden={i !== active}
              onClick={(e) => {
                // Clicking a peeking neighbour brings it to the centre instead of opening it.
                if (i !== active) {
                  e.preventDefault();
                  drive(i);
                }
              }}
            >
              {child}
            </div>
          ))}
        </div>
      </div>
      <div className="dots">
        <button type="button" className="carousel__nav" aria-label="Previous" disabled={active === 0} onClick={() => drive(active - 1)}>
          ←
        </button>
        {labels.map((l, i) => (
          <button key={l} type="button" className="dot" aria-label={`Show ${l}`} aria-current={i === active ? "true" : undefined} onClick={() => drive(i)} />
        ))}
        <button type="button" className="carousel__nav" aria-label="Next" disabled={active === count - 1} onClick={() => drive(active + 1)}>
          →
        </button>
        <button type="button" className="carousel__pause" onClick={() => setStopped((s) => !s)}>
          {stopped ? "▶ Play" : "❚❚ Pause"}
        </button>
      </div>
    </div>
  );
}
