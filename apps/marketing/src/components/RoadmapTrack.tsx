"use client";

import { useEffect, useRef, useState } from "react";
import { phases } from "@/content/roadmap";

/** Phase cards on a line that fills as the visitor scrolls. */
export function RoadmapTrack() {
  const ref = useRef<HTMLOListElement>(null);
  const [p, setP] = useState(0);
  useEffect(() => {
    const on = () => {
      const el = ref.current;
      if (!el) return;
      const r = el.getBoundingClientRect();
      setP(Math.max(0, Math.min(1, (window.innerHeight * 0.75 - r.top) / r.height)));
    };
    on();
    window.addEventListener("scroll", on, { passive: true });
    window.addEventListener("resize", on);
    return () => {
      window.removeEventListener("scroll", on);
      window.removeEventListener("resize", on);
    };
  }, []);

  return (
    <ol className="x-track" ref={ref} style={{ ["--p" as string]: p }}>
      {phases.map((ph, i) => (
        <li key={ph.id} className={p > 0 && p >= i / phases.length ? "is-hit" : ""}>
          <span className="x-dot" aria-hidden="true" />
          <article className="card x-ph reveal">
            <div className="x-phtop">
              <span className="chip chip--dark">{ph.id}</span>
              <span className="micro">{ph.when}</span>
              {ph.milestone ? <span className="chip" style={{ background: "var(--sun-tint)", color: "var(--amber-ink)" }}>{ph.milestone}</span> : null}
            </div>
            <h3 className="h3">{ph.name}</h3>
            <p className="body">{ph.goal}</p>
            <ul>
              {ph.items.map((t) => (
                <li key={t}>{t}</li>
              ))}
            </ul>
          </article>
        </li>
      ))}
    </ol>
  );
}
