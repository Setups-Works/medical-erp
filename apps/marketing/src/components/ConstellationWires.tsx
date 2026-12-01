"use client";

import { useEffect, useRef, useState } from "react";

type Wire = { x1: number; y1: number; x2: number; y2: number; key: string };

/**
 * Draws thin gold lines from every `.tile` to the `.hub` inside the parent `.constel`, with a pulse travelling
 * along each one (design.md §5.9 + §7). Measures real positions, so it follows any wrap or resize.
 */
export function ConstellationWires() {
  const ref = useRef<SVGSVGElement>(null);
  const [wires, setWires] = useState<Wire[]>([]);

  useEffect(() => {
    const svg = ref.current;
    const root = svg?.parentElement;
    if (!svg || !root) return;
    const measure = () => {
      const box = root.getBoundingClientRect();
      const hub = root.querySelector(".hub__core")?.getBoundingClientRect();
      if (!hub) return;
      const hx = hub.left + hub.width / 2 - box.left;
      const hy = hub.top + hub.height / 2 - box.top;
      const next: Wire[] = Array.from(root.querySelectorAll(".tile")).map((t, i) => {
        const r = t.getBoundingClientRect();
        return { x1: r.left + r.width / 2 - box.left, y1: r.top + r.height / 2 - box.top, x2: hx, y2: hy, key: `w${i}` };
      });
      setWires(next);
    };
    measure();
    const ro = new ResizeObserver(measure);
    ro.observe(root);
    return () => ro.disconnect();
  }, []);

  return (
    <svg ref={ref} className="wires" aria-hidden="true">
      {wires.map((w, i) => (
        <g key={w.key}>
          <line x1={w.x1} y1={w.y1} x2={w.x2} y2={w.y2} />
          <line className="pulse" x1={w.x1} y1={w.y1} x2={w.x2} y2={w.y2} style={{ ["--delay" as string]: `${(i % 8) * 0.35}s` }} />
        </g>
      ))}
    </svg>
  );
}
