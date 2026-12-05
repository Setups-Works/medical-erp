"use client";

import { useMemo, useState } from "react";
import { rng } from "./useTween";

type Cell = { m: number; name: string; b: string; q: number };
const MEDS = ["Amoxicillin", "Pantoprazole", "Metformin", "Atorvastatin", "Cough Syrup", "Insulin Glargine", "Dolo 650", "Omeprazole", "Telmisartan", "Ibuprofen", "Zinc Tablets", "Eye Drops"];
const BANDS = ["All", "Expired", "≤ 3 months", "≤ 6 months", "> 6 months"] as const;
const band = (c: Cell) => (c.m <= 0 ? "Expired" : c.m <= 3 ? "≤ 3 months" : c.m <= 6 ? "≤ 6 months" : "> 6 months");
const colour = (c: Cell) => (c.m <= 0 ? "var(--red)" : c.m <= 3 ? "var(--sun-4)" : c.m <= 6 ? "var(--sun-1)" : `color-mix(in srgb, var(--green) ${Math.max(22, 100 - c.m * 3)}%, var(--surface))`);

/** Each square is a batch coloured by months to expiry. Thresholds are tenant settings in the real product. */
export function ExpiryHeatmap() {
  const cells = useMemo<Cell[]>(() => {
    const r = rng(42);
    return Array.from({ length: 90 }, () => ({
      m: Math.round(-1 + r() * r() * 24 + (r() > 0.9 ? -2 : 0)),
      name: MEDS[Math.floor(r() * MEDS.length)] ?? "Medicine",
      b: "B" + (Math.floor(r() * 9000) + 1000),
      q: Math.floor(r() * 180) + 8,
    }));
  }, []);
  const [f, setF] = useState<(typeof BANDS)[number]>("All");
  const [sel, setSel] = useState<Cell | null>(null);

  return (
    <div>
      <div className="x-chips" style={{ justifyContent: "center" }}>
        {BANDS.map((b) => (
          <button key={b} type="button" className={b === f ? "x-chip is-on" : "x-chip"} onClick={() => setF(b)}>
            {b}
            <small>{b === "All" ? cells.length : cells.filter((c) => band(c) === b).length}</small>
          </button>
        ))}
      </div>
      <div className="x-heat">
        {cells.map((c, i) => (
          <button
            key={i}
            type="button"
            className={f !== "All" && band(c) !== f ? "x-cell is-dim" : "x-cell"}
            style={{ background: colour(c), animationDelay: `${i * 8}ms` }}
            onMouseEnter={() => setSel(c)}
            onFocus={() => setSel(c)}
            aria-label={`${c.name}, batch ${c.b}, ${c.m <= 0 ? "expired" : `${c.m} months to expiry`}`}
          />
        ))}
      </div>
      <div className="card x-hinfo" aria-live="polite">
        {sel ? (
          <>
            <b>{sel.name}</b> · batch <span className="mono">{sel.b}</span> · <span className="num">{sel.q}</span> units ·{" "}
            {sel.m <= 0 ? <span className="chip chip--warn">Expired</span> : <>expires in <b>{sel.m}</b> month{sel.m > 1 ? "s" : ""}</>}
          </>
        ) : (
          "Hover or tab to a batch."
        )}
      </div>
      <p className="x-note" style={{ textAlign: "center" }}>Sample batches with invented data.</p>
    </div>
  );
}
