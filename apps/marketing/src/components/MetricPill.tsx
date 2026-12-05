"use client";

import { useEffect, useState } from "react";
import { heroFacts } from "@/content/site";

const INTERVAL_MS = 4000;

/** Rotating fact pill above the hero headline; the bottom line fills while each fact is shown. */
export function MetricPill() {
  const [i, setI] = useState(0);

  useEffect(() => {
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const id = window.setInterval(() => setI((n) => (n + 1) % heroFacts.length), INTERVAL_MS);
    return () => window.clearInterval(id);
  }, []);

  const fact = heroFacts[i] ?? heroFacts[0]!;

  return (
    <div className="pill" aria-live="polite">
      {/* key restarts the fade + progress animation on every change */}
      <span className="pill__fade" key={`f${i}`}>
        <span className="pill__sq" style={{ background: fact.color }} />
        {fact.key}
        <span className="pill__rule" />
        <span className="pill__val num" style={{ color: fact.ink }}>
          {fact.value}
        </span>
        <span className="pill__label">{fact.label}</span>
      </span>
      <span key={`b${i}`} className="pill__bar" style={{ background: fact.color, animationDuration: `${INTERVAL_MS}ms` }} />
    </div>
  );
}
