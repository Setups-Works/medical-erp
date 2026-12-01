"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import type { Module } from "@/content/features";

const ADVANCE_MS = 7000;

/** Module explorer: auto-advances with a progress line until the visitor picks a tab. */
export function FeatureTabs({ modules }: { modules: Module[] }) {
  const [i, setI] = useState(0);
  const [auto, setAuto] = useState(true);

  useEffect(() => {
    if (!auto || window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const id = window.setTimeout(() => setI((n) => (n + 1) % modules.length), ADVANCE_MS);
    return () => window.clearTimeout(id);
  }, [auto, i, modules.length]);

  const m = modules[i] ?? modules[0];
  if (!m) return null;

  return (
    <div className="ftabs reveal" onMouseEnter={() => setAuto(false)}>
      <div className="ftabs__list" role="tablist" aria-label="Modules">
        {modules.map((mod, idx) => (
          <button
            key={mod.id}
            type="button"
            role="tab"
            id={`tab-${mod.id}`}
            aria-selected={idx === i}
            aria-controls={`panel-${mod.id}`}
            className="ftab"
            style={{ ["--c" as string]: mod.color }}
            onClick={() => {
              setAuto(false);
              setI(idx);
            }}
          >
            {mod.tag.charAt(0) + mod.tag.slice(1).toLowerCase()}
            {idx === i && auto ? <span key={`bar-${i}`} className="ftab__bar" style={{ animationDuration: `${ADVANCE_MS}ms` }} /> : null}
          </button>
        ))}
      </div>
      <div className="card ftabs__panel" role="tabpanel" id={`panel-${m.id}`} aria-labelledby={`tab-${m.id}`} key={m.id}>
        <div className="mod__tag" style={{ ["--c" as string]: m.color }}>
          {m.tag}
        </div>
        <h3 className="h3" style={{ fontSize: 30, marginTop: 12 }}>
          {m.title}
        </h3>
        <p className="body" style={{ marginTop: 8 }}>
          {m.body}
        </p>
        <ul className="checks">
          {m.points.map((p, pi) => (
            <li key={p} style={{ ["--i" as string]: pi }}>
              {p}
            </li>
          ))}
          {(m.later ?? []).map((p, pi) => (
            <li key={p} className="is-later" style={{ ["--i" as string]: m.points.length + pi }}>
              <span>
                {p}
                <span className="later">Later</span>
              </span>
            </li>
          ))}
        </ul>
        <Link href={`/features/#${m.id}`} className="link-arrow" style={{ marginTop: 24 }}>
          → More on {m.tag.toLowerCase()}
        </Link>
      </div>
    </div>
  );
}
