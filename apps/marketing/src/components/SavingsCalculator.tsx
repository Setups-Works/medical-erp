"use client";

import { useState } from "react";
import { useTween } from "./useTween";

/** Simple arithmetic on the visitor's own inputs. Not a measured result. */
export function SavingsCalculator() {
  const [bills, setBills] = useState(200);
  const [secs, setSecs] = useState(15);
  const [branches, setBranches] = useState(3);
  const hours = (bills * secs * branches * 30) / 3600;
  const shown = useTween(hours, 500);

  const Slider = ({ label, v, set, min, max, step = 1 }: { label: string; v: number; set: (n: number) => void; min: number; max: number; step?: number }) => (
    <label className="x-slider">
      <span>
        {label} <b className="num">{v}</b>
      </span>
      <input type="range" min={min} max={max} step={step} value={v} onChange={(e) => set(Number(e.target.value))} />
    </label>
  );

  return (
    <div className="x-two">
      <div className="card x-pad">
        <Slider label="Bills per day, per branch" v={bills} set={setBills} min={20} max={1000} step={10} />
        <Slider label="Seconds saved per bill" v={secs} set={setSecs} min={2} max={60} />
        <Slider label="Branches" v={branches} set={setBranches} min={1} max={10} />
      </div>
      <div>
        <div className="x-huge num sun-text">{Math.round(shown).toLocaleString("en-IN")} hrs</div>
        <p className="lead" style={{ margin: "14px 0 0", maxWidth: 420 }}>
          of counter time per month across your branches (30 days).
        </p>
        <p className="x-note">Simple arithmetic on your own inputs. It is not a measured result or a promise.</p>
      </div>
    </div>
  );
}
