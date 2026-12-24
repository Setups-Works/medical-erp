"use client";

import { useEffect, useRef, useState } from "react";

type Line = { t: string; c: "ok" | "warn" | "amb"; v: string };
type Stage = { title: string; body: string; lines: Line[] };

const STAGES: Stage[] = [
  { title: "Prepare", body: "Pulls posted invoices, returns and credit notes for the month.", lines: [{ t: "Sales invoices", c: "ok", v: "214" }, { t: "Sale returns", c: "ok", v: "9" }, { t: "Purchase bills", c: "ok", v: "86" }] },
  { title: "Validate", body: "Checks GSTIN format, HSN and tax splits before anything leaves.", lines: [{ t: "GSTIN format on 3 parties", c: "warn", v: "1 issue" }, { t: "GSTIN corrected", c: "ok", v: "Fixed" }, { t: "HSN and tax splits", c: "ok", v: "Valid" }] },
  { title: "Export", body: "Gives you GSTR-1 and GSTR-3B data to upload yourself or hand to your CA.", lines: [{ t: "GSTR-1 data", c: "ok", v: "Ready" }, { t: "GSTR-3B summary", c: "ok", v: "Ready" }, { t: "Filing", c: "amb", v: "You file" }] },
];

/** Plays a month-end check. Marunthagam prepares, validates and exports; it never files on your behalf. */
export function GstStepper() {
  const [shown, setShown] = useState<number[]>([0, 0, 0]);
  const [busy, setBusy] = useState(false);
  const timers = useRef<number[]>([]);
  useEffect(() => () => timers.current.forEach(clearTimeout), []);

  const run = () => {
    if (busy) return;
    setBusy(true);
    setShown([0, 0, 0]);
    let t = 0;
    const at = (ms: number, fn: () => void) => {
      t += ms;
      timers.current.push(window.setTimeout(fn, t));
    };
    STAGES.forEach((s, si) => {
      at(si ? 600 : 100, () => undefined);
      s.lines.forEach((_, li) => at(480, () => setShown((p) => p.map((n, i) => (i === si ? li + 1 : n)))));
    });
    at(300, () => setBusy(false));
  };

  return (
    <div>
      <button type="button" className="btn btn--dark" onClick={run} disabled={busy}>
        ▶ Run the month-end check
      </button>
      <div className="x-steps3">
        {STAGES.map((s, i) => (
          <div key={s.title} className={shown[i] ? "card x-sg is-on" : "card x-sg"}>
            <span className="x-n">{i + 1}</span>
            <h3>{s.title}</h3>
            <p className="body">{s.body}</p>
            <div className="x-vlist">
              {s.lines.slice(0, shown[i] ?? 0).map((l) => (
                <div key={l.t}>
                  <span>{l.t}</span>
                  <span className={l.c === "ok" ? "chip chip--ok" : l.c === "warn" ? "chip chip--warn" : "chip"} style={l.c === "amb" ? { background: "var(--sun-tint)", color: "var(--amber-ink)" } : undefined}>{l.v}</span>
                </div>
              ))}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
