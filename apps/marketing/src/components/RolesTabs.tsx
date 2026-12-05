"use client";

import { useState } from "react";
import { roles } from "@/content/roles";

export function RolesTabs() {
  const [i, setI] = useState(0);
  const r = roles[i] ?? roles[0];
  if (!r) return null;
  return (
    <div className="x-roles">
      <div className="x-rl" role="tablist" aria-label="Roles">
        {roles.map((x, idx) => (
          <button key={x.id} type="button" role="tab" aria-selected={idx === i} className={idx === i ? "is-on" : ""} onClick={() => setI(idx)}>
            <span>{x.name}</span>
            <small>{x.where}</small>
          </button>
        ))}
      </div>
      <div className={`x-rbody stripes ${r.art}`} role="tabpanel" key={r.id}>
        <div className="x-rin">
          <span className="chip chip--dark">{r.name.toUpperCase()}</span>
          <div className="x-rtop">
            <h3 className="h3">{r.title}</h3>
            <div>
              <span className="micro">{r.stat.k}</span>
              <div className="x-bigv num">{r.stat.v}</div>
            </div>
          </div>
          <ul>
            {r.points.map((p) => (
              <li key={p}>{p}</li>
            ))}
          </ul>
          <span className="chip chip--line">{r.edition} edition</span>
        </div>
      </div>
    </div>
  );
}
