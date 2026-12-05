"use client";

import { useMemo, useState } from "react";
import { inr, rng, useTween } from "./useTween";

const BRANCHES = ["All branches", "Main Street", "Station Road", "Market Yard"];
const RANGES = {
  d: { label: "Today", n: 12, l0: "8 am", l1: "8 pm" },
  w: { label: "7 days", n: 7, l0: "6 days ago", l1: "Today" },
  m: { label: "30 days", n: 30, l0: "30 days ago", l1: "Today" },
} as const;
type RangeKey = keyof typeof RANGES;

/** Interactive owner dashboard on generated sample data (invented branch names). */
export function OwnerDashboard() {
  const [br, setBr] = useState(0);
  const [rg, setRg] = useState<RangeKey>("d");
  const [tip, setTip] = useState<{ i: number; v: number } | null>(null);

  const d = useMemo(() => {
    const { n } = RANGES[rg];
    const r = rng(br * 97 + n * 13 + 7);
    const sc = br ? 0.36 : 1;
    const base = rg === "d" ? 15000 : rg === "w" ? 172000 : 168000;
    const vals = Array.from({ length: n }, (_, i) => Math.round(base * sc * (0.55 + 0.9 * r()) * (rg === "d" ? 1 + 0.5 * Math.sin((i / n) * Math.PI) : 1)));
    const total = vals.reduce((a, b) => a + b, 0);
    const bills = Math.round(total / 446);
    const mix = [
      { k: "Cash", f: 0.38 + 0.04 * r(), c: "var(--ink)" },
      { k: "UPI", f: 0.34 + 0.05 * r(), c: "var(--sun-3)" },
      { k: "Card", f: 0.16, c: "var(--blue)" },
      { k: "Credit", f: 0.12, c: "var(--pink)" },
    ];
    const s = mix.reduce((a, m) => a + m.f, 0);
    const cats = [["Generics", 31], ["Branded Rx", 17], ["OTC", 24], ["Surgical", 22], ["FMCG", 12]].map(([k, v]) => [k as string, Math.max(6, Math.round((v as number) + (r() - 0.5) * 6))] as const);
    const scale = br ? 0.4 : 1;
    return {
      vals, total, bills, max: Math.max(...vals), mix: mix.map((m) => ({ ...m, f: m.f / s })), cats,
      margin: 18 + br * 1.3 + (rg === "m" ? 1.4 : 0),
      near: Math.round(14 * scale + r() * 3), low: Math.round(9 * scale + r() * 2), over: Math.round(5 * (br ? 0.5 : 1)),
    };
  }, [br, rg]);

  const sales = useTween(d.total);
  const bills = useTween(d.bills);
  const avg = useTween(d.total / d.bills);
  const margin = useTween(d.margin);
  const C = 2 * Math.PI * 44;
  let off = 0;

  const label = (i: number) => (rg === "d" ? `${(8 + i) % 12 || 12} ${8 + i < 12 ? "am" : "pm"}` : `Day ${i + 1}`);

  return (
    <div className="card x-dash">
      <div className="x-dtop">
        <div className="x-seg" role="tablist" aria-label="Branch">
          {BRANCHES.map((b, i) => (
            <button key={b} type="button" className={i === br ? "is-on" : ""} onClick={() => setBr(i)}>
              {b}
            </button>
          ))}
        </div>
        <div className="x-seg" role="tablist" aria-label="Range">
          {(Object.keys(RANGES) as RangeKey[]).map((k) => (
            <button key={k} type="button" className={k === rg ? "is-on" : ""} onClick={() => setRg(k)}>
              {RANGES[k].label}
            </button>
          ))}
        </div>
      </div>

      <div className="x-kp">
        <div><span className="micro">Sales</span><b className="num">{inr(sales)}</b></div>
        <div><span className="micro">Bills</span><b className="num">{Math.round(bills).toLocaleString("en-IN")}</b></div>
        <div><span className="micro">Avg. bill</span><b className="num">{inr(avg)}</b></div>
        <div><span className="micro">Gross margin</span><b className="num">{margin.toFixed(1)}%</b></div>
      </div>

      <div className="x-dgrid">
        <div className="x-dbox">
          <span className="micro">Sales over time</span>
          <div className="x-chart" onMouseLeave={() => setTip(null)}>
            {d.vals.map((v, i) => (
              <i key={i} className={v === d.max ? "is-peak" : ""} style={{ height: `${(v / d.max) * 100}%` }} onMouseEnter={() => setTip({ i, v })} aria-label={`${label(i)}: ${inr(v)}`} />
            ))}
            {tip ? (
              <span className="x-tip" style={{ left: `${((tip.i + 0.5) / d.vals.length) * 100}%`, bottom: `${(tip.v / d.max) * 100}%` }}>
                {label(tip.i)} · {inr(tip.v)}
              </span>
            ) : null}
          </div>
          <div className="x-xl"><span>{RANGES[rg].l0}</span><span>{RANGES[rg].l1}</span></div>
        </div>

        <div className="x-dbox">
          <span className="micro">Payment mix</span>
          <div className="x-donutw">
            <svg className="x-donut" viewBox="0 0 120 120" aria-hidden="true">
              <circle cx="60" cy="60" r="44" stroke="var(--surface-3)" />
              {d.mix.map((m) => {
                const el = <circle key={m.k} cx="60" cy="60" r="44" stroke={m.c} strokeDasharray={`${Math.max(0, m.f * C - 2)} ${C}`} strokeDashoffset={-off * C} />;
                off += m.f;
                return el;
              })}
            </svg>
            <ul className="x-leg">
              {d.mix.map((m) => (
                <li key={m.k}><i style={{ background: m.c }} />{m.k} <b className="num">{Math.round(m.f * 100)}%</b></li>
              ))}
            </ul>
          </div>
          <span className="micro" style={{ display: "block", marginTop: 22 }}>Margin by category</span>
          <div className="x-hb">
            {d.cats.map(([k, v]) => (
              <div key={k}><span>{k}</span><span className="x-bar"><i style={{ width: `${v * 2.4}%` }} /></span><b className="num">{v}%</b></div>
            ))}
          </div>
        </div>
      </div>

      <div className="x-dbox" style={{ marginTop: 14 }}>
        <span className="micro">Needs attention</span>
        <div className="x-al"><span>Near expiry batches</span><span className="chip" style={{ background: "var(--sun-tint)", color: "var(--amber-ink)" }}>{d.near}</span></div>
        <div className="x-al"><span>Low stock items</span><span className="chip" style={{ background: "var(--sun-tint)", color: "var(--amber-ink)" }}>{d.low}</span></div>
        <div className="x-al"><span>Parties overdue by more than 90 days</span><span className="chip chip--warn">{d.over}</span></div>
        <div className="x-al"><span>Counters synced</span><span className="chip chip--ok">{br ? "1 / 1" : "3 / 3"}</span></div>
      </div>
      <p className="x-note">Generated sample data with invented branch names. The real dashboard reads your own branches.</p>
    </div>
  );
}
